package app.template.extension.phaseai.claude;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import app.template.extension.phaseai.PhaseAiSettings;
import app.template.extension.phaseai.SettingStore;

import org.junit.Before;
import org.junit.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public class ClaudeHooksTest {
    private final FakeStore store = new FakeStore();

    @Before
    public void setUp() {
        PhaseAiSettings.init(store);
        PhaseAiSettings.reset();
        for (String status : new String[]{
                "sentry", "datadog", "analytics", "accountSwitcher"}) {
            ClaudeSettingsStatus.setInstalledForTests(status, false);
        }
    }

    @Test
    public void telemetryGatesRequireInstalledPatchSettingAndUnpaused() {
        PhaseAiSettings.setBoolean(PhaseAiSettings.CLAUDE_SENTRY, true);
        PhaseAiSettings.setBoolean(PhaseAiSettings.CLAUDE_DATADOG, true);
        PhaseAiSettings.setBoolean(PhaseAiSettings.CLAUDE_ANALYTICS, true);
        assertFalse(ClaudeHooks.sentryDisabled());
        assertFalse(ClaudeHooks.datadogDisabled());
        assertFalse(ClaudeHooks.analyticsDisabled());

        ClaudeSettingsStatus.setInstalledForTests("sentry", true);
        ClaudeSettingsStatus.setInstalledForTests("datadog", true);
        ClaudeSettingsStatus.setInstalledForTests("analytics", true);
        assertTrue(ClaudeHooks.sentryDisabled());
        assertTrue(ClaudeHooks.datadogDisabled());
        assertTrue(ClaudeHooks.analyticsDisabled());
        assertTrue(ClaudeHooks.telemetryDisabled());

        PhaseAiSettings.setBoolean(PhaseAiSettings.CLAUDE_SENTRY, false);
        assertFalse(ClaudeHooks.sentryDisabled());
        assertFalse(ClaudeHooks.telemetryDisabled());
        PhaseAiSettings.setBoolean(PhaseAiSettings.CLAUDE_SENTRY, true);

        PhaseAiSettings.setPaused(true);
        assertFalse(ClaudeHooks.sentryDisabled());
        assertFalse(ClaudeHooks.datadogDisabled());
        assertFalse(ClaudeHooks.analyticsDisabled());
        assertFalse(ClaudeHooks.telemetryDisabled());
    }

    @Test
    public void telemetryDefaultsOnWhenPatchesInstalled() {
        ClaudeSettingsStatus.setInstalledForTests("sentry", true);
        ClaudeSettingsStatus.setInstalledForTests("datadog", true);
        ClaudeSettingsStatus.setInstalledForTests("analytics", true);
        assertTrue(ClaudeHooks.sentryDisabled());
        assertTrue(ClaudeHooks.datadogDisabled());
        assertTrue(ClaudeHooks.analyticsDisabled());
    }

    @Test
    public void routeGateRecognisesOnlyClaudeSettingsDestinations() {
        assertTrue(ClaudeHooks.isSettingsDestinationName(
                "com.anthropic.claude.settings.navigation.Settings"));
        assertTrue(ClaudeHooks.isSettingsDestinationName(
                "com.anthropic.claude.settings.navigation.SettingsSheet"));
        assertTrue(ClaudeHooks.isSettingsDestinationName(
                "com.anthropic.claude.settings.navigation.SettingsOverPage"));
        assertFalse(ClaudeHooks.isSettingsDestinationName(
                "com.anthropic.claude.chat.navigation.AllChatsList"));
        assertFalse(ClaudeHooks.isSettingsDestinationName(
                "com.anthropic.claude.settings.navigation.IdentitySwitcher"));
        assertFalse(ClaudeHooks.isSettingsDestinationName(null));
    }

    private static final class FakeStore implements SettingStore {
        private final Map<String, Boolean> booleans = new HashMap<>();
        private final Map<String, String> strings = new HashMap<>();

        @Override public boolean getBoolean(String key, boolean fallback) {
            return booleans.getOrDefault(key, fallback);
        }

        @Override public String getString(String key, String fallback) {
            return strings.getOrDefault(key, fallback);
        }

        @Override public void putBoolean(String key, boolean value) {
            booleans.put(key, value);
        }

        @Override public void putString(String key, String value) {
            strings.put(key, value);
        }

        @Override public void putAll(Map<String, Boolean> booleanValues, Map<String, String> stringValues) {
            booleans.putAll(booleanValues);
            strings.putAll(stringValues);
        }

        @Override public void remove(String key) {
            booleans.remove(key);
            strings.remove(key);
        }

        @Override public Set<String> keys() {
            Set<String> keys = new HashSet<>(booleans.keySet());
            keys.addAll(strings.keySet());
            return keys;
        }

        @Override public void clear() {
            booleans.clear();
            strings.clear();
        }
    }
}
