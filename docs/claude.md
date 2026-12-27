# Claude (`com.anthropic.claude`) 1.261225.19

Morphe patch support for Anthropic's Claude Android app.

## Target and legitimacy

| Field | Value |
| --- | --- |
| Package | `com.anthropic.claude` |
| Label | Claude |
| Version | `1.261225.19` |
| Version code | `26122519` |
| Min SDK | 29 |
| Target SDK | 37 |
| Bundle | `.apks` split bundle (base + `arm64-v8a` + locale/density config splits) |
| Signer SHA-256 | `305a1e8a432e5ec0c612b2465359c3b88e3c95d6253599ac6088562b818b64a0` |
| Signer DN | `CN=Android, OU=Android, O=Google Inc., L=Mountain View, ST=California, C=US` (Google Play app signing) |
| Play Source Stamp | Present, signer SHA-256 `3257d599a49d2c961a471ca9843f59d341a405884583fc087df4237b733bbd6d` (Google) |

The supplied bundle was checked with `aapt2`, `apksigner` and `apktool`: package, label,
version/versionCode, minSdk and split layout match the metadata above. The signer is a Google
Play app-signing certificate and the base APK carries a Google Play Source Stamp. This is
consistent with an official Play-distributed build; the signing key was not independently
cross-checked against a separately published Anthropic fingerprint.

## App probe

* **Stack:** Kotlin + Jetpack Compose (R8-shrunk), Room, WorkManager, Firebase Messaging/ML Kit,
  Credential Manager, Plaid Link, Health Connect, Play Billing 9.2.1.
* **Launch protections:** No PairIP license-check class or code-transparency blocking dialog
  was found, so no `Bypass PairIP` patch is included. Google Play Integrity is referenced for
  billing/credit claims only; no client bypass is attempted.
* **Ads:** None found; no `Remove ads` patch is included.
* **Telemetry/trackers actually present:**
  * **Sentry** crash/ANR reporting (`io.sentry.*`, DSN `o1158394.ingest.us.sentry.io`, uploads
    through the Sentry envelope path or `claude.ai/api/landfill/api`).
  * **Datadog** RUM, profiling and tracing (`com.datadog.android.*`, intake
    `browser-intake-us5-datadoghq.com`, startup providers `DdRumContentProvider` and
    `DdProfilingContentProvider`).
  * Claude's own observability **WorkManager flush worker** (`EventFlushWorker`) that uploads
    exposures and health metrics.
  * Firebase is used for Cloud Messaging/Installations and ML Kit, not Firebase Analytics.
    AppsFlyer, Adjust, Amplitude, Segment, Braze, CleverTap and Google Analytics SDKs are not
    bundled.
* **Login:** Email magic-link sign-in (browser) and native Google Sign-In through AndroidX
  Credential Manager (Google ID-token option) with an AuthorizationClient fallback. Claude's
  APK does not bundle the classic `GoogleSignInOptions`/`SignInConfiguration` classes used by
  MicroG's `auth.GOOGLE_SIGN_IN` activity. There is no Play Games sign-in requirement.
* **Premium/server limits:** Claude Pro/Max, Claude Code, model access, credits and quotas are
  server-authoritative and account-bound. No client-side subscription/premium unlock is added.

## Patches

| Patch | Default | What it does |
| --- | --- | --- |
| `Morphe settings` | on | Registers `ClaudeSettingsActivity`, the Phase AI runtime provider and the launcher long-press "Morphe settings" shortcut. Shows the shared `M` FAB only while Claude's own settings navigation destination (`Settings`, `SettingsSheet`, `SettingsOverPage`, `SettingsDialog`, `SettingsRowPageOverlay`) is composed, and removes it on any other destination; never on the main/home screen. |
| `Disable trackers` | on | Runtime-switchable gates for Sentry initialization, Datadog initialization and the observability flush worker (returns WorkManager success without uploading; queued events stay local). Disables the Sentry/Datadog startup content providers and strips the install-referrer (`BIND_GET_INSTALL_REFERRER_SERVICE`) permission. Chat, sync, notifications, sign-in, Firebase Messaging and billing are untouched. |
| `Debloat manifest` | on | Removes `WRITE_EXTERNAL_STORAGE` only when the manifest caps it at API 28 (inert on minSdk 29) and disables WorkManager's exported `DiagnosticsReceiver`. |
| `Google Sign-In support` | on | Depends on `GmsCore support (MicroG)`. Routes Claude's Google ID-token `GetCredentialRequest` on both the Android 14+ framework provider and the Play Services provider to the installed MicroG account authenticator: Claude's bundled APK does not include classic `GoogleSignInOptions`, so the adapter asks the user to pick a MicroG account and requests the ID token through `AccountManager`'s `audience:server:client_id:<clientId>` token type, then returns the standard Credential Manager Google ID-token response. Non-Google credential requests (passkeys, passwords, restore) keep the stock path. Google and Claude server-side account checks still apply. |
| `Multi-account switching` | on | Adds an **Accounts** section to Morphe settings (runtime toggle, default on). Snapshots the active account UUID plus Claude's session cookie jars (`user_cookies_<uuid>` and `user_cookies_login`, including `sessionKey`) encrypted with AndroidKeyStore AES-GCM in the app's no-backup directory, with email/name labels read from `account_prefs<uuid>` (fallback "Account N"). **Add another account** saves the current sign-in, clears only live account/session state and restarts to sign-in; **Switch** saves current, restores the chosen account id/cookies and restarts; **Remove** deletes only the local snapshot after confirmation. Chats, local databases, `account_prefs<uuid>` profile/settings and server accounts are never modified beyond switching which session the app loads. |

Static compatibility changes (manifest cleanup, the MicroG manifest/cert rewrite and the
extension provider/activity entries) remain installed when the runtime switches are turned
off. The runtime switches live in **Morphe settings** along with pause/safe mode,
backup/restore, diagnostics, cache maintenance and the shared Telegram link.

## Not included

* No `Bypass PairIP` patch: the app has no PairIP launch gate.
* No `Remove ads` patch: the app has no ads.
* No subscription/premium or Claude Code entitlement unlock: those decisions are made by
  Anthropic's servers and Play Billing.
* No update-prompt or onboarding bypass: Claude's `RequiredUpdate` screen is server-driven,
  so bypassing it could leave an incompatible client talking to the API.
* Email magic-link login is unchanged and continues to open the browser/custom tab.

## Verification

**Static apply (2026-12-27, build `patches-1.4.3.mpp`):** patched the supplied
`Claude-by-Anthropic_1.261225.19_apkcube.apks` with `morphe-desktop patch` and every default
Claude patch; the JSON result reported `success: true`, `failedPatches: []` and the four
applied patches (`Debloat manifest`, `Disable trackers`, `Google Sign-In support`, `Morphe
settings`). `apksigner verify` passed with the Morphe test certificate and `aapt2` confirmed
`com.anthropic.claude` `1.261225.19` (26122519). Decoded patched manifest evidence:

* `ClaudeSettingsActivity` (exported=false, label "Morphe Settings"),
  `ClaudeGoogleSignInActivity` (exported=false, translucent, excluded from recents) and the
  `PhaseAiInitProvider` (`com.anthropic.claude.morphe.phaseai.init`, exported=false,
  initOrder=99) are present once.
* `SentryInitProvider`, `SentryPerformanceProvider`, `DdProfilingContentProvider` and
  `DdRumContentProvider` are `enabled=false exported=false`; WorkManager's
  `DiagnosticsReceiver` is `enabled=false`.
* `BIND_GET_INSTALL_REFERRER_SERVICE` and the API-28-capped `WRITE_EXTERNAL_STORAGE` are gone;
  `GET_ACCOUNTS` plus the MicroG permissions and `app.morphe.android.gms` package queries are
  added by the GmsCore support dependency.

DEX inspection of the patched APK found the injected `ClaudeHooks` calls in the mutated
classes: `onMainActivityCreate` (MainActivity.onCreate), `onDestination` (`l35.b1.B`),
`handleGoogleSignIn` in both library credential providers, `sentryDisabled` (`j56.c4.B`),
`datadogDisabled` (`h00.c.V`) and `analyticsDisabled` plus `c13.b0.C` success in
`EventFlushWorker.H`.

**Multi-account static apply (2026-12-28, build `patches-1.4.3.mpp`):** re-applied the full default
patch set including `Multi-account switching` to the Claude `1.261225.19` base APK with
`morphe-desktop patch --unsigned`; the result reported `success: true` with zero failed
patches and five applied patches. DEX inspection (`dexdump`) confirmed the injected
`ClaudeAccounts.onAppStart(Context)` at the start of `ClaudeApplication.onCreate`,
`ClaudeAccounts.onMainActivityCreate()` at the start of `MainActivity.onCreate`, and
`ClaudeAccounts.onAccountSelected(String)` before the return of `g78.b8.C0(String)`
(app_last_account_id setter). The manifest still registers one `PhaseAiInitProvider` and
`ClaudeSettingsActivity`. Storage evidence from the decompiled APK: `g78.b8.C0` writes
`app_last_account_id` (the production environment returns keys unprefixed from `g78.b8.P`);
`i58.g.B` maps the production environment to `user_cookies_login` (null account) and
`user_cookies_<uuid>`; `i58.f.B` opens those prefs; `d60.tm` checks
`user_cookies_`; `d63.f`/`d64.d` open `account_prefs<uuid>`; `i54.cf` reads the `Cookie`
header's `sessionKey`; `i58.q` clears session state on logout. Account switching was not
device-tested end-to-end (two-account login was not available; installing the test-signed
APK over stock Claude is a signer conflict and was not attempted). Unit tests cover cookie
snapshot codec/version/validation, session-cookie detection and label parsing.

**Device smoke (emulator-5554, Android 16/API 36 x86_64, arm64 translation):** the patched
APK installed with `install -r`, cold-launched `com.anthropic.claude/.mainactivity.MainActivity`
to the welcome screen with no FATAL/ANR, and published the `morphe_settings` dynamic shortcut
targeting `ClaudeSettingsActivity`. The welcome screen has no Morphe FAB (the route gate only
marks Claude's settings destinations). Tapping "Continue with Google" opened the Morphe
"Choose an account" dialog listing the MicroG account; selecting it reached MicroG's
`GmsAuthenticator` with the `audience:server:client_id:1062961139910-…apps.googleusercontent.com`
token type. The emulator had no working internet DNS (`android.googleapis.com` and
`www.google.com` unresolved), so the token exchange, authenticated Claude backend login and
the in-app settings screen/FAB (Claude's settings are behind sign-in and the settings activity
is intentionally unexported) could not be exercised end-to-end. Google sign-in with MicroG is
therefore **not** claimed device-verified to completion; email magic-link sign-in remains the
stock browser flow and does not require MicroG.

Device behavior depends on MicroG being installed for native Google Sign-In; Claude's
server-side account, subscription and model checks always apply.
