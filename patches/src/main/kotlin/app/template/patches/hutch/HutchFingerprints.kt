package app.template.patches.hutch

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod

/**
 * A Hutch anchor, kept as plain data so it can be audited and pinned by a test.
 *
 * Hutch's app classes are R8-shrunk, so the class names are the fragile part and
 * the behaviour (descriptor, return type) is the stable part. Recording both next
 * to a human-readable label means a drift can be reported as
 * "anchor LI4/c;->c()Z not found — re-audit" instead of a bare dex lookup.
 *
 * IMPORTANT: jadx deobfuscates the R8-shortened survivors (`LI4/c;` renders as
 * `AbstractC2621c`). The classes here are the **real on-disk dex names**, verified
 * with apktool + grep over the decoded smali — do not copy jadx's names.
 */
data class HutchAnchor(
    /** Human-readable name used in re-audit messages. */
    val label: String,
    /** The real on-disk dex type descriptor, e.g. `LI4/c;`. */
    val definingClass: String,
    val name: String,
    val returnType: String,
    val parameters: List<String> = emptyList(),
) {
    fun toFingerprint() = Fingerprint(
        definingClass = definingClass,
        name = name,
        returnType = returnType,
        parameters = parameters,
    )
}

// ---------------------------------------------------------------------------
// Anchors verified against the 5.0.0 fixture
// (Hutch-App_5.0.0_apkcube.apks, base.apk: versionName 5.0.0, versionCode
// 400520001). 4.4.1's anchors and what drifted are recorded in docs/hutch.md.
// ---------------------------------------------------------------------------

private val IS_JAIL_BROKEN = HutchAnchor(
    label = "isJailBroken probe",
    // 4.4.1 was `Lj4/c;`.
    definingClass = "LI4/c;",
    name = "c",
    returnType = "Z",
)

private val ROOTED_DETECTION_METHODS = HutchAnchor(
    label = "rootedDetectionMethods",
    definingClass = "LI4/c;",
    name = "b",
    returnType = "Ljava/util/Map;",
)

private val HOOK_DETECTED = HutchAnchor(
    label = "hookDetected probe",
    // 4.4.1 was `Lh4/a;`.
    definingClass = "LG4/a;",
    name = "c",
    returnType = "Z",
    parameters = listOf("Landroid/content/Context;"),
)

private val CAN_MOCK_LOCATION = HutchAnchor(
    label = "canMockLocation probe",
    // 4.4.1 was `Li4/a;`.
    definingClass = "LH4/a;",
    name = "a",
    returnType = "Z",
    parameters = listOf("Landroid/content/Context;"),
)

private val ON_EXTERNAL_STORAGE = HutchAnchor(
    label = "isOnExternalStorage probe",
    // 4.4.1 was `Lg4/a;`.
    definingClass = "LF4/a;",
    name = "a",
    returnType = "Z",
    parameters = listOf("Landroid/content/Context;"),
)

private val ADB_ENABLED = HutchAnchor(
    label = "AdbEnabled probe",
    // 4.4.1 was `Lf4/a;`.
    definingClass = "LE4/a;",
    name = "a",
    returnType = "Z",
    parameters = listOf("Landroid/content/Context;"),
)

private val IS_DEBUGGED_MODE = HutchAnchor(
    label = "async isDebuggedMode probe",
    definingClass = "Lcom/gantix/JailMonkey/JailMonkeyModule;",
    name = "isDebuggedMode",
    returnType = "V",
    parameters = listOf("Lcom/facebook/react/bridge/Promise;"),
)

private val IS_DEVELOPMENT_SETTINGS_MODE = HutchAnchor(
    label = "async isDevelopmentSettingsMode probe",
    definingClass = "Lcom/gantix/JailMonkey/JailMonkeyModule;",
    name = "isDevelopmentSettingsMode",
    returnType = "V",
    parameters = listOf("Lcom/facebook/react/bridge/Promise;"),
)

private val IS_EMULATOR_SYNC = HutchAnchor(
    label = "isEmulatorSync probe",
    definingClass = "Lcom/learnium/RNDeviceInfo/RNDeviceModule;",
    name = "isEmulatorSync",
    returnType = "Z",
)

private val SSL_PINNING_INITIALIZER = HutchAnchor(
    label = "ssl public key pinning initializer",
    // 4.4.1 pinned through react-native-ssl-pinning's `LB7/a;->e` builder.
    // 5.0.0 swapped the whole module for react-native-ssl-public-key-pinning.
    definingClass = "Lcom/sslpublickeypinning/SslPublicKeyPinningModule;",
    name = "initializeCertificatePinner",
    returnType = "V",
    parameters = listOf("Lcom/facebook/react/bridge/ReadableMap;"),
)

/** Every anchor this patch set resolves, for the fail-closed audit. */
internal val HUTCH_ANCHORS: List<HutchAnchor> = listOf(
    IS_JAIL_BROKEN,
    ROOTED_DETECTION_METHODS,
    HOOK_DETECTED,
    CAN_MOCK_LOCATION,
    ON_EXTERNAL_STORAGE,
    ADB_ENABLED,
    IS_DEBUGGED_MODE,
    IS_DEVELOPMENT_SETTINGS_MODE,
    IS_EMULATOR_SYNC,
    SSL_PINNING_INITIALIZER,
)

// --- jail-monkey (com.gantix.JailMonkey) — the device-integrity engine ---------
// Its `getConstants()` folds the synchronous probes into the RN module's constant
// map; the JS gate (`checkDeviceSecurityStatus`) reads them as plain properties.
//
// 5.0.0 re-shrank the R8 survivor packages: the 4.4.1 classes `j4`, `i4`, `h4`,
// `g4`, `f4` became `I4`, `H4`, `G4`, `F4`, `E4` (upper-case), and the jail-monkey
// implementation moved from `j4/c` to `I4/c`. The method names, descriptors and
// the constant-map keys (`isJailBroken`, `rootedDetectionMethods`, `hookDetected`,
// `canMockLocation`, `isOnExternalStorage`, `AdbEnabled`) are unchanged.

/** `I4.c.c()Z` — isJailBroken: RootBeer native + su/Magisk binary/path probes. */
val JailMonkeyIsJailBroken = IS_JAIL_BROKEN.toFingerprint()

/** `I4.c.b()Ljava/util/Map;` — rootedDetectionMethods: per-probe result map. */
val JailMonkeyRootedDetectionMethods = ROOTED_DETECTION_METHODS.toFingerprint()

/** `G4.a.c(Context)Z` — hookDetected: Frida / Xposed / Cydia / substrate probes. */
val JailMonkeyHookDetected = HOOK_DETECTED.toFingerprint()

/** `H4.a.a(Context)Z` — canMockLocation: mock-location provider probe. */
val JailMonkeyCanMockLocation = CAN_MOCK_LOCATION.toFingerprint()

/** `F4.a.a(Context)Z` — isOnExternalStorage: app dir on removable storage. */
val JailMonkeyOnExternalStorage = ON_EXTERNAL_STORAGE.toFingerprint()

/** `E4.a.a(Context)Z` — AdbEnabled: USB-debugging / development-settings probe. */
val JailMonkeyAdbEnabled = ADB_ENABLED.toFingerprint()

/**
 * JailMonkeyModule.isDebuggedMode(Promise)V — async debugger probe. Must RESOLVE
 * the promise (returning void without resolving would hang the JS `await`).
 */
val JailMonkeyIsDebuggedMode = IS_DEBUGGED_MODE.toFingerprint()

/** JailMonkeyModule.isDevelopmentSettingsMode(Promise)V — async dev-options probe. */
val JailMonkeyIsDevelopmentSettingsMode = IS_DEVELOPMENT_SETTINGS_MODE.toFingerprint()

// --- react-native-device-info — the emulator probe used by the same JS gate ----

/** RNDeviceModule.isEmulatorSync()Z — Build.FINGERPRINT/MODEL/… emulator heuristic. */
val DeviceInfoIsEmulatorSync = IS_EMULATOR_SYNC.toFingerprint()

// --- react-native-ssl-public-key-pinning — the OkHttp CertificatePinner -------
// 4.4.1 used `react-native-ssl-pinning` and its obfuscated pinned-client builder
// (`LB7/a;->e`). 5.0.0 replaced the whole module with
// `react-native-ssl-public-key-pinning`, whose pinner is built by
// `initializeCertificatePinner` and stored in the module's static
// `certificatePinner` field; nulling that field turns pinning off (this is also
// what the module's own `disable(Promise)` React method does).

/**
 * SslPublicKeyPinningModule.initializeCertificatePinner(ReadableMap)V — builds
 * the OkHttp `CertificatePinner` from the JS `publicKeyHashes` config.
 *
 * No-opping this leaves `certificatePinner` null, so the custom client builder
 * installed on `NetworkingModule` applies neither the `CertificatePinner` nor the
 * pinning-failure interceptor, and RN's default (unpinned) client is used.
 */
val SslPinningCertificateInitializer = SSL_PINNING_INITIALIZER.toFingerprint()

/**
 * Resolve a Hutch anchor to exactly one method, or **fail closed** with a message
 * that names the class and method so the next re-audit starts from the right
 * file instead of from the dex.
 *
 * [anchor] is the same datum the Fingerprint was built from, so the message can
 * quote `LI4/c;->c()Z` without reaching into `app.morphe.patcher.Fingerprint`,
 * whose `definingClass`/`name` are internal to Morphe.
 *
 * Zero matches means the class was renamed/removed (an R8 re-shrink — the most
 * likely drift) or the library was swapped; more than one match means the anchor
 * is now ambiguous and must not be patched blindly.
 */
fun Fingerprint.resolveHutchMethod(anchor: HutchAnchor): MutableMethod {
    val signature = "${anchor.definingClass}->${anchor.name}"
    val matches = matchAllOrNull()
    if (matches.isNullOrEmpty()) {
        throw PatchException(
            "Hutch ${anchor.label}: anchor $signature not found in the dex — re-audit " +
                "HutchFingerprints.kt against the current release (see docs/hutch.md).",
        )
    }
    if (matches.size > 1) {
        throw PatchException(
            "Hutch ${anchor.label}: anchor $signature matched ${matches.size} methods — " +
                "re-audit HutchFingerprints.kt, the anchor is ambiguous.",
        )
    }
    return matches.single().method
}

/**
 * Look up the anchor datum behind one of the public Fingerprints, so the patches
 * can pass it to [resolveHutchMethod] for a named, fail-closed error message.
 */
fun hutchAnchor(label: String): HutchAnchor =
    HUTCH_ANCHORS.single { it.label == label }