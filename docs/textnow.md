# TextNow patches

**App:** TextNow (`com.enflick.android.TextNow`) · **target 26.45.0.0**
(versionCode 15780, minSdk 29, targetSdk 36) · split bundle `.apks`
(base + `split_config.arm64_v8a` + density splits).

> An earlier revision of this patch targeted **6.1.0.1** (versionCode 12231) — that was a
> wrong download: an ancient build whose internals (AdMarvel/AppNext/MoPub ads,
> Adjust + Flurry analytics) have nothing in common with the current app. It is replaced.

## Patches

| Patch | Default | What it does |
|---|---|---|
| **Remove ads** | ✅ | Disables the ad-network components the manifest declares (Facebook Audience Network, Amazon APS/DTB) and strips the ad-ID / ad-services / install-referrer permissions. |
| **Disable ad SDK** | ✅ | Forces `isEnabled()` → false on all seven partner ad-SDK initializers, **and removes the app's own "Ads pay for your 5G" showroom banner** (see below). |
| **Disable trackers** | ✅ | No-ops AppsFlyer's implementation entry points (`start`, `logEvent`). |
| **Disable tracker components** | ✅ | Disables Firebase measurement and the AppsFlyer install-referrer provider, and sets the Firebase/GA/Facebook opt-outs. **FCM push and `FacebookInitProvider` are kept** (see the login note). |

## The app's own ad panel ("Ads pay for your 5G")

The partner SDKs being dead stops *programmatic* ads, but TextNow also draws its own
**showroom banner** ("Ad — Ads pay for your 5G — $0") in the Calls/Chats screens. It is a
Compose composable `(onClick: Function0, Modifier, Composer, int, int) → V`, invoked from
the `com.textnow.onboarding.showroom.*` presentation classes. `Disable ad SDK` finds it by
that **call relationship** (not by its R8 name) and empties it, so no ad panel renders.

Verified: with the gate the banner is absent from the view tree; without it the banner is
present (A/B on the same device).

## Login: what broke and what is inherent

**Facebook, fixed:** an earlier revision disabled `com.facebook.internal.FacebookInitProvider`
as a tracker. That provider is the app's **only** `FacebookSdk` initializer — TextNow never
calls `FacebookSdk.sdkInitialize()` itself — so "Continue with Facebook" died with
`The SDK has not been initialized, make sure to call FacebookSdk.sdkInitialize() first`
(verified on device, full stack captured). It is now left **enabled**, and Facebook
tracking is suppressed via the `AutoLogAppEventsEnabled` / `AdvertiserIDCollectionEnabled`
opt-outs instead. Verified after the fix: the button opens the Chrome CustomTabs OAuth
flow with 0 crashes.

**If login still fails on-device**, the app shows its generic
"An error has occurred. We are having trouble performing your request." Two candidate
causes, and they are distinguishable:

1. **Region** — TextNow's free-number service is US/Canada-only. Try a US VPN.
2. **Re-signing** — a patched build is signed with a different key. Facebook login checks
   the app's key hash against TextNow's registered Facebook app, and TextNow's API may
   also check app integrity (Play Integrity is present in this build). If a US VPN does not
   help, this is an inherent limit of re-signing — the same class of wall as Microsoft
   Teams' Play Integrity check.

Test to tell them apart: retry on a **US VPN** with the **email** path. Email works but
Facebook does not → Facebook key-hash limit. Neither works → region or signature check.
The patched app itself renders no error screen on a clean install (verified on a
US-locale device).

## How 26.45.0.0 serves ads (and the chokepoints used)

The app runs a **strategy list** of ad-SDK initializers,
`com.enflick.android.ads.utils.GAMInitializer.INITIALIZERS`, holding seven objects:

```
GAMInitializer$Amazon          Amazon APS / DTB
GAMInitializer$FacebookPreInit Facebook Audience Network + app-events
GAMInitializer$FyberPreInit    DT Exchange (Fyber)
GAMInitializer$InMobiPreInit   InMobi
GAMInitializer$NimbusInit      Nimbus
GAMInitializer$LiveRampAts     LiveRamp (identity)
GAMInitializer$TradeDeskUID    The Trade Desk (identity)
```

The orchestrator calls `isEnabled(Context, AdsSDKConfigInterface, Continuation)` on each
and only then `setup(…)`. Forcing **`isEnabled` → false** disables the whole ad stack at
the app's own gate, leaving the shared list intact. Google Mobile Ads is never configured
in this build (there is no `gms.ads.APPLICATION_ID` meta-data), so AdMob cannot initialise
regardless of the mediation libraries that ship alongside it.

Analytics/attribution surviving in this build: **AppsFlyer** (`com.appsflyer.internal.AFa1tSDK`,
driven from the app's own `…attribution.AppsFlyerAttributionProvider`), **Facebook
app-events**, and **Firebase measurement**. Adjust, Flurry, Crashlytics and the old ad
networks are gone.

## Verification

- All four patches apply on the real 26.45.0.0 bundle with `failedPatches: []`;
  the patcher merges the `.apks` into a single installable APK.
- Patched manifest re-dumped (`aapt2 dump xmltree`): ad-ID / ad-services / referrer /
  AppsFlyer permissions removed; `AppMeasurementReceiver|Service|JobService`,
  `com.facebook.internal.FacebookInitProvider`, `com.appsflyer.referrer.INSTALL_PROVIDER`
  and `com.facebook.ads.AudienceNetworkContentProvider` all `enabled=false`;
  `com.facebook.sdk.AutoLogAppEventsEnabled=false`; `firebase_analytics_collection_enabled=false`.
- **Device (RootEmu):** installs, launches to
  `com.enflick.android.TextNow/authorization.ui.AuthorizationActivity`, process alive,
  **0 `FATAL EXCEPTION`**.

### The mistake this patch taught (and why the fix is shaped this way)

The first revision no-op'ed the app's *suspend* functions
(`AppsFlyerAttributionProvider.start`, `setUser`) by returning
`sget-object kotlin.Unit.INSTANCE`. On device that crashed:

```
NoSuchFieldError: No static field INSTANCE of type Lkotlin/Unit; in class Lkotlin/Unit;
    at …attribution.AppsFlyerAttributionProvider.start
```

TextNow's R8 pass **stripped `kotlin.Unit.INSTANCE`** (nothing in the app reads it), so an
injected reference to it is a dangling field. The rule now enforced in the skill:

> Never neutralise a Kotlin **suspend** function with `kotlin.Unit.INSTANCE`. Neutralise
> the **void** SDK entry point it calls instead — here `AFa1tSDK.start()V` /
> `logEvent(…)V`, behind the abstract `AppsFlyerLib.start()` the app invokes.
> `shared/MethodExtensions.kt` provides `returnVoid()` (void methods) and
> `returnFalseSuspend()` (suspend `Boolean` predicates, which returns
> `java.lang.Boolean.FALSE` — a field R8 cannot strip).

## Notes

- The split bundle ships only `arm64-v8a` native libraries; device testing therefore used
  the emulator's ARM translation (the same route used for adidas). `x86_64`-only
  installation is not possible for the merged APK.

## Why TextNow's Google/Facebook/email login are (mostly) not patchable — evidence (2026-11-14)

**Google sign-in:** TextNow uses **Android 14 Credential Manager**, not classic Google
Sign-In — the decoded build contains `androidx/credentials` (**259** files),
`com.google.android.libraries.identity.googleid`, and
`com.google.android.gms.auth.api.identity` (81). Credential Manager is validated against
**Google's servers**; the MicroG/GmsCore spoofing technique that fixes classic sign-in
(Fitbit, YouTube, YT Music, Google Photos) does **not** apply. This is the same class of
wall as Microsoft Teams' Play Integrity check: no client-side patch can satisfy it.

**Integrity:** the app loads the **Play Integrity API** and logs
`Loading Play Integrity attestation … Integrity API error (-14)` on the emulator. A re-signed
build on any device fails that verdict (the verdict is Google-signed and validated server-side).

**Region:** TextNow's free-number service is **US/Canada-only**; signing in from outside is
routinely refused with the generic "An error has occurred. We are having trouble performing
your request." — which is also what an integrity failure looks like.

**What *was* fixable and is fixed:** the Facebook **crash** (a provider we disabled), the
in-app ad panel, and all ad/tracker SDKs (see above). To distinguish a region failure from an
integrity failure on a real device: retry with a **US VPN** — if email login then works,
region was the blocker; if it still fails, the re-sign/integrity wall is the cause.
