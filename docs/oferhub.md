# OferHub patches

**App:** OferHub (`com.oferhub.app`) · **target 1.0.0**
(versionCode 5, minSdk 24, targetSdk 36) · split bundle `.apks`
(Play-signed, SHA-256 `cf63c2f9…67778e`).

Full static recon: `docs/phase2-analysis.md`; failures and fixes:
`docs/phase2-devlog.md`.

## Patches

| Patch | Default | What it does |
|---|---|---|
| **Bypass PairIP license check** | ✅ | No-ops `LicenseClient.checkLicense(Context)V`, the single launch-gate entry. |

That is the **entire** patch set — and that is a finding, not an omission.

## Why the scope is exactly one patch

OferHub is a **React Native / Expo** app. `split_config.arm64_v8a.apk` ships
`libreactnative.so`, `libhermes.so`, `libexpo-modules-core.so` and friends; all app logic
lives in `assets/index.android.bundle` (1,196,052 bytes, **Hermes bytecode** — magic
`c61f bc03 c103 191f`), and only **13 classes** are app-owned: the stock Expo
`MainActivity` / `MainApplication` (whose `onCreate` is `loadReactNative` +
`ApplicationLifecycleDispatcher.onApplicationCreate`) plus generated `R*` / `BuildConfig`.
There is no app-owned SDK initialisation to hook.

So the bytecode ceiling is the PairIP licence check plus the manifest, and nothing else.

## The two facts that make a single no-op safe

1. **The gate is a subclass, not a manifest swap.**
   `com/pairip/application/Application .super Lcom/oferhub/app/MainApplication;` — PairIP only
   interposes `attachBaseContext` (`LicenseClient.checkLicense(context)` → `super`).
   React Native's `MainApplication` therefore still runs, so swapping the manifest
   `android:name` would be both unnecessary and wrong.
2. **`checkLicense` is provably the only entry.** `LicenseContentProvider` also references
   `checkLicense` / `initializeLicenseCheck`, but it is **not declared in the manifest**
   (only `LicenseActivity` is), and no app-owned class touches `LicenseClient`.

Because no check ever starts, `processResponse` / `startPaywallActivity` /
`scheduleAppShutdown` can never fire — one choke point is genuinely sufficient here. The
variant is lite with **no** custom-trial extension, which is the difference from We Love
Deals.

## Ads and telemetry: nothing to remove

| Search | Result |
|---|---|
| ad networks (GMS Ads display, AppLovin, Unity, ironSource, Vungle, Pangle, ByteDance, MoPub, InMobi) | 0 classes |
| gms analytics / gms measurement / AppsFlyer / Adjust / Amplitude / Segment / Sentry | 0 classes |
| `com.google.android.gms.ads*` | 0 files |
| Firebase | messaging (114) + installations (81) only — push delivery |

The 3,214 `com/facebook` classes are **Fresco**'s image pipeline plus `jni`/`fbjni`/RN glue
— no `login` / `appevents` / `share` / `marketing` subpackage exists, so there is no
Facebook SDK at all. (Recording this because counting `com/facebook` classes as an ad
surface is an easy mistake.)

Firebase Messaging is kept on purpose: it is push delivery, not analytics, and
`expo-notifications` registers the device push token through it.

## Verification (2026-11-19/20, Morphe CLI on the real 1.0.0 base APK)

- `LicenseClient.checkLicense(Context)V` body is `return-void` with **no remaining
  invokes**.
- `com/pairip/application/Application` still `.super Lcom/oferhub/app/MainApplication;`.
- Manifest `android:name` is unchanged (`com.pairip.application.Application`).
- DEX verifier (`--verify-with-sdk`) clean for the changed class.

## Known gap

**Premium is out of reach.** The deals/coupons logic is Hermes-compiled, no billing client
or IAP plugin exists in the dex, and there is no dex-visible entitlement anywhere. No
premium patch is shipped, and any JS-level analytics (e.g. inside the bundle) is also
unreachable from the dex — both are stated in the patch description rather than glossed
over.