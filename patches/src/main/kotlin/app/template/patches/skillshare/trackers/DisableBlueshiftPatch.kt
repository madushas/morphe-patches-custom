package app.template.patches.skillshare.trackers

import app.morphe.patcher.patch.bytecodePatch
import app.template.patches.shared.Constants.SKILLSHARE_COMPATIBILITY
import app.template.patches.shared.returnVoid
import app.template.patches.skillshare.blueshiftInitialize
import app.template.patches.skillshare.blueshiftTrackAppOpen

/**
 * Removes Skillshare's Blueshift engagement SDK (push campaigns + in-app inbox).
 *
 * Blueshift is initialised from `Skillshare.onCreate()` with a `Configuration`
 * built for the notification channel, then immediately told about each app
 * open. It also owns 13 manifest components (`AlarmReceiver`,
 * `ScheduledPushReceiver`, `NetworkChangeListener`, `RequestQueueJobService`,
 * `BulkEventJobService`, `NotificationWorker`, three activities).
 *
 * WHY THIS IS A SEPARATE, OFF-BY-DEFAULT PATCH: unlike Sentry/Singular, Blueshift
 * is not purely passive analytics — it drives rich-push display and the in-app
 * message inbox, and the app-side `BlueshiftManager` resyncs the FCM token so
 * campaign targeting works. Neutralising it stops campaign/engagement tracking
 * but can also stop in-app messages and inbox content from appearing.
 *
 * The default tracker pass ([skillshareDisableTrackersPatch]) deliberately leaves
 * this off so push and in-app messaging keep working for everyone else.
 */
@Suppress("unused")
val skillshareDisableBlueshiftPatch = bytecodePatch(
    name = "Disable Blueshift engagement SDK",
    description = "No-ops Blueshift's SDK initialisation and app-open event, so no " +
        "campaign, push or in-app-message engagement data is sent. Off by default: " +
        "Blueshift also drives rich-push and the in-app inbox, so enabling this can " +
        "stop in-app messages and inbox content from appearing.",
    default = false,
) {
    compatibleWith(SKILLSHARE_COMPATIBILITY)

    execute {
        blueshiftInitialize.method.returnVoid()
        blueshiftTrackAppOpen.method.returnVoid()
    }
}