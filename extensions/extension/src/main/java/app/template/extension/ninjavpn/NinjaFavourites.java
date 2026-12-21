package app.template.extension.ninjavpn;

import android.content.Context;
import app.template.extension.shared.settings.MorpheSettings;

import java.util.List;

/**
 * Runtime hook for the favourite-country feature.
 *
 * <p>Called from the patched {@code NinjaVPN.onCreate} (initialise the preference store)
 * and from the patched {@code ml0.b} manifest parser (pin the favourite before the
 * country list is published). Every method fails open: a missing preference, a renamed
 * field or an unavailable store must never take the VPN down.
 */
public final class NinjaFavourites {
    private NinjaFavourites() {
    }

    public static void init(Context context) {
        try {
            MorpheSettings.init(context, NinjaSettings.definitions());
            NinjaSettingsStatus.enable(NinjaSettings.FAVOURITE_COUNTRY);
        } catch (Throwable ignored) {
            // Fail open: the stock order stays.
        }
    }

    public static String favourite() {
        try {
            String value = MorpheSettings.effectiveString(NinjaSettings.FAVOURITE_COUNTRY, "");
            return value == null ? "" : value.trim().toUpperCase();
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static void setFavourite(String code) {
        try {
            MorpheSettings.setString(
                    NinjaSettings.FAVOURITE_COUNTRY, code == null ? "" : code.trim().toUpperCase());
        } catch (Throwable ignored) {
        }
    }

    /**
     * Moves the favourite {@code Country} to index 0. The country code lives in the
     * public field {@code f} of {@code app.ninjavpn.android.vpn.parcels.Country}.
     */
    public static void pin(List countries) {
        try {
            pinCountry(countries, favourite());
        } catch (Throwable ignored) {
            // Fail open: keep the app's latency/best-server order.
        }
    }

    /** Pure ordering core, unit-tested without an Android runtime. */
    public static void pinCountry(List countries, String favourite) {
        if (favourite == null || favourite.isEmpty() || countries == null || countries.isEmpty()) {
            return;
        }
        for (int index = 0; index < countries.size(); index++) {
            Object country = countries.get(index);
            if (country == null) continue;
            Object code;
            try {
                code = country.getClass().getField("f").get(country);
            } catch (Throwable ignored) {
                continue;
            }
            if (favourite.equalsIgnoreCase(String.valueOf(code))) {
                if (index != 0) {
                    countries.remove(index);
                    countries.add(0, country);
                }
                return;
            }
        }
    }
}
