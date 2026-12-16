package app.template.extension.mydialog;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * The "Morphe settings" row inside MyDialog's own settings surfaces.
 *
 * MyDialog's screens are JavaScript (React Native), so the entry cannot be a real
 * list item. Instead a native row is placed in the activity's content view
 * (outside React Native's managed hierarchy, so reconciliation can never remove
 * it), positioned from a stable text marker on the host screen — the row directly
 * above it, spanning the list width. The row is visible only while a marker is on
 * screen and re-positions on every layout pass so it follows scrolling.
 *
 * MARKERS (18.7.3, verified on device):
 *  - "Settings" on the app's features/menu screen — the row sits directly above
 *    the app's own Settings entry, the app's settings launcher list.
 *  - "Username" on the app's settings screen — the row sits above the first row,
 *    i.e. at the top of the settings list.
 *  - "Device ID" / "ID ⚡<patch version>" (patched footer, kept for older
 *    fixtures that still ship the footer row) — 18.7.3 does NOT ship it.
 *
 * Localization caveat: markers are English labels; on a non-English UI the row
 * simply stays hidden and the launcher long-press shortcut remains the entry.
 *
 * Styling follows MyDialog's own light palette: light-grey card surface,
 * dark label, Dialog-orange chevron — the same tokens the native settings page
 * uses, so the row reads as part of the page.
 *
 * Hooks never throw: any failure leaves the app exactly as stock.
 */
public final class MyDialogEntry {
    // Stable on-screen text markers the row anchors above, in fallback order
    // (18.7.3 verified on device: the settings page has NO Device-ID footer row).
    private static final String[] MARKERS = {
            "Username",   // app's settings screen: above the first row (top of the list)
            "Settings",   // app's features/menu screen: above the app's Settings row
            "Device ID",  // fixtures that still ship the footer row
    };
    /** The footer label after the FAB patch rewrites it: "ID ⚡<patch version>". */
    private static final String PATCHED_MARKER_PREFIX = "ID ⚡";
    private static final long SCAN_INTERVAL_MS = 250;

    // MyDialog's own palette (same tokens as MyDialogSettingsActivity).
    private static final int SURFACE = 0xFFF6F6F6;
    private static final int TEXT_PRIMARY = 0xFF333333;
    private static final int ACCENT = 0xFFF26522;

    private static boolean wired = false;
    private static boolean dumpedOnce = false;
    private static FrameLayout row;
    private static ViewGroup contentRoot;
    private static long lastScan;
    private static Runnable ticker;

    /** Collects a short list of visible texts for the one-shot diagnostic log. */
    private static void dumpTexts(ViewGroup root, StringBuilder sb, int depth) {
        if (depth > 256 || sb.length() > 700) return;
        for (int i = 0; i < root.getChildCount() && sb.length() < 700; i++) {
            View child = root.getChildAt(i);
            if (child instanceof TextView) {
                CharSequence t = ((TextView) child).getText();
                if (t != null && t.length() > 1) sb.append('[').append(t).append("] ");
            } else if (child instanceof ViewGroup) {
                dumpTexts((ViewGroup) child, sb, depth + 1);
            }
        }
    }

    /**
     * Reconciles the row with the CURRENT content view. React Native's
     * bridgeless runtime re-sets the activity's content view (rebuilding
     * ContentFrameLayout) on host events, which silently discards any view we
     * added — so every tick re-wires the row into the fresh content view if
     * it vanished, then re-positions it.
     */
    private static void reconcile(final Activity activity) {
        try {
            ViewGroup content = activity.findViewById(android.R.id.content);
            if (content == null) return;
            if (content != contentRoot || row == null || row.getParent() == null) {
                if (row != null && row.getParent() instanceof ViewGroup) {
                    ((ViewGroup) row.getParent()).removeView(row);
                }
                contentRoot = content;
                if (row == null) row = buildRow(activity);
                content.addView(row, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.START));
                row.setVisibility(View.GONE);
                content.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
                    @Override
                    public void onGlobalLayout() {
                        sync(activity);
                    }
                });
            }
            sync(activity);
        } catch (Throwable failure) {
            android.util.Log.w("MorpheMyDialog", "entry reconcile failed", failure);
        }
    }

    private MyDialogEntry() {
    }

    /**
     * Whether a rendered text is the settings-page footer label this row anchors to.
     *
     * Two states must both match: the stock label ("Device ID") and the patched
     * footer label the FAB patch writes ("ID ⚡<patch version>"). Matching the
     * version by prefix keeps the row working across patch releases without a
     * fresh edit. Label+value renders are accepted by prefix.
     */
    public static boolean isFooterMarker(final CharSequence text) {
        if (text == null) return false;
        final String s = text.toString();
        for (final String marker : MARKERS) {
            if (s.equals(marker)) return true;
        }
        // label+value render: "Device ID: 7712..." — colon-separated only,
        // so "Device ID Card" (a different row) is not mistaken for the footer.
        for (final String marker : MARKERS) {
            if (s.startsWith(marker) && s.length() > marker.length()
                    && s.charAt(marker.length()) == ':') {
                return true;
            }
        }
        // Patched footer label: "ID ⚡5.4", "ID ⚡5.4: 7712...". The patch
        // version bumps per release, so the version digits are not matched
        // literally — only their shape is.
        if (s.startsWith(PATCHED_MARKER_PREFIX)) {
            String rest = s.substring(PATCHED_MARKER_PREFIX.length()).trim();
            int colon = rest.indexOf(':');
            String version = colon >= 0 ? rest.substring(0, colon) : rest;
            return version.matches("[0-9][0-9.]*");
        }
        return false;
    }

    /** The activity the live ticker is currently watching, or null. */
    private static java.lang.ref.WeakReference<Activity> watched;

    public static void attach(final Activity activity) {
        try {
            final Activity current = watched == null ? null : watched.get();
            // Re-wire when the ticker is dead (its activity was destroyed — the
            // process survives activity recreation) or watching another activity.
            // Wiring only once per process was the bug: after any recreation
            // (rotation, relaunch under a new activity) the row was never re-added.
            if (ticker == null || row == null || current != activity) {
                wired = true;
                final java.lang.ref.WeakReference<Activity> ref = new java.lang.ref.WeakReference<>(activity);
                watched = ref;
                // Self-healing tick: survives content-view replacement (the layout
                // listener does not). Holds the activity weakly and disarms itself
                // once the activity is destroyed, so the next activity re-wires.
                ticker = new Runnable() {
                    @Override
                    public void run() {
                        Activity a = ref.get();
                        if (a == null || a.isDestroyed() || a.isFinishing()) {
                            ticker = null;
                            watched = null;
                            wired = false;
                            return;
                        }
                        reconcile(a);
                        a.getWindow().getDecorView().postDelayed(this, 300);
                    }
                };
                activity.getWindow().getDecorView().post(ticker);
            }
            reconcile(activity);
        } catch (Throwable failure) {
            android.util.Log.w("MorpheMyDialog", "entry attach failed", failure);
        }
    }

    /** Re-position/visibility pass; cheap when throttled, silent on any failure. */
    private static void sync(Activity activity) {
        try {
            if (!wired || row == null || contentRoot == null) return;
            long now = android.os.SystemClock.uptimeMillis();
            if (now - lastScan < SCAN_INTERVAL_MS) return;
            lastScan = now;

            int[] contentOrigin = new int[2];
            contentRoot.getLocationOnScreen(contentOrigin);

            View markerView = findFooterMarkerView(contentRoot);
            if (markerView == null) {
                if (row.getVisibility() != View.GONE) {
                    android.util.Log.i("MorpheMyDialog", "entry hidden (marker gone)");
                }
                row.setVisibility(View.GONE);
                // One-shot diagnostic of what the scan actually sees on this screen.
                if (!dumpedOnce) {
                    dumpedOnce = true;
                    StringBuilder sb = new StringBuilder();
                    dumpTexts(contentRoot, sb, 0);
                    android.util.Log.i("MorpheMyDialog", "entry marker absent; visible texts: " + sb);
                }
                return;
            }
            if (row.getVisibility() != View.VISIBLE) {
                android.util.Log.i("MorpheMyDialog", "entry marker found at "
                    + markerView.getWidth() + "x" + markerView.getHeight());
            }
            dumpedOnce = false;

            // The row sits directly above the marker's list row, spanning the
            // content width like the other settings rows.
            int[] markerOnScreen = new int[2];
            markerView.getLocationOnScreen(markerOnScreen);

            int rowHeight = dp(activity, 52);
            int sideInset = dp(activity, 16);
            int left = sideInset;
            int top = markerOnScreen[1] - contentOrigin[1] - rowHeight - dp(activity, 6);
            if (top < dp(activity, 8)) top = dp(activity, 8);

            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) row.getLayoutParams();
            params.leftMargin = left;
            params.topMargin = top;
            params.width = contentRoot.getWidth() - 2 * sideInset;
            params.height = rowHeight;
            row.setLayoutParams(params);
            row.setVisibility(View.VISIBLE);
        } catch (Throwable ignored) {
        }
    }

    /**
     * First visible TextView whose text is any marker, or null. Iterative BFS with a
     * node budget: this app's React Native view trees exceed the old depth cap, so a
     * depth-limited DFS never reached the settings rows (the row parked top-left).
     */
    /**
     * The marker view the row anchors above, or null: the shallowest visible
     * TextView matching ANY marker. Single-pass BFS (not per-marker priority —
     * the per-marker variant doubled the traversal cost and, on this app's
     * trees, could not reach the deep Username card before its budget ran out).
     *
     * Iterative BFS with a node budget: this app's React Native view trees
     * exceed the old 256-level depth cap, so the depth-limited DFS never
     * reached the settings rows and the row parked at the top-left corner.
     */
    private static View findFooterMarkerView(ViewGroup root) {
        final int budget = 30_000;
        java.util.ArrayDeque<View> queue = new java.util.ArrayDeque<>(512);
        queue.add(root);
        int visited = 0;
        while (!queue.isEmpty() && visited++ < budget) {
            View node = queue.poll();
            if (!(node instanceof ViewGroup)) continue;
            ViewGroup group = (ViewGroup) node;
            if (group.getVisibility() != View.VISIBLE) continue;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child instanceof TextView && isFooterMarker(((TextView) child).getText())) {
                    return child;
                }
                if (child instanceof ViewGroup) queue.add(child);
            }
        }
        return null;
    }

    private static FrameLayout buildRow(final Activity activity) {
        FrameLayout card = new FrameLayout(activity);
        GradientDrawable bg = new GradientDrawable();
        // MyDialog's own card surface, so the entry reads as part of the page.
        bg.setColor(SURFACE);
        bg.setCornerRadius(dp(activity, 14));
        card.setBackground(bg);
        card.setClickable(true);
        card.setFocusable(true);
        card.setPadding(dp(activity, 16), 0, dp(activity, 16), 0);
        card.setOnClickListener(v -> {
            try {
                activity.startActivity(new android.content.Intent(activity, MyDialogSettingsActivity.class));
            } catch (Throwable ignored) {
            }
        });

        TextView label = new TextView(activity);
        label.setText("Morphe settings");
        label.setTextColor(TEXT_PRIMARY);
        label.setTextSize(15);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(label, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT,
            Gravity.START | Gravity.CENTER_VERTICAL));

        TextView chevron = new TextView(activity);
        chevron.setText("›");
        chevron.setTextColor(ACCENT);
        chevron.setTextSize(20);
        chevron.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(chevron, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT,
            Gravity.END | Gravity.CENTER_VERTICAL));

        return card;
    }

    private static int dp(Activity activity, int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
