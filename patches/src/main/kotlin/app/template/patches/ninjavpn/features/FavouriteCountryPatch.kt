package app.template.patches.ninjavpn.features

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.patch
import app.template.patches.ninjavpn.NinjaApplicationCreate
import app.template.patches.ninjavpn.NinjaManifestParser
import app.template.patches.ninjavpn.callsMethod
import app.template.patches.ninjavpn.injectBeforeCall
import app.template.patches.ninjavpn.requireUniqueMethod
import app.template.patches.ninjavpn.settings.ninjaMorpheSettingsPatch
import app.template.patches.shared.Constants.NINJAVPN_COMPATIBILITY
import app.template.patches.shared.patchLog

private const val NINJA_FAVOURITES = "Lapp/template/extension/ninjavpn/NinjaFavourites;"

/**
 * Pins a user-chosen favourite country to the top of the server list.
 *
 * ## Recon (1.4.8)
 * The edge `manifest` response is parsed by `Lml0;->b(ILjava/lang/String;)V`. It builds
 * `ArrayList<Country>`, sorts it by latency (`Lsg;(2)`), then moves the fastest country
 * to the front and calls `arrayList2.addAll(list)`. `Country.f` is the ISO code shown by
 * the list row (`Ldt0;`). There is no favourite concept in the app.
 *
 * The hook moves the matching `Country` to index 0 just before `addAll`, after the
 * fastest-country logic, so the favourite wins. It only reorders the list; it never
 * changes a server's premium flag and never bypasses the premium upsell.
 */
@Suppress("unused")
val ninjaFavouriteCountryPatch = patch(
    name = "Favourite country",
    description = "Adds a \"Favourite country\" choice in Morphe settings and pins that " +
        "server to the top of the VPN list. Only reorders servers; premium-only servers " +
        "still show the upgrade sheet.",
    default = true,
) {
    category("Features")
    compatibleWith(NINJAVPN_COMPATIBILITY)
    extendWith("extensions/extension.mpe")
    dependsOn(ninjaMorpheSettingsPatch)

    execute {
        NinjaApplicationCreate
            .requireUniqueMethod("NinjaVPN.onCreate")
            .addInstructions(
                0,
                "invoke-static {p0}, $NINJA_FAVOURITES->init(Landroid/content/Context;)V",
            )

        NinjaManifestParser
            .requireUniqueMethod("ml0.b manifest parser")
            .injectBeforeCall(
                "ml0.b country list addAll",
                callsMethod("Ljava/util/ArrayList;", "addAll", "Z"),
                "invoke-static {v6}, $NINJA_FAVOURITES->pin(Ljava/util/List;)V",
            )

        patchLog("Ninja VPN favourite-country pin installed")
    }
}
