package app.template.patches.adidas.trackers

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.template.patches.adidas.AdidasAdjustOnResumeFingerprint
import app.template.patches.adidas.AdidasAdjustTrackEventFingerprint
import app.template.patches.adidas.AdidasCommonTrackerFingerprint
import app.template.patches.shared.Constants.ADIDAS_RUNNING_COMPATIBILITY
import app.template.patches.shared.requireProgress
import app.template.patches.shared.returnEarly

/**
 * The analytics **sinks** the app feeds, as (class, method-name, parameter types).
 *
 * These are the third-party SDK entry points the app calls from its own code, not app-owned
 * funnels: each one is a pure telemetry sink (build an Adjust event / push a Firebase event
 * or user property), so no-opping it cannot break playback, remote configuration or push.
 * They are also the only stable anchors available — the app-owned funnels are R8-renamed on
 * every release (`Lgg/k;` on 14.4.0 is `Lrg0;`/`Lo9f;` on 14.12.1, and those names move again
 * with each build), while the SDK signatures do not.
 *
 * Only used on 14.12.x, where the old app-funnel fingerprint no longer resolves. 14.4.x
 * keeps its own proven anchors (see [adidasBypassPairIpPatch]'s sibling logic) so the
 * device-verified behaviour of that build is untouched.
 */
private val ADIDAS_TRACKER_SINKS = listOf(
    Triple("Lcom/adjust/sdk/Adjust;", "trackEvent", listOf("Lcom/adjust/sdk/AdjustEvent;")),
    Triple("Lcom/adjust/sdk/Adjust;", "onResume", emptyList()),
    Triple("Lcom/adjust/sdk/Adjust;", "onPause", emptyList()),
    Triple(
        "Lcom/google/firebase/analytics/FirebaseAnalytics;",
        "logEvent",
        listOf("Ljava/lang/String;", "Landroid/os/Bundle;"),
    ),
    Triple(
        "Lcom/google/firebase/analytics/FirebaseAnalytics;",
        "setUserProperty",
        listOf("Ljava/lang/String;", "Ljava/lang/String;"),
    ),
    Triple(
        "Lcom/google/firebase/analytics/FirebaseAnalytics;",
        "setUserId",
        listOf("Ljava/lang/String;"),
    ),
)

/**
 * Disables adidas Running's analytics at the bytecode layer.
 *
 * ## 14.4.0 — app-owned funnel anchors (device-verified, do not change)
 *
 * Adjust is initialised by its `SystemLifecycleContentProvider` (disabled by
 * [adidasDisableTrackerComponentsPatch]); this patch additionally no-ops the Adjust SDK's
 * event/lifecycle entry points **and** the app's `RuntasticCommonTracker` (`Lgg/k;`) funnel
 * — the latter is load-bearing: with PairIP's startup VM killed, `gg.k.c(...)` reads a
 * PairIP-holder `lateinit` property and crashes the app on data load (measured 2026-11-17).
 *
 * ## 14.12.x — the funnel moved, so neutralise the sinks instead
 *
 * `Lgg/k;` does not exist in 14.12.1 at all: the app's tracker surface was re-shaped into
 * `Lrg0;` (an `ActivityLifecycleCallbacks` implementation that builds the `AdjustEvent` and
 * calls `Adjust.trackEvent` in its `h(String,Lc21;Lpg0;)V`) and `Lo9f;` (which calls
 * `FirebaseAnalytics.logEvent` from `e(Bundle,String)V` and `h(Context,String)V`). Those are
 * obfuscated names that change with every release, so instead this build anchors on
 * [ADIDAS_TRACKER_SINKS] — the SDK sinks both funnels feed — which are equally effective and
 * stable. It is also safer: the `setUserProperty` call sites are scattered through *large
 * app methods* (`Lk1f;->invokeSuspend` is 1318 instructions, `Lra4;->a` 1252), so no-opping
 * those directly would remove real app logic; the sink cannot.
 */
@Suppress("unused")
val adidasDisableTrackersPatch = bytecodePatch(
    name = "Disable trackers",
    description = "No-ops the Adjust SDK's event/lifecycle entry points and the app's common " +
        "tracker funnel, so no analytics payload is built or sent — and the tracker path that " +
        "crashed the app on data load (uninitialised PairIP flag) is never entered.",
    default = true,
) {
    compatibleWith(ADIDAS_RUNNING_COMPATIBILITY)

    execute {
        if (!packageMetadata.versionName.startsWith("14.4")) {
            // 14.12.x and later: the app funnel was renamed. Neutralise the SDK sinks both
            // funnels feed, which are name-stable and cannot take app logic with them.
            var sinksFound = 0
            ADIDAS_TRACKER_SINKS.forEach { (cls, name, params) ->
                val found = mutableClassDefByOrNull(cls)?.methods?.firstOrNull {
                    it.name == name && it.parameterTypes == params
                }
                if (found != null) {
                    found.returnEarly()
                    sinksFound++
                }
            }
            println("[adidas trackers] sank sinks=$sinksFound/${ADIDAS_TRACKER_SINKS.size}")
            // Fail-closed: if none resolve, every anchor below moved and the patch is a no-op.
            requireProgress(
                ADIDAS_TRACKER_SINKS.size - 1,
                sinksFound,
                "adidas tracker SDK sinks (Adjust trackEvent/onResume/onPause, " +
                    "FirebaseAnalytics logEvent/setUserProperty/setUserId)",
            )
            return@execute
        }

        // 14.4.x — proven anchors, left exactly as verified on device.
        AdidasAdjustTrackEventFingerprint.method.returnEarly()
        AdidasAdjustOnResumeFingerprint.method.returnEarly()

        // RuntasticCommonTracker: no-op every public void track method (a, b, c, d, e, g).
        val tracker = AdidasCommonTrackerFingerprint.method.definingClass.let {
            mutableClassDefBy(it)
        }
        val trackMethods = tracker.methods.filter {
            it.returnType == "V" && it.name != "<init>" && it.accessFlags.let { f ->
                com.android.tools.smali.dexlib2.AccessFlags.PUBLIC.isSet(f) ||
                    com.android.tools.smali.dexlib2.AccessFlags.STATIC.isSet(f)
            }
        }
        if (trackMethods.isEmpty()) {
            throw PatchException(
                "adidas Disable trackers: Lgg/k; found but no void track methods matched — " +
                    "the tracker moved; re-audit (fail-closed).",
            )
        }
        trackMethods.forEach { it.returnEarly() }
        requireProgress(6, trackMethods.size, "adidas RuntasticCommonTracker void methods")
    }
}
