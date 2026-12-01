package app.template.patches.mydialog.security

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.template.patches.shared.indexOfFirstInstruction

/*
 * Security anchors for both native layouts.
 *
 * 18.6.5: the checks live in MainActivity (R8-short A1/B1/Z1/a2/c2 methods) with
 * aggregates in SecurityManager / SecurityValidator, and OkHttp pins in
 * CustomCertificatePinner.
 *
 * 18.7.0: all of that collapsed into ONE lambda — `a/bs0.run()` case 1, started
 * from MainActivity.onResume — which runs the probes (taint class, su/Magisk/
 * frida paths, debugger, dev-options), shows the warning dialog and finishes the
 * app. SecurityManager still exists but has zero callers (dead code); the
 * aggregates are neutered anyway so no future caller can resurrect them.
 * CustomCertificatePinner is gone; OkHttp pinning now happens inside
 * RNSslPinningModule.fetch (assets-cert TrustManager), disabled by forcing the
 * request map's `disableAllSecurity` branch — see findSslPinningBranch().
 */

// ── 18.6.5 ────────────────────────────────────────────────────────────────────

val MainActivityKillA1 = Fingerprint(
    definingClass = "Lnet/omobio/dialogsc/MainActivity;",
    name = "A1",
    returnType = "V",
    parameters = listOf("I"),
)

val MainActivityKillB1 = Fingerprint(
    definingClass = "Lnet/omobio/dialogsc/MainActivity;",
    name = "B1",
    returnType = "V",
    parameters = listOf("I", "Z"),
)

val MainActivitySecurityThreadZ1 = Fingerprint(
    definingClass = "Lnet/omobio/dialogsc/MainActivity;",
    name = "Z1",
    returnType = "V",
    parameters = emptyList(),
)

val MainActivitySecurityThreadA2 = Fingerprint(
    definingClass = "Lnet/omobio/dialogsc/MainActivity;",
    name = "a2",
    returnType = "V",
    parameters = listOf("Z"),
)

val MainActivityContinuousMonitorC2 = Fingerprint(
    definingClass = "Lnet/omobio/dialogsc/MainActivity;",
    name = "c2",
    returnType = "V",
    parameters = emptyList(),
)

val ComprehensiveSecurityCheck = Fingerprint(
    definingClass = "Lnet/omobio/dialogsc/security/SecurityManager;",
    name = "performComprehensiveSecurityCheck",
    returnType = "Z",
    parameters = listOf("Landroid/content/Context;"),
)

val VerifyAppSignature = Fingerprint(
    definingClass = "Lnet/omobio/dialogsc/security/SecurityManager;",
    name = "verifyAppSignature",
    returnType = "Z",
    parameters = listOf("Landroid/content/Context;"),
)

val IsSslPinningBypassed = Fingerprint(
    definingClass = "Lnet/omobio/dialogsc/security/SecurityManager;",
    name = "isSSLPinningBypassed",
    returnType = "Z",
    parameters = emptyList(),
)

val SecurityValidatorIsSecure = Fingerprint(
    definingClass = "Lnet/omobio/dialogsc/security/SecurityValidator;",
    name = "isSecure",
    returnType = "Z",
    parameters = listOf("Landroid/content/Context;"),
)

val CertificatePinCheck = Fingerprint(
    definingClass = "Lnet/omobio/dialogsc/security/CustomCertificatePinner;",
    name = "d",
    returnType = "V",
    parameters = listOf("[Ljava/security/cert/X509Certificate;"),
)

// ── 18.7.0 ────────────────────────────────────────────────────────────────────

/** The security thread's entry into the checks — start of the case-1 block. */
internal const val SECURITY_THREAD_CLASS = "La/bs0;"
internal const val SECURITY_THREAD_METHOD = "run"
internal const val SECURITY_PROBE_INVOKE =
    "Lnet/omobio/dialogsc/MainActivity;->s()Z"

/** The two OkHttp pinning decisions inside RNSslPinningModule.fetch (18.7.0). */
internal val SSL_HAS_KEY =
    "Lcom/facebook/react/bridge/ReadableMap;->hasKey(Ljava/lang/String;)Z"
internal val SSL_GET_BOOL =
    "Lcom/facebook/react/bridge/ReadableMap;->getBoolean(Ljava/lang/String;)Z"
internal const val SSL_FETCH_CLASS = "Lcom/toyberman/RNSslPinningModule;"
internal const val SSL_FETCH_METHOD = "fetch"

/**
 * Index of the first instruction of the 18.7.0 security-check block inside
 * `a/bs0.run()`: the packed-switch case-1 block opens with a super call and a
 * check-cast, then immediately probes `MainActivity.s()`. Inserting a
 * `return-void` at the probe index kills the checks, the warning dialog and the
 * `finish()` in one instruction, without touching the other `bs0` cases (one of
 * them is an ad beacon — handled by the trackers patches, not here).
 */
internal fun BytecodePatchContext.findSecurityThreadInsertIndex(): Pair<MutableMethod, Int> {
    val cls = mutableClassDefBy(SECURITY_THREAD_CLASS)
    val run = cls.methods.firstOrNull {
        it.name == SECURITY_THREAD_METHOD && it.parameterTypes.isEmpty()
    } ?: throw PatchException("MyDialog 18.7.0: a/bs0.run() not found")
    val idx = run.indexOfFirstInstruction {
        (this as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)
            ?.reference.let { it as? com.android.tools.smali.dexlib2.iface.reference.MethodReference }
            ?.let { "${it.definingClass}->${it.name}(${it.parameterTypes.joinToString("")})${it.returnType}" } == SECURITY_PROBE_INVOKE
    }
    if (idx < 0) throw PatchException("MyDialog 18.7.0: security probe ($SECURITY_PROBE_INVOKE) not found in a/bs0.run()")
    return run to idx
}

/**
 * Indexes of the two branch decisions that route `RNSslPinningModule.fetch`
 * into the pinned-client path (18.7.0): the `move-result` after the first
 * `hasKey` and the one after the first `getBoolean`. Forcing both to true walks
 * every request into the SDK's own `disableAllSecurity` branch — an unpinned
 * client with normal system validation. The JS always sends the key, so the
 * forced `getBoolean` never hits the missing-key throw.
 */
internal fun findSslPinningBranch(m: MutableMethod): Pair<Int, Int> {
    val hasKey = m.indexOfFirstInstruction {
        (this as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)
            ?.reference.let { it as? com.android.tools.smali.dexlib2.iface.reference.MethodReference }
            ?.let { "${it.definingClass}->${it.name}(${it.parameterTypes.joinToString("")})${it.returnType}" } == SSL_HAS_KEY
    }
    if (hasKey < 0) throw PatchException("MyDialog 18.7.0: fetch hasKey anchor not found")
    val getBool = m.indexOfFirstInstruction(hasKey) {
        (this as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)
            ?.reference.let { it as? com.android.tools.smali.dexlib2.iface.reference.MethodReference }
            ?.let { "${it.definingClass}->${it.name}(${it.parameterTypes.joinToString("")})${it.returnType}" } == SSL_GET_BOOL
    }
    if (getBool < 0) throw PatchException("MyDialog 18.7.0: fetch getBoolean anchor not found")
    return hasKey to getBool
}
