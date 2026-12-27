package app.template.patches.claude

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.template.patches.shared.Constants.CLAUDE_COMPATIBILITY
import app.template.patches.shared.getFreeRegisterProvider
import app.template.patches.shared.gms.gmsCorePatch
import org.w3c.dom.Document
import org.w3c.dom.Element

internal const val CLAUDE_GOOGLE_SIGN_IN_ACTIVITY =
    "app.template.extension.phaseai.claude.ClaudeGoogleSignInActivity"

/**
 * Routes Claude's Google ID-token Credential Manager requests to the installed MicroG
 * account authenticator on both the Android 14+ framework provider and the Play Services
 * provider. Claude does not bundle classic GoogleSignInOptions, so the adapter asks the
 * user to pick a MicroG account and requests the ID token through AccountManager's
 * audience token type. Non-Google credential requests keep the stock path.
 */
@Suppress("unused")
val claudeGoogleSignInPatch = patch(
    name = "Google Sign-In support",
    description = "Routes Claude's Credential Manager Google ID-token flow (framework and Play " +
        "Services providers) through the installed MicroG account authenticator via " +
        "AccountManager, with original-certificate metadata, package visibility and account " +
        "permissions after re-signing. Non-Google credential requests and email magic-link " +
        "sign-in stay stock; Google and Claude server-side account checks still apply.",
    default = true,
) {
    category("Authentication")
    compatibleWith(CLAUDE_COMPATIBILITY)
    dependsOn(gmsCorePatch)
    extendWith("extensions/extension.mpe")

    execute {
        claudeFrameworkCredentialGet.method.instrumentClaudeNativeSignIn()
        claudePlayServicesCredentialGet.method.instrumentClaudeNativeSignIn()
        document("AndroidManifest.xml").use(::applyClaudeSignInManifest)
    }
}

/**
 * p0=this, p1=Context, p2=GetCredentialRequest, p3=CancellationSignal, p4=Executor, p5=callback.
 * The hook returns true only for a Google ID-token request that it launched natively.
 */
internal fun MutableMethod.instrumentClaudeNativeSignIn() {
    val resultRegister = runCatching {
        getFreeRegisterProvider(0, 1).getFreeRegister()
    }.getOrNull() ?: return
    addInstructions(
        0,
        """
        invoke-static/range {p1 .. p5}, $CLAUDE_HOOKS->handleGoogleSignIn(Landroid/content/Context;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Z
        move-result v$resultRegister
        if-eqz v$resultRegister, :morphe_claude_google_stock
        return-void
        :morphe_claude_google_stock
        """.trimIndent(),
    )
}

internal fun applyClaudeSignInManifest(document: Document) {
    val application = document.getElementsByTagName("application").item(0) as? Element ?: return
    val exists = (0 until document.getElementsByTagName("activity").length)
        .map { document.getElementsByTagName("activity").item(it) }
        .any { it is Element && it.getAttribute("android:name") == CLAUDE_GOOGLE_SIGN_IN_ACTIVITY }
    if (exists) return
    val activity = document.createElement("activity")
    activity.setAttribute("android:name", CLAUDE_GOOGLE_SIGN_IN_ACTIVITY)
    activity.setAttribute("android:exported", "false")
    activity.setAttribute("android:excludeFromRecents", "true")
    activity.setAttribute("android:theme", "@android:style/Theme.Translucent.NoTitleBar")
    application.appendChild(activity)
}
