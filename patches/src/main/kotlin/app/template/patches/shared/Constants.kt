// Multi-app Compatibility declarations for the merged patch bundle.
package app.template.patches.shared

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.SupportedAbi

object Constants {

    val PDB_COMPATIBILITY = Compatibility(
        name = "Pdb",
        packageName = "pdb.app",
        apkFileType = ApkFileType.APK,
        appIconColor = 0x6C5CE7,
        targets = listOf(AppTarget(version = "2.135.1", versionCode = 2709))
    )

    val SKILLSHARE_COMPATIBILITY = Compatibility(
        name = "Skillshare",
        packageName = "com.skillshare.Skillshare",
        // Single signed APK (no split splits), minSdk 21 / targetSdk 36.
        apkFileType = ApkFileType.APK,
        appIconColor = 0x00C06F,
        // Signer of the analyzed 5.4.81 build (CN=fuze.cc).
        signatures = setOf("da27959206fe1efefc8cbeb8922f6ff3a88f615135e663afef9fdfd82b83aaf4"),
        targets = listOf(
            AppTarget(version = "5.4.81", versionCode = 7706, minSdk = 21)
        )
    )

    val OFERHUB_COMPATIBILITY = Compatibility(
        name = "OferHub",
        packageName = "com.oferhub.app",
        // Split bundle (.apks): base + 30 config splits (languages/densities).
        apkFileType = ApkFileType.APKS,
        appIconColor = 0xF26522,
        // Signer of the analyzed 1.0.0 base APK (CN=Android, O=Google Inc.).
        signatures = setOf("cf63c2f9a5117ef7ebe6a3d0fd2754d7f6b7e584b4cd39e875dd7456df67778e"),
        targets = listOf(
            AppTarget(version = "1.0.0", versionCode = 5, minSdk = 24)
        )
    )

    val PLURALSIGHT_COMPATIBILITY = Compatibility(
        name = "Pluralsight",
        packageName = "com.pluralsight",
        // Split bundle (.apks) extracted from the Play store.
        apkFileType = ApkFileType.APKS,
        appIconColor = 0xF05A28,
        // Signer of the analyzed 2026.11.05 base APK (CN=Android, O=Google Inc.).
        signatures = setOf("8f7fc4fb327d54d6669dad0715f792fded4d353ffc6055b9750524b76ae31bcf"),
        targets = listOf(
            AppTarget(version = "2026.11.05", versionCode = 903935, minSdk = 32)
        )
    )

    val WE_LOVE_DEALS_COMPATIBILITY = Compatibility(
        name = "We Love Deals",
        packageName = "com.thina.welovedeals",
        // Split bundle (.apks): base + 30 config splits (languages/densities).
        apkFileType = ApkFileType.APKS,
        appIconColor = 0xE4002B,
        // Signer of the analyzed 1.2.0 base APK (CN=Android, O=Google Inc.).
        signatures = setOf("eb7eaf29abbe462c70dddc9e6ddead80a9ee53fbbbb32a0e02bd4c7c2836953a"),
        targets = listOf(
            AppTarget(version = "1.2.0", versionCode = 87, minSdk = 24)
        )
    )

    val MYDIALOG_COMPATIBILITY = Compatibility(
        name = "MyDialog",
        packageName = "net.omobio.dialogsc",
        apkFileType = ApkFileType.APK,
        appIconColor = 0xF26522,
        targets = listOf(AppTarget(version = "18.6.5", versionCode = 1130100213))
    )

    val HUTCH_COMPATIBILITY = Compatibility(
        name = "Hutch",
        packageName = "com.omobio.etisalatone",
        apkFileType = ApkFileType.APK,
        appIconColor = 0xEE1C25,
        // CN=EtISaLaToMoBiO — R8-shrunk RN build by Omobio, universal APK (4 ABIs).
        signatures = setOf("76700e2a20bf441efba368d36e1cfc186c2ef30053e1c5ecb3fec6e32233459d"),
        targets = listOf(
            AppTarget(version = "4.4.1", versionCode = 400426001, minSdk = 24)
        )
    )

    val MATERIAL_CAPSULE_COMPATIBILITY = Compatibility(
        name = "Material Capsule",
        packageName = "com.pryshedko.mtisland",
        // Split-APK XAPK: base + config.arm64_v8a/xxhdpi/en.
        apkFileType = ApkFileType.APKS,
        appIconColor = 0x6750A4,
        // Play-signing certificate of the base APK ("CN=Android, O=Google Inc.").
        signatures = setOf("63e05db5ac02a4147a134b5209edca396cce8c46a9edb09b3173d3d5c821341e"),
        targets = listOf(
            AppTarget(
                version = "17.3",
                // The XAPK ships only config.arm64_v8a native code.
                versionCodes = mapOf(SupportedAbi.ARM64_V8A to 173),
                minSdk = 32,
            )
        )
    )

    val TEXTNOW_COMPATIBILITY = Compatibility(
        name = "TextNow",
        packageName = "com.enflick.android.TextNow",
        // Split bundle: base.apk + split_config.arm64_v8a + density splits (.apks).
        apkFileType = ApkFileType.APKS,
        appIconColor = 0x00A8E1,
        signatures = setOf("1428a295a31d63d9e9361cf6c7b71a76b71bf5ff254f7549c7e6d9341e476354"),
        targets = listOf(
            // Replaces the earlier 6.1.0.1 target, which was a wrong (very old) download.
            AppTarget(version = "26.45.0.0", versionCode = 15780, minSdk = 29)
        )
    )

    val ADIDAS_RUNNING_COMPATIBILITY = Compatibility(
        name = "adidas Running",
        packageName = "com.runtastic.android",
        // Split-APK APKM bundle: base + config.arm64_v8a/xxxhdpi/xxhdpi + language splits.
        apkFileType = ApkFileType.APKS,
        appIconColor = 0x000000,
        signatures = setOf("08c2c1b48f633287e72f1f29f0fe664348b3fce4c12ddc8cafa66494268d9427"),
        targets = listOf(
            // 14.4.0 is the device-verified target: its PairIP uses **method extraction**,
            // which is fully recoverable from the DEX (see tools/pairip/gen_methods_from_dex.py
            // and resources/adidas40/depairip_methods.tsv). Verified on device: boots to the
            // real OnboardingActivity, 0 fatals, dark mode active.
            //
            // 14.12.1 runs the PairIP **full VM**: Application.onCreate / DI setup were
            // virtualized, so those bodies do not exist in the DEX and the VM has to stay
            // alive. The patch that supports it keeps VMRunner running, neutralises the
            // Java licence/signature surface and rewrites libpairipcore.so's abort stub so
            // the VM's integrity check can no longer kill the process. See
            // patches/adidas/pairip/BypassPairIpPatch.kt for the full map.
            AppTarget(
                version = "14.4.0",
                versionCodes = mapOf(SupportedAbi.ARM64_V8A to 2026011603),
                minSdk = 28,
            ),
            AppTarget(
                version = "14.12.1",
                versionCodes = mapOf(SupportedAbi.ARM64_V8A to 2026110512),
                minSdk = 29,
            ),
        )
    )

    val NIKE_RUN_CLUB_COMPATIBILITY = Compatibility(
        name = "Nike Run Club",
        packageName = "com.nike.plusgps",
        apkFileType = ApkFileType.APK,
        appIconColor = 0x111111,
        // Universal APK (arm64-v8a + armeabi-v7a + x86 + x86_64).
        signatures = setOf("25512576dacc619bd925d1ea05a3e140311d31b0b853183abe1d9da8fd3f240f"),
        targets = listOf(
            AppTarget(version = "4.80.0", versionCode = 1717895889, minSdk = 29),
            AppTarget(version = "4.80.1", versionCode = 1717921629, minSdk = 29)
        )
    )

    /**
     * Google app (internal name "Velvet") — the real Gemini/Search application. The Play-store
     * "Gemini" app (`com.google.android.apps.bard`) only routes into this one; see docs/gemini.md.
     *
     * Ships as a system priv-app, so the patched build is installed as a **clone** under a new
     * package name (see the googleapp/clone patch) — the original stays in place.
     *
     * Play signing-key ROTATION: the current signer (minSdk 33+) cert is [GOOGLE_APP_SIGNATURE];
     * the legacy signer (minSdk 24–32) is f0fd6c5b…  Both are Google's.
     */
    val GOOGLE_APP_COMPATIBILITY = Compatibility(
        name = "Google app (Gemini)",
        packageName = "com.google.android.googlequicksearchbox",
        // APKM bundle: base (253 MB, 14 dex) + 6 density splits + 3 feature modules.
        apkFileType = ApkFileType.APKS,
        appIconColor = 0x4285F4,
        // Current Play signer (minSdk 33+), "CN=Android, O=Google Inc.".
        signatures = setOf("7ce83c1b71f3d572fed04c8d40c5cb10ff75e6d87d9df6fbd53f0468c2905053"),
        targets = listOf(
            AppTarget(
                version = "17.74.20.ve.arm64",
                versionCodes = mapOf(SupportedAbi.ARM64_V8A to 301834626),
                minSdk = 32,
                // NOT released: a 253 MB Google system app must be verified on real hardware
                // (integrity/sign-in per request) before it ships. See docs/googleapp.md.
                isExperimental = true,
            ),
        ),
    )

    val FITBIT_COMPATIBILITY = Compatibility(
        name = "Fitbit",
        packageName = "com.fitbit.FitbitMobile",
        // Split-APK APKM bundle: base + config.arm64_v8a/xxhdpi + 20 language splits.
        apkFileType = ApkFileType.APKS,
        appIconColor = 0x00B0B9,
        // Play-signing certificate of the base APK ("CN=Android, O=Google Inc.").
        signatures = setOf("2cc914da5a849426c1b591e12f0a8adb042fa2feade3a4762845ce6bfadcf313"),
        targets = listOf(
            AppTarget(
                version = "5.11.1.health-mobile-1104134730-1009077909",
                // The bundle ships only config.arm64_v8a native code.
                versionCodes = mapOf(SupportedAbi.ARM64_V8A to 1104134730),
                minSdk = 30,
            )
        )
    )

    val JOOBLE_COMPATIBILITY = Compatibility(
        name = "Jooble",
        packageName = "jooble.org",
        // XAPK bundle: base + config.arm64_v8a / mdpi / en splits (Flutter AOT in the abi split).
        apkFileType = ApkFileType.APKS,
        appIconColor = 0x00A0DC,
        signatures = setOf("b04f1f3ee9399ec2a19a4d5dfe2d9bfe708726d1a0ad20ab3dd8464d0d66fd5f"),
        targets = listOf(
            AppTarget(version = "1.47.0", versionCode = 247611, minSdk = 24)
        )
    )

    val GLASSDOOR_COMPATIBILITY = Compatibility(
        name = "Glassdoor",
        packageName = "com.glassdoor.app",
        // XAPK bundle: base + config.arm64_v8a / mdpi / en splits.
        apkFileType = ApkFileType.APKS,
        appIconColor = 0x0CAA41,
        signatures = setOf("417fbc259ee23a858641efaed3229cdca31cd9b514086c91fbe041b5c15fa952"),
        targets = listOf(
            AppTarget(version = "13.15.1", versionCode = 125125, minSdk = 32)
        )
    )

    val SHIMA_COMPATIBILITY = Compatibility(
        name = "Shima+ Dynamic Island",
        packageName = "com.piyush.island",
        // XAPK bundle: base + config.mdpi (no ABI splits — no native libs at all).
        apkFileType = ApkFileType.APKS,
        appIconColor = 0x000000,
        signatures = setOf("eebb863d29141f9157d3c50b47d05d1eb8a734d0c46781b9e3d015b71b751d1d"),
        targets = listOf(
            AppTarget(version = "0.5.1", versionCode = 9, minSdk = 32)
        )
    )

    // Proton VPN was removed from the bundle (2026-11-13): hxReborn's community patch is
    // a better implementation, so shipping a second, narrower unlock would only confuse
    // users. The git history keeps our version (three patches with toggles) if it is ever
    // wanted back.

    val STRAVA_COMPATIBILITY = Compatibility(
        name = "Strava",
        packageName = "com.strava",
        apkFileType = ApkFileType.APKS,
        appIconColor = 0xFC4C02,
        targets = listOf(
            AppTarget(version = "480.15", versionCode = 12399564),
            AppTarget(version = "485.12", versionCode = 12400090),
            AppTarget(version = "486.9", versionCode = 12400193),
            AppTarget(version = "486.11", versionCode = 12400195)
        )
    )
}
