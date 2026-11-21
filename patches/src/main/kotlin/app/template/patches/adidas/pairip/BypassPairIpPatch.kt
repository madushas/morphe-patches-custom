package app.template.patches.adidas.pairip

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.removeInstructions
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.template.patches.shared.Constants.ADIDAS_RUNNING_COMPATIBILITY
import app.template.patches.shared.clearBody
import app.template.patches.shared.ensureRegisters
import app.template.patches.shared.killPairIpFull
import app.template.patches.shared.requireProgress
import app.template.patches.shared.pairIPManifestPatch
import app.template.patches.shared.restorePairIpHolders
import app.template.patches.shared.returnEarly
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val SPOOF = "Lapp/template/extension/extension/PairIpSpoof;"

/** Local-verdict methods that must report success for a re-signed build to pass. */
private val BOOLEAN_PASS_METHODS = setOf(
    "verifySignatureMatches",
    "performLocalInstallerCheck",
    "isLocalCheckPassed",
)

/** The two classes that ARE the VM — loadLibrary, the invoke entry and the startup program. */
private val VM_LIFECYCLE_CLASSES = setOf(
    "Lcom/pairip/VMRunner;",
    "Lcom/pairip/StartupLauncher;",
)

private const val LICENSE_ACTIVITY = "Lcom/pairip/licensecheck/LicenseActivity;"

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
 * **14.12.x** — the VM has to stay alive, so the patch is inverted
 * ([keepPairIpVmAliveAndNeutraliseLicence]):
 * * a generic **verdict sweep** over every `Lcom/pairip/` class neutralises the local
 *   check methods by (name, returnType) — `verifyIntegrity` (void/boolean),
 *   `verifySignatureMatches`, `performLocalInstallerCheck`, `isLocalCheckPassed` — and
 *   makes `LicenseActivity.onStart` dismiss itself. `VMRunner` and `StartupLauncher` are
 *   explicitly excluded;
 * * the licence flow's paywall/exit/retry paths are no-opped (`LicenseClient` +
 *   `TrialClient`, this build ships the LicenseV2 + custom-trial variant);
 * * [adidasPairIpAbortBypassPatch] (depended on below) rewrites the single
 *   `br x17` at the end of `abort@plt` in `lib/arm64-v8a/libpairipcore.so` into a
 *   `ret`. Because the library is built `-fno-exceptions`, `std::__throw_length_error`
 *   prints `"length_error was thrown in -fno-exceptions mode"` and reaches the same
 *   stub: after this patch, a failed integrity check degrades into "check failed, carry
 *   on" instead of "process aborted", and the VM keeps building the state the
 *   per-method programs need;
 * * [restorePairIpHolders] still bakes the string holders (`resources/adidas`) so
 *   `FirebaseInitProvider` and friends do not NPE on a "Null version";
 * * **deliberately keeps** `com.pairip.application.Application` as the application class
 *   (`pairIPManifestPatch(replacementAppClass = null)`), because its
 *   `attachBaseContext` is what calls `VMRunner.setContext(context)` — without that the
 *   VM has no context to open the base APK with. Its licence/integrity calls are
 *   neutralised by the sweep; the manifest patch still drops `LicenseActivity` and
 *   `CHECK_LICENSE`.
 *
 * ## Why not the two community strategies?
 *
 * The community bundles document two other approaches, and both are wrong for
 * adidas 14.12.1 specifically:
 *
 * * **kveld `UniversalRemovePairipPatch`** — device-tests the same conclusion this patch
 *   reached independently: *"altering these classes (StartupLauncher.launch,
 *   VMRunner.invoke, VMRunner.<clinit>) crashes the app at boot, so the patch never
 *   touches them"*. It only neutralises verdict methods, which is exactly this patch's
 *   pass 1; it does not handle the paywall/exit paths of the LicenseV2 + trial variant
 *   adidas 14.12.1 ships (pass 2), and it cannot help with the native abort.
 * * **hoo-dles full replay** — kills the VM entirely (`VMRunner.<clinit>` no-op so
 *   libpairipcore never loads, `VMRunner.invoke` returns null) and replaces the startup
 *   launch with a *generated* Java extension that bakes string and method holders from
 *   JSON maps. That works for method-extraction variants (their lightroom.json carries
 *   full reflective signatures, the same shape as our 14.4.0 TSV) — but their own
 *   description states it *"does not bypass ... pairipcore virtualization"*. For
 *   adidas 14.12.1 `invoke -> null` deletes `Application.onCreate` outright, and no
 *   amount of generated Java can replay a body that exists only inside the native
 *   interpreter. The native abort bypass is the piece neither corpus has.
 *
 * ## Status
 * The dex-level half is proven by patching: the branch selects the right strategy for
 * each build, every method it targets exists in the corresponding dex, and the string
 * holders bake without error. The native half (`abort` -> `ret`) is verified offline by
 * disassembly — the pattern occurs exactly once in the shipped library. What is **not**
 * yet verified is the runtime result on a device: after `abort()` returns, the VM
 * continues in a state the PairIP authors never intended, so this strategy needs a
 * device run to confirm the app reaches its real onboarding screen instead of crashing
 * inside the VM.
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

    // Merges PairIpSpoof + SpoofPackageManager (the context shield the 14.12.x branch
    // wires into VMRunner's two context sources) from the extension module. Without
    // this the patched dex calls a class that does not exist -> NoClassDefFoundError
    // at the first wrap() call.
    extendWith("extensions/extension.mpe")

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
 * VM itself running, in two passes.
 *
 * **Pass 1 — generic verdict sweep.** Every `Lcom/pairip/` class is swept and the local
 * verdict methods are neutralised by (name, returnType) rather than by per-class lists:
 * PairIP ships these names across every variant (LicenseV2, the custom-trial extension,
 * `ResponseValidator` vs `LicenseResponseHelper`), so a name/type sweep survives version
 * churn that breaks class lists. This is the shape of the community kveld
 * `UniversalRemovePairipPatch`, minus its one behaviour we cannot copy: it no-ops
 * `LicenseActivity` outright via the manifest, while we keep the self-dismissing
 * `onStart` as a belt-and-braces in case the manifest patch is ever skipped.
 *
 * **Pass 2 — licence flow exit paths.** Beyond the verdicts, this build ships the
 * LicenseV2 + custom-trial machinery (`TrialClient`, `RepeatedCheckMetadata`, paywall
 * activity, app shutdown). Its `licensePubKey` is PairIP's *test* key and every expected
 * signature constant is the demo value, so the flow is a stub — but its exit paths still
 * run and can still take the app down, so they are no-opped explicitly.
 */
private fun BytecodePatchContext.keepPairIpVmAliveAndNeutraliseLicence() {
    val lic = "Lcom/pairip/licensecheck/LicenseClient;"
    val trial = "Lcom/pairip/licensecheck/LicenseClient\$LicenseCheckState;"
    val vm = "Lcom/pairip/VMRunner;"

    // ---- Pass 1: generic verdict sweep over all Lcom/pairip/* classes --------------
    // ClassDef instruction lists are one-shot iterables: collect candidates in a single
    // pass, then mutate (same discipline as killPairIpFull's call-site scan).
    data class Verdict(val classDef: ClassDef, val method: Method)

    val candidates = ArrayList<Verdict>()
    classDefForEach { classDef ->
        val type = classDef.type
        if (!type.startsWith("Lcom/pairip/")) return@classDefForEach
        if (type in VM_LIFECYCLE_CLASSES) return@classDefForEach

        classDef.methods.forEach { m ->
            val isVerdict = m.name == "verifyIntegrity" ||
                m.name in BOOLEAN_PASS_METHODS ||
                (type == LICENSE_ACTIVITY && m.name == "onStart")
            if (isVerdict) candidates.add(Verdict(classDef, m))
        }
    }

    var neutralized = 0
    for ((classDef, verdict) in candidates) {
        // MUST resolve through the ClassDef overload: the by-string variant silently
        // returns null for classes outside the first dex in FULL bytecode mode (the
        // original "cleared 0 of 18" bug in killPairIpFull).
        val method = mutableClassDefBy(classDef).methods.firstOrNull {
            it.name == verdict.name && it.returnType == verdict.returnType &&
                it.parameterTypes == verdict.parameterTypes
        } ?: continue

        when {
            verdict.name == "verifyIntegrity" && verdict.returnType == "V" -> method.returnEarly()
            verdict.name == "verifyIntegrity" && verdict.returnType == "Z" -> method.returnEarly(true)
            verdict.name == "onStart" -> dismissLicenseActivityOnStart(method)
            // verifySignatureMatches / performLocalInstallerCheck / isLocalCheckPassed:
            // all boolean verdicts.
            else -> method.returnEarly(true)
        }
        neutralized++
    }
    println("[adidas PairIP] verdict sweep: neutralised $neutralized of ${candidates.size} candidates")
    // Fail-closed: the four local verdicts must exist. If none resolve, the PairIP
    // surface moved and this patch would silently degrade to "licence still armed".
    requireProgress(
        4,
        neutralized,
        "adidas PairIP verdict sweep (verifyIntegrity, verifySignatureMatches, " +
            "performLocalInstallerCheck, isLocalCheckPassed)",
    )

    // ---- Pass 2: kill the licence flow's paywall/exit paths ------------------------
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

    // Response validation (LicenseV2 has no ResponseValidator class; this is the helper).
    mutableClassDefByOrNull("Lcom/pairip/licensecheck/LicenseResponseHelper;")?.methods
        ?.firstOrNull { it.name == "validateResponse" }
        ?.apply { clearBody(); addInstructions(0, "return-void") }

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

    // ---- Pass 3: give the VM a shielded view of the app ----------------------------
    //
    // Device proof (2026-11-21): re-sign-only, alt-key-signed and stamp-grafted builds
    // all die with the same poison constant 0x47bbd4133bb50001, and the dex proves the
    // VM reads its world through the Context handed to VMRunner.setContext:
    //  - programs: openBaseApk() -> apkPath / class-resource / getApplicationInfo().sourceDir,
    //  - everything else: whatever the check program resolves via that context's
    //    PackageManager (hasSigningCertificate etc. - framework-side verdicts that no
    //    parcel-level hook can reach).
    //
    // So every Context the VM can receive is wrapped by PairIpSpoof.wrap():
    //  * the attachBaseContext one (the real base context), and
    //  * the InitContextProvider one (VMRunner.invoke falls back to it when context is
    //    null - which is exactly the state during the startup program, because <clinit>
    //    runs before attachBaseContext).
    // The shield fakes the verdicts no re-signed build can pass honestly
    // (hasSigningCertificate/checkSignatures) and redirects getApplicationInfo().sourceDir
    // to the pristine original when it has been seeded into filesDir (tryOpen() tolerates
    // a missing seed, so this degrades to the stock behaviour).

    // 3a. attachBaseContext: wrap before setContext. Rebuilt in full so register usage
    // stays within the original .locals 0 (p1 is reused as the wrapped-context slot;
    // verifyIntegrity/checkLicense are no-ops at this point and drop out).
    mutableClassDefByOrNull("Lcom/pairip/application/Application;")
        ?.methods?.firstOrNull { it.name == "attachBaseContext" }
        ?.apply {
            clearBody()
            addInstructions(
                0,
                """
                invoke-static {p1}, $SPOOF->wrap(Landroid/content/Context;)Landroid/content/Context;
                move-result-object p1
                invoke-super {p0, p1}, Lcom/pairip/application/Application;->attachBaseContext(Landroid/content/Context;)V
                invoke-static {p1}, $vm->setContext(Landroid/content/Context;)V
                return-void
                """.trimIndent(),
            )
        }

    // 3a2. InitContextProvider.tryToCreateContextForBindingApp: wrap the return value
    // at the source, so reflection-based callers (the check program can invoke it via
    // JNI) also receive the shield instead of a raw ContextImpl.
    mutableClassDefByOrNull("Lcom/pairip/InitContextProvider;")
        ?.methods?.firstOrNull { it.name == "tryToCreateContextForBindingApp" }
        ?.apply {
            val impl = implementation ?: throw PatchException("InitContextProvider has no implementation")
            val retIdx = impl.instructions.indexOfFirst { it.opcode == com.android.tools.smali.dexlib2.Opcode.RETURN_OBJECT }
            if (retIdx < 0) throw PatchException("InitContextProvider: no return-object found")
            val retReg = (impl.instructions[retIdx] as OneRegisterInstruction).registerA
            impl.removeInstructions(retIdx, 1)
            addInstructions(
                retIdx,
                """
                invoke-static {v$retReg}, $SPOOF->wrap(Landroid/content/Context;)Landroid/content/Context;
                move-result-object v$retReg
                return-object v$retReg
                """.trimIndent(),
            )
        }

    // 3b. VMRunner.invoke: wrap the InitContextProvider fallback (context == null).
    val invokeMethod = mutableClassDefByOrNull(vm)?.methods?.firstOrNull { it.name == "invoke" }
    if (invokeMethod != null) {
        val impl = invokeMethod.implementation ?: throw PatchException("VMRunner.invoke has no implementation")
        val initCallIdx = impl.instructions.indexOfFirst {
            (it as? ReferenceInstruction)?.reference.let { r ->
                r is MethodReference && r.definingClass == "Lcom/pairip/InitContextProvider;" &&
                    r.name == "tryToCreateContextForBindingApp"
            }
        }
        if (initCallIdx >= 0) {
            // tryToCreate (i) -> move-result-object vX (i+1) -> setContext (i+2)
            val moveReg = (impl.instructions[initCallIdx + 1] as OneRegisterInstruction).registerA
            val setResultIdx = initCallIdx + 2
            impl.removeInstructions(setResultIdx, 1)
            invokeMethod.addInstructions(
                setResultIdx,
                """
                invoke-static {v$moveReg}, $SPOOF->wrap(Landroid/content/Context;)Landroid/content/Context;
                move-result-object v$moveReg
                invoke-static {v$moveReg}, $vm->setContext(Landroid/content/Context;)V
                """.trimIndent(),
            )
        }
    }

    // 3c. Seed the VM's program source with the pristine original when present.
    // openBaseApk() consults the static `apkPath` field FIRST; tryOpen() returns null
    // for a missing file and falls back to the stock path, so an absent seed is safe.
    // (Device-proven 2026-11-22: this is NOT sufficient on its own - the startup
    // program also binds the file to the RUNNING dexes, so any dex edit stays fatal.
    // Kept because it is correct and free for future full-VM targets.)
    mutableClassDefByOrNull(vm)?.methods?.firstOrNull { it.name == "<clinit>" }
        ?.apply {
            clearBody()
            addInstructions(0, """
                const-string v0, "/data/data/com.runtastic.android/files/pairip-original.apk"
                sput-object v0, $vm->apkPath:Ljava/lang/String;
                const-string v0, "pairipcore"
                invoke-static {v0}, Ljava/lang/System;->loadLibrary(Ljava/lang/String;)V
                return-void
            """.trimIndent())
        }

    // 3d. Close the remaining VMRunner-internal APK routes: the check program can call
    // these helpers directly via JNI (JNI ignores access modifiers), and each of them
    // resolves the REAL installed APK.
    val seed = "/data/data/com.runtastic.android/files/pairip-original.apk"

    mutableClassDefByOrNull(vm)?.methods
        ?.firstOrNull { it.name == "getApkPathFromResource" }
        ?.apply {
            clearBody()
            addInstructions(0, "const-string v0, \"$seed\"\nreturn-object v0")
        }

    mutableClassDefByOrNull(vm)?.methods
        ?.firstOrNull { it.name == "getApkFromContextPath" }
        ?.apply {
            clearBody()
            addInstructions(
                0,
                """
                const-string v0, "$seed"
                invoke-static {v0}, $vm->tryOpen(Ljava/lang/String;)Ljava/util/zip/ZipFile;
                move-result-object v0
                return-object v0
                """.trimIndent(),
            )
        }
}

/**
 * Makes the licence error activity dismiss itself immediately instead of blocking the
 * user: call through to the framework `onStart`, then finish. Belt-and-braces for the
 * case where the manifest patch (which removes the activity) is not applied.
 */
private fun dismissLicenseActivityOnStart(method: MutableMethod) {
    method.clearBody()
    method.ensureRegisters(1)
    method.addInstructions(
        0,
        """
        invoke-super {p0}, Landroid/app/Activity;->onStart()V
        invoke-virtual {p0}, Landroid/app/Activity;->finish()V
        return-void
        """.trimIndent(),
    )
}