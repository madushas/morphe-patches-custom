package app.template.patches.mydialog.power

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod

/*
 * Response-body anchors for the hidden-flags patch, for both native layouts.
 *
 * The flags (showO2A/showO2AShop/showO2ABuy/showUber/showDeleteAccount) arrive in
 * every API response body; the JS reads them from the `bodyString` the okhttp
 * callback hands it. The patch chains String.replace over that body before the
 * callback publishes it.
 *
 * 18.6.5: the okhttp callback is the anonymous `RNSslPinningModule$2.c(WritableMap,
 * String)`; the body String is v0 right after its UTF-8 constructor.
 *
 * 18.7.0: the callback moved to the named class `a/b51.onResponse(Call, Response)`;
 * same shape — v0 is the UTF-8 body String, published later as putString
 * ("bodyString", v0). Scratch registers v3/v4 are both unwritten at the insert
 * point; p1 (the byte[]) is left untouched (the Base64 path re-reads it later —
 * clobbering it was a VerifyError in the first build).
 */

internal val HIDDEN_FLAGS = listOf(
    "showO2A", "showO2AShop", "showO2ABuy", "showUber", "showDeleteAccount",
)

/** 18.6.5: anonymous okhttp callback with the (map, body-string) parameters. */
val RnSslPinningCallbackLegacy = Fingerprint(
    definingClass = "Lcom/toyberman/RNSslPinningModule\$2;",
    name = "c",
    returnType = "V",
    parameters = listOf(
        "Lcom/facebook/react/bridge/WritableMap;",
        "Ljava/lang/String;",
    ),
)

/** The UTF-8 body-string constructor both callbacks share. */
internal const val UTF8_CTOR_REF =
    "Ljava/lang/String;-><init>([BLjava/lang/String;)V"

/**
 * The 18.7.0 okhttp callback (`a/b51.onResponse`). Located by its shape rather
 * than its name: implements okhttp3.Callback and holds the UTF-8 String ctor.
 */
internal fun BytecodePatchContext.findRnSslCallback187(): MutableMethod {
    val utf8 = UTF8_CTOR_REF
    val holder = classDefByOrNull { def ->
        def.interfaces.contains("Lokhttp3/Callback;") &&
            def.methods.any { m ->
                (m.implementation?.instructions ?: emptyList()).any { ins ->
                    (ins as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)
                        ?.reference.let { it as? com.android.tools.smali.dexlib2.iface.reference.MethodReference }
                        ?.let { "${it.definingClass}->${it.name}(${it.parameterTypes.joinToString("")})${it.returnType}" } == utf8
                }
            }
    } ?: throw PatchException("MyDialog 18.7.0: okhttp body callback (okhttp3.Callback + UTF-8 String ctor) not found")
    return mutableClassDefBy(holder).methods.first { it.name == "onResponse" }
}
