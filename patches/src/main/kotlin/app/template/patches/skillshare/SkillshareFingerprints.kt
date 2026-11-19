package app.template.patches.skillshare

import app.morphe.patcher.Fingerprint

/**
 * Fingerprints for Skillshare 5.4.81 (versionCode 7706).
 *
 * This build keeps its application package names intact (unlike the Pluralsight
 * build, whose primary implementation classes are R8-renamed), so the model
 * classes below are stable anchors. Both entitlement predicates are plain
 * virtual methods on the API models, each with a single overload:
 *
 *   AppUser.isMember()Z        → `subscription != null`
 *   VideoMetadata.isLocked()Z  → `videoHashedID == null`
 *
 * Their bodies are 8 instructions over one local register each, which is what
 * makes a constant-return rewrite verifier-safe without growing `.locals`.
 */

/** AppUser.isMember()Z — reads `subscription` field, returns 1 if non-null. */
val isMemberBoolean = Fingerprint(
    definingClass = "Lcom/skillshare/skillshareapi/api/models/user/AppUser;",
    name = "isMember",
    returnType = "Z",
    parameters = emptyList(),
)

/**
 * VideoMetadata.isLocked()Z — reads `videoHashedID` field, returns 1 if null.
 *
 * This is the per-lesson lock flag the lesson list and the lesson-tap gate both
 * read; it is derived server-side (the API omits `video_hashed_id` for lessons
 * the account may not watch).
 */
val isLockedBoolean = Fingerprint(
    definingClass = "Lcom/skillshare/skillshareapi/api/models/VideoMetadata;",
    name = "isLocked",
    returnType = "Z",
    parameters = emptyList(),
)