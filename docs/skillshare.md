# Skillshare patches

**App:** Skillshare (`com.skillshare.Skillshare`) · **target 5.4.81**
(versionCode 7706, minSdk 21, targetSdk 36) · single signed APK
(signer `CN=fuze.cc`, SHA-256 `da279592…b83aaf4`).

Auth is **Auth0 OIDC** (WebAuthProvider + CredentialsManager) with a legacy cookie session;
there is **no PairIP** and **no ad SDK**. Full static recon lives in
`docs/phase2-analysis.md`; the failures and fixes behind it are in
`docs/phase2-devlog.md`.

## Patches

| Patch | Default | What it does |
|---|---|---|
| **Unlock premium (client-side)** | ✅ | Forces `AppUser.isMember()` → true and `VideoMetadata.isLocked()` → false, so the paywall CTAs, premium badges and locked-lesson chrome are gone and every lesson row is playable/downloadable in the UI. |
| **Remove ads** | ✅ | Force-disables any ad-SDK auto-init provider and strips the advertising-ID / ad-services permissions. The build ships no ad SDK, so this is the defensive pass. |
| **Disable trackers** | ✅ | No-ops Sentry's init, Singular's init and the app-owned event sink. Firebase push/install-ID are kept. |
| **Disable Blueshift engagement SDK** | ⛔ | No-ops Blueshift's SDK init and app-open event. Off by default — Blueshift also drives rich push and the in-app inbox. |

## Entitlement model — what is client-side and what is not

Three surfaces that are usually conflated, kept apart in this app:

1. **Local membership flag** — `AppUser.isMember()Z` returns `subscription != null`.
   16 call sites, all paywall/checkout/lesson/list/settings chrome
   (`LessonsPresenter`, `CourseDetailsPresenter`, `CourseDetailsActivity.setupPremiumCta`,
   `DownloadsActivity`, `ProjectsFragment`, `SettingsPresenter`, `SplashActivity`, …).
   It also decides the lesson-tap branch: `!isLocked()` → play, `else !isMember()` →
   checkout, `else` → play. So forcing it true makes **every** lesson take the play branch.
2. **Per-lesson lock flag** — `VideoMetadata.isLocked()Z` returns `videoHashedID == null`.
   The API omits `video_hashed_id` for lessons the account may not watch, so this flag is
   **derived server-side**, not computed locally.
3. **The media itself** — playback is `GET /sessions/{session_id}/stream`, which returns
   the HLS/DASH `type`/`url` pairs parsed by `GetVideo$getRemote$1`; downloads are
   `GET /sessions/{video_id}/download` via the system DownloadManager. Both are requested
   from the app's authenticated backend (Auth0 interceptor).

The decisive detail: **`session_id` is `VideoMetadata.id` — a plain integer that is present
for locked lessons too**. Only `video_hashed_id` is withheld. So after the patch the client
*will* request a premium lesson's stream; whether the backend serves it is a server
decision. The Cloudflare variant (`videoHashedIDCf`) is stored in Room but never used to
build a URL, so there is no local signing to exploit.

**Honest classification:** this patch removes the paywall UI and the client-side refusal.
It does **not** grant access to premium media. The patch description says so; a profile
with no subscription should still expect premium lessons to fail to play.

## Telemetry inventory (verified)

| SDK | Size | Init anchor | Fate |
|---|---|---|---|
| **Sentry** | 934 classes | `SentryAndroid.b(Context, AndroidLogger, OptionsConfiguration)V` from `Skillshare.onCreate()` | no-op |
| **Singular** | 168 classes | `Singular.init(Context, SingularConfig)Z`, keys `skillshare_518a9fdc` / `1e406bb6b13688b03362cdad39634dfa` | no-op (returns false) |
| **Blueshift** | 228 classes | `Blueshift.initialize(Configuration)V` + `trackAppOpen(Z)V` | no-op, **off by default** (it serves rich push / in-app inbox; 13 manifest components) |
| **Firebase** | messaging 114, installations 81 | `FirebaseInitProvider` (auto) | **kept** — push delivery + the Blueshift token resync depend on it |
| **App-owned events** | — | `MixpanelTracker.a(MixpanelEvent)V` → `POST /events/track` | no-op |

Two corrections worth remembering, because both are easy to get wrong:

- **"Mixpanel" is not the Mixpanel SDK.** There is no `com/mixpanel` package (0 classes);
  the app's own event sink is named that way and posts to its own `/events/track`.
- **537 Facebook classes are Stetho**, a debug inspector with no manifest provider and no
  analytics — not a tracker surface.

## Ads: there are none

Zero ad-network classes (no GMS Ads display, AppLovin, Unity, ironSource, Vungle, Pangle,
ByteDance, MoPub, InMobi, AppsFlyer, Adjust, Amplitude, Segment, OneSignal, Sentry-free
ads). The six `com/google/android/gms/ads` classes are the deprecated
`AdvertisingIdClient` identifier — an ad-tracking surface, not a display SDK, and it is
covered by the permission strip. The `cast_ad_label` strings are Google Cast media-router
resources, not app ad inventory.

## Verification (2026-11-19, Morphe CLI on the real 5.4.81 APK)

Patched with `--exclusive --validate` on the unmodified base APK:

- `Unlock premium (client-side)` → `isMember()Z` patched body is
  `const/4 v0, 0x1` / `return v0`; `isLocked()Z` is `const/4 v0, 0x0` / `return v0`
  (original bodies remain but are unreachable — the repo's `returnEarly` idiom).
- `Disable trackers` → `SentryAndroid.b` is `return-void`, `Singular.init` is
  `const/4 v0, 0x0` / `return v0`, `MixpanelTracker.a` is `return-void`.
- `Remove ads` → all three declared ad permissions (`com.google.android.gms.permission.AD_ID`,
  `android.permission.ACCESS_ADSERVICES_ATTRIBUTION`,
  `android.permission.ACCESS_ADSERVICES_AD_ID`) are absent from the patched manifest.

Static verification only: the CLI's DEX verifier flags ~1,949 pre-existing
`androidx/compose/compiler/plugins/kotlin/**` references (the Compose compiler plugin
classes the app bundles reference Kotlin compiler internals that are absent at runtime).
Those are artifacts of the original build, not of this patch, and no other verifier
findings appear.

## Known gap

Premium playback is served by Skillshare's backend, so a device run with a free account
is the only way to confirm what the server allows. That probe is deliberately not done
yet — it needs a signed-in account, and it is the one remaining open question for this app.