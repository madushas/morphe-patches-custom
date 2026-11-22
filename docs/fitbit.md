# Fitbit / Health patches

**App:** Fitbit (labelled *Health*) (`com.fitbit.FitbitMobile`) · **version**
`5.11.1.health-mobile-1104134730-1009077909` · versionCode `1104134730` · minSdk 30 /
targetSdk 37 · split-APK APKM bundle (base + `config.arm64_v8a` + `config.xxhdpi` +
20 language splits).

**Signer (SHA-256):** `2cc914da5a849426c1b591e12f0a8adb042fa2feade3a4762845ce6bfadcf313`
(`CN=Android, O=Google Inc.` — Play signing; an older Fitbit certificate covers the
minSdk 24–32 builds).

Fitbit is a large native Kotlin/Java app (8 dex, R8-shrunk). Its telemetry stack is
Google Firebase core. The two patches below are **manifest-only** — the app's tracker
and ad surfaces are declared (or absent) in `AndroidManifest.xml`, so no bytecode
fingerprint is required.

## Patches

| Patch | Default | What it does |
|---|---|---|
| **Remove ads** | ✅ | No ad SDK ships; disables any ad-init provider and strips the ad-ID / ad-services / install-referrer permissions. |
| **Disable trackers** | ✅ | Disables Google-Analytics-for-Firebase measurement components, forces Crashlytics + Firebase/GA collection off via the official opt-out flags, drops the install-referrer permission. FCM push is kept. |

## Ads

Fitbit 5.11.1 declares **no ad SDK and no ad placement** — recon of the base APK's
eight dex files found no `com/google/android/gms/ads`, AppLovin, Unity, ironSource,
Vungle, Pangle or ByteDance ad class, no `MobileAdsInitProvider`, no AdMob App-ID
meta-data and no ad view. The patch therefore keeps the standard set of ad-init
providers force-disabled **defensively** (so a future build that adds one cannot
auto-initialise), and strips `com.google.android.gms.permission.AD_ID`,
`android.permission.ACCESS_ADSERVICES_*` and the install-referrer permission — none
of which are declared in this build, so the strip is a no-op that closes the surface
at the OS level if they return.

## Telemetry

- **Firebase Crashlytics** — the shipping manifest already carries
  `<meta-data android:name="firebase_crashlytics_collection_enabled" android:value="false"/>`;
  the patch re-asserts it.
- **Google Analytics for Firebase** — Fitbit bundles only the
  `com.google.firebase.analytics.connector` AIDL stub; there is **no** `FirebaseAnalytics`
  class and **no** `com.google.android.gms.measurement.*` implementation in the dex, and
  the manifest declares none of the `AppMeasurementReceiver` / `AppMeasurementService` /
  `AppMeasurementJobService` components. The patch disables those components
  defensively and adds the documented opt-out flags
  (`firebase_analytics_collection_enabled=false`,
  `firebase_analytics_collection_deactivated=true`,
  `firebase_data_collection_default_enabled=false`,
  `google_analytics_adid_collection_enabled=false`,
  `google_analytics_default_allow_ad_personalization_signals=false`).
- **Install-referrer** — the `BIND_GET_INSTALL_REFERRER_SERVICE` permission is removed
  if present (not declared in this build), so Play cannot attach an attribution
  referrer.

**Kept working:** Firebase core stays initialised (`FirebaseInitProvider` /
`ComponentDiscoveryService` untouched) and FCM push (`firebase.iid.Registrar` /
`FirebaseMessagingService` / `FirebaseInstanceIdReceiver`) is deliberately left intact.

**Honesty note:** Fitbit's own first-party product analytics
(`com.fitbit.platform.metrics.*`, `com.fitbit.jsscheduler.*`) is **not** touched — it
is not the Firebase telemetry named in this patch's scope.

## Verification

Manifest verified with `aapt2 dump xmltree <patched.apks> --file AndroidManifest.xml`:
the measurement components are absent/disabled, the Crashlytics + Firebase/GA opt-out
meta-data are set, and `AD_ID` / ads-services / install-referrer permissions are gone.

## Google sign-in on a patched build — GmsCore support (2026-11-14)

### The problem
Fitbit / Google Health logs in with **classic Google Sign-In** (`com.google.android.gms.auth.api.signin`
+ `GoogleSignIn` — 16/17 references in 5.11.1; there is **no** Android 14 Credential Manager
usage, verified across all eight dex files). That API is answered by **Google Play Services**,
which validates the *calling app's signing certificate*. A patched build is signed with the
Morpe test key, so GMS refuses and sign-in never completes.

### The community fix, applied
The same mechanism ReVanced/Morphe use for **YouTube, YT Music and Google Photos**: route the
app's Google Play Services dependency to **MicroG (GmsCore)**, which *spoofs* the app's package
name and signature. Implemented by wiring the repo's existing (previously unused) shared port
`shared/gms/GmsCoreSupportPatch.kt` into a Fitbit declaration
(`fitbit/gms/GmsCoreSupportPatch.kt`, **off by default**, requires MicroG installed + the
"Provide Original app certificate" patch). The runtime half — `GmsCoreSupportPatch.java`
(`getGmsCoreVendorGroupId()`, `getOriginalPackageName()`, `checkGmsCore(Context)`) — was
**missing from this repo's extension** and was written for this patch. It shows a one-time
dialog when MicroG is absent (posted with a delay, because `Activity.onCreate` has no window
token yet — an immediate dialog throws `BadTokenException`).

Verified on device (MicroG absent): patch applies, the dex is redirected to
`app.revanced.android.gms`, the app launches with **0 fatals**, and the extension logs
`MicroG check: app.revanced.android.gms installed=false` — i.e. the whole chain works.

### The subtle part: key rotation and the *current* certificate
MicroG's `SPOOFED_PACKAGE_SIGNATURE` is the **SHA-1** of the app's signing certificate
(confirmed from the official bundle: YouTube `24bb24c05e47e0aefa68a58a766179d9b613a600`,
YT Music `afb0fed5eeaebdd86f56a97742f4b6b33ef59875`).

Fitbit's Play key has been **rotated**, so the APK carries two signers:

| Scheme | SDK range | SHA-1 |
|---|---|---|
| **v3.1** (`0x1b93ad61`) | 33+ | `80637B399756FE72817966FA4DA2977A8E3EFAD6` ← **current** |
| v2/v3 | 24–32 | `29A4514C3B90B90CB6BADC79614262195C6A5747` (legacy) |

The framework's `packageMetadata.signingCertificates` surfaced **only the v2 (legacy) signer**
(verified: the map held a single entry, scheme id `0x7109871a`), which would tell MicroG the
wrong digest and leave sign-in broken. Our own signing-block reader was extended to handle
**v3.1** (`patches/.../shared/cert/CertExtractor.kt`, `v3SignerCert`), but a patch cannot
reach the raw signing block through the patch API — so the current certificate is **seeded**
by `fitbit/cert/FitbitCertSeedPatch.kt` (preseed, priority 30, always wins), with the
certificate pinned and documented. Resulting manifest meta-data:

```
SPOOFED_PACKAGE_NAME      = com.fitbit.FitbitMobile
SPOOFED_PACKAGE_SIGNATURE = 80637B399756FE72817966FA4DA2977A8E3EFAD6   ← v3.1 signer
MICROG_PACKAGE_NAME       = app.revanced.android.gms
uses-permission           = org.microg.gms.permission.FAKE_PACKAGE_SIGNATURE
```

### Honest limits
- Requires **MicroG** installed on the device; without it the app shows the dialog.
- Works because Fitbit uses **classic** sign-in. Apps on Android 14+ **Credential Manager**
  (e.g. TextNow: `androidx.credentials` ×259) or with **Play Integrity** checks are decided
  by Google's servers and cannot be fixed by client-side patching.
- End-to-end sign-in needs a real Google account in MicroG, which cannot be exercised in this
  environment; everything up to that point is verified (patch applies, manifest correct, dex
  redirected, app stable).

### Device verification 2026-11-21 — three gates fixed, one wall remains (Android 15, ReVanced MicroG 7.3.1)

Tested end-to-end on the ZTE Z2473 (Android 15) with `app.revanced.android.gms` 7.3.1.
Full log in `docs/DEVLOG.md` (2026-11-21 entry). Summary:

**Fixed by the GmsCore patch (device-verified):**
1. Account picker empty → app never held `GET_ACCOUNTS` at runtime; grant it after install
   (`adb shell pm grant com.fitbit.FitbitMobile android.permission.GET_ACCOUNTS`).
2. Provider access denied → MicroG RE gates on `app.revanced.gms.EXTENDED_ACCESS` (declared
   dangerous). The patch now makes the app request it; grant it after install too. Verify with
   `dumpsys package` — `pm grant` returns rc=0 even when the permission isn't requested.
3. "Rejected read access" from `GmsServicesProvider` → the fork requires the caller manifest to
   request the LITERAL `com.google.android.providers.gsf.permission.READ_GSERVICES` (Fitbit's
   `80637b39…` is not in the fork's Google-cert allow-list). The patch now injects both the literal
   and vendor-named permission and protects the literal from the vendor rewrite.

**Remaining wall (not fixable client-side):** Google's auth server answers
`UNREGISTERED_ON_API_CONSOLE` for the `oauth2:…fitbit.identity.*` token request even though the
installed manifest presents the correct original identity (`com.fitbit.FitbitMobile` +
`80637b39…`, the v3 signer active on Android 13+). Morphe's Google apps (YouTube, Photos, YT Music)
sign in on the same MicroG because the fork hardcodes their signatures by package-name suffix — a
mechanism third-party packages cannot use, and the fork's fallthrough path for them does not
produce an accepted identity. Fixing that would require modifying MicroG itself, which is out of
scope: **the Fitbit patch set is complete; Google Sign-In on a MicroG device may still fail at the
account-continue step.** Email/password does not exist in Fitbit 5.11.1, so there is no fallback
sign-in path.
