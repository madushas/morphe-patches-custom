package app.template.extension.phaseai.claude;

import android.content.Context;

import app.template.extension.phaseai.PhaseAiDiagnostics;
import app.template.extension.phaseai.PhaseAiRuntime;
import app.template.extension.phaseai.PhaseAiSettings;
import app.template.extension.phaseai.accounts.AccountSession;
import app.template.extension.phaseai.accounts.AccountStore;
import app.template.extension.phaseai.accounts.AccountSwitcher;
import app.template.extension.phaseai.accounts.KeystoreSessionCipher;
import app.template.extension.phaseai.accounts.PendingStore;

import java.io.File;

/** Claude multi-account wiring over app_prefs + user_cookies_* session state. */
public final class ClaudeAccounts {
    public static final String NAMESPACE = "claude";
    private static final String STORE_ROOT = "phase_ai_accounts";

    private ClaudeAccounts() {}

    public static AccountSwitcher switcher(Context context) {
        Context app = context.getApplicationContext();
        if (app == null) app = context;
        File directory = new File(new File(app.getNoBackupFilesDir(), STORE_ROOT), NAMESPACE);
        return new AccountSwitcher(
                new ClaudeAccountHost(app),
                new AccountStore(directory, new KeystoreSessionCipher(NAMESPACE)),
                new PendingStore(directory));
    }

    static boolean active() {
        try {
            return ClaudeSettingsStatus.accountSwitcher()
                    && PhaseAiSettings.effectiveBoolean(PhaseAiSettings.ACCOUNT_SWITCHING, true);
        } catch (Throwable failure) {
            return false;
        }
    }

    /** Called from ClaudeApplication.onCreate before the host reads its account/session state. */
    public static void onAppStart(Context context) {
        if (!active()) {
            PhaseAiDiagnostics.suppressed(PhaseAiDiagnostics.Counter.ACCOUNTS);
            return;
        }
        try {
            PhaseAiDiagnostics.invoked(PhaseAiDiagnostics.Counter.ACCOUNTS);
            switcher(context).onAppStart();
        } catch (Throwable failure) {
            PhaseAiDiagnostics.error(PhaseAiDiagnostics.Counter.ACCOUNTS);
        }
    }

    /** Called after Claude records a newly selected/logged-in account id (C0). */
    public static void onAccountSelected(String accountId) {
        if (!active()) {
            PhaseAiDiagnostics.suppressed(PhaseAiDiagnostics.Counter.ACCOUNTS);
            return;
        }
        if (!AccountSession.isValidId(accountId)) return;
        try {
            Context context = PhaseAiRuntime.applicationContext();
            if (context == null) return;
            Context app = context.getApplicationContext();
            if (app == null) app = context;
            AccountSession account = new ClaudeAccountHost(app).captureAccount(accountId);
            if (account == null) return;
            PhaseAiDiagnostics.invoked(PhaseAiDiagnostics.Counter.ACCOUNTS);
            switcher(app).capture(account);
        } catch (Throwable failure) {
            PhaseAiDiagnostics.error(PhaseAiDiagnostics.Counter.ACCOUNTS);
        }
    }

    /** Called on main-activity creation to keep a fresh login snapshot after UI transitions. */
    public static void onMainActivityCreate() {
        if (!active()) return;
        try {
            Context context = PhaseAiRuntime.applicationContext();
            if (context == null) return;
            AccountSwitcher switcher = switcher(context);
            if (switcher.current() != null) switcher.captureCurrent();
        } catch (Throwable failure) {
            PhaseAiDiagnostics.error(PhaseAiDiagnostics.Counter.ACCOUNTS);
        }
    }
}
