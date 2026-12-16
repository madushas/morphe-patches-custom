package app.template.extension.mydialog;

import android.widget.LinearLayout;
import app.template.extension.shared.settings.MorpheSettings;
import app.template.extension.shared.settings.MorpheSettingsActivity;
import app.template.extension.shared.settings.MorpheTheme;
import app.template.extension.shared.settings.Setting;

/** MyDialog's native Morphe settings page. Only installed patches are interactive. */
public final class MyDialogSettingsActivity extends MorpheSettingsActivity {
    @Override
    protected void onCreate(android.os.Bundle savedInstanceState) {
        MorpheSettings.init(this, definitions());
        super.onCreate(savedInstanceState);
    }

    /**
     * MyDialog's own light palette: Dialog brand orange accent on a white page
     * with light grey cards (verified against the rendered settings screen;
     * the tokens #f6f6f6/#333333/#555555 ship in the app's JS bundle).
     */
    @Override
    protected MorpheTheme theme() {
        return new MorpheTheme(
                0xFFFFFFFF, // page background
                0xFFF6F6F6, // card surface
                0xFFF26522, // accent (Dialog orange)
                0xFFFFFFFF, // text on accent
                0xFF333333, // primary text
                0xFF555555); // secondary text
    }

    @Override
    protected String appTitle() {
        return "Morphe settings";
    }

    @Override
    protected void buildContent(LinearLayout root) {
        section("Privacy");
        toggle(MyDialogSettings.APPSFLYER, "Disable AppsFlyer",
                "Stops attribution and marketing telemetry.", installed(MyDialogSettings.APPSFLYER), true);
        toggle(MyDialogSettings.CLEVERTAP, "Disable CleverTap",
                "Stops session, profile and click attribution telemetry. Push keeps working.",
                installed(MyDialogSettings.CLEVERTAP), true);
        toggle(MyDialogSettings.FIREBASE_PERFORMANCE, "Disable Firebase Performance",
                "Stops network and app-start performance collection.",
                installed(MyDialogSettings.FIREBASE_PERFORMANCE), true);
        toggle(MyDialogSettings.BEACONS, "Harden residual beacons",
                "Drops remaining analytics beacon requests.",
                installed(MyDialogSettings.BEACONS), true);

        section("Built-in changes");
        note("Security checks, SSL pinning, signature spoofing, traffic inspection, "
                + "hidden feature flags, AI assistant removal and PairIP compatibility "
                + "are patch-time changes and are not runtime switches.");

        pauseControl();
        backupControls();
        aboutControls();
    }

    @Override
    protected String aboutText() {
        return "Morphe patches for MyDialog\n"
                + "Runtime settings, privacy controls and feature flags.\n"
                + "Use the group below for updates, feedback and feature requests.";
    }

    @Override
    protected void onQuickSetup(String name) {
        // Deliberately minimal: individual switches remain the primary interface.
    }

    private static Setting<?>[] definitions() {
        return new Setting<?>[] {
                new Setting<>(MyDialogSettings.APPSFLYER, Boolean.class, true, false, true),
                new Setting<>(MyDialogSettings.CLEVERTAP, Boolean.class, true, false, true),
                new Setting<>(MyDialogSettings.FIREBASE_PERFORMANCE, Boolean.class, true, false, true),
                new Setting<>(MyDialogSettings.BEACONS, Boolean.class, true, false, true),
        };
    }

    private static boolean installed(String key) {
        return MyDialogSettingsStatus.installed(key);
    }
}
