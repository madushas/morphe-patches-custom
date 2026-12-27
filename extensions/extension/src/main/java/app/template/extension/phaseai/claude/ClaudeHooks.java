package app.template.extension.phaseai.claude;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import app.template.extension.phaseai.PhaseAiSettings;
import app.template.extension.phaseai.shared.GoogleAccountBridge;
import app.template.extension.shared.settings.MorpheMenuController;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Executor;

/** Runtime hooks for Claude: telemetry gates, route-gated settings entry and MicroG sign-in. */
public final class ClaudeHooks {
    private static final String TAG = "MorpheClaude";
    private static final String GOOGLEID_PREFIX = GoogleAccountBridge.GOOGLEID_PREFIX;
    private static final String TYPE_GOOGLE_ID_TOKEN_CREDENTIAL =
            GOOGLEID_PREFIX + "TYPE_GOOGLE_ID_TOKEN_CREDENTIAL";
    private static final Set<String> SETTINGS_SURFACES = new HashSet<>(Arrays.asList(
            "com.anthropic.claude.settings.navigation.Settings",
            "com.anthropic.claude.settings.navigation.SettingsOverPage",
            "com.anthropic.claude.settings.navigation.SettingsSheet",
            "com.anthropic.claude.settings.navigation.SettingsDialog",
            "com.anthropic.claude.settings.navigation.SettingsRowPageOverlay"
    ));

    private static Object pendingCallback;
    private static Executor pendingExecutor;
    private static String pendingClientId;
    private static String pendingNonce;

    private ClaudeHooks() {}

    /** Entry point for Claude's patched main activity: reset stale route state and publish shortcut. */
    public static void onMainActivityCreate(Activity activity) {
        try {
            MorpheMenuController.resetSettingsRoute();
            if (activity != null) publishLauncherShortcut(activity);
        } catch (Throwable ignored) {
            // Fail open: never block the host activity.
        }
    }

    /** Publishes the long-press "Morphe settings" launcher shortcut. */
    public static void publishLauncherShortcut(Context context) {
        try {
            app.template.extension.phaseai.PhaseAiSettingsEntry.publishLauncherShortcut(
                    context, ClaudeSettingsActivity.class);
        } catch (Throwable ignored) {
            // Fail open: the init provider publishes it on resume too.
        }
    }

    /** Shows the shared FAB only while Claude's own settings destination is composed. */
    public static void onDestination(Object destination) {
        try {
            MorpheMenuController.setSettingsRouteVisible(
                    destination != null && isSettingsDestinationName(destination.getClass().getName()));
        } catch (Throwable ignored) {
            // Fail open: keep navigation working.
        }
    }

    static boolean isSettingsDestinationName(String className) {
        return className != null && SETTINGS_SURFACES.contains(className);
    }

    /** Sentry crash/ANR reporting gate. Fail open so a broken store never changes host behavior. */
    public static boolean sentryDisabled() {
        try {
            return ClaudeSettingsStatus.sentry()
                    && PhaseAiSettings.effectiveBoolean(PhaseAiSettings.CLAUDE_SENTRY, true);
        } catch (Throwable failure) {
            return false;
        }
    }

    /** Datadog RUM/profiling/tracing gate. */
    public static boolean datadogDisabled() {
        try {
            return ClaudeSettingsStatus.datadog()
                    && PhaseAiSettings.effectiveBoolean(PhaseAiSettings.CLAUDE_DATADOG, true);
        } catch (Throwable failure) {
            return false;
        }
    }

    /** Observability flush worker gate (exposures and health metrics). */
    public static boolean analyticsDisabled() {
        try {
            return ClaudeSettingsStatus.analytics()
                    && PhaseAiSettings.effectiveBoolean(PhaseAiSettings.CLAUDE_ANALYTICS, true);
        } catch (Throwable failure) {
            return false;
        }
    }

    /** Master gate used by diagnostics/tests. */
    public static boolean telemetryDisabled() {
        return sentryDisabled() && datadogDisabled() && analyticsDisabled();
    }

    /**
     * Called from both Claude Credential Manager providers (framework and Play Services).
     * Returns true when the request is a Google ID token request and was handed to the
     * MicroG adapter; false lets the stock provider path run for every other option.
     */
    public static boolean handleGoogleSignIn(
            Context context,
            Object request,
            Object cancellationSignal,
            Object executor,
            Object callback) {
        if (context == null || callback == null) return false;
        boolean googleRequest;
        try {
            googleRequest = GoogleAccountBridge.isGoogleIdTokenRequest(request);
        } catch (Throwable failure) {
            googleRequest = false;
        }
        if (!googleRequest) return false;
        try {
            pendingCallback = callback;
            pendingExecutor = executor instanceof Executor
                    ? (Executor) executor
                    : new android.os.Handler(android.os.Looper.getMainLooper())::post;
            String[] clientAndNonce = GoogleAccountBridge.requestClientAndNonce(request);
            pendingClientId = clientAndNonce[0];
            pendingNonce = clientAndNonce[1];
            if (pendingClientId == null || pendingClientId.isEmpty()) {
                deliverNativeSignInResult(Activity.RESULT_CANCELED, null,
                        "Google sign-in is unavailable: missing server client id");
                return true;
            }
            Intent intent = new Intent().setClass(context, ClaudeGoogleSignInActivity.class);
            if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Throwable failure) {
            deliverNativeSignInResult(Activity.RESULT_CANCELED, null,
                    failure.getMessage() == null
                            ? "Google sign-in could not be started" : failure.getMessage());
        }
        return true;
    }

    /** Called by the adapter activity; MicroG embeds the nonce hash in the ID token. */
    public static String readPendingClientId() {
        return pendingClientId;
    }

    /** Called by the adapter activity; MicroG embeds the nonce hash in the ID token. */
    public static String readPendingNonce() {
        return pendingNonce;
    }

    public static void deliverNativeSignInResult(int resultCode, Intent data, String error) {
        Object callback = pendingCallback;
        Executor executor = pendingExecutor;
        pendingCallback = null;
        pendingExecutor = null;
        pendingClientId = null;
        pendingNonce = null;
        if (callback == null || executor == null) return;
        executor.execute(() -> {
            try {
                if (error == null && data != null) {
                    Object account = data.getParcelableExtra("googleSignInAccount");
                    if (account != null) {
                        GoogleAccountBridge.AccountData accountData =
                                GoogleAccountBridge.parcelAccount(account);
                        invokeResult(callback, createCredentialResponse(
                                accountData.id, accountData.idToken, accountData.displayName,
                                accountData.familyName, accountData.givenName,
                                accountData.photoUri));
                        return;
                    }
                }
                boolean canceled = resultCode == Activity.RESULT_CANCELED;
                invokeError(callback, createCredentialException(canceled,
                        error == null ? "Google sign-in was not completed" : error));
            } catch (Throwable failure) {
                Log.e(TAG, "Failed to deliver native sign-in result", failure);
            }
        });
    }

    /** Delivers a non-cancel error to Claude's Credential Manager callback. */
    public static void deliverSignInError(String message) {
        Object callback = pendingCallback;
        Executor executor = pendingExecutor;
        pendingCallback = null;
        pendingExecutor = null;
        pendingClientId = null;
        pendingNonce = null;
        if (callback == null || executor == null) return;
        executor.execute(() -> {
            try {
                invokeError(callback, createCredentialException(false,
                        message == null || message.isEmpty()
                                ? "Google sign-in failed" : message));
            } catch (Throwable failure) {
                Log.e(TAG, "Failed to deliver native sign-in error", failure);
            }
        });
    }

    /**
     * Delivers an ID token obtained from MicroG through AccountManager to Claude's
     * Credential Manager callback. Claude's request does not carry a nonce; the
     * ID token is a Google-signed JWT whose subject is the stable Google user id.
     */
    public static void deliverIdTokenResult(String accountName, String displayName, String idToken) {
        Object callback = pendingCallback;
        Executor executor = pendingExecutor;
        pendingCallback = null;
        pendingExecutor = null;
        pendingClientId = null;
        pendingNonce = null;
        if (callback == null || executor == null) return;
        executor.execute(() -> {
            try {
                String id = GoogleAccountBridge.tokenClaim(idToken, "sub");
                if (id == null || id.isEmpty()) {
                    invokeError(callback, createCredentialException(false,
                            "Google ID token has no subject"));
                    return;
                }
                String name = displayName != null && !displayName.isEmpty()
                        ? displayName : accountName;
                invokeResult(callback, createCredentialResponse(id, idToken, name, null, null, null));
            } catch (Throwable failure) {
                Log.e(TAG, "Failed to deliver MicroG ID token", failure);
            }
        });
    }

    /**
     * Builds Claude's androidx.credentials response: r7.v is the CustomCredential
     * (type + data bundle) and r7.x wraps it for the r7.m callback. The googleid
     * bundle keys are the standard ones shared with the other Phase AI adapters.
     */
    private static Object createCredentialResponse(
            String id, String idToken, String displayName,
            String familyName, String givenName, String photoUri) throws Exception {
        String requiredId = requiredValue(id, "id");
        String requiredToken = requiredValue(idToken, "idToken");

        Bundle data = new Bundle();
        data.putString(GOOGLEID_PREFIX + "BUNDLE_KEY_ID", requiredId);
        data.putString(GOOGLEID_PREFIX + "BUNDLE_KEY_ID_TOKEN", requiredToken);
        data.putString(GOOGLEID_PREFIX + "BUNDLE_KEY_DISPLAY_NAME", displayName);
        data.putString(GOOGLEID_PREFIX + "BUNDLE_KEY_FAMILY_NAME", familyName);
        data.putString(GOOGLEID_PREFIX + "BUNDLE_KEY_GIVEN_NAME", givenName);
        data.putString(GOOGLEID_PREFIX + "BUNDLE_KEY_GOOGLE_ID_TOKEN_SUBTYPE",
                GOOGLEID_PREFIX + "TYPE_GOOGLE_ID_TOKEN_SIWG_CREDENTIAL");
        if (photoUri != null) {
            data.putParcelable(GOOGLEID_PREFIX + "BUNDLE_KEY_PROFILE_PICTURE_URI",
                    Uri.parse(photoUri));
        }

        Class<?> credentialClass = Class.forName("r7.v");
        Object credential = credentialClass
                .getConstructor(String.class, Bundle.class, byte.class)
                .newInstance(TYPE_GOOGLE_ID_TOKEN_CREDENTIAL, data, (byte) 0);
        Class<?> responseClass = Class.forName("r7.x");
        return responseClass.getConstructor(credentialClass.getSuperclass())
                .newInstance(credential);
    }

    private static String requiredValue(String value, String what) {
        if (value == null || value.isEmpty()) {
            throw new IllegalStateException("Google account has no " + what);
        }
        return value;
    }

    private static Object createCredentialException(boolean canceled, String message)
            throws Exception {
        String exceptionName = canceled
                ? "androidx.credentials.exceptions.GetCredentialCancellationException"
                : "androidx.credentials.exceptions.GetCredentialUnknownException";
        try {
            return newCredentialException(exceptionName, message);
        } catch (ClassNotFoundException ignored) {
            return newCredentialException(
                    "androidx.credentials.exceptions.NoCredentialException", message);
        }
    }

    private static Object newCredentialException(String className, String message) throws Exception {
        Class<?> exceptionClass = Class.forName(className);
        for (Constructor<?> candidate : exceptionClass.getDeclaredConstructors()) {
            Class<?>[] parameters = candidate.getParameterTypes();
            if (parameters.length == 1
                    && (parameters[0] == CharSequence.class || parameters[0] == String.class)) {
                candidate.setAccessible(true);
                return candidate.newInstance(message);
            }
        }
        throw new NoSuchMethodException("No matching AndroidX credential exception constructor");
    }

    /** Claude's callback interface r7.m: onResult(response) success, C(exception) error. */
    private static void invokeResult(Object callback, Object response) throws Exception {
        invokeCallback(callback, "onResult", response);
    }

    private static void invokeError(Object callback, Object failure) throws Exception {
        NoSuchMethodException lastFailure = null;
        for (String name : new String[]{"C", "onError", "a"}) {
            try {
                invokeCallback(callback, name, failure);
                return;
            } catch (NoSuchMethodException noMatch) {
                lastFailure = noMatch;
            }
        }
        throw lastFailure;
    }

    private static void invokeCallback(Object callback, String name, Object argument)
            throws Exception {
        Class<?> argumentType = argument.getClass();
        for (Class<?> type = callback.getClass(); type != null; type = type.getSuperclass()) {
            for (Method method : type.getDeclaredMethods()) {
                if (!name.equals(method.getName())) continue;
                Class<?>[] parameters = method.getParameterTypes();
                if (parameters.length == 1 && parameters[0].isAssignableFrom(argumentType)) {
                    method.setAccessible(true);
                    method.invoke(callback, argument);
                    return;
                }
            }
        }
        throw new NoSuchMethodException("No matching " + name + " on " + callback.getClass().getName());
    }
}
