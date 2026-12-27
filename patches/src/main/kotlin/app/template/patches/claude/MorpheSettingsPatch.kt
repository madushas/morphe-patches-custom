package app.template.patches.claude

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.patch
import app.template.patches.shared.Constants.CLAUDE_COMPATIBILITY
import app.template.patches.shared.installPhaseAiRuntimeProvider
import org.w3c.dom.Document
import org.w3c.dom.Element

/**
 * Adds Claude's Morphe settings entry points: a launcher long-press "Morphe settings"
 * shortcut and a route-gated bottom-right FAB that is shown only while Claude's own
 * settings destination is composed (never on the main/home screen). The shared menu
 * controller publishes the shortcut, so no home-screen icon is added.
 */
@Suppress("unused")
val claudeMorpheSettingsPatch = patch(
    name = "Morphe settings",
    description = "Adds a bottom-right Morphe 'M' FAB only on Claude's own settings screen and " +
        "a long-press launcher shortcut opening Morphe Settings. Runtime telemetry controls, " +
        "pause/safe mode, backup/restore and diagnostics live there. Static compatibility changes " +
        "remain built in; Claude Pro/Max, Claude Code and account entitlements stay server-side.",
    default = true,
) {
    category("Settings")
    compatibleWith(CLAUDE_COMPATIBILITY)
    extendWith("extensions/extension.mpe")

    execute {
        claudeMainActivityOnCreate.method.addInstructions(
            0,
            """
            invoke-static/range {p0 .. p0}, Lapp/template/extension/phaseai/claude/ClaudeHooks;->onMainActivityCreate(Landroid/app/Activity;)V
            """.trimIndent(),
        )
        // p2 is the destination object in l35.b1.B(bf, Object destination, p, i).
        claudeSettingsDestinationRenderer.method.addInstructions(
            0,
            """
            invoke-static {p2}, Lapp/template/extension/phaseai/claude/ClaudeHooks;->onDestination(Ljava/lang/Object;)V
            """.trimIndent(),
        )
        document("AndroidManifest.xml").use(::applyClaudeSettingsManifest)
    }
}

internal const val CLAUDE_SETTINGS_ACTIVITY =
    "app.template.extension.phaseai.claude.ClaudeSettingsActivity"

internal fun applyClaudeSettingsManifest(document: Document) {
    installPhaseAiRuntimeProvider(document)
    val application = document.getElementsByTagName("application").item(0) as? Element ?: return
    val exists = (0 until document.getElementsByTagName("activity").length)
        .map { document.getElementsByTagName("activity").item(it) }
        .any { it is Element && it.getAttribute("android:name") == CLAUDE_SETTINGS_ACTIVITY }
    if (exists) return
    val activity = document.createElement("activity")
    activity.setAttribute("android:name", CLAUDE_SETTINGS_ACTIVITY)
    activity.setAttribute("android:label", "Morphe Settings")
    activity.setAttribute("android:exported", "false")
    application.appendChild(activity)
}
