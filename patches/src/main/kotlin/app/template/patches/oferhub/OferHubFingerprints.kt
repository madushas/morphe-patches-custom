package app.template.patches.oferhub

import app.morphe.patcher.Fingerprint

/**
 * Fingerprints for OferHub 1.0.0 (versionCode 5).
 *
 * Protection is the PairIP **lite** variant: only `com/pairip/application/`
 * plus `com/pairip/licensecheck/` ship — no `VMRunner`, no `StartupLauncher`,
 * no `libpairipcore.so`, and unlike the We Love Deals build there is **no**
 * custom-trial extension (no `TrialClient` / `stopTrial` / `handleTrialEnd`).
 *
 * The gate itself is a subclass relationship rather than a manifest swap:
 * `com.pairip/application/Application .super Lcom/oferhub/app/MainApplication;`,
 * so PairIP only interposes `attachBaseContext` and React Native stays intact.
 * That makes a single choke-point no-op sufficient and safe.
 */

/**
 * `LicenseClient.checkLicense(Context)V` — the one and only launch-gate entry,
 * called from `Application.attachBaseContext`.
 *
 * Verified it is the *only* entry: `LicenseContentProvider` (which also touches
 * `checkLicense` / `initializeLicenseCheck`) is **not** declared in the manifest,
 * and no app-owned class calls `LicenseClient` directly. No-op'ing this method
 * means no license check ever starts, so no paywall/exit path can fire either.
 */
val licenseClientCheckLicense = Fingerprint(
    definingClass = "Lcom/pairip/licensecheck/LicenseClient;",
    name = "checkLicense",
    returnType = "V",
    parameters = listOf("Landroid/content/Context;"),
)