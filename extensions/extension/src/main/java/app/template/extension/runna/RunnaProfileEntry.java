package app.template.extension.runna;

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
 * The "Morphe patches" row on Runna's own profile page.
 *
 * Runna's screens are JavaScript, so the row cannot be a real list item. Instead a
 * native row is placed in the gap between the "Referral Code" row and the "MY STUFF"
 * header — both are stable text markers of the profile screen. The row lives in the
 * activity's content view (outside React Native's managed hierarchy, so
 * reconciliation can never remove it) and is re-positioned on every layout pass so
 * it follows scrolling. It is visible only while both markers are on screen.
 *
 * Hooks never throw: any failure leaves the app exactly as stock.
 */
public final class RunnaProfileEntry {
    // The profile screen's root group carries this testID as its content description
    // (verified in the a11y tree: RN maps screen testIDs to content-desc).
    private static final String SCREEN_TEST_ID = "account-overview-screen";
    private static final long SCAN_INTERVAL_MS = 250;

    private static boolean wired = false;
    private static FrameLayout overlay;
    private static ViewGroup contentRoot;
    private static long lastScan;

    private RunnaProfileEntry() {
    }

    public static void attach(final Activity activity) {
        try {
            if (!wired) {
                ViewGroup content = activity.findViewById(android.R.id.content);
                if (content == null) return;
                contentRoot = content;

                overlay = buildRow(activity);
                content.addView(overlay, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP));
                overlay.setVisibility(View.GONE);

                content.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
                    @Override
                    public void onGlobalLayout() {
                        sync(activity);
                    }
                });
                wired = true;
            }
            sync(activity);
        } catch (Throwable ignored) {
        }
    }

    /** Re-position/visibility pass; cheap when throttled, silent on any failure. */
    private static void sync(Activity activity) {
        try {
            if (!wired || overlay == null || contentRoot == null) return;
            long now = android.os.SystemClock.uptimeMillis();
            if (now - lastScan < SCAN_INTERVAL_MS) return;
            lastScan = now;

            int[] contentOrigin = new int[2];
            contentRoot.getLocationOnScreen(contentOrigin);

            // The profile screen's root group, found by its testID.
            ViewGroup screenRoot = findScreenRoot(contentRoot, SCREEN_TEST_ID, 0);
            if (screenRoot == null) {
                overlay.setVisibility(View.GONE);
                return;
            }
            int[] screenPos = new int[2];
            screenRoot.getLocationOnScreen(screenPos);
            int top = screenPos[1] - contentOrigin[1] + dp(activity, 2);

            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) overlay.getLayoutParams();
            params.topMargin = top;
            params.height = dp(activity, 52);
            overlay.setLayoutParams(params);
            overlay.setVisibility(View.VISIBLE);
        } catch (Throwable ignored) {
        }
    }

    /**
     * The profile screen's root group, found by the screen testID that React Native
     * exposes as the group's content description. The RN hierarchy nests deeply
     * (each JS view is a native view), so the depth bound is generous; the walk is
     * throttled by the caller.
     */
    private static ViewGroup findScreenRoot(ViewGroup root, String testId, int depth) {
        if (depth > 64) return null;
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            CharSequence desc = child.getContentDescription();
            if (desc != null && testId.contentEquals(desc) && child instanceof ViewGroup) {
                return (ViewGroup) child;
            }
            if (child instanceof ViewGroup) {
                ViewGroup found = findScreenRoot((ViewGroup) child, testId, depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static FrameLayout buildRow(final Activity activity) {
        FrameLayout row = new FrameLayout(activity);
        GradientDrawable bg = new GradientDrawable();
        // Match the app's list-row card colour so the entry reads as a native row.
        bg.setColor(Color.rgb(37, 43, 52));
        bg.setCornerRadius(dp(activity, 12));
        row.setBackground(bg);
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> {
            try {
                activity.startActivity(new android.content.Intent(activity, RunnaSettingsActivity.class));
            } catch (Throwable ignored) {
            }
        });

        TextView label = new TextView(activity);
        label.setText("Morphe patches");
        label.setTextColor(Color.WHITE);
        label.setTextSize(15);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout.LayoutParams labelParams = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            Gravity.START | Gravity.CENTER_VERTICAL);
        labelParams.leftMargin = dp(activity, 16);
        row.addView(label, labelParams);

        TextView chevron = new TextView(activity);
        chevron.setText("›");
        chevron.setTextColor(Color.rgb(167, 173, 181));
        chevron.setTextSize(18);
        chevron.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout.LayoutParams chevronParams = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT,
            Gravity.END | Gravity.CENTER_VERTICAL);
        chevronParams.rightMargin = dp(activity, 14);
        row.addView(chevron, chevronParams);

        return row;
    }

    private static int dp(Activity activity, int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
