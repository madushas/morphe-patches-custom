package app.template.patches.oferhub.pairip

import app.morphe.patcher.patch.bytecodePatch
import app.template.patches.oferhub.licenseClientCheckLicense
import app.template.patches.shared.Constants.OFERHUB_COMPATIBILITY
import app.template.patches.shared.returnVoid

/**
 * Bypasses OferHub's PairIP (Google Play application-licensing) launch gate.
 *
 * OferHub is a React Native / Expo app: all deals/coupons logic lives AOT as a
 * Hermes bytecode bundle (`assets/index.android.bundle`, 1.2 MB, Hermes magic
 * `c61f bc03 c103 191f`), and only 13 classes are app-owned — the stock Expo
 * `MainActivity` / `MainApplication` plus the generated `R*` classes. There is
 * **no** app-owned SDK initialisation to hook, so the Android-side surface is
 * the PairIP licence check and the manifest, and nothing else.
 *
 * The build ships the PairIP **lite** variant (no `VMRunner`, `StartupLauncher`
 * or `libpairipcore.so`, and no custom-trial extension), and critically the
 * gate is a **subclass** rather than a manifest swap:
 *
 *     com/pairip/application/Application .super Lcom/oferhub/app/MainApplication;
 *     attachBaseContext → LicenseClient.checkLicense(context) → super
 *
 * Because the pairip Application *is* the RN Application, swapping the manifest
 * `android:name` would be wrong (and is not needed). No-op'ing the single
 * `checkLicense(Context)V` call means no check ever starts — and therefore no
 * `processResponse` / `startPaywallActivity` / `scheduleAppShutdown` path can
 * fire either, so one choke point is genuinely sufficient here.
 *
 * Verified that this is the only entry: `com/pairip/licensecheck/LicenseContentProvider`
 * also references `checkLicense` / `initializeLicenseCheck` but is **not
 * declared in the manifest**, and no app-owned class touches `LicenseClient`.
 *
 * On lite-variant removal patches generally: this app has no ad SDK and no
 * analytics SDK at dex level (the 3,214 `com/facebook` package classes are Fresco's
 * image pipeline plus RN jni glue — not the Facebook SDK, and Firebase ships
 * only Messaging/Installations for push). Those passes are therefore defensive
 * no-ops and are documented rather than shipped as fake removals.
 */
@Suppress("unused")
val oferhubBypassPairIpPatch = bytecodePatch(
    name = "Bypass PairIP license check",
    description = "Disables OferHub's PairIP / Play licence verification so the app runs " +
        "after Morphe re-signs it. Neutralises the launch gate only; the app's deals logic " +
        "and any server-side checks are untouched.",
    default = true,
) {
    compatibleWith(OFERHUB_COMPATIBILITY)

    execute {
        licenseClientCheckLicense.method.returnVoid()
    }
}