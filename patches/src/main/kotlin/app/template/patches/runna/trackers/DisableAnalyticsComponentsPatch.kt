package app.template.patches.runna.trackers

import app.morphe.patcher.patch.resourcePatch
import app.template.patches.runna.shared.Constants.COMPATIBILITY_RUNNA
import org.w3c.dom.Element

private const val MANIFEST = "AndroidManifest.xml"

/**
 * Facebook SDK auto-init flags Runna declares with value "true". Flipping them
 * stops the SDK from starting itself (via `FacebookInitProvider`, disabled
 * below) and from logging app events automatically — even without a Facebook
 * login the SDK otherwise collects device/session events.
 */
private val FLIPPED_META_DATA = mapOf(
    "com.facebook.sdk.AutoInitEnabled" to "false",
    "com.facebook.sdk.AutoLogAppEventsEnabled" to "false",
)

/**
 * Manifest components whose only job is background analytics collection.
 *
 * - The three Google `AppMeasurement` components are Firebase Analytics' batch
 *   collector (receiver + service + job). Runna declares them even though its
 *   analytics go through JS SDKs; disabling them stops the native collector.
 * - The three Sentry providers run as ContentProviders, i.e. **before**
 *   `Application.onCreate`: `SentryPerformanceProvider` instruments app startup
 *   and `SentryInitProvider`/`SentryNdkPreloadProvider` prepare the SDK even
 *   though `io.sentry.auto-init` is false. Each disabled provider removes work
 *   from the provider phase of every cold start.
 * - `FacebookInitProvider` auto-starts the Facebook SDK at the same provider
 *   phase; the two `com.facebook.sdk` meta-data flags are flipped to false so no
 *   auto-initialisation or automatic app-event logging happens either way.
 */
private val DISABLED_COMPONENTS = listOf(
    "com.google.android.gms.measurement.AppMeasurementReceiver",
    "com.google.android.gms.measurement.AppMeasurementService",
    "com.google.android.gms.measurement.AppMeasurementJobService",
    "io.sentry.android.core.SentryInitProvider",
    "io.sentry.android.core.SentryPerformanceProvider",
    "io.sentry.ndk.SentryNdkPreloadProvider",
    "com.facebook.internal.FacebookInitProvider",
)

/**
 * Official collection opt-outs, added defensively so no analytics layer starts
 * reporting even if a future build re-enables a component.
 */
private val OPT_OUTS = mapOf(
    "firebase_analytics_collection_enabled" to "false",
    "firebase_analytics_collection_deactivated" to "true",
    "firebase_data_collection_default_enabled" to "false",
    "google_analytics_adid_collection_enabled" to "false",
    "google_analytics_default_allow_ad_personalization_signals" to "false",
)

/**
 * Disables the manifest-level analytics machinery: Firebase AppMeasurement
 * components, the three Sentry startup providers, and the Firebase collection
 * opt-out flags.
 *
 * The JS-driven Sentry init is handled by 'Disable startup trackers'; this patch
 * removes the native components that start before any JavaScript runs.
 */
@Suppress("unused")
val disableAnalyticsComponentsPatch = resourcePatch(
    name = "Disable analytics components",
    description = "Disables Firebase AppMeasurement, the Sentry startup providers and " +
        "the Facebook SDK auto-init in the manifest (they run before " +
        "Application.onCreate) and adds the official Firebase analytics opt-out " +
        "flags. Less cold-start work, no native analytics collection. Crash reporting " +
        "through Sentry stops.",
    default = true,
) {
    category("Privacy")
    compatibleWith(COMPATIBILITY_RUNNA)

    execute {
        document(MANIFEST).use { doc ->
            val elements = doc.getElementsByTagName("*")
            for (i in 0 until elements.length) {
                val el = elements.item(i) as? Element ?: continue
                val name = el.attributes?.getNamedItem("android:name")?.nodeValue ?: continue
                if (name in DISABLED_COMPONENTS) {
                    el.setAttribute("android:enabled", "false")
                }
            }

            val application = doc.getElementsByTagName("application").item(0) as Element
            for ((key, value) in OPT_OUTS) {
                val meta = doc.createElement("meta-data")
                meta.setAttribute("android:name", key)
                meta.setAttribute("android:value", value)
                application.appendChild(meta)
            }

            // Flip the Facebook auto-init flags in place (they exist with "true").
            for (i in 0 until elements.length) {
                val el = elements.item(i) as? Element ?: continue
                if (el.tagName != "meta-data") continue
                val name = el.attributes?.getNamedItem("android:name")?.nodeValue ?: continue
                val flip = FLIPPED_META_DATA[name] ?: continue
                el.setAttribute("android:value", flip)
            }
        }
    }
}
