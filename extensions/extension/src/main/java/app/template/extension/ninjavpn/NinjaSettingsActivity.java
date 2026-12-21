package app.template.extension.ninjavpn;

import android.app.AlertDialog;
import android.os.Bundle;
import android.widget.LinearLayout;
import app.template.extension.shared.settings.MorpheSettings;
import app.template.extension.shared.settings.MorpheSettingsActivity;
import app.template.extension.shared.settings.MorpheTheme;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Ninja VPN's native Morphe settings page. */
public final class NinjaSettingsActivity extends MorpheSettingsActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        MorpheSettings.init(this, NinjaSettings.definitions());
        super.onCreate(savedInstanceState);
    }

    @Override
    protected MorpheTheme theme() {
        return MorpheTheme.fromHostTheme(this);
    }

    @Override
    protected String appTitle() {
        return "Morphe settings";
    }

    @Override
    protected void buildContent(LinearLayout root) {
        section("Servers");
        String favourite = NinjaFavourites.favourite();
        String summary = favourite.isEmpty()
                ? "None - the app keeps its latency/best-server order"
                : favourite + " - " + displayName(favourite) + " is pinned first";
        optionRow(
                "Favourite country",
                summary,
                NinjaSettingsStatus.installed(NinjaSettings.FAVOURITE_COUNTRY),
                this::pickFavourite);
        note("The favourite is applied when the edge manifest is parsed. It only reorders "
                + "servers: premium-only servers still open the upgrade sheet.");

        section("Static changes");
        note("Ads, Firebase Analytics, the app event upload, consent/referrer/rating "
                + "prompts and dead WorkManager components are removed at patch time. "
                + "They are not runtime switches.");

        pauseControl();
        backupControls();
        aboutControls();
    }

    private void pickFavourite() {
        String[] codes = Locale.getISOCountries();
        List<String> sorted = new ArrayList<>(Arrays.asList(codes));
        sorted.sort(Comparator.comparing(this::displayName));
        String current = NinjaFavourites.favourite();

        String[] labels = new String[sorted.size() + 1];
        labels[0] = "None";
        int selected = 0;
        for (int index = 0; index < sorted.size(); index++) {
            String code = sorted.get(index);
            labels[index + 1] = code + " - " + displayName(code);
            if (code.equalsIgnoreCase(current)) selected = index + 1;
        }

        new AlertDialog.Builder(this)
                .setTitle("Favourite country")
                .setSingleChoiceItems(labels, selected, (dialog, which) -> {
                    NinjaFavourites.setFavourite(which == 0 ? "" : sorted.get(which - 1));
                    dialog.dismiss();
                    recreate();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private String displayName(String code) {
        try {
            String name = new Locale("", code).getDisplayCountry(Locale.getDefault());
            return name == null || name.isEmpty() ? code : name;
        } catch (Throwable ignored) {
            return code;
        }
    }

    @Override
    protected String aboutText() {
        return "Morphe patches for Ninja VPN\n"
                + "Favourite server, ad/telemetry removal and manifest debloat.\n"
                + "Premium entitlement is validated by the VPN service and stays untouched.";
    }

    @Override
    protected void onQuickSetup(String name) {
        // Individual controls remain the primary interface.
    }
}
