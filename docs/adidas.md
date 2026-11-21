# adidas Running patches

**App:** adidas Running (`com.runtastic.android`) · **version 14.12.1** · versionCode
`2026110512` · minSdk 29 / targetSdk 37 · split-APK (`.apkm`) bundle: `base.apk` +
`split_config.arm64_v8a` + `xxxhdpi`/`xxhdpi` + 12 language splits.

**Signer (SHA-256):** `08c2c1b48f633287e72f1f29f0fe664348b3fce4c12ddc8cafa66494268d9427`.

> The older `14.4.0` (vc `2026011603`) `.apkm` is superseded by `14.12.1`.

## Patches

| Patch | Default | What it does |
|---|---|---|
| **Bypass PairIP** | ✅ | Version-branched: 14.4.x kills the VM and restores the dex method bodies; 14.12.x keeps the VM alive, neutralises the licence/signature surface and pairs with **adidas PairIP VM abort bypass**. **⚠ the 14.12.x half is statically verified but not yet device-verified.** |
| **Remove ads** | ✅ | No ad-serving SDK ships; denies the advertising ID + Privacy-Sandbox ad services and drops the install-referrer permission. |
| **Disable trackers** | ✅ | Version-branched: 14.4.x no-ops the Adjust SDK entry points plus the `Lgg/k;` funnel; 14.12.x no-ops the Adjust + Firebase Analytics *sinks* (`trackEvent`, `onResume`, `onPause`, `logEvent`, `setUserProperty`, `setUserId`). |
| **Disable tracker components** | ✅ | Disables the Google Analytics measurement receiver/services + the Adjust lifecycle provider and sets the Firebase/GA collection opt-outs. |
| **Enable dark mode** | ✅ | Forces the built-in night theme (`RtBaseTheme.Dark`) via `AppCompatDelegate.setDefaultNightMode(MODE_NIGHT_YES)` at app startup. |

All five apply cleanly (`failedPatches: []`).

## Dark mode

adidas already ships a full night theme — `values-night/RtBaseTheme` inherits
`RtBaseTheme.Dark` while the day variant inherits `RtBaseTheme.Light` — and a
`DarkModeSettingsActivity`, but it never forces a night mode, so it renders light unless
the whole device is dark. The patch calls
`AppCompatDelegate.setDefaultNightMode(MODE_NIGHT_YES)` at the very start of
`RuntasticApplication.onCreate()`, switching the process `uiMode` to night so both the
resource-qualified themes and Compose `isSystemInDarkTheme()` resolve to dark.

## Ads

adidas ships **no ad-serving SDK** — only the advertising-ID client
(`com.google.android.gms.ads.identifier.AdvertisingIdClient`). The patch therefore
strips `AD_ID`, `ACCESS_ADSERVICES_*`, the install-referrer permission and the
Privacy-Sandbox ad-services property.

## Telemetry

- **Adjust** (attribution analytics) — `SystemLifecycleContentProvider` disabled and its
  `Adjust.trackEvent` / `Adjust.onResume` entry points no-op'ed.
- **Google Analytics (Firebase)** — `AppMeasurementReceiver` / `Service` / `JobService`
  disabled and the Firebase/GA collection opt-outs set.
- FCM push is left intact.

## ⚠ PairIP status (deep-dive complete 2026-11-09)

adidas ships the **full-VM** PairIP variant

- `com.pairip.application.Application` extends the real
  `com.runtastic.android.RuntasticApplication`;
- `com.pairip.licensecheck.LicenseActivity` + `CHECK_LICENSE` are present;
- a DEX VM (`VMRunner`, `SignatureCheck`, `StartupLauncher`, `VmDecryptor`) plus the
  native `lib/arm64-v8a/libpairipcore.so`;
- **18 virtualized methods in 14.12.1** (`Application.onCreate`, 2 content providers,
  6 activity `onCreate`s, BTLE service, OAuth activity, receivers) — each is a pure
  `VMRunner.invoke("progName", args)` trampoline; the real logic lives in encrypted
  `assets/*` VM programs;
- 20 virtualized call sites in 14.4.0 (receivers only); its `Application.onCreate`
  invokes reflection `Method` objects (`ti.kb.JYGl.*`) that the **startup program**
  populates (method-extraction keeps the real Java bodies in the dex).

### What was proven on-device (x86_64 emulator, ARM translation)

| Build | Result |
|---|---|
| **Original**, unmodified | Runs; reaches PairIP's `LicenseActivity` paywall. ARM libs translate fine. |
| **Merged + re-signed, otherwise untouched** | `Fatal signal 11 (SIGSEGV)`. **The native layer verifies the package signature itself** — no dex-level patch can keep the VM alive. |
| **VM kept, startup program skipped** (`StartupLauncher.launch` → void) | The per-method programs now run but abort: native C++ `length_error` in `-fno-exceptions` mode (`vector`) ~20 ms after the first program loads — the VM needs state that only the startup program creates. |
| **VM fully killed + string holders baked** (shipped) | No crash; Firebase initializes; reaches `StartActivity`. 14.12.1 then NPEs in `MainActivity` (its `Application.onCreate`/Dagger init was VM-only). 14.4.0 NPEs in `Application.onCreate` (reflection `Method` table never populated). |

### The string bake (new — no Frida needed)

The ~1,500 VM-decrypted strings were captured **from the original Play-signed app** with
a root heap dump: `adb root && am dumpheap <pid> /data/local/tmp/h.hprof`, pulled and
parsed with a custom ART-HPROF parser (`/tmp/opencode/hprof_holders.py`,
`methods2.py`), then baked into each holder's `<clinit>` via
`restorePairIpHolders("adidas" | "adidas40")` (TSV resources picked by app version).
This eliminated the `FirebaseInitProvider: NullPointerException: name cannot be null`.

### Also fixed in the shared patcher

`killPairIpFull` had two latent bugs surfaced by adidas (a multi-dex app):

1. dexlib instruction lists are **one-shot iterables** — a filter pass after any
   iteration saw an exhausted stream, so all 18 call-site clears silently no-op'ed.
   Now: single pass collects targets, then mutates.
2. `returnEarly()` only supports `void` methods — non-void virtualized methods
   (e.g. `MigrationContentProvider.onCreate()Z`) crashed the patcher. Now:
   `overrideReturnDefault()` emits a typed default return per signature.

Both fixes benefit every app using `killPairIpFull`.

### Why it is not fully working — and what a future attempt needs

With the VM dead, the 18/20 virtualized bodies are unexecutable: 14.12.1 lost its
`Application.onCreate`/DI init (VM-only) and 14.4.0 lost its reflection `Method` table.
Recovering them requires decrypting the VM programs (native RE of `libpairipcore.so` —
no Ghidra/Frida available in this environment; the `pairipcore-vm` tooling only handles
older pairip builds' string encryption) or running the two-pass capture on the ORIGINAL
app at runtime. A future attempt should:

1. use 14.4.0 (only receivers virtualized; real Java init bodies exist), and
2. recover the 6 `ti.kb.JYGl` reflection `Method` targets — either from a heap dump
   (java.lang.reflect.Method instances; the HPROF parser needs an ART-14-exact
   instance layout) or statically by mapping the extracted methods in the dex, then
   generate `Class.forName(...).getDeclaredMethod(...)` lookups in `JYGl.<clinit>`.

## 2026-11-14 — the launch crash, root-caused (and the app pulled from the default set)

**Symptom:** adidas crashed instantly on launch (user report, both targets).

**Bug 1 — ours, fixed.** `Enable dark mode` injected
`Landroidx/appcompat/app/AppCompatDelegate;->setDefaultNightMode(I)V` at the top of
`RuntasticApplication.onCreate`. adidas **does not contain that class** (verified: 0
occurrences of the descriptor in every split of the original 14.12.1 APK; R8 stripped it
because the app never uses AppCompat), so the method's class resolution threw
`NoClassDefFoundError: Failed resolution of: Landroidx/appcompat/app/AppCompatDelegate;`
→ the process died before any activity started.

Fixed by switching to a **framework-only** mechanism:

```smali
uimode = (UiModeManager) getSystemService("uimode")
if (SDK_INT >= 31) uimode.setApplicationNightMode(MODE_NIGHT_YES)   # API 31+
else               uimode.setNightMode(MODE_NIGHT_YES)
```

plus a new build-time guard, `BytecodePatchContext.requireClass(type, what)` in
`shared/Assertions.kt`: before injecting a reference, the patch asserts the class exists in
the target dex, and **fails the build** if it does not. Platform namespaces
(`java/`, `javax/`, `android/`, `dalvik/`, …) are exempt — the OS supplies them and they are
never inside the APK. This is the guard that would have caught the crash at build time; it
now also guards the adidas dark-mode patch itself.

**Bug 2 — inherent, still open.** With the dark-mode crash gone, the documented PairIP-VM
residuals remain, and they are what actually block the app:

| Target | Crash after the fix | Why |
|---|---|---|
| 14.12.1 | `MainActivity` → NPE on a null `SharedPreferences` | `Application.onCreate` and the DI wiring were **PairIP-VM-only**, so the bodies do not exist in the dex and cannot be restored without decrypting the VM programs (native RE). |
| 14.4.0 | `RuntasticApplication` → NPE on a null `reflect.Method` | The reflection `Method` table (`ti.kb.*` holders) is populated by the **startup program**, which is also the native tamper check that SIGSEGVs any re-signed build. |

The 14.4.0 case is *the same problem solved for Glassdoor* (bake the holders' reflective
values from a heap dump of the original app — `restorePairIpHolders` already applies
`depairip_methods.tsv`, and `adidas40/depairip_strings.tsv` with 1583 strings exists). The
missing piece is `adidas40/depairip_methods.tsv`, which is **empty** — that capture was
never run. Doing it is the concrete path to a working 14.4.0.

**Bundle state (safe, awaiting a decision).** Because a launch crash is worse than no
patch, all five adidas patches are now **`default = false`** (opt-in only) and both targets
are marked **`isExperimental = true`**, so Morphe Manager flags them. Nothing is released
until the behaviour is confirmed on-device.

## 2026-11-15 — RESOLVED on 14.4.0 (reflection table recovered from the DEX; no heap dump needed)

The remaining blocker was the reflective **`Method` table**: `RuntasticApplication.onCreate` is a
trampoline

```smali
.method public final onCreate()V
    sget-object v0, Lti/kb/JYGl;->OAPZZJZQfdxpc:Ljava/lang/reflect/Method;
    invoke-virtual {v0, v3, v1}, Ljava/lang/reflect/Method;->invoke(...)Ljava/lang/Object;
```

whose field the native startup program filled at runtime — and that program is the tamper
check that SIGSEGVs re-signed builds, so the field is null and the app NPEs.

**Key discovery:** the extracted bodies **are still in the DEX**, named after the original
method with a numeric suffix — e.g. `onCreate$001(Lja/j;)V`, `onDestroy$002(Landroid/app/Activity;)V`,
`onStart$001(Landroid/app/Activity;)V`. So the table can be reconstructed **statically**, with no
VM and no heap dump.

`tools/pairip/gen_methods_from_dex.py` does exactly that:
1. scans the decoded tree for trampolines (a `.method` body that reads a
   `L<holder>;-><FIELD>:Ljava/lang/reflect/Method;` static);
2. binds each to the sibling synthetic named `<sameName>$NNN` whose parameters match the call
   (receiver first, and the receiver must be the class or one of its supertypes) — this also
   filters out the ordinary library reflection (guava, Compose, appcompat) that shares the shape;
3. emits `resources/adidas40/depairip_methods.tsv`, whose single line the existing
   `restorePairIpHolders` bakes into a holder `<clinit>` as
   `Class.getDeclaredMethod("<name>$NNN", <param types>)` — i.e. exactly what the native
   startup program would have written.

Result for 14.4.0: **13 PairIP trampolines resolved** across four disguised holder classes
(`Lti/kb/JYGl`, `…/marketingconsent/v2/BQoK/fEVXks`, `…/common/wrappers/Gkp/unTsaEIkg`,
`…/openpgp/jcajce/gWW/iSLMiuXRb`); 41 other shape-matching trampolines correctly left alone
(library reflection).

**Device verification (emulator, Android 14):** patched 14.4.0 boots to the real
`com.runtastic.android.onboarding.presentation.ui.OnboardingActivity`, **0 fatals**, twice in a
row, and the activity configuration reports **`night`** — the dark-mode patch is active too.
`[killPairIpFull] callerMethods=20 cleared=20 skipped=0`.

**Bundle state:** the five adidas patches are back to `default = true`, `14.4.0` is the only
compatibility target, and `14.12.1` was removed from the list (its `Application.onCreate`/DI
were full-VM-only and its bodies are absent from the DEX, so it can only ever crash).

---

## 2026-11-20 — 14.12.1 re-taken: the VM must stay alive, so `abort` had to be patched

The old conclusion (14.12.1 can only crash) was based on the only two levers that had been
tried: `killPairIpFull()` (clears every `VMRunner.invoke` call site) and
"kill the startup program only". Both are wrong for this build, and the static dex proves why:

* `com/runtastic/android/RuntasticApplication.onCreate()` is **one instruction group** —
  `VMRunner.invoke("V4WkmqKS9N4VNK4V", {this})` followed by `return-void`. There is no
  `$NNN` synthetic body, no reflective `Method` table, nothing. Clearing the VM call site
  deletes `onCreate`, and the app then NPEs on a null `SharedPreferences` in `MainActivity`.
  So 14.12.1 is **not** method extraction: it is the full VM.
* Skipping the startup program (`StartupLauncher.launch()` -> `return-void`) leaves the
  per-method programs aborting with `std::length_error`.

The real blocker is native. `com.pairip.VmDecryptor.decrypt(byte[], int, boolean)` is an
**identity function**, so `VMRunner.getVmByteCode` hands `libpairipcore.so` the raw
`assets/<key>` blob — the programs are encrypted *inside* the interpreter, and
`ExecuteProgram` (the only meaningful export, 0x6a880) is a JNI entry that builds
`java/lang/Object` byte-by-byte and drives an ART `JNIEnv` vtable. The library is built
`-fno-exceptions`, so a failed integrity check is never a catchable Java exception: it is
`std::__throw_length_error` -> `terminate` -> **`abort`** (the string
`length_error was thrown in -fno-exceptions mode with message "%s"` is in `.rodata`).

### The fix (two halves, both offline-verified)

1. **dex — `BypassPairIpPatch.kt`, 14.12.x branch.** Keeps `VMRunner.<clinit>`,
   `VMRunner.invoke` and `StartupLauncher.launch()` **untouched** and no-ops only the Java
   decision points: `SignatureCheck.verifyIntegrity`, `verifySignatureMatches`,
   `LicenseClient.checkLicense` / `initializeLicenseCheck` / `processResponse` /
   `startPaywallActivity` / `startErrorDialogActivity` / `handleError` / `scheduleAppShutdown` /
   `performLocalInstallerCheck` / `handleTrialEnd` / `stopTrial`, plus `TrialClient` and
   `repeatedCheckEnabled=false`. (`licensePubKey` is PairIP's *test* key and every expected
   signature constant is the demo value, so the licence flow is a stub anyway.)
   `pairIPManifestPatch(replacementAppClass = null)` deliberately keeps
   `com.pairip.application.Application` — its `attachBaseContext` is what calls
   `VMRunner.setContext(context)`, without which the VM has no context to open the APK with.
   `restorePairIpHolders("adidas")` still bakes the 33 string holders (1470 strings).
2. **native — `PairIpAbortBypassPatch.kt`.** `abort@plt` sits at vaddr == file offset
   `0x8de70` and its last instruction is `br x17`. Replacing that single `br` with `ret`
   (`c0 03 5f d6`) changes **exactly 3 bytes** and turns all 46 `abort` call sites — the
   integrity/attestation failure *and* the `length_error`/`terminate` path — into harmless
   returns, so the VM keeps building the state its per-method programs need. The 16-byte
   pattern occurs exactly once in the library, and the same `.so` (md5
   `6bd799ff598bc3f8de47a90a067b8f2c`) ships in every adidas build with the full VM.

### Verification performed (all offline — adb still withheld)

* `./gradlew :patches:assemble` — BUILD SUCCESSFUL.
* `ADIDAS_RUNNING_COMPATIBILITY` gains `AppTarget(version="14.12.1", versionCode=2026110512,
  minSdk=29)`; the signer SHA-256 already matches, so nothing else blocks the target.
* `morphe patch -p patches/build/libs/patches-0.7.1.mpp ... 14.12.1_apkcube.apks` →
  **`Applied: Bypass PairIP`** and **`Applied: adidas PairIP VM abort bypass`**
  (an unrelated pre-existing failure: `Disable trackers` cannot match `Lgg/k;->c` in this
  build — needs its own re-fingerprint).
* dex: `SignatureCheck.verifyIntegrity` -> `return-void`; `verifySignatureMatches` ->
  `const/4 v0, 0x1`; `LicenseClient.checkLicense` -> `return-void`;
  `initializeLicenseCheck` forces `LOCAL_CHECK_OK`; `VMRunner.<clinit>` still
  `System.loadLibrary("pairipcore")`; `StartupLauncher.launch()` byte-identical;
  **33/33** string holders got their baked `<clinit>`.
* native: patched `.so` from the produced APK differs from the original in exactly
  `0x8de7c..0x8de7e`, and `llvm-objdump` shows `abort@plt` ending in `ret` while every
  neighbouring PLT stub still ends in `br x17`.
* manifest: `com.pairip.application.Application` kept, `LicenseActivity` and
  `CHECK_LICENSE` removed.

### Still open

After `abort()` returns, the VM continues in a state the PairIP authors never intended, and
the dex half cannot be checked without the app — a device run is required to confirm the
patched build reaches the real onboarding screen instead of crashing inside the VM. That
verification needs adb, which is still withheld.

### The tracker patch needed re-anchoring too

`AdidasCommonTrackerFingerprint` names `Lgg/k;->c` (`RuntasticCommonTracker`), and **`Lgg/k;` does not
exist in 14.12.1** — the fingerprint fails with `Failed to match the fingerprint`, so the whole
patch aborted (and its `requireProgress(6, ...)` made that unconditional). The app's tracker
surface was re-shaped into:

* `Lrg0;` — implements `Lg7a;` (`ActivityLifecycleCallbacks`): lifecycle methods `a..f(Activity)V`
  plus `h(String,Lc21;Lpg0;)V` (338 instructions) which builds the `AdjustEvent`
  (17 `addCallbackParameter` calls, `setRevenue`, `ProjectConfiguration.getAdjustEventToken`) and
  calls `Adjust.trackEvent`;
* `Ll21;` — Adjust initialiser coroutine (`c(xm3)Object`, 443 instructions) that also calls
  `trackEvent`;
* `Lo9f;` — the Firebase funnel: `e(Bundle,String)V` and `h(Context,String)V` call
  `FirebaseAnalytics.logEvent`.

All obfuscated, so `DisableTrackersPatch` is now version-branched: **14.4.x keeps its proven
anchors untouched**, and 14.12.x no-ops the six analytics **sinks** instead (Adjust
`trackEvent`/`onResume`/`onPause`, Firebase `logEvent`/`setUserProperty`/`setUserId`). The sink
choice is deliberate, not laziness: the `setUserProperty` call sites are scattered through large
app methods (`Lk1f;->invokeSuspend` is 1318 instructions, `Lra4;->a` 1252), so no-opping those
would delete real application logic, while a sink cannot. Verified: `sinks=6/6` on 14.12.1, all six
disassemble to `return-void` as their first instruction.

### The 14.12.x PairIP pass, re-formed after studying the community corpus

Studied the two community reference implementations of PairIP handling before finalising
the dex half (`morphe-community/kveld` universal patch, `morphe-community/hoo-dles` shared
module + codegen):

* **kveld** device-tests the conclusion this patch reached independently: *"altering these
  classes (StartupLauncher.launch, VMRunner.invoke, VMRunner.<clinit>) crashes the app at
  boot, so the patch never touches them"*. Its verdict neutralisation works by
  (name, returnType) over every `Lcom/pairip/` class — not per-class lists — which
  survives PairIP version churn.
* **hoo-dles** kills the VM entirely (`VMRunner.<clinit>` no-op so libpairipcore never
  loads, `VMRunner.invoke` -> null) and replays the VM's side effects from JSON maps
  through a build-time-generated Java extension (string AND method holders — their
  `lightroom.json` carries the same reflective-signature shape as our 14.4.0
  `depairip_methods.tsv`). Their own description says it *"does not bypass ... pairipcore
  virtualization"*: for adidas 14.12.1 `invoke -> null` deletes `Application.onCreate`
  outright, and no generated Java can replay a body that exists only inside the native
  interpreter.
* **hoo-dles' licence patch** forges the verdict through the real code path
  (`const/4 p1, 0x0` into `processResponse`) instead of nuking it — the most surgical
  form seen.

Adopted for the 14.12.x branch: the dex half is now a **two-pass** structure. Pass 1 is the
kveld-form generic verdict sweep — every `Lcom/pairip/` class except `VMRunner`/
`StartupLauncher`, neutralising by (name, returnType): `verifyIntegrity` (void/boolean),
`verifySignatureMatches`, `performLocalInstallerCheck`, `isLocalCheckPassed` (all -> true)
plus a self-dismissing `LicenseActivity.onStart` (`invoke-super` + `finish`). The sweep
caught one verdict the old per-class lists missed (`isLocalCheckPassed`) and makes the
patch robust against PairIP renaming its classes. Pass 2 keeps the adidas-specific
paywall/exit/retry kills (LicenseV2 + custom trial), which the verdict-only community
patches do not cover. Fail-closed: fewer than four neutralised verdicts aborts the patch.

---

## 2026-11-22 — 14.12.1 is unpatchable at app level (device-proven); dropped from targets

The 14.12.1 work went all the way to the TLS-connected device (Lenovo, Android 15). The
patch set itself is complete and verified statically — verdict sweep 5/5, tracker sinks
6/6, native abort stub rewritten (3 bytes), context shield (PairIpSpoof + generated
94-method PackageManager delegator) wired into both VM context sources, string holders
baked 33/33 — but the app still dies at launch with a deterministic poison-pointer
SIGSEGV (`fault addr 0x47bbd4133bb50001`, PC in a `std::string` append inside
libpairipcore.so, 1-2 s after launch).

### The evidence chain (every step a separate installed build)

| # | Build | Result | Proves |
|---|-------|--------|--------|
| 1 | all adidas patches | poison | the crash is in the VM, not our patches |
| 2 | **re-sign only** (zero patches, original dexes) | poison | the check verifies the APK's signature **cryptographically** (alt key fails) |
| 3 | alt keystore | poison | not tied to Morphe's key |
| 4 | `stamp-cert-sha256` grafted back | poison | not the missing SourceStamp file |
| 5 | `PackageInfo.CREATOR` spoof (GET_SIGNATURES + SigningInfo) | poison | the check doesn't consult the parcel path |
| 6 | installer-source hooks | poison | not the installer record (at dex level) |
| 7 | **pristine original as seed** + PM/installer fakes | poison | the check binds the file to the **running dexes** |
| 8 | **spliced seed** (patched dexes + original v3 signing block) | poison | ditto: file↔runtime dex mismatch |
| 9 | morphe with zero patches | dexes byte-identical 7/7 (resources/manifest recompiled) | dex-level zero-change is possible |

The startup program runs ~260 ms after the VM programs load, opens the *real*
`/data/app/.../base.apk` through libjavacore (proven with an LD_PRELOAD GOT hook that
logged the open), and its verdict is data: on failure the VM substitutes a poison
object whose use as a string is the SIGSEGV. `libpairipcore.so` has **no** file-read
imports (only dlopen/dlsym/opendir) — every integrity input reaches it through JNI.

Conclusion: the check requires (a) a cryptographically valid original signature and
(b) running dexes identical to the file it reads. (a) needs the developer key; (b)
forbids every dex edit. Together they make 14.12.1 unpatchable without breaking the
VM — and the VM cannot be killed either (Application.onCreate/DI are VM-only).
**14.12.1 is removed from the compatibility targets; 14.4.0 (method extraction) stays
the device-verified target.**

### What was built anyway (kept in the tree)

* `BypassPairIpPatch` 14.12.x branch: VM-alive + generic verdict sweep + context shield
  (attachBaseContext, InitContextProvider return, VMRunner.invoke fallback) +
  `apkPath` seed + VMRunner-internal route closures. Correct design for any future
  full-VM target whose check is signature-only.
* `PairIpAbortBypassPatch`: 3-byte `abort@plt` → `ret` (verified in every produced APK).
* `adidas debuggable (diagnostic)` patch (default=false).
* `PairIpSpoof`/`SpoofPackageManager` extension classes (94-method delegator, faked
  `hasSigningCertificate`/`checkSignatures`/`getInstallSourceInfo`/`getInstallerPackageName`,
  sourceDir redirect).
* `/tmp` scratch: `seedhook/gotseed.c` (runtime GOT hook, DT_NEEDED injector),
  seed-splice tooling — reusable for future PairIP fights.

### Notes for future full-VM PairIP targets

* This ZTE device **filters Log.i** — debug with Log.e.
* The PM does not extract `wrap.sh` from `lib/` (it is read from the APK for debuggable
  apps only at wrap time — but LD_PRELOAD via wrap.sh loads before ART, which breaks
  ART's own dex reads unless the dexes are byte-identical).
* A DT_NEEDED-injected dependency of libpairipcore.so loads fine, but its constructor
  never ran on this device (cause unknown; INIT_ARRAY correctly relocated).
* The morphe `extendWith("extensions/extension.mpe")` merge is required for any patch
  referencing extension classes — without it the dex calls a class that is absent.
