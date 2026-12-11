package app.template.patches.runna.trackers

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.mutableClassDefBy
import app.template.patches.runna.RunnaKeys
import app.template.patches.runna.settings.RUNNA_HOOKS
import app.template.patches.runna.settings.insertBooleanGate
import app.template.patches.runna.settings.markRunnaStatus
import app.template.patches.runna.settings.runnaSettingsPatch
import app.template.patches.runna.shared.Constants.COMPATIBILITY_RUNNA

/**
 * Intercom's event-only chokepoint. Initialization, Help Center, conversations, push
 * and `present*` stay untouched — no-op'ing initialize broke "Speak to Runna Support"
 * (verified on-device, see docs/runna.md). Only `logEvent` is gated: the promise
 * resolves with TRUE so the JavaScript caller proceeds as if the event was recorded.
 */
private const val CLASS_NAME = "Lcom/intercom/reactnative/IntercomModule;"

@Suppress("unused")
val disableIntercomEventsPatch = bytecodePatch(
    name = "Disable Intercom event tracking",
    description = "Skips Intercom's analytics event logging while Help Center and " +
        "Support conversations keep working. On by default. Turn it off in Morphe " +
        "settings > Privacy.",
    default = true,
) {
    category("Privacy")
    compatibleWith(COMPATIBILITY_RUNNA)
    dependsOn(runnaSettingsPatch)

    execute {
        val cls = mutableClassDefBy(CLASS_NAME)
        val method = cls.methods.singleOrNull {
            it.name == "logEvent" && it.parameterTypes == listOf(
                "Ljava/lang/String;", "Lcom/facebook/react/bridge/ReadableMap;",
                "Lcom/facebook/react/bridge/Promise;",
            )
        } ?: throw PatchException("Intercom logEvent(String, ReadableMap, Promise) moved — re-audit.")
        method.insertBooleanGate(
            "$RUNNA_HOOKS->disableIntercomEvents()Z",
            // Instance method: p0=this, p1=name, p2=map, p3=promise.
            """
            const/4 v0, 0x1
            invoke-static {v0}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
            move-result-object v0
            invoke-interface {p3, v0}, Lcom/facebook/react/bridge/Promise;->resolve(Ljava/lang/Object;)V
            return-void
            """.trimIndent(),
        )
        markRunnaStatus(RunnaKeys.INTERCOM_EVENTS)
    }
}
