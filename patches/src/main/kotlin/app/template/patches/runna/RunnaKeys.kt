package app.template.patches.runna

/**
 * Runna Morphe switch keys. Mirrors the Java constants in
 * extensions/extension/src/main/java/app/template/extension/runna/RunnaSettings.java —
 * keep both sides in sync (the Java side is what the runtime reads, this side is what
 * the patch stamps).
 */
internal object RunnaKeys {
    const val FIREBASE_ANALYTICS = "runna_firebase_analytics"
    const val FACEBOOK_EVENTS = "runna_facebook_events"
    const val INTERCOM_EVENTS = "runna_intercom_events"
}
