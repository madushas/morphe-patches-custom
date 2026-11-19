package app.template.patches.fitbit.gms

import app.morphe.patcher.patch.bytecodePatch
import app.template.patches.fitbit.cert.fitbitCertSeedPatch
import app.template.patches.shared.Constants.FITBIT_COMPATIBILITY
import app.template.patches.shared.gms.gmsCorePatch

/**
 * **Google sign-in fix** for Fitbit / Google Health on a patched (re-signed) build.
 *
 * ## Why sign-in breaks
 * Fitbit logs in with **classic Google Sign-In** (`com.google.android.gms.auth.api.signin`
 * + `GoogleSignIn`, both present in 5.11.1; there is **no** Android 14 Credential Manager
 * usage — verified by scanning all eight dex files). Classic Google Sign-In is answered by
 * **Google Play Services**, which checks the calling app's signing certificate. A patched
 * build is signed with a different key, so GMS refuses and the account never signs in.
 *
 * ## The community fix (this patch)
 * The same mechanism ReVanced/Morphe use for **YouTube, YT Music and Google Photos**:
 * route the app's Google Play Services dependency to **MicroG (GmsCore)** and let MicroG
 * **spoof** this app's package name and signature, so Google's side sees the original
 * Google-signed app. It is implemented in [gmsCorePatch] (shared, app-agnostic); this
 * declaration just makes it available — and visible — for Fitbit.
 *
 * The patch:
 *   - rewrites every GMS package name / content authority / permission in the dex to the
 *     MicroG vendor (default `app.revanced.android.gms`),
 *   - adds the `org.microg.gms.permission.FAKE_PACKAGE_SIGNATURE` permission,
 *   - writes `<vendor>.SPOOFED_PACKAGE_NAME` / `.SPOOFED_PACKAGE_SIGNATURE` (SHA-256 of
 *     Fitbit's **original Google release certificate**, taken from the APK by the
 *     "Provide Original app certificate" patch) / `.MICROG_PACKAGE_NAME`,
 *   - makes `GoogleApiAvailability` reports succeed, and
 *   - injects a one-time MicroG presence check at app start.
 *
 * ## Requirements and honest limits
 *   - **MicroG / GmsCore must be installed** on the device (the patched extension shows a
 *     dialog if it is not). Apply together with **Provide Original app certificate**.
 *   - Works for **classic Google Sign-In** (Android 13 and below, and any app on any OS
 *     that still uses it — which is Fitbit's case).
 *   - Does **not** help with Android 14+ **Credential Manager** sign-in, Play Integrity /
 *     SafetyNet verdicts, or an app's own server-side auth checks — those are decided by
 *     Google's / the vendor's servers and cannot be changed by patching the client.
 *     (For contrast: TextNow uses Credential Manager ×259 modules + Play Integrity, so it
 *     is *not* fixable this way; Fitbit uses classic sign-in, so it is.)
 *
 * It changes how the app talks to Google Play Services, so it only makes sense for users
 * who run MicroG — but see below for why that is the default rather than the exception.
 *
 * ## Why this is enabled by default (as of 2026-11-20)
 *
 * Fitbit's login is **Google Sign-In only** — verified in the 5.11.1 dex:
 *   - no email/password login (`EmailSignIn` / `password_login` = 0 hits),
 *   - no Facebook login (`com/facebook/login` = 0 hits),
 *   - no Firebase auth (`com/firebase/auth` = 0 hits),
 *   - no WebView-based login (`WebViewLogin` / `AuthorizationWebView` = 0 hits),
 *   - Google Sign-In present (`GoogleSignInOptions`, `GoogleSignInClient`) and GMS auth
 *     integrated across 213 files; the only auth component in the manifest is
 *     `…phringest.impl.oauth.OauthDeepLink`.
 *
 * Since Morphe always re-signs and GMS verifies the calling certificate, a Fitbit build
 * without this patch **cannot sign in at all** — the patch is not an optional extra for
 * this app, it is what makes a patched build usable. If MicroG is absent the patched
 * build shows the framework's "install MicroG" dialog instead of a silent sign-in dead
 * end, which is strictly better UX than a broken login button. (TextNow, by contrast,
 * has several login methods, so it keeps the patch off by default.)
 */
@Suppress("unused")
val fitbitGmsCoreSupportPatch = bytecodePatch(
    name = "GmsCore support (Google sign-in)",
    description = "Fixes Google sign-in on the patched, re-signed build by routing Google " +
        "Play Services through MicroG (GmsCore) and spoofing Fitbit's original package " +
        "signature — the same approach the community uses for YouTube / YT Music / Google " +
        "Photos. Requires MicroG installed and the 'Provide Original app certificate' " +
        "patch. Works with classic Google Sign-In (which this app uses). Does not affect " +
        "Credential Manager or Play Integrity checks, which are decided by Google's servers.",
    // Google Sign-In is this app's only login path (see KDoc), so a re-signed build
    // without it cannot sign in at all.
    default = true,
) {
    compatibleWith(FITBIT_COMPATIBILITY)
    // Order matters: the seed must be applied before the GmsCore resource patch reads the
    // certificate to write SPOOFED_PACKAGE_SIGNATURE. (A preseed also wins by priority,
    // but declaring it first makes the intent explicit and independent of framework order.)
    dependsOn(fitbitCertSeedPatch, gmsCorePatch)
}
