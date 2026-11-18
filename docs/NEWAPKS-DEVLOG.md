# New-APKs campaign devlog (apps in `new_patches apk/`)

Append-only. One section per APK. State = shipped in a release / local-only / probe-only / blocked.
Latest bundle: **v0.7.0 published on GitHub; v0.7.1 local-only (not released)** — 13 apps, 80 patches.

## Already shipped (in published bundle)

| APK | Package | Version | Patches | State |
|---|---|---|---|---|
| hutch-app-4-4-1.apk | com.omobio.etisalatone | 4.4.1 | security, ssl-pinning, trackers, ads | shipped v0.5.9+; local 0.7.1 adds ad-route reroute (fixes error banner) — device-verified |
| material-capsule-17-3.xapk | com.pryshedko.mtisland | 17.3 | PairIP bypass, premium, ads, trackers | shipped; device-verified |
| nike-run-club-4-80-0.apk | com.nike.plusgps | 4.80.0 (1717895889) | ads, trackers, tracker components, dark mode | shipped |
| com.nike.plusgps_4.80.1-...apk | com.nike.plusgps | 4.80.1 (1717921629) | same 4 patches — applies clean, +1.17 MB dex — **+ new "Nike obfuscator access-gate bypass"** (default on) | added as 2nd target, local 0.7.1 (memory #75). **Login 500 root cause found + fixed (2026-11-19), see Open issues** |
| com.fitbit.FitbitMobile_5.11.1...apkm | com.fitbit.FitbitMobile | 5.11.1 | ads+telemetry (manifest-only); GmsCore support (default=false) + cert seed | shipped; sign-in fix wired, needs MicroG+account to verify |
| com.runtastic.android_14.4.0...apkm | com.runtastic.android | 14.4.0 | PairIP kill-VM + baked strings/methods, ads, trackers (Lgg/k no-op), dark mode (framework-only) | **works, device-verified 0 fatals** (memory #79). **Login "no connection": open issue** |
| com.runtastic.android_14.12.1.apkm | com.runtastic.android | 14.12.1 | — | **unsupported**: VM-only Application.onCreate, bodies absent from dex → can only crash. Removed from targets |
| TextNow-Call-Text-Unlimited_26.45.0.0_apkcube.apks | com.enflick.android.TextNow | 26.45.0.0 (vc 15780) | ad SDK (GAMInitializer isEnabled + MobileAdsSdkInitializer), ads manifest, AppsFlyer no-op, tracker components; FB init provider KEPT | shipped v0.7.0; device-verified (auth screen, 0 fatals). Note: 6.1.0.1 apk in dir is an ancient build, ignore. Login geo/integrity-limited (US/CA; Credential Manager) |
| Glassdoor+_13.15.1_APKPure.xapk | com.glassdoor.app | 13.15.1 | PairIP kill-VM + baked strings + methods, ads, trackers | shipped; boots to real MainActivity (VM residual: setContentView path VM-only → empty root, documented) |
| Jooble_1.47.0_APKPure.xapk | com.jooble | 1.47.0 | ads, trackers (Flutter AOT; Java-side SDKs only) | shipped; UI renders |
| Shima_+Dynamic+Island_0.5.1_APKPure.xapk | com.piyush.island | 0.5.1 | PairIP-lite bypass, Pro unlock (10 forced sites), ads/trackers (manifest) | shipped; device-verified |
| ProtonVPN-5.20.98.0...apk | ch.protonvpn.android | 5.20.98.0 | was shipped, **removed** — hxReborn community patch is better | dropped |
| Microsoft+Teams_1416...xapk | com.microsoft.teams | 1416 | was shipped (unbloat), **removed** — rushiranpise has full login+premium solution | dropped |

## Probe-only / not patched

| APK | Package | Finding |
|---|---|---|
| com.google.android.apps.bard_1.0.995038376...apkm | com.google.android.apps.bard | **Router shell only** (3 MB, 3 perms, no INTERNET). Launches Gemini inside googlequicksearchbox. Zero patchable surface — do not patch (docs/gemini.md, memory #82) |
| com.google.android.googlequicksearchbox_17.74.20...apkm | Velvet | Real Gemini app (253 MB). Rename patch works (installs beside system app, GoogleAppActivity launches), but **GoogleCertificatesRslt wall** (GMS rejects re-signed pkg; memory #84) + Geller DI crash. default=false, isExperimental. Docs: googleapp.md |

## New batch (phase2/, dropped 2026-11-18, NOT yet processed)

- OferHub_1.0.0_apkcube.apks
- Pluralsight_2026.11.05_apkcube.apks — recon started in docs/phase2-devlog.md (decompile issues, working dir path fixes)
- Skillshare-Online-Classes-App_5.4.81_apkcube.apk
- We-Love-Deals_1.2.0_apkcube.apks
- com.deepseek.chat_2.8.0-298...apkm (DeepSeek)
- com.moonshot.kimichat_3.1.8-388...apkm (Kimi)
- ai.x.grok_1.2.56-release...apkm + ai.x.grok.bot_1.25.0...apkm (Grok ×2)
- com.android.vending_54.1.11...apk (Play Store itself — likely skip; integrity-walled)

## Open issues (login) — handoff in DEVLOG.md "2026-11-18" entry

1. **Nike 4.80.1 login → accounts.nike.com 500 — ROOT CAUSE FOUND, PATCH WRITTEN (2026-11-19).**
   Not a server-side rejection and not remote config: `libnike-obfuscator.so` compares the
   **APK's own signing certificate** against Nike's Play certificate (818-byte DER, the
   `0x332` immediate compiled into the gate) before decrypting the client configuration.
   A re-signed build fails the check, the library returns
   `Invalid Access: Device info reported to Nike.` instead of the OIDC `client_id`
   (`oauth_oidc_app_id`), and the authorize request goes out with that garbage → HTTP 500.
   Fix: new patch `Nike obfuscator access-gate bypass` forces the gate to allow in all four
   ABIs (verified offline: patched library + foreign certificate → the correct client id
   `cdaf4dbcc130faa860b8860aa771b9db`). Device sign-in check still pending.
   Details: `docs/nikerunclub.md` § "OIDC login — the `accounts.nike.com` 500".
2. **adidas 14.4.0 email login → "Network unavailable"** — OAuth2 to idp.adidas.com (Lza/e); no SSL pinning, no NSC; raw network exception. Original app on the test phone goes to Play-Pass paywall instead, so baseline unknown. Untested: logcat during attempt; idp/appws reachability in Brave on phone.
3. Phone adb over wifi drops often — reconnect via Wireless debugging; notes #12/#13.
