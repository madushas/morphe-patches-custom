package app.template.patches.adidas.theme

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import app.template.patches.adidas.AdidasApplicationOnCreateFingerprint
import app.template.patches.shared.Constants.ADIDAS_RUNNING_COMPATIBILITY
import app.template.patches.shared.ensureRegisters
import app.template.patches.shared.requireClass

/**
 * Turns on **dark mode** for adidas Running.
 *
 * The app already ships a complete night theme — `values-night/RtBaseTheme` inherits
 * `RtBaseTheme.Dark` while the day variant inherits `RtBaseTheme.Light` - it simply never
 * forces night mode, so it renders light unless the whole device is in night mode.
 *
 * The patch forces the app's own night mode at the start of `RuntasticApplication.onCreate()`
 * using **framework classes only**:
 *
 *     uimode = (UiModeManager) getSystemService("uimode")
 *     if (SDK_INT >= 31) uimode.setApplicationNightMode(MODE_NIGHT_YES)
 *     else               uimode.setNightMode(MODE_NIGHT_YES)
 *
 * That flips the process `Configuration.uiMode` to night, so both the resource-qualified
 * themes (`values-night`) and any Compose `isSystemInDarkTheme()` read resolve to dark.
 *
 * WHY NOT `AppCompatDelegate.setDefaultNightMode`: an earlier revision of this patch did
 * exactly that, and it made the app **impossible to launch** — the adidas APK does not
 * contain `androidx/appcompat/app/AppCompatDelegate` (R8 stripped it; the app never uses
 * it), so the injected reference threw
 * `NoClassDefFoundError: Failed resolution of: Landroidx/appcompat/app/AppCompatDelegate;`
 * in `RuntasticApplication.onCreate` on both 14.12.1 and 14.4.0. The framework-only route
 * needs no library class, and [requireClass] now fails the build if a referenced class is
 * missing instead of shipping a launch crash.
 */
@Suppress("unused")
val adidasEnableDarkModePatch = bytecodePatch(
    name = "Enable dark mode",
    description = "Forces adidas Running into its built-in night theme (RtBaseTheme.Dark) " +
        "by setting the app's night mode at startup through the platform UiModeManager.",
    default = true,
) {
    compatibleWith(ADIDAS_RUNNING_COMPATIBILITY)

    execute {
        // Fail closed rather than inject a reference that may not exist (see KDoc).
        requireClass("Landroid/app/UiModeManager;", "adidas Enable dark mode")
        requireClass("Landroid/os/Build\$VERSION;", "adidas Enable dark mode")

        val onCreate = AdidasApplicationOnCreateFingerprint.method
        onCreate.ensureRegisters(4)
        onCreate.addInstructions(
            0,
            """
                const-string v0, "uimode"
                invoke-virtual {p0, v0}, Landroid/content/Context;->getSystemService(Ljava/lang/String;)Ljava/lang/Object;
                move-result-object v0
                check-cast v0, Landroid/app/UiModeManager;
                const/4 v1, 0x2
                sget v2, Landroid/os/Build${'$'}VERSION;->SDK_INT:I
                const/16 v3, 0x1f
                if-lt v2, v3, :adidasNightLegacy
                invoke-virtual {v0, v1}, Landroid/app/UiModeManager;->setApplicationNightMode(I)V
                goto :adidasNightDone
                :adidasNightLegacy
                invoke-virtual {v0, v1}, Landroid/app/UiModeManager;->setNightMode(I)V
                :adidasNightDone
            """.trimIndent(),
        )
    }
}
