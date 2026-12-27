package app.template.extension.phaseai.claude;

import android.widget.LinearLayout;

import app.template.extension.phaseai.PhaseAiSettings;
import app.template.extension.phaseai.PhaseAiSettingsActivity;

/** Claude's Morphe settings page. Only selected patches appear here. */
public final class ClaudeSettingsActivity extends PhaseAiSettingsActivity {
    @Override protected void buildContent(LinearLayout root) {
        boolean sentry = ClaudeSettingsStatus.sentry();
        boolean datadog = ClaudeSettingsStatus.datadog();
        boolean analytics = ClaudeSettingsStatus.analytics();
        boolean accountSwitcher = ClaudeSettingsStatus.accountSwitcher();

        if (sentry || datadog || analytics) {
            section("Privacy");
            toggle(PhaseAiSettings.CLAUDE_SENTRY, "Disable Sentry crash reporting",
                    "Stop Sentry crash/ANR reporting, its startup providers and the Sentry " +
                            "envelope upload path. On by default.", sentry, true);
            toggle(PhaseAiSettings.CLAUDE_DATADOG, "Disable Datadog RUM & profiling",
                    "Stop Datadog RUM, tracing and profiling initialization and its startup " +
                            "providers. On by default.", datadog, true);
            toggle(PhaseAiSettings.CLAUDE_ANALYTICS, "Disable observability upload",
                    "Stop Claude's scheduled observability upload worker (exposures and health " +
                            "metrics). Queued events stay on device. On by default.",
                    analytics, true);
        }

        if (accountSwitcher) {
            app.template.extension.phaseai.accounts.AccountSwitcher switcher = null;
            try {
                switcher = ClaudeAccounts.switcher(this);
            } catch (Throwable ignored) {
                // Fail closed: the section reports unavailability instead of crashing.
            }
            accountsControls(switcher, true, "Claude");
        }

        if (!sentry && !datadog && !analytics && !accountSwitcher) {
            note("No runtime feature patches are selected; static compatibility changes are active.");
        }

        section("Built-in changes");
        note("Permanent patches stay built in and have no switches: MicroG Google Sign-In routing "
                + "for Claude's Credential Manager flow, install-referrer permission removal and "
                + "the telemetry manifest cleanup. Claude Pro/Max and Claude Code features stay "
                + "server-authoritative.");
        pauseControl();
        backupControls();
        storageControls();
        aboutControls("Morphe patches are community work; Claude account, subscription and " +
                "server-side controls still apply.");
    }
}
