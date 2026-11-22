package app.template.patches.welovedeals.pairip

import app.morphe.patcher.patch.resourcePatch
import app.template.patches.shared.Constants.WE_LOVE_DEALS_COMPATIBILITY
import org.w3c.dom.Element

/**
 * Marks the patched We Love Deals build `android:debuggable="true"`.
 *
 * DIAGNOSTIC PATCH — default = false, never shipped. Exists so the Flutter app's
 * shared_preferences state (flutter.user_data / auth_token, the subscription state
 * keys) can be read on device with `run-as com.thina.welovedeals` while mapping the
 * entitlement surface for the Dart-side premium patch.
 */
@Suppress("unused")
val welovedealsMakeDebuggablePatch = resourcePatch(
    name = "We Love Deals debuggable (diagnostic)",
    description = "Marks the patched build debuggable so shared_preferences state can be " +
        "read with run-as while mapping the entitlement surface. Diagnostic only.",
    default = false,
) {
    compatibleWith(WE_LOVE_DEALS_COMPATIBILITY)

    execute {
        document("AndroidManifest.xml").use { doc ->
            val application = doc.getElementsByTagName("application").item(0) as Element
            application.setAttribute("android:debuggable", "true")
        }
    }
}