# We Love Deals patches

**App:** We Love Deals (`com.thina.welovedeals`) · **target 1.2.0**
(versionCode 87, minSdk 24, targetSdk 36) · split bundle `.apks`
(Play-signed, SHA-256 `eb7eaf29…36953a`).

Full static recon: `docs/phase2-analysis.md`; failures and fixes:
`docs/phase2-devlog.md`.

## Patches

| Patch | Default | What it does |
|---|---|---|
| **Bypass PairIP license check** | ✅ | lite-variant PairIP launch gate **plus** this build's custom-trial re-arm. |

Again exactly one patch — and that is a finding, not an omission.

## Why the scope is exactly one patch

We Love Deals is a **Flutter** app: `split_config.arm64_v8a.apk` ships
`lib/arm64-v8a/libapp.so` (8.2 MB, AOT Dart) plus `libflutter.so`, `libdartjni.so` and
`libdatastore_shared_counter.so`. Only `com/thina/welovedeals/MainActivity.smali` is
app-owned; the 15 registered plugins are all UI/peripheral (`app_links`, `file_picker`,
`flutter_image_compress`, `flutter_inappwebview`, `flutter_plugin_android_lifecycle`,
`flutter_secure_storage`, `fluttertoast`, `geolocator`, `google_maps_flutter`, `jni`,
`jni_flutter`, `share_plus`, `shared_preferences`, `sqflite`, `url_launcher`) — **no**
in_app_purchase, **no** firebase, **no** analytics plugin.

Inventory (all zero): GMS Ads display, AppLovin, Unity, ironSource, Vungle, Pangle,
ByteDance, MoPub, InMobi, AppsFlyer, Adjust, Amplitude, Segment, Mixpanel, Sentry,
Singular, Blueshift, Firebase, OneSignal. `com/google/android/gms/*` is present only for
Maps (`GoogleApiActivity`, `com.google.android.geo.API_KEY`) — location, not ads.

So the dex ceiling is the PairIP licence check plus the manifest, exactly as with OferHub.

## The variant, and the one thing that differs from OferHub

Same lite class set (37 `com/pairip` classes, no `VMRunner`, no `StartupLauncher`, no
`libpairipcore.so` in any split) — but this build carries the **custom-trial extension**
that OferHub does not: `TrialClient.checkTrialStatus(Context)I`, `TrialStatus`,
`LicenseClient.stopTrial(Context)V`, `handleTrialEnd()`, `RepeatedCheckMetadata`,
`customTrialEndTriggered`.

`handleTrialEnd()` sets `customTrialEndTriggered = true` **and**
`licenseCheckState = CHECK_REQUIRED`, i.e. it re-arms a real network check — so bypassing
the launch gate alone would still leave the app forcing a full round trip later. It is
neutralised, along with `startErrorDialogActivity`, `handleError` and `scheduleAppShutdown`
for defence in depth: none is reachable once the gate never starts, but this app cannot be
device-verified in this campaign yet.

Verified instruction counts on the target APK:

| Method | before → after |
|---|---|
| `initializeLicenseCheck()` | 29 → 3 (forces `LOCAL_CHECK_OK`) |
| `processResponse(I, Bundle)` | 54 → 1 |
| `performLocalInstallerCheck()` | 53 → 2 (→ true) |
| `startPaywallActivity(PendingIntent)` | 11 → 1 |
| `handleTrialEnd()` | 26 → 1 |
| `startErrorDialogActivity()` | 9 → 1 |
| `handleError(LicenseCheckException)` | 5 → 1 |
| `scheduleAppShutdown()` | 7 → 1 |

**On `stopTrial`:** it is a *trial terminator*, not a satisfier. It funnels into
`handleTrialEnd()`, so it is left alone and becomes inert once `handleTrialEnd` is no-op'd.
Routing `checkLicense` through it would be exactly the wrong move (this was an early
planning mistake recorded in the devlog).

## Ads and telemetry: nothing to remove

Zero classes of every SDK searched (see the list above). No ad patch and no tracker patch
exist for this app, and the manifest gates are vestigial (`CHECK_LICENSE` plus
`AD_ID`/`ACCESS_ADSERVICES_*` permissions that nothing reads).

## Known gap

**Premium is out of reach** — all deals/coupons logic is AOT Dart in `libapp.so`, no
billing client or IAP plugin exists, and there is no dex-visible entitlement anywhere. No
premium patch is shipped, and the patch description says so.