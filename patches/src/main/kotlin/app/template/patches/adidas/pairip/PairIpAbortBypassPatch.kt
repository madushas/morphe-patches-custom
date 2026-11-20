package app.template.patches.adidas.pairip

import app.morphe.patcher.patch.rawResourcePatch
import app.template.patches.shared.Constants.ADIDAS_RUNNING_COMPATIBILITY
import app.template.patches.shared.Replacement
import app.template.patches.shared.byteArrayOf
import java.io.RandomAccessFile

/**
 * adidas Running 14.12.1 runs the **full PairIP VM** (`com.pairip.VMRunner` + native
 * `libpairipcore.so`). Unlike 14.4.0 — where the virtualized methods only became
 * reflective trampolines and the real bodies stayed in the DEX — 14.12.1 virtualizes
 * whole methods (`com/runtastic/android/RuntasticApplication.onCreate` is a single
 * `VMRunner.invoke("V4WkmqKS9N4VNK4V", ...)` call whose body exists **only** as an
 * encrypted VM program inside `assets/`), so the VM must stay alive for the app to boot.
 *
 * `libpairipcore.so` exports `ExecuteProgram`, the JNI entry point the VM runs. Every
 * kill path the library uses after a failed integrity/attestation check ends in the C
 * `abort@plt` stub:
 *
 * ```
 * abort@plt:                        // vaddr == file offset 0x8de70 (.plt section)
 *   8de70: adrp x16, 0x94000
 *   8de74: ldr  x17, [x16, #0x170]  // GOT slot 0x94170 -> abort@LIBC
 *   8de78: add  x16, x16, #0x170
 *   8de7c: br   x17
 * ```
 *
 * The library is built `-fno-exceptions`, so a failed check is not an exception the
 * caller can catch: `std::__throw_length_error` prints
 * `"length_error was thrown in -fno-exceptions mode"` and reaches `abort` too. That is
 * exactly why a dex-level patch could never rescue 14.12.1 — the process died in native
 * code before any Java could observe the failure.
 *
 * This patch replaces the final `br x17` of the stub with a plain `ret`
 * (`c0 03 5f d6`). The three leading instructions become dead code, and every one of the
 * 46 `abort@plt` call sites in the library becomes a harmless return: the VM program
 * keeps running, keeps creating the state the per-method programs need, and the
 * integrity check degrades into "check failed, carry on" instead of "process aborted".
 *
 * The 16-byte pattern below occurs **exactly once** in `lib/arm64-v8a/libpairipcore.so`
 * (verified against the 14.12.1 build: one hit at 0x8de70), so the replacement is
 * unambiguous. The library is byte-identical (md5 `6bd799ff598bc3f8de47a90a067b8f2c`)
 * across every adidas build that ships the full VM, which is why one pattern covers all
 * of them.
 *
 * `lib/armeabi-v7a/libpairipcore.so` also ships, but the 14.12.1 bundle only carries the
 * arm64 ABI split, so it is not patched here. If a future build ships armeabi-v7a, the
 * same stub must be located in that library first — do **not** assume the offset.
 */
@Suppress("unused")
val adidasPairIpAbortBypassPatch = rawResourcePatch(
    name = "adidas PairIP VM abort bypass",
    description = "adidas Running 14.12.1 runs the full PairIP VM: the app's own " +
        "Application.onCreate exists only as a native VM program, so the VM has to keep " +
        "running. libpairipcore.so aborts the process after any failed integrity check " +
        "(-fno-exceptions: length_error -> abort), which no dex patch can catch. This " +
        "patch turns the library's abort stub into a plain return so the VM survives " +
        "re-signed builds.",
    default = true,
) {
    compatibleWith(ADIDAS_RUNNING_COMPATIBILITY)

    execute {
        val path = "lib/arm64-v8a/libpairipcore.so"
        val target = get(path, true)
        if (!target.exists()) return@execute

        // abort@plt stub, 16 bytes: adrp/ldr/add/br x17 (see class KDoc).
        val pattern = byteArrayOf("300000f011ba40f910c2059120021fd6")
        // Keep the three leading instructions, swap `br x17` for `ret`. The replacement
        // must be exactly the pattern length: Replacement zero-pads a shorter one, which
        // would leave an `undefined instruction` in reach of the dead-code path.
        val replacement = pattern.copyOf().apply {
            val ret = byteArrayOf("c0035fd6")
            ret.copyInto(this, 12)
        }

        RandomAccessFile(target, "rw").use { raf ->
            Replacement(pattern, replacement, path).replacePattern(raf)
        }
    }
}