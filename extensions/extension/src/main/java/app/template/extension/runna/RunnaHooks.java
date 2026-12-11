package app.template.extension.runna;

import android.content.Context;
import app.template.extension.shared.settings.MorpheSettings;
import app.template.extension.shared.settings.Setting;

/** Runtime hooks for Runna. Patched bridge methods call these instead of doing the work themselves. */
public final class RunnaHooks {
    private RunnaHooks() {
    }

    public static void onApplicationCreate(Context context) {
        try {
            MorpheSettings.init(context, definitions());
        } catch (Throwable ignored) {
            // Fail open: hooks read stock behavior when settings cannot initialize.
        }
    }

    /** The analytics bridge methods resolve their promise with null and return when true. */
    public static boolean disableFirebaseAnalytics() {
        return MorpheSettings.effectiveBoolean(RunnaSettings.FIREBASE_ANALYTICS, false);
    }

    /** The Facebook app-events bridge methods return early when true; login is untouched. */
    public static boolean disableFacebookEvents() {
        return MorpheSettings.effectiveBoolean(RunnaSettings.FACEBOOK_EVENTS, false);
    }

    /** Intercom event logging is skipped (Support stays functional) when true. */
    public static boolean disableIntercomEvents() {
        return MorpheSettings.effectiveBoolean(RunnaSettings.INTERCOM_EVENTS, false);
    }

    private static Setting<?>[] definitions() {
        return new Setting<?>[] {
                new Setting<>(RunnaSettings.FIREBASE_ANALYTICS, Boolean.class, true, false, true),
                new Setting<>(RunnaSettings.FACEBOOK_EVENTS, Boolean.class, true, false, true),
                new Setting<>(RunnaSettings.INTERCOM_EVENTS, Boolean.class, true, false, true),
        };
    }
}
