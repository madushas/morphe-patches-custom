package app.template.extension.phaseai.claude;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.accounts.AccountManagerCallback;
import android.accounts.AccountManagerFuture;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.util.Log;

import app.template.extension.extension.GmsCoreSupportPatch;
import app.template.extension.phaseai.shared.GoogleAccountBridge;

import java.util.ArrayList;
import java.util.List;

/**
 * Bridges Claude's Credential Manager Google ID-token request to MicroG's account
 * authenticator. MicroG's classic GoogleSignInOptions API is not bundled in Claude's
 * APK, so this activity asks the user to pick a MicroG account and requests the ID
 * token with AccountManager's standard audience token type.
 */
public class ClaudeGoogleSignInActivity extends Activity {
    private static final String TAG = "MorpheClaudeAuth";
    private static final int REQUEST_ACCOUNT_UI = 41025;
    private static final int MAX_ACCOUNT_UI_RETRIES = 2;
    private static final String MICROG_ACCOUNT_TYPE = "app.morphe";
    private static final String GOOGLE_ACCOUNT_TYPE = "com.google";
    private static final String ACCOUNT_PROVIDER_METHOD = "get_accounts";
    private static final String ACCOUNT_PROVIDER_ACCOUNTS_KEY = "accounts";

    private Account pendingAccount;
    private String pendingClientId;
    private int accountUiRetries;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        pendingClientId = ClaudeHooks.readPendingClientId();
        if (pendingClientId == null || pendingClientId.isEmpty()) {
            ClaudeHooks.deliverNativeSignInResult(RESULT_CANCELED, null,
                    "Google sign-in is unavailable: missing server client id");
            finish();
            return;
        }
        List<Account> accounts = resolveAccounts();
        if (accounts.isEmpty()) {
            ClaudeHooks.deliverNativeSignInResult(RESULT_CANCELED, null,
                    "No Google account found in MicroG");
            finish();
            return;
        }
        String[] labels = new String[accounts.size()];
        for (int i = 0; i < accounts.size(); i++) labels[i] = accounts.get(i).name;
        new AlertDialog.Builder(this)
                .setTitle("Choose an account")
                .setItems(labels, (dialog, which) -> requestIdToken(accounts.get(which)))
                .setOnCancelListener(dialog -> cancel())
                .show();
    }

    private List<Account> resolveAccounts() {
        List<Account> accounts = new ArrayList<>();
        for (Account account : queryMicrogProvider(MICROG_ACCOUNT_TYPE)) accounts.add(account);
        if (accounts.isEmpty()) {
            try {
                Account[] found = AccountManager.get(this).getAccountsByType(MICROG_ACCOUNT_TYPE);
                if (found != null) for (Account account : found) accounts.add(account);
            } catch (Throwable ignored) {
                // Fall through to the stock Google account type.
            }
        }
        if (accounts.isEmpty()) {
            for (Account account : queryMicrogProvider(GOOGLE_ACCOUNT_TYPE)) accounts.add(account);
        }
        if (accounts.isEmpty()) {
            try {
                Account[] found = AccountManager.get(this).getAccountsByType(GOOGLE_ACCOUNT_TYPE);
                if (found != null) for (Account account : found) accounts.add(account);
            } catch (Throwable ignored) {
                // No visible accounts.
            }
        }
        return accounts;
    }

    private List<Account> queryMicrogProvider(String accountType) {
        List<Account> accounts = new ArrayList<>();
        try {
            String authority = GmsCoreSupportPatch.getGmsCorePackageName() + ".auth.accounts";
            Bundle result = getContentResolver().call(
                    Uri.parse("content://" + authority),
                    ACCOUNT_PROVIDER_METHOD,
                    accountType,
                    null);
            if (result == null) return accounts;
            Parcelable[] values = result.getParcelableArray(ACCOUNT_PROVIDER_ACCOUNTS_KEY);
            if (values == null) return accounts;
            for (Parcelable value : values) {
                if (value instanceof Account) accounts.add((Account) value);
            }
        } catch (Throwable ignored) {
            // Provider missing or permission denied: AccountManager is the fallback.
        }
        return accounts;
    }

    private void requestIdToken(Account account) {
        pendingAccount = account;
        String clientId = pendingClientId;
        if (clientId == null || clientId.isEmpty()) {
            fail("Google sign-in is unavailable: missing server client id");
            return;
        }
        String authTokenType = "audience:server:client_id:" + clientId;
        AccountManager.get(this).getAuthToken(
                account,
                authTokenType,
                null,
                true,
                new AccountManagerCallback<Bundle>() {
                    @Override public void run(AccountManagerFuture<Bundle> future) {
                        handleAuthTokenResult(future);
                    }
                },
                new Handler(Looper.getMainLooper()));
    }

    private void handleAuthTokenResult(AccountManagerFuture<Bundle> future) {
        try {
            Bundle result = future.getResult();
            if (result == null) {
                fail("Google account token request failed");
                return;
            }
            Intent accountUi = result.getParcelable(AccountManager.KEY_INTENT);
            if (accountUi != null) {
                if (accountUiRetries >= MAX_ACCOUNT_UI_RETRIES) {
                    fail("Google account permission was not granted");
                    return;
                }
                accountUiRetries++;
                startActivityForResult(accountUi, REQUEST_ACCOUNT_UI);
                return;
            }
            String token = result.getString(AccountManager.KEY_AUTHTOKEN);
            if (token == null || token.isEmpty()) {
                String message = result.getString(AccountManager.KEY_ERROR_MESSAGE);
                fail(message == null || message.isEmpty()
                        ? "Google sign-in returned no ID token" : message);
                return;
            }
            String displayName = null;
            if (pendingAccount != null) {
                try {
                    displayName = AccountManager.get(this)
                            .getUserData(pendingAccount, "displayName");
                } catch (Throwable ignored) {
                    // Optional cosmetic field.
                }
            }
            ClaudeHooks.deliverIdTokenResult(
                    pendingAccount == null ? null : pendingAccount.name, displayName, token);
            finish();
        } catch (Throwable failure) {
            Log.e(TAG, "Google account token request failed", failure);
            fail(failure.getMessage() == null ? "Google sign-in failed" : failure.getMessage());
        }
    }

    private void fail(String message) {
        ClaudeHooks.deliverSignInError(message);
        finish();
    }

    private void cancel() {
        ClaudeHooks.deliverNativeSignInResult(RESULT_CANCELED, null, null);
        finish();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_ACCOUNT_UI) return;
        if (resultCode == RESULT_OK && pendingAccount != null) {
            requestIdToken(pendingAccount);
        } else {
            cancel();
        }
    }
}
