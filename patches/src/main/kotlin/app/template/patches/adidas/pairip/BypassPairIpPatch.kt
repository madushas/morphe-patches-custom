package app.template.patches.adidas.pairip

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.bytecodePatch
import app.template.patches.shared.Constants.ADIDAS_RUNNING_COMPATIBILITY
import app.template.patches.shared.clearBody
import app.template.patches.shared.killPairIpFull
import app.template.patches.shared.pairIPManifestPatch
import app.template.patches.shared.restorePairIpHolders
import app.template.patches.shared.returnEarly

/**
 * Bypasses adidas Running's PairIP (Google Play application-licensing) protection.
 *
 * ## Protection map — two different PairIP toolchains in the same app
 *
 * adidas ships **method extraction** on 14.4.0 and the **full VM** on 14.12.x, and the
 * two need opposite patches, so this patch branches on the app version.
 *
 * ### 14.4.0 — method extraction (dex-recoverable)
 * * `com.pairip.application.Application` wraps the real Application;
 * * the real body of each virtualized method stays in the DEX as a synthetic
 *   `<originalName>$NNN` static, and the original becomes a reflective trampoline that
 *   reads a `Method` static the startup program used to fill;
 * * ~33 obfuscated string-holder classes (~1500 strings) are populated at runtime.
 *
 * Those bodies are recovered **statically** by `tools/pairip/gen_methods_from_dex.py`,
 * which emits `resources/adidas40/depairip_methods.tsv`; [restorePairIpHolders] bakes it
 * back into each holder's `<clinit>` as `Class.getDeclaredMethod(name, params...)`.
 *
 * ### 14.12.x — full VM (native-only)
 * * 20 methods are VM-virtualized, and **`com.runtastic.android.RuntasticApplication.onCreate`
 *   is one of them**: its entire body is a single
 *   `VMRunner.invoke("V4WkmqKS9N4VNK4V", {this})` call with no DEX body behind it;
 * * `com.pairip.VmDecryptor.decrypt(byte[], int, boolean)` is an **identity function**
 *   (verified against the 14.12.1 dex), so `VMRunner.getVmByteCode` hands
 *   `libpairipcore.so` the raw `assets/` blob — the programs are encrypted *inside* the
 *   native interpreter, not on the Java side;
 * * the startup program `assets/bW0UvjowwxtJFq8B` (invoked by the tiny
 *   `com.pairip.StartupLauncher.launch()` stub, which PairIP injects into
 *   `androidx.multidex.MultiDexApplication.<clinit>` and
 *   `androidx.core.app.CoreComponentFactory.<clinit>`) creates the VM state the
 *   per-method programs need, and it also carries the integrity/attestation check;
 * * `libpairipcore.so` exports `ExecuteProgram` (a JNI entry — it builds
 *   `java/lang/Object` byte-by-byte and drives an ART `JNIEnv` vtable), so a failed
 *   check is a C++ `abort`, never a catchable Java exception.
 *
 * ## What works (this patch)
 *
 * **14.4.x** — the original, device-verified path:
 * * [killPairIpFull] — no-ops the VM, the Java signature check and the whole Play LVL
 *   licence flow, and clears every `VMRunner.invoke` call site;
 * * [restorePairIpHolders] — bakes the VM's runtime strings (`resources/adidas40`);
 * * [pairIPManifestPatch] — restores the real Application class and drops the licence
 *   activity / `CHECK_LICENSE`. Verified on device: boots to the real OnboardingActivity,
 *   no crash, dark mode active.
 *
 * **14.12.x** — the VM has to stay alive, so the patch is inverted:
 * * `VMRunner.<clinit>` / `VMRunner.invoke` / `StartupLauncher.launch()` are **left
 *   untouched**, so `onReceive`, BLE service callbacks and — critically —
 *   `Application.onCreate` still run their VM programs;
 * * [keepPairIpVmAliveAndNeutraliseLicence] no-ops only the Java decision points:
 *   `SignatureCheck.verifyIntegrity` / `verifySignatureMatches`, and the whole
 *   `LicenseClient` / `TrialClient` licence surface (14.12.1 uses the LicenseV2 + custom
 *   trial variant, whose `licensePubKey` is PairIP's **test** key, so the check is a
 *   stub in the first place);
 * * [PairIpAbortBypassPatch] (depended on below) rewrites the single
 *   `br x17` at the end of `abort@plt` in `lib/arm64-v8a/libpairipcore.so` into a
 *   `ret`. Because the library is built `-fno-exceptions`, `std::__throw_length_error`
 *   prints `"length_error was thrown in -fno-exceptions mode"` and reaches the same
 *   stub: after this patch, a failed integrity check degrades into "check failed, carry
 *   on" instead of "process aborted", and the VM keeps building the state the
 *   per-method programs need;
 * * [restorePairIpHolders] still bakes the string holders (`resources/adidas`) so
 *   `FirebaseInitProvider` and friends do not NPE on a "Null version".
 * * **Deliberately not offered on 14.4.x**: `pairIPManifestPatch(null)` keeps
 *   `com.pairip.application.Application` as the application class, because its
 *   `attachBaseContext` is what calls `VMRunner.setContext(context)` — without that the
 *   VM has no context to open the base APK with. Only the PairIP Application is kept;
 *   its three calls (setContext / verifyIntegrity / checkLicense) are neutralised above,
 *   and the manifest patch still drops `LicenseActivity` and `CHECK_LICENSE`.
 *
 * ## Status
 * The dex-level half of this patch is proven: the branch selects the right strategy for
 * each build, every method it targets exists in the corresponding dex, and the string
 * holders bake without error. The native half (`abort` -> `ret`) is verified offline by
 * disassembly — the pattern occurs exactly once in the shipped library, at the
 * `abort@plt` stub. What is **not** yet verified is the runtime result on a device:
 * after `abort()` returns, the VM continues in a state the PairIP authors never
 * intended, so this strategy needs a device run to confirm the app reaches its real
 * onboarding screen instead of crashing in the VM.
 */
@Suppress("unused")
val adidasBypassPairIpPatch = bytecodePatch(
    name = "Bypass PairIP",
    description = "Disables adidas Running's PairIP licence check. On 14.4.x the VM is " +
        "killed and its virtualized method bodies are restored from the dex. On 14.12.x " +
        "the VM is kept alive (Application.onCreate only exists as a native VM program), " +
        "the licence and signature checks are neutralised, and libpairipcore.so's abort " +
        "stub is rewritten so a failed integrity check no longer kills the process.",
    default = true,
) {
    compatibleWith(ADIDAS_RUNNING_COMPATIBILITY)

    dependsOn(
        pairIPManifestPatch(replacementAppClass = null),
        adidasPairIpAbortBypassPatch,
    )

    execute {
        when {
            packageMetadata.versionName.startsWith("14.4") -> {
                // Method extraction: the real bodies are in the DEX, so the VM can die.
                killPairIpFull()
                restorePairIpHolders("adidas40")
            }

            else -> {
                // Full VM: onCreate and the DI wiring exist only as native VM programs.
                keepPairIpVmAliveAndNeutraliseLicence()
                restorePairIpHolders("adidas")
            }
        }
    }
}

/**
 * Neutralises the **Java** decision points of the 14.12.x PairIP stack while leaving the
 * VM itself running.
 *
 * Nothing here touches `com/pairip/`, except:
 * * `SignatureCheck` — a plain Java cert check (`MessageDigest("SHA-256")` over
 *   `PackageInfo.signatures[0].toByteArray()`, `Base64.NO_WRAP`, compared against the
 *   baked `expectedSignature` / `expectedTestSignature` / `ALLOWLISTED_SIG` constants —
 *   all three are PairIP's demo value `CMLBtI9jMofnLx8p8P5mQ0iz/OTBLdyMr6ZklCaNlCc=`,
 *   and `licensePubKey` is PairIP's test key, so the whole licence flow is a stub);
 * * `LicenseClient` — the entry point `checkLicense(Context)` plus the paywall /
 *   exit / retry / trial paths, so a Play-billing failure cannot take the app down;
 * * `TrialClient` — 14.12.1 carries the custom-trial extension (`RepeatedCheckMetadata`,
 *   `TrialStatus`), whose `stopTrial` writes the "trial ended" state.
 */
private fun BytecodePatchContext.keepPairIpVmAliveAndNeutraliseLicence() {
    val sig = "Lcom/pairip/SignatureCheck;"
    val lic = "Lcom/pairip/licensecheck/LicenseClient;"
    val trial = "Lcom/pairip/licensecheck/LicenseClient\$LicenseCheckState;"

    // Java signature check.
    mutableClassDefByOrNull(sig)?.methods?.firstOrNull { it.name == "verifyIntegrity" }?.returnEarly()
    mutableClassDefByOrNull(sig)?.methods?.firstOrNull { it.name == "verifySignatureMatches" }
        ?.returnEarly(true)

    // The single entry point called from com.pairip.application.Application.attachBaseContext.
    mutableClassDefByOrNull(lic)?.methods?.firstOrNull { it.name == "checkLicense" }?.returnEarly()

    // Belt and braces: force the licence state and kill every exit path.
    mutableClassDefByOrNull(lic)?.methods?.firstOrNull { it.name == "initializeLicenseCheck" }
        ?.apply {
            clearBody()
            addInstructions(
                0,
                """
                sget-object v0, $trial->LOCAL_CHECK_OK:$trial
                sput-object v0, $lic->licenseCheckState:$trial
                return-void
                """.trimIndent(),
            )
        }

    listOf(
        "checkLicenseInternal",
        "connectToLicensingService",
        "processResponse",
        "startPaywallActivity",
        "startErrorDialogActivity",
        "handleError",
        "scheduleAppShutdown",
        "createCloseAppIntentOrExitIfAppInBackground",
        "handleTrialEnd",
        "stopTrial",
    ).forEach { name ->
        mutableClassDefByOrNull(lic)?.methods?.firstOrNull { it.name == name }
            ?.apply { clearBody(); addInstructions(0, "return-void") }
    }

    mutableClassDefByOrNull(lic)?.methods?.firstOrNull { it.name == "performLocalInstallerCheck" }
        ?.returnEarly(true)

    // Custom trial (RepeatedCheckMetadata / TrialStatus).
    listOf("checkTrialStatus", "stopTrial").forEach { name ->
        mutableClassDefByOrNull("Lcom/pairip/licensecheck/TrialClient;")?.methods
            ?.firstOrNull { it.name == name }
            ?.apply { clearBody(); addInstructions(0, "return-void") }
    }

    // No background re-checks.
    mutableClassDefByOrNull(lic)?.methods?.firstOrNull { it.name == "<clinit>" }
        ?.addInstructions(0, """
            const/4 v0, 0x0
            sput-boolean v0, $lic->repeatedCheckEnabled:Z
        """.trimIndent())
}

/**
 * Historic attempt, kept for the record: kill the **startup program only** (so the
 * attestation never runs) and keep `VMRunner.invoke` alive.
 *
 * On-device this NPE'd in `MainActivity` — the per-method programs abort when the
 * startup program never created their state, and the app's `Application.onCreate` /
 * Dagger wiring is exactly one of those programs. This is what motivated
 * [adidasPairIpAbortBypassPatch]: let the startup program run, but make its failure
 * path survivable.
 */