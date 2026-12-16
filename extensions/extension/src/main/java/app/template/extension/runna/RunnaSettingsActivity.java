package app.template.extension.runna;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.template.extension.shared.settings.MorpheSettings;
import app.template.extension.shared.settings.MorpheSettingsActivity;
import app.template.extension.shared.settings.MorpheTheme;
import app.template.extension.shared.settings.Setting;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
            if (installed(RunnaSettings.OVERLAY_COLORS)) {
                overlayControls();
            }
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

    // ------------------------------------------------------------- appearance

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

    // ------------------------------------------------------------------ overlay

    /** Palette presets plus per-overlay colour overrides for the Skia SVG assets. */
    private void overlayControls() {
        String table = MorpheSettings.effectiveString(RunnaSettings.OVERLAY_COLORS, "");
        optionRow("Overlay colours", RunnaOverlayRuntime.tableSummary(table)
                + " — share gradients, badges and other overlay artwork.", true,
                this::showOverlayDialog);
    }

    private void showOverlayDialog() {
        String[] presets = RunnaOverlayRuntime.presetNames();
        String[] options = new String[presets.length + 2];
        System.arraycopy(presets, 0, options, 0, presets.length);
        options[presets.length] = "Custom palette…";
        options[presets.length + 1] = "Individual overlays…";

        new AlertDialog.Builder(this)
                .setTitle("Overlay colours")
                .setItems(options, (dialog, which) -> {
                    try {
                        if (which < presets.length) {
                            applyOverlayTable(RunnaOverlayRuntime.presetTable(presets[which]));
                        } else if (which == presets.length) {
                            showCustomOverlayPaletteDialog();
                        } else {
                            showOverlayListDialog();
                        }
                    } catch (Throwable failure) {
                        toast("Could not apply the overlay colours");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Edits the global mapping: the recurring brand colours and their targets. */
    private void showCustomOverlayPaletteDialog() {
        String table = MorpheSettings.effectiveString(RunnaSettings.OVERLAY_COLORS, "");
        Map<String, String> current = RunnaOverlayRuntime.normaliseMapping(
                RunnaOverlayColours.parse(table) == null
                        ? new LinkedHashMap<>()
                        : RunnaOverlayColours.parse(table).global);

        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        body.setPadding(pad, pad / 2, pad, 0);
        scroll.addView(body);

        String[] keys = RunnaOverlayColours.BRAND_KEYS;
        String[] labels = RunnaOverlayColours.BRAND_LABELS;
        Map<String, android.widget.EditText> inputs = new LinkedHashMap<>();
        for (int i = 0; i < keys.length; i++) {
            String stock = RunnaOverlayColours.normaliseHex(keys[i]);
            TextView label = new TextView(this);
            label.setText(labels[i] + "  (" + stock + ")");
            label.setTextSize(13);
            label.setPadding(0, pad / 2, 0, dp(2));
            body.addView(label);

            android.widget.EditText input = new android.widget.EditText(this);
            String chosen = current.get(stock.toLowerCase(java.util.Locale.US));
            input.setText(chosen == null ? stock : chosen);
            input.setTextSize(14);
            input.setTypeface(Typeface.MONOSPACE);
            input.setSingleLine(true);
            body.addView(input);
            inputs.put(stock, input);
        }

        new AlertDialog.Builder(this)
                .setTitle("Custom palette")
                .setView(scroll)
                .setPositiveButton("Apply", (dialog, which) -> {
                    try {
                        Map<String, String> mapping = new LinkedHashMap<>();
                        for (Map.Entry<String, android.widget.EditText> entry : inputs.entrySet()) {
                            String chosen = RunnaOverlayColours.normaliseHex(entry.getValue()
                                    .getText() == null ? "" : entry.getValue().getText().toString());
                            if (chosen == null) {
                                throw new IllegalArgumentException(entry.getKey());
                            }
                            if (chosen.equalsIgnoreCase(entry.getKey())) continue;
                            mapping.put(entry.getKey().toLowerCase(java.util.Locale.US), chosen);
                        }
                        applyOverlayTable(RunnaOverlayRuntime.setGlobal(
                                MorpheSettings.effectiveString(RunnaSettings.OVERLAY_COLORS, ""),
                                mapping));
                    } catch (Throwable failure) {
                        toast("Invalid colour value — use #RRGGBB");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Lists the app's overlays so a single one can be overridden. */
    private void showOverlayListDialog() {
        List<String> overlays = RunnaOverlayRuntime.overlays(this);
        if (overlays.isEmpty()) {
            toast("No overlays found in this build");
            return;
        }
        String[] labels = new String[overlays.size()];
        String table = MorpheSettings.effectiveString(RunnaSettings.OVERLAY_COLORS, "");
        for (int i = 0; i < overlays.size(); i++) {
            String name = overlays.get(i);
            Map<String, String> own = RunnaOverlayRuntime.overridesOf(table, name);
            labels[i] = RunnaOverlayRuntime.overlayLabel(name)
                    + (own.isEmpty() ? "" : "  ·  " + own.size() + " override(s)");
        }

        new AlertDialog.Builder(this)
                .setTitle("Individual overlays")
                .setItems(labels, (dialog, which) -> showOverlayEditor(overlays.get(which)))
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Edits one overlay's colour tokens: every colour the asset actually uses. */
    private void showOverlayEditor(String name) {
        List<String> tokens = RunnaOverlayRuntime.overlayColours(this, name);
        if (tokens.isEmpty()) {
            toast("No colours in this overlay");
            return;
        }
        String table = MorpheSettings.effectiveString(RunnaSettings.OVERLAY_COLORS, "");
        Map<String, String> own = RunnaOverlayRuntime.overridesOf(table, name);

        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        body.setPadding(pad, pad / 2, pad, 0);
        scroll.addView(body);

        Map<String, android.widget.EditText> inputs = new LinkedHashMap<>();
        for (String stock : tokens) {
            TextView label = new TextView(this);
            label.setText(stock);
            label.setTextSize(13);
            label.setTypeface(Typeface.MONOSPACE);
            label.setPadding(0, pad / 2, 0, dp(2));
            body.addView(label);

            android.widget.EditText input = new android.widget.EditText(this);
            String chosen = own.get(stock.toLowerCase(java.util.Locale.US));
            input.setText(chosen == null ? stock : chosen);
            input.setTextSize(14);
            input.setTypeface(Typeface.MONOSPACE);
            input.setSingleLine(true);
            body.addView(input);
            inputs.put(stock, input);
        }

        new AlertDialog.Builder(this)
                .setTitle(RunnaOverlayRuntime.overlayLabel(name))
                .setView(scroll)
                .setPositiveButton("Apply", (dialog, which) -> {
                    try {
                        Map<String, String> mapping = new LinkedHashMap<>();
                        for (Map.Entry<String, android.widget.EditText> entry : inputs.entrySet()) {
                            String chosen = RunnaOverlayColours.normaliseHex(entry.getValue()
                                    .getText() == null ? "" : entry.getValue().getText().toString());
                            if (chosen == null) {
                                throw new IllegalArgumentException(entry.getKey());
                            }
                            if (chosen.equalsIgnoreCase(entry.getKey())) continue;
                            mapping.put(entry.getKey().toLowerCase(java.util.Locale.US), chosen);
                        }
                        applyOverlayTable(RunnaOverlayRuntime.setOverrides(table, name, mapping));
                    } catch (Throwable failure) {
                        toast("Invalid colour value — use #RRGGBB");
                    }
                })
                .setNeutralButton("Reset", (dialog, which) ->
                        applyOverlayTable(RunnaOverlayRuntime.setOverrides(table, name, null)))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void applyOverlayTable(String table) {
        if (table == null) {
            toast("Invalid colour value — use #RRGGBB");
            return;
        }
        try {
            MorpheSettings.setString(RunnaSettings.OVERLAY_COLORS, table);
            recreate();
            toast(RunnaOverlayRuntime.isStockTable(table)
                    ? "Stock overlays restored — restart Runna to apply"
                    : "Overlay colours saved — restart Runna to apply");
        } catch (Throwable failure) {
            toast("Could not save the overlay colours");
        }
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
