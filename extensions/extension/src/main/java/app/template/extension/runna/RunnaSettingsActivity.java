package app.template.extension.runna;

import android.widget.LinearLayout;
import app.template.extension.shared.settings.MorpheSettings;
import app.template.extension.shared.settings.MorpheSettingsActivity;
import app.template.extension.shared.settings.MorpheTheme;
import app.template.extension.shared.settings.Setting;

/** Runna's native Morphe settings page. Only installed patches are interactive. */
public final class RunnaSettingsActivity extends MorpheSettingsActivity {
    @Override
    protected void onCreate(android.os.Bundle savedInstanceState) {
        MorpheSettings.init(this, definitions());
        super.onCreate(savedInstanceState);
    }

    /**
     * Runna's own dark palette, read from its JS theme module and verified
     * against the rendered profile screen: page #181B21, cards #252B34,
     * primary text #E2E8F0, secondary #64748B, accent "neptune" #35CCB6.
     */
    @Override
    protected MorpheTheme theme() {
        return new MorpheTheme(
                0xFF181B21, // page background
                0xFF252B34, // card surface
                0xFF35CCB6, // accent (Runna's "neptune")
                0xFF181B21, // text on accent
                0xFFE2E8F0, // primary text
                0xFF64748B); // secondary text
    }

    @Override
    protected String appTitle() {
        return "Morphe settings";
    }

    @Override
    protected void buildContent(LinearLayout root) {
        section("Premium");
        toggle(RunnaSettings.PRO_UNLOCK, "Unlock Premium",
                "Reports an active premium entitlement and unlocks plan weeks, share images "
                    + "and stickers on-device. Also removes the join-Premium banners on the "
                    + "profile and support pages. Subscription management and restore "
                    + "purchases stay truthful.",
                installed(RunnaSettings.PRO_UNLOCK), true);

        section("Startup trackers");
        toggle(RunnaSettings.EMBRACE, "Disable Embrace (APM)",
                "Stops the performance monitor: startup spans, session capture and config "
                    + "fetching leave the cold-start path.",
                installed(RunnaSettings.EMBRACE), true);
        toggle(RunnaSettings.ITERABLE, "Disable Iterable (marketing)",
                "Stops in-app marketing messaging and its push handling. Marketing push from "
                    + "Iterable stops; transactional push is unaffected.",
                installed(RunnaSettings.ITERABLE), true);
        toggle(RunnaSettings.APPSFLYER, "Disable AppsFlyer (attribution)",
                "Stops install attribution and session tracking.",
                installed(RunnaSettings.APPSFLYER), true);
        toggle(RunnaSettings.MIXPANEL, "Disable Mixpanel (analytics)",
                "Stops product analytics collection.",
                installed(RunnaSettings.MIXPANEL), true);
        toggle(RunnaSettings.SENTRY, "Disable Sentry (crash reporting)",
                "Stops the native crash-reporting bridge; JavaScript crash capture stops too.",
                installed(RunnaSettings.SENTRY), true);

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

        section("Performance");
        toggle(RunnaSettings.EXPO_OTA, "Disable Expo OTA updates",
                "Stops the app from downloading a JavaScript bundle over the patched one on "
                    + "every launch.",
                installed(RunnaSettings.EXPO_OTA), true);

        section("Built-in changes");
        note("Ad identifiers, the pure-JavaScript event trackers, the analytics manifest "
            + "components and the Expo dev deep links are disabled at patch time and are not "
            + "runtime switches.");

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
                new Setting<>(RunnaSettings.PRO_UNLOCK, Boolean.class, true, false, true),
                new Setting<>(RunnaSettings.EMBRACE, Boolean.class, true, false, true),
                new Setting<>(RunnaSettings.ITERABLE, Boolean.class, true, false, true),
                new Setting<>(RunnaSettings.APPSFLYER, Boolean.class, true, false, true),
                new Setting<>(RunnaSettings.MIXPANEL, Boolean.class, true, false, true),
                new Setting<>(RunnaSettings.SENTRY, Boolean.class, true, false, true),
                new Setting<>(RunnaSettings.EXPO_OTA, Boolean.class, true, false, true),
                new Setting<>(RunnaSettings.FIREBASE_ANALYTICS, Boolean.class, true, false, true),
                new Setting<>(RunnaSettings.FACEBOOK_EVENTS, Boolean.class, true, false, true),
                new Setting<>(RunnaSettings.INTERCOM_EVENTS, Boolean.class, true, false, true),
        };
    }

    private static boolean installed(String key) {
        return RunnaSettingsStatus.installed(key);
    }
}
