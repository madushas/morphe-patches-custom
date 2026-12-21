package app.template.patches.ninjavpn.premium

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.patch
import app.template.patches.ninjavpn.requireUniqueMethod
import app.template.patches.shared.Constants.NINJAVPN_COMPATIBILITY
import app.template.patches.shared.clearBody

/*
 * Ninja VPN 1.4.8 client-side premium anchors.
 *
 * The community rushiranpise patch for 1.4.7 uses three edits:
 *   A) core/c.f()Z (isPremium check) -> true, so Dashboard sets h.r = PREMIUM
 *   B) Premium$Mode.get(Purchase) -> PREMIUM
 *   C) k0.a(k0)Z (upgrade-sheet gate) -> false
 *
 * 1.4.8 renamed the R8-mangled isPremium and gate classes:
 *   A) Le6;->g()Z is the premium-token presence check (C != null); Dashboard.y()
 *      sets h.r = Premium$Mode.PREMIUM when it returns true.
 *   B) Lapp/ninjavpn/android/app/revenue/subscription/Premium$Mode;->get(Ltw0;)
 *      is unchanged and still reads the "purchaseState" field.
 *   C) Lapp/ninjavpn/android/app/h;->f()Z is the upgrade/connect gate that opens
 *      SheetUpgrade when the state is not PREMIUM.
 *
 * All three are fail-closed fingerprints and the upstream tier (Play Billing token
 * and server-flagged premium datacenters) is untouched.
 */
internal val NinjaIsPremium = Fingerprint(
    definingClass = "Le6;",
    name = "g",
    returnType = "Z",
    parameters = emptyList(),
)

internal val NinjaPremiumModeGet = Fingerprint(
    definingClass = "Lapp/ninjavpn/android/app/revenue/subscription/Premium\$Mode;",
    name = "get",
    returnType = "Lapp/ninjavpn/android/app/revenue/subscription/Premium\$Mode;",
    parameters = listOf("Ltw0;"),
)

internal val NinjaUpgradeGate = Fingerprint(
    definingClass = "Lapp/ninjavpn/android/app/h;",
    name = "f",
    returnType = "Z",
    parameters = emptyList(),
)

/**
 * Enables Ninja VPN's client-side premium state, matching the community 1.4.7
 * Unlock Premium patch adapted to the 1.4.8 R8 renames.
 *
 * This only flips client-side state (isPremium, billing mode and the upgrade gate).
 * The purchase token sent to the Ninja edge and the server-flagged premium servers,
 * plus the Play Integrity protect exchange, remain server-side; no server entitlement
 * is forged.
 */
@Suppress("unused")
val ninjaUnlockPremiumPatch = patch(
    name = "Unlock Premium",
    description = "Enables Ninja VPN's client-side premium state: isPremium returns true, " +
        "Premium\$Mode.get resolves to PREMIUM and the upgrade-sheet gate is suppressed. " +
        "Client-side only: Play Billing tokens, server-flagged premium servers and the " +
        "Play Integrity protect exchange remain server-side.",
    default = true,
) {
    compatibleWith(NINJAVPN_COMPATIBILITY)

    execute {
        NinjaIsPremium.requireUniqueMethod("e6.g() isPremium").apply {
            clearBody()
            addInstructions(0, "const/4 v0, 0x1\nreturn v0")
        }

        NinjaPremiumModeGet.requireUniqueMethod("Premium\$Mode.get(Purchase)").apply {
            clearBody()
            addInstructions(
                0,
                "sget-object v0, Lapp/ninjavpn/android/app/revenue/subscription/" +
                    "Premium\$Mode;->PREMIUM:Lapp/ninjavpn/android/app/revenue/subscription/" +
                    "Premium\$Mode;\nreturn-object v0",
            )
        }

        NinjaUpgradeGate.requireUniqueMethod("h.f() upgrade gate").apply {
            clearBody()
            addInstructions(0, "const/4 v0, 0x0\nreturn v0")
        }
    }
}
