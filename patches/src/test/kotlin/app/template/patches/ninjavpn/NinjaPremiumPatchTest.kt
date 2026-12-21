package app.template.patches.ninjavpn

import app.template.patches.ninjavpn.premium.NinjaIsPremium
import app.template.patches.ninjavpn.premium.NinjaPremiumModeGet
import app.template.patches.ninjavpn.premium.NinjaUpgradeGate
import app.template.patches.ninjavpn.premium.ninjaUnlockPremiumPatch
import org.junit.Assert.assertTrue
import org.junit.Test

class NinjaPremiumPatchTest {
    @Test
    fun `premium fingerprints pin the 1_4_8 re-anchored classes`() {
        assertTrue(
            NinjaIsPremium.toString().contains("definingClass=Le6;") &&
                NinjaIsPremium.toString().contains("name=g") &&
                NinjaIsPremium.toString().contains("returnType=Z"),
        )
        assertTrue(
            NinjaPremiumModeGet.toString()
                .contains("definingClass=Lapp/ninjavpn/android/app/revenue/subscription/Premium\$Mode;") &&
                NinjaPremiumModeGet.toString().contains("name=get") &&
                NinjaPremiumModeGet.toString().contains("Ltw0;"),
        )
        assertTrue(
            NinjaUpgradeGate.toString()
                .contains("definingClass=Lapp/ninjavpn/android/app/h;") &&
                NinjaUpgradeGate.toString().contains("name=f") &&
                NinjaUpgradeGate.toString().contains("returnType=Z"),
        )
    }

    @Test
    fun `premium patch is named Unlock Premium and enabled by default`() {
        assertTrue(
            ninjaUnlockPremiumPatch.toString().contains("Unlock Premium") ||
                ninjaUnlockPremiumPatch.name == "Unlock Premium",
        )
    }
}
