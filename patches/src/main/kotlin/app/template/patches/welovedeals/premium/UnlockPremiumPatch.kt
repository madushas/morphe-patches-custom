package app.template.patches.welovedeals.premium

import app.morphe.patcher.patch.rawResourcePatch
import app.template.patches.shared.Constants.WE_LOVE_DEALS_COMPATIBILITY
import app.template.patches.shared.Replacement
import app.template.patches.shared.byteArrayOf
import java.io.RandomAccessFile

/**
 * Unlocks We Love Deals' premium content by forcing the user's entitlement flag.
 *
 * ## Where the entitlement lives
 *
 * The app is Flutter: all logic is AOT Dart in `libapp.so` (arm64, compressed
 * pointers, Dart 3.12.2). The entitlement is a single boolean on the user model —
 * `User.has_active_subscription` (object field `field_27`) — parsed from the server
 * JSON in exactly two places, both verified with blutter (Dart AOT snapshot
 * disassembler) against build 1.2.0 (vc 87):
 *
 *  1. `User.updateFromJson` @ `0x4e1888`: `bl User::_asBool` → `stur w0, [x1, #0x27]`
 *  2. `User.fromJson`       @ `0x5d5374`: `bl User::_asBool` → local kept for the
 *     factory-allocated User (stored into `field_27` at the end)
 *
 * `_asBool` maps the server's `has_active_subscription` JSON value to a Dart bool.
 * Every premium gate in the app (the redeem screen's
 * `NoSubscriptionSlideupContent` paywall slide-up, gated deals and coupons) branches
 * on this field — the redeem path literally tests the boolean's compressed-pointer
 * bit pattern (`tbnz w1, #4` = "is it `false`?" — `true` is `NULL+0x20`, `false` is
 * `NULL+0x30` in this snapshot, with NULL in register x22).
 *
 * ## The patch
 *
 * Replace each `bl User::_asBool` with `add x0, x22, #0x20` — the canonical
 * materialisation of Dart `true` in this snapshot — so the parsed value is
 * `true` regardless of what the server sends. Four bytes per site; the surrounding
 * 16-byte patterns below are unique in the whole 8.2 MB snapshot (verified by
 * exhaustive scan), so the replacement is unambiguous.
 *
 * ```
 * before:  ldr x4, [PP, #imm] ; bl User::_asBool ; ldur x1, [fp, #-8] ; ...
 * after:   ldr x4, [PP, #imm] ; add x0, x22, #0x20 ; ldur x1, [fp, #-8] ; ...
 * ```
 *
 * ## Honest scope
 *
 * This unlocks the client-side gate: the paywall slide-up stops appearing and
 * premium UI paths execute. Coupon *redemption codes* are issued by vendors and
 * validated server-side (the `/subscriptions/` endpoints, redemption endpoints), so
 * anything the
 * backend re-verifies stays server-gated — same classification as the Skillshare
 * patch. The flag is re-derived on every session refresh (`SessionManager.refreshSession`
 * → `updateFromJson`), so the patch holds for the whole app lifetime, not just the
 * first parse.
 */
private data class BoolSite(
    val description: String,
    val pattern: String,
)

/**
 * Both `bl User::_asBool` call sites that feed `User.has_active_subscription`,
 * each anchored by the 12 surrounding bytes (unique in the snapshot).
 *
 * The patched instruction is always at offset +4: `bl` → `add x0, x22, #0x20`
 * (`0x910082c0`), i.e. bytes `c0 82 00 91` little-endian.
 */
private val BOOL_SITES = listOf(
    BoolSite(
        description = "User.updateFromJson (session refresh path)",
        // ldr x4,[PP,#0x5e0]; bl _asBool; ldur x1,[fp,#-8]; stur w0,[x1,#0x27]
        pattern = "64f342f909000094a1835ff8207002b8",
    ),
    BoolSite(
        description = "User.fromJson (login/createSession path)",
        // ldr x4,[PP,#0x198]; bl _asBool; ldur x1,[fp,#-8]; ldr x2,[PP,#0x3ae8]
        pattern = "64cf40f94e31fc97a1835ff862775df9",
    ),
)

/** `add x0, x22, #0x20` — the Dart `true` singleton (x22 = NULL register). */
private const val TRUE_INSTR = "c0820091"

@Suppress("unused")
val welovedealsUnlockPremiumPatch = rawResourcePatch(
    name = "Unlock premium",
    description = "Forces User.has_active_subscription to true in the Dart AOT snapshot " +
        "(both JSON parse sites), which is the flag every premium gate in the app " +
        "branches on - the redeem screen's paywall slide-up and gated deals/coupons. " +
        "Vendor-issued redemption codes and anything the backend re-validates stay " +
        "server-gated.",
    default = true,
) {
    compatibleWith(WE_LOVE_DEALS_COMPATIBILITY)

    execute {
        val path = "lib/arm64-v8a/libapp.so"
        val target = get(path, true)
        if (!target.exists()) return@execute

        var patched = 0
        RandomAccessFile(target, "rw").use { raf ->
            BOOL_SITES.forEach { site ->
                val pattern = byteArrayOf(site.pattern)
                val replacement = byteArrayOf(site.pattern).also {
                    byteArrayOf(TRUE_INSTR).copyInto(it, 4)
                }
                val fileLen = raf.length()
                val buf = ByteArray(pattern.size)

                // scan the whole library for the unique pattern, patch the bl slot
                var offset = 0L
                var found = 0
                while (offset + pattern.size <= fileLen) {
                    raf.seek(offset)
                    raf.readFully(buf)
                    if (buf.contentEquals(pattern)) {
                        raf.seek(offset)
                        raf.write(replacement)
                        found++
                    }
                    offset += 1
                }
                if (found != 1) {
                    throw IllegalStateException(
                        "We Love Deals ${site.description}: expected exactly 1 match for " +
                            "${site.pattern}, found $found — snapshot layout changed, " +
                            "re-run blutter and refresh the pattern",
                    )
                }
                patched++
            }
        }
        println("[We Love Deals premium] patched $patched/${BOOL_SITES.size} entitlement parse sites")
    }
}