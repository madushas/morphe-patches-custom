package app.template.patches.claude

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.template.patches.shared.Constants.CLAUDE_COMPATIBILITY
import app.template.patches.shared.applyStripAdIdentifiers
import app.template.patches.shared.conditionalReturnVoid
import app.template.patches.shared.enablePhaseAiStatus
import app.template.patches.shared.getFreeRegisterProvider
import org.w3c.dom.Document
import org.w3c.dom.Element

internal val CLAUDE_TRACKER_COMPONENTS = setOf(
    "io.sentry.android.core.SentryInitProvider",
    "io.sentry.android.core.SentryPerformanceProvider",
    "com.datadog.android.profiling.DdProfilingContentProvider",
    "com.datadog.android.rum.DdRumContentProvider",
)

/**
 * Stops Claude's third-party crash/performance SDKs and its scheduled observability upload
 * worker. Each switch is independent and runtime-toggleable from Morphe settings.
 */
@Suppress("unused")
val claudeDisableTrackersPatch = patch(
    name = "Disable trackers",
    description = "Stops Sentry crash/ANR initialization, Datadog RUM/profiling/tracing " +
        "initialization and Claude's scheduled observability upload worker (exposures and " +
        "health metrics); switchable from Morphe settings at runtime. Disables the Sentry and " +
        "Datadog startup providers and removes the install-referrer permission. Chat, sync, " +
        "notifications, sign-in and Firebase Messaging are preserved; no first-party server " +
        "requests are blocked.",
    default = true,
) {
    category("Privacy")
    compatibleWith(CLAUDE_COMPATIBILITY)
    extendWith("extensions/extension.mpe")

    execute {
        enablePhaseAiStatus(
            "Lapp/template/extension/phaseai/claude/ClaudeSettingsStatus;", "sentry",
        )
        enablePhaseAiStatus(
            "Lapp/template/extension/phaseai/claude/ClaudeSettingsStatus;", "datadog",
        )
        enablePhaseAiStatus(
            "Lapp/template/extension/phaseai/claude/ClaudeSettingsStatus;", "analytics",
        )
        claudeSentryInitializer.method.conditionalReturnVoid(CLAUDE_HOOKS, "sentryDisabled")
        claudeDatadogInitializer.method.conditionalReturnVoid(CLAUDE_HOOKS, "datadogDisabled")
        claudeEventFlushWorkerDoWork.method.guardEventFlushWorker()
        document("AndroidManifest.xml").use(::applyClaudeTelemetryManifest)
    }
}

/**
 * Returns WorkManager's success Result early when the observability worker is disabled,
 * leaving the queued events on device. Fail open when no free register can be proven.
 */
internal fun MutableMethod.guardEventFlushWorker() {
    val resultRegister = runCatching {
        getFreeRegisterProvider(0, 1).getFreeRegister()
    }.getOrNull() ?: return
    addInstructions(
        0,
        """
        invoke-static {}, $CLAUDE_HOOKS->analyticsDisabled()Z
        move-result v$resultRegister
        if-eqz v$resultRegister, :morphe_claude_original_analytics
        invoke-static {}, Lc13/b0;->C()Lc13/z;
        move-result-object v$resultRegister
        return-object v$resultRegister
        :morphe_claude_original_analytics
        """.trimIndent(),
    )
}

internal fun applyClaudeTelemetryManifest(document: Document) {
    applyStripAdIdentifiers(document)
    val elements = document.getElementsByTagName("*")
    for (i in 0 until elements.length) {
        val element = elements.item(i) as? Element ?: continue
        if (element.getAttribute("android:name") !in CLAUDE_TRACKER_COMPONENTS) continue
        element.setAttribute("android:enabled", "false")
        if (element.tagName == "provider") element.setAttribute("android:exported", "false")
    }
}
