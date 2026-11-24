/*
 * WLD premium probing script (phase 1 of the experimental investigation).
 *
 * Attach to the patched app (which ships an embedded Frida gadget):
 *   adb forward tcp:27042 tcp:27042
 *   frida -H 127.0.0.1 Gadget -l tools/welovedeals/wld-probe.js
 *
 * Everything here is READ-ONLY observation of the Dart AOT snapshot (Dart 3.12.2,
 * compressed pointers, arm64): hooks log at the entitlement parse sites and at the
 * redeem-screen paywall gate, decoding Dart objects by pointer.
 *
 * Addresses are offsets into libapp.so for build 1.2.0 (vc 87). The redeem gate
 * chain (verified against the blutter dump of _RedeemScreennState::build):
 *
 *   static0 = [THR+0x78].field_table_values + 0x1e00   (late-final isolate static)
 *     if static0 present and static0->field_27 == true  -> normal flow
 *   else A = state.field_17 ([x1+0x17]); B = A.field_b; C = B.field_1b
 *        bool = C.field_2b  ;  bool == false -> PAYWALL (branch to 0x58ef3c)
 *   normal flow: A.field_b -> B; B.field_f -> state object; stateObj.field_13
 *        = redemption state int (0 fetch, 1 confirm, 2 finalize)
 *
 * Dart object decoding: compressed word w -> heap | w, heap is 4 GiB aligned
 * (mask 0xffff00000000); class id = [obj-1] >> 12 & 0xfffff; Dart bools are
 * NULL+0x20 (true) / NULL+0x30 (false) and the NULL register is x22.
 */

const libapp = Process.getModuleByName("libapp.so");
const base = libapp.base;
const HEAP_MASK = ptr("0xffff00000000");
const OFF_STATIC_SLOT = 0x1e00; // field_table_values offset of the static under test

// ---- Dart helpers ----------------------------------------------------------------
function decompress(anyHeapObj, word) { return anyHeapObj.and(HEAP_MASK).add(word); }
function classId(obj) { return obj.readU32().shiftRight(12).and(0xfffff); }
function cidName(cid) { return CIDMAP[cid] || ""; }
function readWord(obj, off) { return decompress(obj, obj.add(off).readU32()); }
function boolIsTrue(obj) { return obj.equals(_NULL.add(0x20)); }
function boolIsFalse(obj) { return obj.equals(_NULL.add(0x30)); }
function boolVerdict(obj) { return boolIsTrue(obj) ? "true" : boolIsFalse(obj) ? "false" : `other(${obj})`; }
function describe(label, obj) {
  if (obj.isNull()) return `${label}=NULL`;
  const cid = classId(obj);
  return `${label}@${obj}(cid ${cid}${cidName(cid) ? " " + cidName(cid) : ""})`;
}

// Optional: paste the output of tools/welovedeals/gen_cid_map.py here to name
// class ids in the log output (generate: python3 gen_cid_map.py <blutter-out> /tmp/cid.json).
const CIDMAP = {};

// NULL register baseline (x22) is captured per-hook: true = NULL+0x20.
let _NULL = null;

// ---- probe 1: entitlement parse sites (User.has_active_subscription) ------------
// After 'bl User::_asBool', x0 = the Dart bool pointer; print true/false.
function hookEntitlement(name, where) {
  Interceptor.attach(base.add(where), {
    onEnter() { _NULL = this.context.x22; },
    onLeave() {
      console.log(`[entitlement] ${name}: has_active_subscription = ${boolVerdict(this.context.x0)}`);
    }
  });
}
hookEntitlement("User.updateFromJson (session refresh)", 0x4e188c);
hookEntitlement("User.fromJson (login/createSession)",   0x5d5378);

// ---- probe 2: redeem paywall gate ------------------------------------------------
// Closure entry at 0x58ee24: x2 = the _RedeemScreennState (captured receiver),
// x18 = THR. Read the whole gate decision tree, then let it run.
Interceptor.attach(base.add(0x58ee24), {
  onEnter() {
    try {
      _NULL = this.context.x22;
      const thr = this.context.x18;                       // thread-local TLS
      const state = this.context.x2;                      // _RedeemScreennState
      const lines = [];

      // (a) the late-final isolate static under test
      let staticOk = false;
      try {
        const tables = thr.add(0x78).readPointer();
        const staticCompressed = tables.add(OFF_STATIC_SLOT).readU32();
        if (staticCompressed !== 0) {
          const staticObj = decompress(thr, staticCompressed);
          lines.push(describe("static0", staticObj));
          const flag = readWord(staticObj, 0x27);
          lines.push(`static0.field_27 ${boolVerdict(flag)}`);
          staticOk = !boolIsFalse(flag);
        } else {
          lines.push("static0: (uninitialized)");
        }
      } catch (e) { lines.push(`static read failed: ${e}`); }

      // (b) state.field_17 chain: A.field_b -> B, B.field_1b -> C, C.field_2b
      const A = readWord(state, 0x17);
      lines.push(describe("A(state.field_17)", A));
      const B = readWord(A, 0xb);
      lines.push(describe("B(A.field_b)", B));
      const C = readWord(B, 0x1b);
      lines.push(describe("C(B.field_1b)", C));
      const gate = readWord(C, 0x2b);
      lines.push(`C.field_2b ${boolVerdict(gate)}`);

      const gatePasses = staticOk || boolIsTrue(gate);
      lines.push(gatePasses ? "gate: PASS -> redeem flow" : "gate: FAIL -> PAYWALL slideup");

      // (c) the redemption-state int (normal flow only): B.field_f.field_13
      if (gatePasses) {
        try {
          const B2 = readWord(A, 0xb);
          const stateObj = readWord(B2, 0xf);
          lines.push(`${describe("stateObj(B.field_f)", stateObj)} .field_13 = ${stateObj.add(0x13).readU64()}`);
        } catch (e) { lines.push(`state read failed: ${e}`); }
      }
      console.log(`[redeem-gate]\n  ` + lines.join("\n  "));
    } catch (e) {
      console.log(`[redeem-gate] read failed: ${e}\n${e.stack}`);
    }
  }
});

console.log("[wld-probe] hooks: updateFromJson(0x4e188c) fromJson(0x5d5378) redeem-gate(0x58ee24)");