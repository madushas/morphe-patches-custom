/*
 * WLD premium probing script (phase 1 of the experimental investigation).
 *
 * Attach to the patched app (which ships an embedded Frida gadget):
 *   adb forward tcp:27042 tcp:27042
 *   frida -H 127.0.0.1 Gadget -l tools/welovedeals/wld-probe.js
 *   (or: frida -H 127.0.0.1 -n com.thina.welovedeals -l ...)
 *
 * Everything here is READ-ONLY observation of the Dart AOT snapshot (Dart 3.12.2,
 * compressed pointers, arm64): hooks log at the entitlement parse sites and at the
 * redeem-screen paywall gate, decoding Dart objects by pointer.
 *
 * Addresses are offsets into libapp.so for build 1.2.0 (vc 87) — refresh from
 * blutter's asm dump if the app updates:
 *   0x4e1888  User.updateFromJson: bl User::_asBool   (result stored to field_27)
 *   0x5d5374  User.fromJson:       bl User::_asBool
 *   0x58ee24  redeem closure entry (paywall pre-check reads its context)
 */

const libapp = Process.getModuleByName("libapp.so");
const base = libapp.base;

// ---- Dart compressed-pointer helpers --------------------------------------------
// Object pointers are (heap_base + uint32 compressed word); heap_base is 4 GiB aligned.
const HEAP_MASK = ptr("0xffff00000000");
function heapOf(anyObjPtr) { return anyObjPtr.and(HEAP_MASK); }
function objAt(heap, compressedWord) { return heap.add(compressedWord); }
// class id from the object header word at [obj - 1]
function classIdOf(obj) { return obj.add(0x1).readU32() >> 12 & 0xfffff; }
// Dart bools: NULL+0x20 = true, NULL+0x30 = false. NULL register is x22 in snapshot
// functions; we take heap+0x10 as the null-slot base (constant across app runs).
function boolWordIsTrue(word, nullWord) { return (word - nullWord + 0x40) === 0x60; }

const CID = {}; // fill from cid_map.json if present (frida can't read host files -> inline below)

function tag(name) { return `${title(name)}`; }
function title(s) { return s; }

// ---- probe 1: entitlement parse sites -------------------------------------------
// After 'bl User::_asBool', x0 = the Dart bool pointer; print true/false + null base.
function hookEntitlement(name, where) {
  Interceptor.attach(base.add(where), {
    onEnter() { this.nullWord = this.context.x22; },
    onLeave(retval) {
      const x0 = this.context.x0;
      const nw = this.nullWord;
      const verdict = x0.equals(nw.add(0x20)) ? "true" : x0.equals(nw.add(0x30)) ? "false" : `other(${x0})`;
      console.log(`[entitlement] ${name}: has_active_subscription = ${verdict}`);
    }
  });
}
hookEntitlement("User.updateFromJson", 0x4e188c);
hookEntitlement("User.fromJson",       0x5d5378);

// ---- probe 2: redeem paywall pre-check ------------------------------------------
// redeem closure (0x58ee24): arg r1 = closure context; A = [r1+0x17];
// chain A.field_b -> B, B.field_1b -> C, gate bool = [C+0x2b].
Interceptor.attach(base.add(0x58ee24), {
  onEnter(args_ignored) {
    try {
      const ctx = this.context;
      const r1 = ctx.x1;
      const heap = heapOf(r1);
      const dump = (label, obj) => {
        if (obj.isNull()) return `${label}=NULL`;
        const cid = classIdOf(obj);
        return `${label}@${obj}(cid ${cid}${CID[cid] ? " " + CID[cid] : ""})`;
      };
      const wA = r1.add(0x17).readU32();
      const A  = heap.add(wA);
      const B  = heap.add(A.add(0xb).readU32());
      const C  = heap.add(B.add(0x1b).readU32());
      const bW = C.add(0x2b).readU32();
      const x22 = ctx.x22;
      const verdict = bW === x22.u32val + 0x20 ? "true (premium ok)"
        : bW === x22.u32val + 0x30 ? "false (PAYWALL)" : "other";
      console.log(`[redeem-gate] chain ${dump("A", A)} -> ${dump("B", B)} -> ${dump("C", C)}`);
      console.log(`[redeem-gate] bool word ${bW} => ${verdict}`);
    } catch (e) {
      console.log(`[redeem-gate] read failed: ${e}\n${e.stack}`);
    }
  }
});

console.log("[wld-probe] hooks installed: updateFromJson(0x4e188c) fromJson(0x5d5378) redeem(0x58ee24)");
