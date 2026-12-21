package app.template.extension.ninjavpn;

import app.template.extension.shared.settings.Setting;

/** Typed Ninja VPN Morphe preferences. Keys are stable and shared by UI and hooks. */
public final class NinjaSettings {
    public static final String FAVOURITE_COUNTRY = "ninjavpn_favourite_country";

    private NinjaSettings() {
    }

    public static Setting<?>[] definitions() {
        return new Setting<?>[] {
                new Setting<>(FAVOURITE_COUNTRY, String.class, "", "", true),
        };
    }
}
