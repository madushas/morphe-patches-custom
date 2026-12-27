package app.template.extension.phaseai.claude;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.json.JSONException;
import org.junit.Test;

import java.util.LinkedHashMap;
import java.util.Map;

public class ClaudeAccountCodecTest {
    @Test
    public void snapshotRoundTripsBothCookieJars() throws Exception {
        Map<String, String> account = new LinkedHashMap<>();
        account.put("sessionKey", "sk-ant-sid01-example");
        account.put("activitySessionId", "activity-1");
        Map<String, String> login = new LinkedHashMap<>();
        login.put("sessionKey", "sk-ant-sid01-login");

        String payload = ClaudeAccountHost.encode("123e4567-e89b-12d3-a456-426614174000", account, login);
        ClaudeAccountHost.CookiePayload decoded = ClaudeAccountHost.decode(payload);

        assertNotNull(decoded);
        assertEquals("123e4567-e89b-12d3-a456-426614174000", decoded.accountId);
        assertEquals(account, decoded.accountCookies);
        assertEquals(login, decoded.loginCookies);
        assertTrue(ClaudeAccountHost.hasSessionCookie(decoded.accountCookies));
        assertTrue(ClaudeAccountHost.hasSessionCookie(decoded.loginCookies));
    }

    @Test
    public void decodeRejectsWrongVersionMissingFieldsAndNonStringCookies() throws Exception {
        assertNull(ClaudeAccountHost.decode(null));
        try {
            assertNull(ClaudeAccountHost.decode("not json"));
        } catch (JSONException expected) {
            // Malformed JSON is rejected by the caller's JSONException catch.
        }
        assertNull(ClaudeAccountHost.decode("{\"version\":2,\"account\":\"abc\",\"accountCookies\":{},\"loginCookies\":{}}"));
        assertNull(ClaudeAccountHost.decode("{\"version\":1,\"account\":\"../bad\",\"accountCookies\":{},\"loginCookies\":{}}"));
        assertNull(ClaudeAccountHost.decode("{\"version\":1,\"account\":\"abc\"}"));
        assertNull(ClaudeAccountHost.decode(
                "{\"version\":1,\"account\":\"abc\",\"accountCookies\":{\"sessionKey\":1},\"loginCookies\":{}}"));
    }

    @Test
    public void sessionCookieDetectionIgnoresUnrelatedCookies() {
        Map<String, String> cookies = new LinkedHashMap<>();
        cookies.put("analytics", "value");
        assertFalse(ClaudeAccountHost.hasSessionCookie(cookies));
        cookies.put("__Secure-sessionKey", "x");
        assertTrue(ClaudeAccountHost.hasSessionCookie(cookies));
        Map<String, String> valueMatch = new LinkedHashMap<>();
        valueMatch.put("auth", "sessionKey=abc");
        assertTrue(ClaudeAccountHost.hasSessionCookie(valueMatch));
    }

    @Test
    public void labelUsesKnownAccountEmailThenNameThenLegacyEmail() {
        assertEquals("alice-account",
                ClaudeAccountHost.parseLabel("{\"email\":\"alice-account\",\"name\":\"Alice\"}", "old-account"));
        assertEquals("Alice",
                ClaudeAccountHost.parseLabel("{\"email\":null,\"name\":\"Alice\"}", "old-account"));
        assertEquals("old-account", ClaudeAccountHost.parseLabel("not-json", "old-account"));
        assertEquals("", ClaudeAccountHost.parseLabel(null, null));
    }
}
