package app.template.patches.runna.trackers

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.returnEarly
import app.template.patches.runna.shared.Constants.COMPATIBILITY_RUNNA

/**
 * `Embrace.start(Context)` — the APM SDK's single startup entry.
 *
 * Runna's `MainApplication.onCreate` starts Embrace before anything else, and the
 * Embrace Gradle plugin has bytecode-instrumented app classes with
 * `ApplicationInitTimeBytecodeEntrypoint` / `ActivityLifecycleV2BytecodeEntrypoint`
 * calls (verified in the 8.63.0 dex). Starting it kicks off session capture,
 * startup spans and config fetching on the critical path of every cold start —
 * a direct contributor to the reported slowness. The un-started SDK no-ops every
 * later `logX` call with a warning, so nothing downstream crashes.
 */
internal object EmbraceStartFingerprint : Fingerprint(
    definingClass = "Lio/embrace/android/embracesdk/Embrace;",
    name = "start",
    returnType = "V",
    parameters = listOf("Landroid/content/Context;"),
)

/**
 * `IntercomModule.initialize(Application, String, String)` — the static
 * react-native-intercom entry that `MainApplication.onCreate` calls with the
 * hardcoded app key `"v24uehtx"`. It boots the Intercom Android SDK (its own
 * workspace, database and push wiring) at every process start. The SDK's later
 * JS-driven calls guard on an un-initialised client and no-op.
 */
internal object IntercomInitializeFingerprint : Fingerprint(
    definingClass = "Lcom/intercom/reactnative/IntercomModule;",
    name = "initialize",
    returnType = "V",
    parameters = listOf(
        "Landroid/app/Application;",
        "Ljava/lang/String;",
        "Ljava/lang/String;",
    ),
)

/**
 * `IterableApi.initializeWithContext(Context)` — R8 renamed it to
 * `com.iterable.iterableapi.I.I0(Context)` in 8.63.0. `MainApplication.onCreate`
 * calls it with the app context; it configures Iterable's in-app marketing
 * messaging and its push handling. The R8 name `I0` is version-specific —
 * re-verify against a fresh disassembly on every app update.
 */
internal object IterableInitializeFingerprint : Fingerprint(
    definingClass = "Lcom/iterable/iterableapi/I;",
    name = "I0",
    returnType = "V",
    parameters = listOf("Landroid/content/Context;"),
)

/**
 * Stops the three native startup SDKs — Embrace (APM), Intercom (support chat)
 * and Iterable (marketing messaging) — from starting.
 *
 * All three are started from `MainApplication.onCreate` before React initialises,
 * so their work sits directly on the cold-start path the user reports as slow.
 * Sentry and the analytics layer live mostly in the Hermes bundle and are
 * handled at the JS layer, not here.
 */
@Suppress("unused")
val disableTrackersPatch = bytecodePatch(
    name = "Disable startup trackers",
    description = "Stops Embrace (APM), Intercom (support chat) and Iterable (marketing " +
        "messaging) from initialising. All three hook app startup; disabling them " +
        "shortens cold start and stops their background collection. Marketing push " +
        "through Iterable stops working.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_RUNNA)

    execute {
        EmbraceStartFingerprint.method.returnEarly()
        IntercomInitializeFingerprint.method.returnEarly()
        IterableInitializeFingerprint.method.returnEarly()
    }
}
