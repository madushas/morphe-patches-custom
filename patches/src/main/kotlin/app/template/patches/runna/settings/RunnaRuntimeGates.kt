package app.template.patches.runna.settings

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefByOrNull
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation

internal const val RUNNA_HOOKS = "Lapp/template/extension/runna/RunnaHooks;"
internal const val RUNNA_STATUS = "Lapp/template/extension/runna/RunnaSettingsStatus;"

/**
 * Wraps a bridge/SDK method with a runtime boolean gate, hushgram-style.
 *
 * The original body is RENAMED (never touched — its registers, types and try-blocks
 * stay byte-identical) and a fresh wrapper method takes the original name:
 *
 *   invoke-static {}, <hook>          // switch on?
 *   move-result v0
 *   if-eqz v0, :morphe_gate_orig      // no → original body runs unchanged
 *   <returnBlock>                     // yes → stub return
 *   :morphe_gate_orig
 *   invoke-[virtual|static]/range {p0 .. pN}, <class>-><name>$morphe(<params>)<return>
 *   <default return>
 *
 * Works for instance AND static methods (the receiver register only exists for
 * instance methods). Why a wrapper instead of injecting at index 0: SDK entry
 * methods often have ZERO locals, so v0 IS the first parameter — writing the
 * gate's Boolean there makes ART reject the whole class at load ("instance field
 * access on object that has non-reference type Boolean"; the dex2oat oracle
 * caught exactly this). Growing the register count instead would shift every
 * parameter register the original body references by absolute number. A fresh
 * wrapper owns its frame, so the original body needs no changes at all.
 */
internal fun MutableClass.wrapWithGate(
    methodName: String,
    parameterTypes: List<String>,
    hook: String,
    returnBlock: String,
) {
    val orig = methods.singleOrNull {
        it.name == methodName && it.parameterTypes == parameterTypes
    } ?: throw PatchException(
        "$methodName(${parameterTypes.size} params) moved — re-audit the bridge.",
    )
    val renamed = "${methodName}\$morphe"
    if (methods.any { it.name == renamed }) return // idempotent on re-run
    orig.name = renamed

    val isStatic = AccessFlags.STATIC.isSet(orig.accessFlags)
    // Wrapper frame: parameter registers (receiver + params, wide J/D params take
    // TWO slots) plus 5 locals (v0 gate result, v1-v4 scratch for the return block).
    val paramRegs = (if (isStatic) 0 else 1) + registerSlots(parameterTypes)
    val total = paramRegs + 5
    val lastParam = "p${paramRegs - 1}"
    // The delegate must use the opcode the ORIGINAL access flags demand: private
    // methods are invoke-direct (the OTA enabled-check is private and called from
    // its own class's synthetic bridges), static is invoke-static.
    val delegateOpcode = when {
        isStatic -> "invoke-static/range"
        AccessFlags.PRIVATE.isSet(orig.accessFlags) -> "invoke-direct/range"
        else -> "invoke-virtual/range"
    }
    val defaultReturn = defaultReturnFor(orig.returnType)

    val wrapper = ImmutableMethod(
        orig.definingClass,
        methodName,
        orig.parameters,
        orig.returnType,
        orig.accessFlags,
        emptySet(),
        emptySet(),
        ImmutableMethodImplementation(total, emptyList(), emptyList(), emptyList()),
    ).toMutable()

    val gateText = """
        invoke-static {}, $hook
        move-result v0
        if-eqz v0, :morphe_gate_orig
        $returnBlock
        :morphe_gate_orig
        $delegateOpcode {p0 .. $lastParam}, ${orig.definingClass}->$renamed(${parameterTypes.joinToString("")})${orig.returnType}
        $defaultReturn
        """.trimIndent()
    if (System.getenv("MORPHE_DEBUG_GATES") != null) {
        println("=== gate text for $methodName (registers $total, lastParam $lastParam) ===")
        gateText.lines().forEachIndexed { index, line -> println(String.format("%3d: %s", index + 1, line)) }
    }
    wrapper.addInstructions(0, gateText)
    methods.add(wrapper)
}

/** The return instruction that ends the wrapper after delegating. */
internal fun defaultReturnFor(returnType: String): String = when (returnType) {
    "V" -> "return-void"
    "J", "D" -> "return-wide"
    "Z", "B", "C", "S", "I", "F" -> "return"
    else -> "return-object"
}

/** Marks a Runna feature as installed for the native settings page. */
internal fun markRunnaStatus(key: String) {
    val status = mutableClassDefByOrNull(RUNNA_STATUS)
        ?: throw PatchException("Runna settings status class is missing — the extension payload did not merge")
    val clinit = status.methods.singleOrNull {
        it.name == "<clinit>" && it.parameterTypes.isEmpty() && it.returnType == "V"
    } ?: throw PatchException("Runna settings status <clinit> is missing")

    // Insert BEFORE the trailing return-void: appending after it leaves the stamp
    // unreachable (the switch then reports not-installed and greys out).
    val instructions = clinit.implementation!!.instructions
    val insertAt = instructions.indexOfLast { it.opcode == com.android.tools.smali.dexlib2.Opcode.RETURN_VOID }
    if (insertAt < 0) throw PatchException("Runna settings status <clinit> has no return — unexpected shape")
    clinit.addInstructions(
        insertAt,
        """
        const-string v0, "$key"
        invoke-static { v0 }, $RUNNA_STATUS->enable(Ljava/lang/String;)V
        """.trimIndent(),
    )
}

/** Looks up a bridge method strictly; used by the gate patches. */
internal fun MutableClass.bridgeMethod(
    methodName: String,
    parameterTypes: List<String>,
): MutableMethod =
    methods.singleOrNull {
        it.name == methodName && it.parameterTypes == parameterTypes
    } ?: throw PatchException(
        "$methodName(${parameterTypes.size} params) moved — re-audit the bridge.",
    )

/** The Promise parameter register of an instance method: p0=this, so pN, N=params. */
internal fun promiseRegister(parameterTypes: List<String>): String = "p${parameterTypes.size}"

/** Dex register slots a parameter list occupies (wide J/D take two). */
internal fun registerSlots(parameterTypes: List<String>): Int =
    parameterTypes.sumOf { if (it == "J" || it == "D") 2 else 1 }
