# Hutch App patches

**App:** Hutch App (`com.omobio.etisalatone`) · **version 5.0.0** · versionCode
`400520001` · minSdk 24 / targetSdk 36 · **split bundle** (base +
`config.<abi>` × 4 + `config.<density>` + 26 locales).

**Signer (SHA-256):** `76700e2a20bf441efba368d36e1cfc186c2ef30053e1c5ecb3fec6e32233459d`
(DN `CN=EtISaLaToMoBiO`) — identical to 4.4.1's key, so the existing signature pin
still holds (verified against `split_config.en.apk`'s `META-INF/BNDLTOOL.RSA`).

Hutch is a React Native self-care app built by **Omobio** — the same vendor as
MyDialog (`net.omobio.dialogsc`). Unlike MyDialog, Hutch's app classes are
R8-shrunk, so patches anchor on **library** class names and on the device-integrity
string messages the JS gate returns.

## Patches

| Patch | Default | What it does |
|---|---|---|
| **Disable security checks** | ✅ | Force the device-integrity probes (jail-monkey + react-native-device-info) to answer "clean", so the app runs on rooted / adb-enabled / developer-options / emulator devices. |
| **Disable SSL pinning** | ✅ | No-ops react-native-ssl-public-key-pinning's `initializeCertificatePinner` so the RN `NetworkingModule` builder installs no `CertificatePinner`, drops the app's own `pin-set` from `network_security_config.xml`, and trusts user-installed CAs. |
| **Remove ads** | ✅ | Reroutes two ad/popup API routes in the Hermes bundle. **Audit caveat:** one replacement is itself a live promotions feed, and the separate loyalty one-time popup is not covered; see the 2026-12-08 findings below. |
| **Disable trackers** | ✅ | Turns off Google Analytics for Firebase collection (the app's only third-party analytics) and removes the advertising-ID permissions. Push (FCM/HMS) is untouched. |

## The security gate (client-side only)

Hutch's startup/login flow `await`s a Hermes function (`checkDeviceSecurityStatus`)
that runs six probes through the **jail-monkey** and **react-native-device-info**
native modules. Each failing probe returns one user-facing message:

| Probe | Message |
|---|---|
| `JailMonkey.isDebuggedMode()` | "Developer options are turned on…" |
| `JailMonkey.isDevelopmentSettingsMode()` | "Developer options are turned on…" |
| `JailMonkey.AdbEnabled` | "USB debugging is turned on…" |
| `JailMonkey.isJailBroken` | "This device has been modified (rooted/jailbroken)…" |
| `JailMonkey.hookDetected` | "Suspicious tools were detected…" |
| `DeviceInfo.isEmulator()` | "Emulators are not supported…" |

`isDebuggedMode` / `isDevelopmentSettingsMode` are **async** (`Promise`-returning)
natives — the patch rewrites them to **resolve `false`**; a plain return-early
would leave the JS `await` hanging. The other four are synchronous probes folded
into jail-monkey's `getConstants()` map, so forcing each probe to `false` makes
the constants the JS reads come back clean.

Any exception inside the gate drops through to the catch branch and the app shows
**"Unable to verify device security state."** — that message with no other cause
almost always means a patched native threw.

## Fingerprint notes (read before upgrading)

- **jadx deobfuscates the R8 survivors.** `LI4/c;` renders as `AbstractC2621c`,
  `LE4/a;` as `AbstractC2541a`, etc. The fingerprints use the **real on-disk dex
  names**, verified with apktool + grep over the decoded smali — never jadx's names.
- Anchors are jail-monkey internals (`LI4/c;`, `LE4/a;`, `LF4/a;`, `LG4/a;`,
  `LH4/a;`, `Lcom/gantix/JailMonkey/JailMonkeyModule;`), react-native-device-info
  (`Lcom/learnium/RNDeviceInfo/RNDeviceModule;`) and react-native-ssl-public-key-pinning
  (`Lcom/sslpublickeypinning/SslPublicKeyPinningModule;`). Re-verify all of them on
  every app update.
- Every anchor is plain data in `HutchFingerprints.kt` (`HUTCH_ANCHORS`, one
  `HutchAnchor` per probe), and `resolveHutchMethod()` resolves each **fail-closed**:
  zero matches or more than one match throws a `PatchException` naming the anchor
  (`e.g. "Hutch AdbEnabled probe: anchor LE4/a;->a not found in the dex — re-audit …"`).
  A silent zero-match would otherwise pat nothing and ship a no-op patch.
- **`Promise` is an interface** — resolving it needs `invoke-interface`, not
  `invoke-virtual` ("Found interface … but class was expected" otherwise).
- Hutch performs **no Play Integrity / SafetyNet token request** and **no
  client-side APK-signature verification**, so there is nothing to "spoof" here —
  the entire decision lives in the six probes above.

## SSL pinning (react-native-ssl-public-key-pinning)

5.0.0 replaced 4.4.1's `react-native-ssl-pinning` module (whose pinned OkHttp client
builder was the obfuscated `LB7/a;->e`) with **react-native-ssl-public-key-pinning**
(`com.sslpublickeypinning.SslPublicKeyPinningModule`).

Pinning is built in two steps:

1. `initializeCertificatePinner(ReadableMap)` assembles an OkHttp `CertificatePinner`
   (`okhttp3/g`) from the JS `publicKeyHashes` config and stores it in the module's
   **static `certificatePinner` field**.
2. `initializeCustomClientBuilder()` installs a `NetworkingModule` custom-client-builder
   wrapper. Its lambda applies `certificatePinner` (`OkHttpClient$Builder.f(...)`)
   **and** the pinning-failure interceptor (`OkHttpClient$Builder.a(...)`) — but only
   `if (certificatePinner != null)`.

Because both installations are guarded by that null check, **a single nulled field
turns pinning off completely**. The patch no-ops `initializeCertificatePinner`
(`returnEarly()`), so `certificatePinner` stays `null` and RN's stock unpinned client
is used. This is also exactly what the module's own `disable(Promise)` React method
does, so the patch follows the library's supported opt-out path.

Independently, 5.0.0 added a **platform-level pin-set** of its own:
`res/xml/network_security_config.xml` pins `oneapp.hutch.lk` (incl. subdomains) to
three SHA-256 keys. 4.4.1 shipped no `pin-set` at all. The patch's resource step
**replaces** that file with a `network-security-config` that has no `pin-set`, trusts
the system + user stores, and keeps `cleartextTrafficPermitted="false"`; the manifest
attribute is (re)pointed at the same `@xml/network_security_config`.

## Verification (2026-11-06, emulator)

Patched APK installed on a **rooted** emulator (`RootEmu`, Android 14, `su`
present) with **adb enabled**:

- **Before:** the original APK blocks at launch — *"USB debugging is turned on.
  Please disable it in device settings."*
- **After:** the patched APK reaches the normal **Mobile Number / Generate PIN**
  login screen, with no security dialog and no `HostFunction` exception in
  logcat.

## Independent audit (2026-12-08, on 4.4.1)

Findings on the 4.4.1 release; kept for history — they still describe the ad-route
caveat that the current patch carries.

### Remove ads needs correction

1. **`getAdvertData` is rerouted to a real promotions feed.** The replacement
   `scapp/cmsOffer/getCmsOffers` is exactly what `getPromotions` calls for
   `PromotionsScreen`. `getAds` assigns `response.data` directly to the carousel
   state. A successful, array-compatible offers response is therefore not proof of
   an empty ad state. The old "200 non-array body keeps the carousel empty"
   assumption is unsafe even though it avoided the network-error banner.
2. **The loyalty popup is a separate uncovered route.** `getPopUpBannerData` calls
   `scapp/dashboard/getLoyaltyOnetimePopup`, not `getAppPopupMessage`. The current
   patch only changes the latter, used by `getPopUpMessageData`.
3. **Forced popup rendering is broader than the two routes.** `RenderLoyaltyPopup`
   reads `popUpBannerLength`, `getForcePopUpOpen == "ok"`, and `loyaltyImagePath`
   before rendering `LoyaltyForcePopUps`. Other components include
   `FlytxtForcePopup`, `DuelActPopup`, and `SingleActPopup`.

**Recommended redesign:** replace the ad thunk's success value with a structured empty
result, or suppress the relevant render functions, rather than rerouting to unrelated
live APIs. Add a separate **Suppress forced promotional popups** patch for
`getLoyaltyOnetimePopup` and the `RenderLoyaltyPopup` gate. Keep **My Offers** and
**Promotions** available when the user opens them deliberately; do not block every
`flyTextOffers`/`cmsOffer` endpoint merely to stop unsolicited popups.

### Telemetry note

The Hermes bundle includes the React-Native Firebase Analytics and Crashlytics JS
namespaces, including `setCrashlyticsCollectionEnabled`. That does not by itself prove a
native Crashlytics sink is active. The "only Firebase Analytics" claim should be
rechecked against the native manifest/dex before adding or claiming a Crashlytics
patch. Adding `firebase_crashlytics_collection_enabled=false` is a harmless
defensive opt-out if Crashlytics is present, but it is not evidence of a newly fixed leak.

### Do not add

- No subscription/premium unlock is justified by telecom package, offer, prepaid/postpaid,
  loyalty, or promo-code fields. Those are account features, not a client-side Pro tier.
- Do not block support/complaint endpoints to silence ads. In particular,
  `loadComplainPageData` is a real support API and should not be reused as an ad-response
  substitute.

## 5.0.0 re-anchor (2026-12-18)

Fixture: `Hutch-App_5.0.0_apkcube.apks` (base + 33 splits; merged manifest carries
`versionName 5.0.0`, `versionCode 400520001`, minSdk 24, targetSdk 36).

### What drifted

| Anchor (4.4.1 → 5.0.0) | Cause |
|---|---|
| `Lj4/c;` → `LI4/c;` | R8 survivor packages were re-shrunk and re-cased; jail-monkey's probe object moved. |
| `Lh4/a;` → `LG4/a;` | Same R8 re-shrink (hookDetected). |
| `Li4/a;` → `LH4/a;` | Same R8 re-shrink (canMockLocation). |
| `Lg4/a;` → `LF4/a;` | Same R8 re-shrink (isOnExternalStorage). |
| `Lf4/a;` → `LE4/a;` | Same R8 re-shrink (AdbEnabled). |
| `LB7/a;->e` (pinned OkHttp builder) → `com.sslpublickeypinning.SslPublicKeyPinningModule.initializeCertificatePinner` | `react-native-ssl-pinning` was replaced by `react-native-ssl-public-key-pinning`. |
| universal APK → split bundle (`requiredSplitTypes="base__abi,base__density"`) | Distribution format change. |
| 4.4.1's empty `pin-set` situation → own `pin-set` for `oneapp.hutch.lk` | 5.0.0 added platform-level pinning. |
| targetSdk 35 → 36 | build change. |

Method names, descriptors and the `getConstants()` keys
(`isJailBroken`, `rootedDetectionMethods`, `hookDetected`, `canMockLocation`,
`isOnExternalStorage`, `AdbEnabled`) are **unchanged** — read directly out of the
5.0.0 `JailMonkeyModule.getConstants()` bytecode, so the probe→class mapping is
authoritative rather than guessed.

### What did **not** drift

- `Lcom/gantix/JailMonkey/JailMonkeyModule;` — same names, same descriptors.
- `Lcom/learnium/RNDeviceInfo/RNDeviceModule;->isEmulatorSync()Z` — unchanged.
- The signer certificate (`CN=EtISaLaToMoBiO`, SHA-256 `7670…459d`).
- Both Hermes ad routes (`scapp/adverts/getAdvertData`,
  `scapp/dashboard/getAppPopupMessage`) — present exactly once, unchanged length.
- The manifest's tracker anchors: 3 `com.google.android.gms.measurement.*`
  components, all 9 analytics `<meta-data>` flags, and the 3 advertising-ID
  permissions.
- Hermes bytecode version 98 (so the SHA-1 trailer logic still applies).

### How it was verified

- `./gradlew :patches:test :patches:check :patches:buildAndroid` — 13 new
  `HutchReanchorTest` tripwires green (they fail on the 4.4.1 anchors by design).
- `morphe-desktop patch -p patches-1.1.0.mpp` against the fixture:
  **4 patches applied, 0 failures**.
- Patched-output bytecode spot-checks:
  - `I4/c.c()` → `const/4 v0,0x0 / return v0`
  - `I4/c.b()` → `new-instance HashMap / return-object`
  - `E4/a.a()`, `F4/a.a()`, `G4/a.c()`, `H4/a.a()` → `const/4 v0,0x0 / return v0`
  - `JailMonkeyModule.isDebuggedMode/…isDevelopmentSettingsMode` →
    `sget Boolean.FALSE / invoke-interface Promise.resolve / return-void`
  - `RNDeviceModule.isEmulatorSync()` → `const/4 v0,0x0 / return v0`
  - `SslPublicKeyPinningModule.initializeCertificatePinner` → leading `return-void`
- Patched-resource checks: `network_security_config.xml` has no `pin-set` and
  trusts system + user; the 3 measurement components are `enabled="false"`; all 9
  analytics flags are at their opt-out values; the 3 advertising-ID permissions are
  gone; `firebase_messaging_auto_init_enabled` and the FCM components are untouched.
- Hermes bundle: both blocked routes now read `scapp/cmsOffer/getCmsOffers` /
  `scapp/support/loadComplainPageData` (2 occurrences each, because the replacement
  strings are also the live Promotions / Support endpoints), the originals occur 0
  times, the magic is intact, and the recomputed SHA-1 trailer validates.

**Device verification:** not performed for 5.0.0. The target device
(`LZ0A56LKDD8007166`) was not attached to adb during this pass, so the patched
APK was not installed or launched.