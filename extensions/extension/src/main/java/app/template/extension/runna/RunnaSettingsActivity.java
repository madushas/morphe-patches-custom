package app.template.extension.runna;

import android.widget.LinearLayout;
import app.template.extension.shared.settings.MorpheSettings;
import app.template.extension.shared.settings.MorpheSettingsActivity;
import app.template.extension.shared.settings.Setting;

/** Runna's native Morphe settings page. Only installed patches are interactive. */
public final class RunnaSettingsActivity extends MorpheSettingsActivity {
    @Override
    protected void onCreate(android.os.Bundle savedInstanceState) {
        MorpheSettings.init(this, definitions());
        super.onCreate(savedInstanceState);
    }

    @Override
    protected String appTitle() {
        return "Morphe settings";
    }

    @Override
    protected void buildContent(LinearLayout root) {
        section("Privacy");
        toggle(RunnaSettings.FIREBASE_ANALYTICS, "Disable Firebase Analytics events",
                "Screen views, events and user properties logged from JavaScript are dropped. "
                    + "Push (Firebase Messaging) keeps working.",
                installed(RunnaSettings.FIREBASE_ANALYTICS), true);
        toggle(RunnaSettings.FACEBOOK_EVENTS, "Disable Facebook app events",
                "Purchase, product, push-open and profile events logged from JavaScript are "
                    + "dropped. Facebook login keeps working.",
                installed(RunnaSettings.FACEBOOK_EVENTS), true);
        toggle(RunnaSettings.INTERCOM_EVENTS, "Disable Intercom event tracking",
                "Intercom analytics events are skipped; Help Center and Support conversations "
                    + "keep working.",
                installed(RunnaSettings.INTERCOM_EVENTS), true);

        section("Built-in changes");
        note("Startup trackers (Embrace, Iterable, AppsFlyer, Mixpanel, Sentry), ad identifiers, "
            + "the pure-JavaScript event trackers, Expo OTA updates and dev deep links are "
            + "disabled at patch time and are not runtime switches.");
        note("Premium unlock rewrites plan responses on-device; subscription management and "
            + "restore purchases stay truthful.");

        pauseControl();
        backupControls();
        aboutControls();
    }

    @Override
    protected String aboutText() {
        return "Morphe patches for Runna\n"
            + "Premium unlock, tracker debloat and runtime privacy switches.\n"
            + "Use the group below for updates, feedback and feature requests.";
    }

    @Override
    protected void onQuickSetup(String name) {
        // Deliberately minimal: individual switches remain the primary interface.
    }

    private static Setting<?>[] definitions() {
        return new Setting<?>[] {
                new Setting<>(RunnaSettings.FIREBASE_ANALYTICS, Boolean.class, true, false, true),
                new Setting<>(RunnaSettings.FACEBOOK_EVENTS, Boolean.class, true, false, true),
                new Setting<>(RunnaSettings.INTERCOM_EVENTS, Boolean.class, true, false, true),
        };
    }

    private static boolean installed(String key) {
        return RunnaSettingsStatus.installed(key);
    }
}
