package app.template.patches.textnow.ads

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.template.patches.shared.Constants.TEXTNOW_COMPATIBILITY
import app.template.patches.shared.clearBody
import app.template.patches.shared.requireProgress
import app.template.patches.shared.returnFalseSuspend
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

/**
 * TextNow 26.45.0.0 initialises **every partner ad SDK through one strategy list**:
 * `com.enflick.android.ads.utils.GAMInitializer.INITIALIZERS` holds seven objects —
 *
 *     GAMInitializer$Amazon          (Amazon APS / DTB)
 *     GAMInitializer$FacebookPreInit (Facebook Audience Network + app-events)
 *     GAMInitializer$FyberPreInit    (DT Exchange / Fyber)
 *     GAMInitializer$InMobiPreInit   (InMobi)
 *     GAMInitializer$NimbusInit      (Nimbus)
 *     GAMInitializer$LiveRampAts     (LiveRamp — identity)
 *     GAMInitializer$TradeDeskUID    (The Trade Desk — identity)
 *
 * The orchestrator asks each object `isEnabled(Context, AdsSDKConfigInterface, Continuation)`
 * and only calls `setup(…)` when it returns true. Forcing **`isEnabled` → false** on all
 * seven therefore disables the whole ad stack at its own gate — the same gate the app
 * itself uses for remote-config switches — without touching the shared strategy list.
 *
 * `isEnabled` is a Kotlin suspend fun (erased `(…)Ljava/lang/Object;`) returning Boolean,
 * so the completion value must be a boxed `Boolean`. See [returnFalseSuspend]: this is
 * safe, whereas returning `kotlin.Unit.INSTANCE` is not (R8 strips it — verified on device).
 *
 * Google Mobile Ads itself is never configured in this build (no `gms.ads.APPLICATION_ID`
 * meta-data), so AdMob cannot initialise regardless.
 */
private const val INITIALIZER_PREFIX = "Lcom/enflick/android/ads/utils/GAMInitializer$"

@Suppress("unused")
val textnowDisableAdSdkPatch = bytecodePatch(
    name = "Disable ad SDK",
    description = "Disables every partner ad-SDK initializer TextNow runs (Facebook " +
        "Audience Network, Amazon, Fyber/DT Exchange, InMobi, Nimbus, LiveRamp, The Trade " +
        "Desk) at its own isEnabled() gate, so no ad SDK ever initialises.",
    default = true,
) {
    compatibleWith(TEXTNOW_COMPATIBILITY)

    execute {
        var classes = 0
        var gated = 0
        classDefForEach { classDef ->
            if (!classDef.type.startsWith(INITIALIZER_PREFIX)) return@classDefForEach
            classes++
            val mutable = mutableClassDefBy(classDef)
            mutable.methods
                .filter { it.name == "isEnabled" && it.returnType == "Ljava/lang/Object;" }
                .forEach { isEnabled ->
                    isEnabled.returnFalseSuspend()
                    gated++
                }
        }
        if (classes == 0) {
            throw PatchException(
                "TextNow ad SDK: no GAMInitializer$* classes found — the initializer strategy " +
                    "moved. Re-audit com.enflick.android.ads.utils.GAMInitializer.",
            )
        }
        requireProgress(classes, gated, "TextNow partner ad-SDK isEnabled() gates")

        // ── Layer 3: the app's own ad banner (the "Ads pay for your 5G" panel) ──
        // The partner SDKs are dead now, but TextNow renders its own showroom banner
        // (a Composable taking (onClick: Function0, Modifier, Composer, changed, mask)).
        // It is uniquely identified by the CALL SITE: the only Function0+Modifier+
        // Composer+int+int →V method invoked from the showroom presentation classes.
        // Gating it there is obfuscation-resilient (no hardcoded R8 name).
        var bannerClass: String? = null
        classDefForEach { classDef ->
            if (!classDef.type.startsWith("Lcom/textnow/onboarding/showroom/")) return@classDefForEach
            classDef.methods.forEach { method ->
                method.implementation?.instructions?.toList()?.forEach { ins ->
                    if (ins is ReferenceInstruction && ins.reference is MethodReference) {
                        val r = ins.reference as MethodReference
                        if (r.name == "c" && r.returnType == "V" &&
                            r.parameterTypes.size == 5 &&
                            r.parameterTypes[0] == "Lkotlin/jvm/functions/Function0;" &&
                            r.parameterTypes[1] == "Landroidx/compose/ui/Modifier;"
                        ) {
                            bannerClass = r.definingClass
                        }
                    }
                }
            }
        }
        val banner = bannerClass ?: throw PatchException(
            "TextNow ad SDK: showroom ad-banner composable not found — no Function0+Modifier+" +
                "Composer+II →V call from com.textnow.onboarding.showroom.*. Re-audit the " +
                "showroom presentation classes.",
        )
        val bannerMutable = mutableClassDefBy(banner)
        var bannerNoOped = 0
        bannerMutable.methods
            .filter { it.name == "c" && it.parameterTypes.size == 5 && it.returnType == "V" }
            .forEach { m ->
                m.clearBody()
                m.addInstructions(0, "return-void")
                bannerNoOped++
            }
        requireProgress(1, bannerNoOped, "showroom ad-banner composable")
    }
}
