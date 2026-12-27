package app.template.patches.claude

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.patch
import app.template.patches.shared.Constants.CLAUDE_COMPATIBILITY
import app.template.patches.shared.enablePhaseAiStatus
import com.android.tools.smali.dexlib2.Opcode

private const val CLAUDE_ACCOUNTS =
    "Lapp/template/extension/phaseai/claude/ClaudeAccounts;"

internal val claudeApplicationOnCreate = Fingerprint(
    definingClass = "Lcom/anthropic/claude/application/ClaudeApplication;",
    name = "onCreate",
    returnType = "V",
    parameters = emptyList(),
)

/** Stores the active account UUID after app_prefs app_last_account_id is committed. */
internal val claudeAccountSelection = Fingerprint(
    definingClass = "Lg78/b8;",
    name = "C0",
    returnType = "V",
    parameters = listOf("Ljava/lang/String;"),
)

/**
 * Encrypted local snapshots of Claude's active account UUID and its per-account
 * session cookie jars. App start applies a pending add/switch before Claude reads
 * app_prefs; a fresh account selection (login) is captured into the store; main
 * activity creation refreshes the snapshot after UI transitions. Account profile
 * SharedPreferences and local chats/databases are never touched.
 */
@Suppress("unused")
val claudeAccountsPatch = patch(
    name = "Multi-account switching",
    description = "Saves encrypted local snapshots of signed-in Claude accounts in Morphe " +
        "settings so another account can be added by signing in, and saved accounts can be " +
        "switched without logging out of each. Add/switch restarts the app. Snapshots cover " +
        "the active account id and session cookies and use AndroidKeyStore AES-GCM; chats and " +
        "other local data are left untouched and removing a saved account does not delete the " +
        "server account.",
    default = true,
) {
    category("Accounts")
    compatibleWith(CLAUDE_COMPATIBILITY)
    extendWith("extensions/extension.mpe")

    execute {
        enablePhaseAiStatus(
            "Lapp/template/extension/phaseai/claude/ClaudeSettingsStatus;",
            "accountSwitcher",
        )

        claudeApplicationOnCreate.method.addInstructions(
            0,
            "invoke-static {p0}, $CLAUDE_ACCOUNTS->onAppStart(Landroid/content/Context;)V",
        )
        claudeMainActivityOnCreate.method.addInstructions(
            0,
            "invoke-static {}, $CLAUDE_ACCOUNTS->onMainActivityCreate()V",
        )

        val selection = claudeAccountSelection.match()
        val instructions = selection.method.implementation?.instructions
            ?: throw PatchException("Claude account selection method has no body")
        val returnIndex = instructions.count() - 1
        if (returnIndex < 0 || instructions.elementAt(returnIndex).opcode != Opcode.RETURN_VOID) {
            throw PatchException("Claude account selection return not found")
        }
        selection.method.addInstructions(
            returnIndex,
            "invoke-static {p1}, $CLAUDE_ACCOUNTS->onAccountSelected(Ljava/lang/String;)V",
        )
        // Idempotent with the Morphe settings patch: guarantees the runtime provider and
        // settings activity exist even when only this patch is selected.
        document("AndroidManifest.xml").use(::applyClaudeSettingsManifest)
    }
}
