package app.template.patches.adidas

import app.morphe.patcher.Fingerprint

/**
 * Fingerprints for adidas Running 14.12.1 (versionCode 2026110512), package
 * `com.runtastic.android`.
 *
 * The app is R8-shrunk, but a few entry points keep their real names:
 *  - the Application class (`com.runtastic.android.RuntasticApplication`) — PairIP
 *    wraps it as `com.pairip.application.Application`, whose `.super` is the real one;
 *  - the third-party SDKs (Adjust, Firebase).
 */

/** `RuntasticApplication.onCreate()V` — app start; used to force night mode. */
val AdidasApplicationOnCreateFingerprint = Fingerprint(
    definingClass = "Lcom/runtastic/android/RuntasticApplication;",
    name = "onCreate",
    returnType = "V",
    parameters = emptyList(),
)

/** Adjust `trackEvent(AdjustEvent)V` — event tracking; no-op'ed. */
val AdidasAdjustTrackEventFingerprint = Fingerprint(
    definingClass = "Lcom/adjust/sdk/Adjust;",
    name = "trackEvent",
    returnType = "V",
    parameters = listOf("Lcom/adjust/sdk/AdjustEvent;"),
)

/** Adjust `onResume()V` — session/lifecycle tracking; no-op'ed. */
val AdidasAdjustOnResumeFingerprint = Fingerprint(
    definingClass = "Lcom/adjust/sdk/Adjust;",
    name = "onResume",
    returnType = "V",
    parameters = emptyList(),
)

/**
 * `RuntasticCommonTracker` (`Lgg/k;`) — the app's single funnel into Adjust/Firebase.
 * Its `void` track methods are `a(String,String)`, `b(String,Map)`, `c(Context,String,String)`,
 * `d(Bundle,String)`, `e(Context,Map,String,String)`, `g(Context,String)`.
 *
 * No-op'ing them is REQUIRED, not just telemetry hygiene: on 14.4.0 with PairIP's startup VM
 * killed, `c(...)` reaches a PairIP-holder `lateinit` property (`featureFlagEnabled`) and the
 * app crashes with `IllegalStateException: Property featureFlagEnabled should be initialized
 * before get` the moment data loads (measured on-device 2026-11-17, stack:
 * gg.k.c → gg.a$a.a → Zz.b.a). Killing the tracker at this chokepoint removes the crash path.
 */
val AdidasCommonTrackerFingerprint = Fingerprint(
    definingClass = "Lgg/k;",
    name = "c",
    returnType = "V",
    parameters = listOf("Landroid/content/Context;", "Ljava/lang/String;", "Ljava/lang/String;"),
)
