package app.template.extension.phaseai.claude;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import app.template.extension.phaseai.accounts.AccountHost;
import app.template.extension.phaseai.accounts.AccountSession;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Claude host adapter. The app keeps the active account UUID in {@code app_prefs}
 * ({@code app_last_account_id}) and web session cookies (including {@code sessionKey})
 * in the per-account {@code user_cookies_<uuid>} and login {@code user_cookies_login}
 * SharedPreferences files. Account profile labels live in
 * {@code account_prefs<uuid>/known_account}; chats, databases and per-account settings
 * are never touched here.
 */
final class ClaudeAccountHost implements AccountHost {
    static final String NAMESPACE = "claude";

    static final String APP_PREFS = "app_prefs";
    static final String LAST_ACCOUNT = "app_last_account_id";
    static final String KNOWN_ACCOUNTS = "app_known_account_ids";
    static final String HELD_ACCOUNTS = "app_held_sign_in_account_ids";
    static final String ACCOUNT_SWITCH = "app_last_account_switch";
    static final String LOGGED_IN_BEFORE = "has_logged_in_before";
    static final String MAGIC_LINK_EMAIL = "app_magic_link_pending_email";
    static final String MAGIC_LINK_TIME = "app_magic_link_pending_at";
    static final String COOKIE_PREFIX = "user_cookies_";
    static final String LOGIN_COOKIES = "user_cookies_login";
    static final String ACCOUNT_PREFS_PREFIX = "account_prefs";

    private static final int VERSION = 1;
    private static final int MAX_COOKIE_ENTRIES = 200;
    private static final int MAX_PAYLOAD_CHARS = 128 * 1024;

    private final Context context;

    ClaudeAccountHost(Context context) {
        this.context = context;
    }

    @Override
    public String namespace() {
        return NAMESPACE;
    }

    @Override
    public AccountSession readCurrent() {
        try {
            String accountId = appPrefs().getString(LAST_ACCOUNT, null);
            if (!AccountSession.isValidId(accountId)) return null;
            return captureAccount(accountId);
        } catch (Throwable failure) {
            return null;
        }
    }

    /** Builds a snapshot of one account from the live cookie jars without changing them. */
    AccountSession captureAccount(String accountId) {
        if (!AccountSession.isValidId(accountId)) return null;
        Map<String, String> accountCookies = readCookies(COOKIE_PREFIX + accountId);
        Map<String, String> loginCookies = readCookies(LOGIN_COOKIES);
        if (!hasSessionCookie(accountCookies) && !hasSessionCookie(loginCookies)) return null;
        String payload;
        try {
            payload = encode(accountId, accountCookies, loginCookies);
        } catch (JSONException failure) {
            return null;
        }
        return new AccountSession(accountId, readLabel(accountId), payload);
    }

    @Override
    public boolean restoreSession(AccountSession account) {
        if (account == null || !AccountSession.isValidId(account.id())) return false;
        CookiePayload payload;
        try {
            payload = decode(account.payload());
        } catch (JSONException | RuntimeException failure) {
            return false;
        }
        if (payload == null || !account.id().equals(payload.accountId)) return false;
        if (!hasSessionCookie(payload.accountCookies) && !hasSessionCookie(payload.loginCookies)) {
            return false;
        }

        Map<String, String> oldAccount = readCookies(COOKIE_PREFIX + account.id());
        Map<String, String> oldLogin = readCookies(LOGIN_COOKIES);
        SharedPreferences prefs = appPrefs();
        String oldLast = prefs.getString(LAST_ACCOUNT, null);
        String oldMagicEmail = prefs.getString(MAGIC_LINK_EMAIL, null);
        long oldMagicTime = prefs.contains(MAGIC_LINK_TIME)
                ? prefs.getLong(MAGIC_LINK_TIME, 0L) : Long.MIN_VALUE;
        boolean oldLoggedIn = prefs.getBoolean(LOGGED_IN_BEFORE, false);
        Set<String> oldKnown = copySet(prefs.getStringSet(KNOWN_ACCOUNTS, null));
        Set<String> oldHeld = copySet(prefs.getStringSet(HELD_ACCOUNTS, null));

        boolean wroteAccount = writeCookies(COOKIE_PREFIX + account.id(), payload.accountCookies);
        boolean wroteLogin = wroteAccount && writeCookies(LOGIN_COOKIES, payload.loginCookies);
        boolean savedApp = false;
        if (wroteLogin) {
            Set<String> known = oldKnown.isEmpty()
                    ? new LinkedHashSet<>() : new LinkedHashSet<>(oldKnown);
            Set<String> held = oldHeld.isEmpty()
                    ? new LinkedHashSet<>() : new LinkedHashSet<>(oldHeld);
            known.add(account.id());
            held.remove(account.id());
            SharedPreferences.Editor editor = prefs.edit()
                    .putString(LAST_ACCOUNT, account.id())
                    .putBoolean(LOGGED_IN_BEFORE, true)
                    .remove(ACCOUNT_SWITCH);
            if (!known.isEmpty()) editor.putStringSet(KNOWN_ACCOUNTS, known);
            if (!held.isEmpty()) editor.putStringSet(HELD_ACCOUNTS, held);
            else editor.remove(HELD_ACCOUNTS);
            savedApp = editor.commit() && account.id().equals(prefs.getString(LAST_ACCOUNT, null));
        }
        if (!wroteAccount || !wroteLogin || !savedApp) {
            rollbackCookies(COOKIE_PREFIX + account.id(), oldAccount);
            rollbackCookies(LOGIN_COOKIES, oldLogin);
            SharedPreferences.Editor editor = prefs.edit()
                    .putBoolean(LOGGED_IN_BEFORE, oldLoggedIn)
                    .remove(ACCOUNT_SWITCH);
            if (oldLast == null) editor.remove(LAST_ACCOUNT);
            else editor.putString(LAST_ACCOUNT, oldLast);
            if (oldMagicEmail == null) editor.remove(MAGIC_LINK_EMAIL);
            else editor.putString(MAGIC_LINK_EMAIL, oldMagicEmail);
            if (oldMagicTime == Long.MIN_VALUE) editor.remove(MAGIC_LINK_TIME);
            else editor.putLong(MAGIC_LINK_TIME, oldMagicTime);
            if (oldKnown.isEmpty()) editor.remove(KNOWN_ACCOUNTS);
            else editor.putStringSet(KNOWN_ACCOUNTS, oldKnown);
            if (oldHeld.isEmpty()) editor.remove(HELD_ACCOUNTS);
            else editor.putStringSet(HELD_ACCOUNTS, oldHeld);
            editor.commit();
            return false;
        }
        return true;
    }

    @Override
    public boolean clearLiveSession() {
        SharedPreferences prefs = appPrefs();
        String oldLast = prefs.getString(LAST_ACCOUNT, null);
        String oldMagicEmail = prefs.getString(MAGIC_LINK_EMAIL, null);
        long oldMagicTime = prefs.contains(MAGIC_LINK_TIME)
                ? prefs.getLong(MAGIC_LINK_TIME, 0L) : Long.MIN_VALUE;
        Map<String, String> oldLogin = readCookies(LOGIN_COOKIES);
        if (!writeCookies(LOGIN_COOKIES, new LinkedHashMap<>())) return false;
        SharedPreferences.Editor editor = prefs.edit()
                .remove(LAST_ACCOUNT)
                .remove(MAGIC_LINK_EMAIL)
                .remove(MAGIC_LINK_TIME);
        boolean ok = editor.commit() && prefs.getString(LAST_ACCOUNT, null) == null;
        if (!ok) {
            rollbackCookies(LOGIN_COOKIES, oldLogin);
            SharedPreferences.Editor restore = prefs.edit();
            if (oldLast == null) restore.remove(LAST_ACCOUNT);
            else restore.putString(LAST_ACCOUNT, oldLast);
            if (oldMagicEmail == null) restore.remove(MAGIC_LINK_EMAIL);
            else restore.putString(MAGIC_LINK_EMAIL, oldMagicEmail);
            if (oldMagicTime == Long.MIN_VALUE) restore.remove(MAGIC_LINK_TIME);
            else restore.putLong(MAGIC_LINK_TIME, oldMagicTime);
            restore.commit();
        }
        return ok;
    }

    @Override
    public boolean forgetSavedSession(String accountId) {
        if (!AccountSession.isValidId(accountId)) return false;
        String live = appPrefs().getString(LAST_ACCOUNT, null);
        if (accountId.equals(live)) return false;
        String name = COOKIE_PREFIX + accountId;
        boolean removed;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            removed = context.deleteSharedPreferences(name);
        } else {
            removed = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit();
        }
        SharedPreferences prefs = appPrefs();
        boolean lists = removeFromSet(prefs, KNOWN_ACCOUNTS, accountId)
                && removeFromSet(prefs, HELD_ACCOUNTS, accountId);
        return removed || lists;
    }

    @Override
    public String refreshLabel(String accountId, String fallback) {
        String label = readLabel(accountId);
        return label.isEmpty() ? fallback : label;
    }

    String readLabel(String accountId) {
        if (!AccountSession.isValidId(accountId)) return "";
        try {
            SharedPreferences prefs = context.getSharedPreferences(
                    ACCOUNT_PREFS_PREFIX + accountId, Context.MODE_PRIVATE);
            String known = prefs.getString("known_account", null);
            String legacy = prefs.getString("display_email", null);
            return parseLabel(known, legacy);
        } catch (Throwable failure) {
            return "";
        }
    }

    static String parseLabel(String knownAccountJson, String displayEmail) {
        if (knownAccountJson != null && !knownAccountJson.isEmpty()) {
            try {
                JSONObject object = new JSONObject(knownAccountJson);
                for (String field : new String[]{"email", "name"}) {
                    String value = stringField(object, field);
                    if (!value.isEmpty()) return AccountSession.cleanLabel(value);
                }
            } catch (JSONException ignored) {
                // Fall through to legacy display_email.
            }
        }
        return AccountSession.cleanLabel(displayEmail == null ? "" : displayEmail);
    }

    private SharedPreferences appPrefs() {
        return context.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE);
    }

    private Map<String, String> readCookies(String name) {
        Map<String, String> values = new LinkedHashMap<>();
        try {
            SharedPreferences prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE);
            for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
                if (entry.getKey() == null || !(entry.getValue() instanceof String)) continue;
                if (values.size() >= MAX_COOKIE_ENTRIES) return new LinkedHashMap<>();
                values.put(entry.getKey(), (String) entry.getValue());
            }
        } catch (Throwable failure) {
            return new LinkedHashMap<>();
        }
        return values;
    }

    private boolean writeCookies(String name, Map<String, String> values) {
        try {
            SharedPreferences prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE);
            SharedPreferences.Editor editor = prefs.edit().clear();
            for (Map.Entry<String, String> entry : values.entrySet()) {
                editor.putString(entry.getKey(), entry.getValue());
            }
            return editor.commit() && readCookies(name).equals(values);
        } catch (Throwable failure) {
            return false;
        }
    }

    private void rollbackCookies(String name, Map<String, String> values) {
        writeCookies(name, values);
    }

    private static boolean removeFromSet(SharedPreferences prefs, String key, String value) {
        Set<String> current = prefs.getStringSet(key, null);
        if (current == null || !current.contains(value)) return true;
        Set<String> updated = copySet(current);
        updated.remove(value);
        SharedPreferences.Editor editor = prefs.edit();
        if (updated.isEmpty()) editor.remove(key);
        else editor.putStringSet(key, updated);
        return editor.commit();
    }

    private static Set<String> copySet(Set<String> source) {
        return source == null ? new LinkedHashSet<>() : new LinkedHashSet<>(source);
    }

    static boolean hasSessionCookie(Map<String, String> cookies) {
        for (Map.Entry<String, String> entry : cookies.entrySet()) {
            String key = entry.getKey().toLowerCase(Locale.ROOT);
            String value = entry.getValue().toLowerCase(Locale.ROOT);
            if (key.contains("sessionkey") || value.contains("sessionkey")) return true;
        }
        return false;
    }

    static String encode(String accountId, Map<String, String> accountCookies,
                         Map<String, String> loginCookies) throws JSONException {
        JSONObject payload = new JSONObject();
        payload.put("version", VERSION);
        payload.put("account", accountId);
        payload.put("accountCookies", toJson(accountCookies));
        payload.put("loginCookies", toJson(loginCookies));
        String json = payload.toString();
        if (json.length() > MAX_PAYLOAD_CHARS) throw new IllegalArgumentException("Snapshot too large");
        return json;
    }

    static CookiePayload decode(String payload) throws JSONException {
        if (payload == null || payload.length() > MAX_PAYLOAD_CHARS) return null;
        JSONObject object = new JSONObject(payload);
        if (object.optInt("version", 0) != VERSION) return null;
        String account = object.optString("account", null);
        if (!AccountSession.isValidId(account)) return null;
        Map<String, String> accountCookies = fromJson(object.optJSONObject("accountCookies"));
        Map<String, String> loginCookies = fromJson(object.optJSONObject("loginCookies"));
        if (accountCookies == null || loginCookies == null) return null;
        return new CookiePayload(account, accountCookies, loginCookies);
    }

    private static JSONObject toJson(Map<String, String> values) throws JSONException {
        JSONObject object = new JSONObject();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            object.put(entry.getKey(), entry.getValue());
        }
        return object;
    }

    private static Map<String, String> fromJson(JSONObject object) throws JSONException {
        if (object == null || object.length() > MAX_COOKIE_ENTRIES) return null;
        Map<String, String> values = new LinkedHashMap<>();
        Iterator<String> keys = object.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            Object value = object.get(key);
            if (!(value instanceof String)) return null;
            values.put(key, (String) value);
        }
        return values;
    }

    private static String stringField(JSONObject object, String field) {
        if (object.isNull(field)) return "";
        Object value = object.opt(field);
        return value instanceof String ? (String) value : "";
    }

    static final class CookiePayload {
        final String accountId;
        final Map<String, String> accountCookies;
        final Map<String, String> loginCookies;

        CookiePayload(String accountId, Map<String, String> accountCookies,
                      Map<String, String> loginCookies) {
            this.accountId = accountId;
            this.accountCookies = accountCookies;
            this.loginCookies = loginCookies;
        }
    }
}
