package app.template.patches.claude

import app.morphe.patcher.Fingerprint

internal const val CLAUDE_HOOKS = "Lapp/template/extension/phaseai/claude/ClaudeHooks;"

internal val claudeMainActivityOnCreate = Fingerprint(
    definingClass = "Lcom/anthropic/claude/mainactivity/MainActivity;",
    name = "onCreate",
    returnType = "V",
    parameters = listOf("Landroid/os/Bundle;"),
)

/** Compose route host that renders each navigation destination; the object parameter is the destination. */
internal val claudeSettingsDestinationRenderer = Fingerprint(
    definingClass = "Ll35/b1;",
    name = "B",
    returnType = "V",
    parameters = listOf("Ll35/bf;", "Ljava/lang/Object;", "Li1/p;", "I"),
)

internal val claudeSentryInitializer = Fingerprint(
    definingClass = "Lj56/c4;",
    name = "B",
    returnType = "V",
    parameters = listOf(
        "Landroid/content/Context;",
        "Lj56/cl;",
        "Lj56/cm;",
        "Lj56/bx;",
        "Ljava/util/Map;",
        "Z",
    ),
)

internal val claudeDatadogInitializer = Fingerprint(
    definingClass = "Lh00/c;",
    name = "V",
    returnType = "V",
    parameters = listOf(
        "Ljava/lang/String;",
        "Ljava/lang/String;",
        "Ljava/lang/String;",
        "Lh00/bq;",
    ),
)

internal val claudeEventFlushWorkerDoWork = Fingerprint(
    definingClass = "Lcom/anthropic/claude/observability/EventFlushWorker;",
    name = "H",
    returnType = "Ljava/lang/Object;",
    parameters = listOf("Lq37/f;"),
)

internal fun matchesClaudeCredentialFramework(
    classType: String,
    methodName: String,
    returnType: String,
    parameters: List<String>,
): Boolean = classType == "Lr7/t;" && methodName == "onGetCredential" &&
    returnType == "V" && parameters == CLAUDE_CREDENTIAL_PROVIDER_PARAMS

internal fun matchesClaudeCredentialPlayServices(
    classType: String,
    methodName: String,
    returnType: String,
    parameters: List<String>,
): Boolean =
    classType == "Landroidx/credentials/playservices/CredentialProviderPlayServicesImpl;" &&
        methodName == "onGetCredential" && returnType == "V" &&
        parameters == CLAUDE_CREDENTIAL_PROVIDER_PARAMS

internal val CLAUDE_CREDENTIAL_PROVIDER_PARAMS = listOf(
    "Landroid/content/Context;",
    "Lr7/w;",
    "Landroid/os/CancellationSignal;",
    "Ljava/util/concurrent/Executor;",
    "Lr7/m;",
)

internal val claudeFrameworkCredentialGet = Fingerprint(
    custom = { method, classDef ->
        matchesClaudeCredentialFramework(
            classDef.type,
            method.name,
            method.returnType,
            method.parameterTypes.map { it.toString() },
        )
    },
)

internal val claudePlayServicesCredentialGet = Fingerprint(
    custom = { method, classDef ->
        matchesClaudeCredentialPlayServices(
            classDef.type,
            method.name,
            method.returnType,
            method.parameterTypes.map { it.toString() },
        )
    },
)
