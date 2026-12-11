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
 * Firebase Analytics' React Native bridge (react-native-firebase, invertase). The
 * manifest opt-outs and disabled AppMeasurement components stop the automatic
 * collector, but the JavaScript layer can still push events through these methods —
 * `logScreenView` is observable in logcat on 9.0.0. Firebase Messaging classes are
 * separate and stay untouched, so push keeps working.
 *
 * Each method resolves its promise with null and returns while the switch is on.
 */
private const val CLASS_NAME =
    "Lio/invertase/firebase/analytics/ReactNativeFirebaseAnalyticsModule;"

private val PROMISE_METHODS = mapOf(
    "logEvent" to listOf(
        "Ljava/lang/String;", "Lcom/facebook/react/bridge/ReadableMap;",
        "Lcom/facebook/react/bridge/Promise;",
    ),
    "setAnalyticsCollectionEnabled" to listOf(
        "Ljava/lang/Boolean;", "Lcom/facebook/react/bridge/Promise;",
    ),
    "setDefaultEventParameters" to listOf(
        "Lcom/facebook/react/bridge/ReadableMap;", "Lcom/facebook/react/bridge/Promise;",
    ),
    "setUserId" to listOf("Ljava/lang/String;", "Lcom/facebook/react/bridge/Promise;"),
    "setUserProperty" to listOf(
        "Ljava/lang/String;", "Ljava/lang/String;", "Lcom/facebook/react/bridge/Promise;",
    ),
)

@Suppress("unused")
val disableFirebaseAnalyticsPatch = bytecodePatch(
    name = "Disable Firebase Analytics events",
    description = "Drops the analytics events, screen views and user properties that " +
        "Runna's JavaScript logs through the Firebase bridge; push notifications keep " +
        "working. On by default. Turn it off in Morphe settings > Privacy.",
    default = true,
) {
    category("Privacy")
    compatibleWith(COMPATIBILITY_RUNNA)
    dependsOn(runnaSettingsPatch)

    execute {
        val cls = mutableClassDefBy(CLASS_NAME)
        for ((name, params) in PROMISE_METHODS) {
            val method = cls.methods.singleOrNull {
                it.name == name && it.parameterTypes == params
            } ?: throw PatchException(
                "Firebase analytics bridge: $name(${params.size} params) moved — re-audit.",
            )
            // Instance methods: p0 is the receiver, so the Promise sits at pN where
            // N = parameter count. (p1 would be the first real parameter.)
            val promise = "p${params.size}"
            val returnBlock = """
                const/4 v0, 0x0
                invoke-interface {$promise}, Lcom/facebook/react/bridge/Promise;->resolve(Ljava/lang/Object;)V
                return-void
                """.trimIndent()
            method.insertBooleanGate(
                "$RUNNA_HOOKS->disableFirebaseAnalytics()Z",
                returnBlock,
            )
        }
        markRunnaStatus(RunnaKeys.FIREBASE_ANALYTICS)
    }
}
