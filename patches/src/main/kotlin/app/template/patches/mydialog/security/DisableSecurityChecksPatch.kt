package app.template.patches.mydialog.security

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import app.template.patches.mydialog.isRebuiltNative
import app.template.patches.shared.Constants.MYDIALOG_COMPATIBILITY
import app.template.patches.shared.returnEarly

/**
 * MyDialog self-defends on every launch: a background thread runs root / Magisk /
 * Frida-file / debugger / QEmu / taint checks and on any hit shows a warning
 * dialog and calls `finish()` — the app closes. Even a normal developer device
 * trips it (`adb_enabled`, `development_settings_enabled` are checked), and an
 * emulator trips the QEmu probes, so nothing can be evaluated without this patch.
 *
 * Play Integrity failures funnel through the same kill path, so neutering it also
 * stops integrity-failure exits on devices without Play certification. The
 * integrity token request itself is left intact (server-side; not fakeable).
 *
 * 18.6.5 layout: the kill paths are `MainActivity.A1/B1`, the check threads are
 * `Z1/a2/c2`, aggregates live in SecurityManager / SecurityValidator.
 *
 * 18.7.0 layout (rebuilt): one lambda — `a/bs0.run()` case 1, started from
 * MainActivity.onResume — runs every probe and ends in dialog + `finish()`. A
 * single `return-void` at the first probe kills the whole flow; the probe
 * methods (MainActivity.s/q/r/l/m) stay but are never invoked. SecurityManager
 * still exists with the same public methods but has zero callers — neutered
 * anyway so no future caller can resurrect the checks.
 *
 * `SecurityManagerAdvance` (native Frida checks) is dead code in both targets —
 * it loads `libsecurity.so`, which is not shipped, and nothing references it.
 */
@Suppress("unused")
val myDialogDisableSecurityChecksPatch = bytecodePatch(
    name = "Disable security checks",
    description = "Stops MyDialog from exiting itself on root/debug/emulator/adb " +
        "detection and on Play Integrity failure. Signature verification is " +
        "reported clean so patched builds pass.",
    default = true,
) {
    category("Security")
    compatibleWith(MYDIALOG_COMPATIBILITY)

    execute {
        if (isRebuiltNative()) {
            // 18.7.0: kill the security thread at its first probe.
            val (run, idx) = findSecurityThreadInsertIndex()
            run.addInstructions(idx, "return-void")

            // Dead-code aggregates: same public names, zero callers today —
            // neutered so a future caller inherits "clean".
            ComprehensiveSecurityCheck.method.returnEarly(true)
            VerifyAppSignature.method.returnEarly(true)
            IsSslPinningBypassed.method.returnEarly(false)
        } else {
            // 18.6.5: the two finish() paths + the three check threads.
            MainActivityKillA1.method.returnEarly()
            MainActivityKillB1.method.returnEarly()
            MainActivitySecurityThreadZ1.method.returnEarly()
            MainActivitySecurityThreadA2.method.returnEarly()
            MainActivityContinuousMonitorC2.method.returnEarly()

            ComprehensiveSecurityCheck.method.returnEarly(true)
            VerifyAppSignature.method.returnEarly(true)
            SecurityValidatorIsSecure.method.returnEarly(true)
            IsSslPinningBypassed.method.returnEarly(false)
        }
    }
}
