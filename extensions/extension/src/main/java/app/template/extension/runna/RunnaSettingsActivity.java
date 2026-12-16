package app.template.extension.runna;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.template.extension.shared.settings.MorpheSettings;
import app.template.extension.shared.settings.MorpheSettingsActivity;
import app.template.extension.shared.settings.MorpheTheme;
import app.template.extension.shared.settings.Setting;
import org.json.JSONObject;

/** Runna's native Morphe settings page. Only installed patches are interactive. */
public final class RunnaSettingsActivity extends MorpheSettingsActivity {
    @Override
    protected void onCreate(android.os.Bundle savedInstanceState) {
        MorpheSettings.init(this, definitions());
        super.onCreate(savedInstanceState);
    }

    /**
     * The settings surface wears the same colours as the app: the runtime
     * theme table the user picked under Appearance is read here, so the screen
     * they choose the colours in already looks like the app they picked them
     * for. Slots the user left alone keep Runna's own palette
     * (#181B21 page, #252B34 cards, #35CCB6 accent "neptune", #E2E8F0 text,
     * #64748B secondary).
     */
    @Override
    protected MorpheTheme theme() {
        String table = MorpheSettings.effectiveString(RunnaSettings.THEME_COLORS, "");
        return RunnaThemePalette.morpheTheme(RunnaThemeRuntime.parseTable(table));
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

        if (installed(RunnaSettings.THEME_COLORS)) {
            section("Appearance");
            themeControls();
        }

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

    // ------------------------------------------------------------------ theme

    /** Preset picker + per-slot custom hex colours. Applied on the next app start. */
    private void themeControls() {
        String table = MorpheSettings.effectiveString(RunnaSettings.THEME_COLORS, "");
        String summary = RunnaThemeRuntime.isStockTable(table)
                ? "Runna's own colours"
                : currentTableSummary(table);
        optionRow("Theme colours", summary + " — changes apply after Runna restarts.",
                true, this::showThemeDialog);
    }

    private String currentTableSummary(String table) {
        String[] values = RunnaThemeRuntime.currentValues(table);
        StringBuilder line = new StringBuilder();
        String[] keys = {"accent", "bg", "card", "text", "muted"};
        String[] labels = {"Accent", "Background", "Cards", "Text", "Secondary"};
        for (int i = 0; i < keys.length; i++) {
            if (line.length() > 0) line.append("  ");
            line.append(labels[i]).append(' ').append(values[i]);
        }
        return line.toString();
    }

    private void showThemeDialog() {
        String[] presets = RunnaThemeRuntime.presetNames();
        String[] options = new String[presets.length + 1];
        System.arraycopy(presets, 0, options, 0, presets.length);
        options[options.length - 1] = "Custom colours…";

        new AlertDialog.Builder(this)
                .setTitle("Theme colours")
                .setItems(options, (dialog, which) -> {
                    try {
                        if (which < presets.length) {
                            applyTable(RunnaThemeRuntime.presetTable(presets[which]));
                        } else {
                            showCustomColourDialog();
                        }
                    } catch (Throwable failure) {
                        toast("Could not apply the theme");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showCustomColourDialog() {
        String table = MorpheSettings.effectiveString(RunnaSettings.THEME_COLORS, "");
        String[] current = RunnaThemeRuntime.currentValues(table);

        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        body.setPadding(pad, pad / 2, pad, 0);
        scroll.addView(body);

        java.util.Map<String, android.widget.EditText> inputs = new java.util.LinkedHashMap<>();
        String[] keys = RunnaThemeRuntime.SLOT_KEYS;
        String[] labels = RunnaThemeRuntime.SLOT_LABELS;
        for (int i = 0; i < keys.length; i++) {
            TextView label = new TextView(this);
            label.setText(labels[i] + "  (" + RunnaThemeRuntime.SLOT_STOCK[i] + " stock)");
            label.setTextSize(13);
            label.setPadding(0, pad / 2, 0, dp(2));
            body.addView(label);

            android.widget.EditText input = new android.widget.EditText(this);
            input.setText(current[i]);
            input.setTextSize(14);
            input.setTypeface(Typeface.MONOSPACE);
            input.setSingleLine(true);
            body.addView(input);
            inputs.put(keys[i], input);
        }

        new AlertDialog.Builder(this)
                .setTitle("Custom colours")
                .setView(scroll)
                .setPositiveButton("Apply", (dialog, which) -> {
                    try {
                        applyTable(customTable(inputs));
                    } catch (Throwable failure) {
                        toast("Invalid colour value — use #RRGGBB");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Validates every field and builds the table JSON (stock-equal slots are dropped). */
    private String customTable(java.util.Map<String, android.widget.EditText> inputs) {
        JSONObject object = new JSONObject();
        for (java.util.Map.Entry<String, android.widget.EditText> entry : inputs.entrySet()) {
            String normalised = RunnaThemeRuntime.normaliseHex(
                    entry.getValue().getText() == null ? "" : entry.getValue().getText().toString());
            if (normalised == null) {
                throw new IllegalArgumentException(entry.getKey());
            }
            try {
                object.put(entry.getKey(), normalised);
            } catch (Throwable ignored) {
            }
        }
        return object.toString();
    }

    /** Persists the table, refreshes the summary and tells the user what happens next. */
    private void applyTable(String table) {
        if (table == null) {
            toast("Invalid colour value — use #RRGGBB");
            return;
        }
        try {
            MorpheSettings.setString(RunnaSettings.THEME_COLORS, table);
            recreate();
            toast(RunnaThemeRuntime.isStockTable(table)
                    ? "Runna's own colours restored — restart to apply"
                    : "Theme saved — restart Runna to apply");
        } catch (Throwable failure) {
            toast("Could not save the theme");
        }
    }

    private static Setting<?>[] definitions() {
        return RunnaSettings.definitions();
    }

    private static boolean installed(String key) {
        return RunnaSettingsStatus.installed(key);
    }
}
