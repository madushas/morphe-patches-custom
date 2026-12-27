package app.template.patches.claude

import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.patch
import app.template.patches.shared.Constants.CLAUDE_COMPATIBILITY
import org.w3c.dom.Document
import org.w3c.dom.Element

internal const val CLAUDE_WORK_DIAGNOSTICS_RECEIVER =
    "androidx.work.impl.diagnostics.DiagnosticsReceiver"
internal const val CLAUDE_INERT_STORAGE_PERMISSION = "android.permission.WRITE_EXTERNAL_STORAGE"

/**
 * Removes only inert or diagnostics-only manifest surfaces from Claude. The storage
 * permission is removed only when the manifest itself caps it at API 28 (inert on
 * Claude's minSdk 29); WorkManager's exported diagnostics receiver is disabled.
 */
@Suppress("unused")
val claudeDebloatManifestPatch = patch(
    name = "Debloat manifest",
    description = "Removes Claude's API-28-only WRITE_EXTERNAL_STORAGE permission declaration " +
        "(inert on minSdk 29) and disables WorkManager's exported diagnostics receiver. Chat, " +
        "media, sharing, widgets, notifications, Health Connect, billing and sign-in are untouched.",
    default = true,
) {
    category("Debloat")
    compatibleWith(CLAUDE_COMPATIBILITY)

    execute {
        document("AndroidManifest.xml").use(::applyClaudeDebloatManifest)
    }
}

internal fun applyClaudeDebloatManifest(document: Document) {
    val permissions = document.getElementsByTagName("uses-permission")
    for (i in permissions.length - 1 downTo 0) {
        val element = permissions.item(i) as? Element ?: continue
        if (element.getAttribute("android:name") != CLAUDE_INERT_STORAGE_PERMISSION) continue
        val maxSdk = element.getAttribute("android:maxSdkVersion").toIntOrNull() ?: continue
        if (maxSdk <= 28) element.parentNode.removeChild(element)
    }
    val elements = document.getElementsByTagName("*")
    for (i in 0 until elements.length) {
        val element = elements.item(i) as? Element ?: continue
        if (element.getAttribute("android:name") == CLAUDE_WORK_DIAGNOSTICS_RECEIVER) {
            element.setAttribute("android:enabled", "false")
        }
    }
}
