package app.template.extension.phaseai.claude;

/** Selected-patch registry for Claude; patches rewrite the public methods to return true. */
public final class ClaudeSettingsStatus {
    private static boolean sentry;
    private static boolean datadog;
    private static boolean analytics;
    private static boolean accountSwitcher;

    private ClaudeSettingsStatus() {}

    public static boolean accountSwitcher() {
        return accountSwitcher;
    }

    public static boolean sentry() {
        return sentry;
    }

    public static boolean datadog() {
        return datadog;
    }

    public static boolean analytics() {
        return analytics;
    }

    public static void setInstalledForTests(String name, boolean installed) {
        if ("sentry".equals(name)) sentry = installed;
        else if ("datadog".equals(name)) datadog = installed;
        else if ("analytics".equals(name)) analytics = installed;
        else if ("accountSwitcher".equals(name)) accountSwitcher = installed;
        else throw new IllegalArgumentException("Unknown status: " + name);
    }
}
