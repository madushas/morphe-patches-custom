package app.template.patches.welovedeals.probe

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.Patch
import app.template.patches.shared.Constants.WE_LOVE_DEALS_COMPATIBILITY

/**
 * **EXPERIMENTAL — developer probing aid. Not for shipping.**
 *
 * Phase 1 of the WLD premium investigation, companion to [wldFridaProbeResourcePatch]:
 * loads the shipped gadget at the earliest possible moment in the app process, so the
 * Frida listener (`127.0.0.1:27042`) is up before the Dart AOT snapshot starts running.
 *
 * The load site is `com.pairip.licensecheck.LicenseClient.checkLicense` — the very
 * first call of the pairip entry `Application.attachBaseContext`, i.e. the earliest
 * app-side code in the process. Its `.locals 2` prologue means a free scratch register
 * exists (both locals are written before any read, so index 0 is a dead slot); the
 * earlier `attachBaseContext` attempt with `.locals 0` bound `v0` to the `this`
 * parameter and crashed the app — kept in this comment so nobody re-tries it.
 */
@Suppress("unused")
val wldFridaProbeLoadPatch = bytecodePatch(
    name = "WLD Frida probe load (EXPERIMENTAL)",
    description = "Loads the embedded Frida gadget from the pairip license check entry " +
        "point (runs before any Dart code). Developer probing aid only — never ship.",
    default = false,
) {
    compatibleWith(WE_LOVE_DEALS_COMPATIBILITY)

    dependsOn(wldFridaProbeResourcePatch)

    execute {
        mutableClassDefBy("Lcom/pairip/licensecheck/LicenseClient;")
            .let { clazz ->
                clazz.methods.first {
                    it.name == "checkLicense" &&
                        it.parameterTypes.size == 1 &&
                        it.parameterTypes[0].toString() == "Landroid/content/Context;"
                }
            }
            .addInstructions(
                0,
                """
                    const-string/jumbo v0, "fridagadget"
                    invoke-static {v0}, Ljava/lang/System;->loadLibrary(Ljava/lang/String;)V
                """,
            )
        println("[wld-probe] loadLibrary(\"fridagadget\") inserted into LicenseClient.checkLicense")
    }
}