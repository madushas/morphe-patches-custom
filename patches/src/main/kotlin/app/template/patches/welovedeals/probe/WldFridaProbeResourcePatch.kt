package app.template.patches.welovedeals.probe

import app.morphe.patcher.patch.rawResourcePatch
import app.template.patches.shared.Constants.WE_LOVE_DEALS_COMPATIBILITY
import java.io.File

/**
 * **EXPERIMENTAL — developer probing aid. Not for shipping.**
 *
 * Phase 1 of the WLD premium investigation: ship an embedded **Frida gadget**
 * (17.27.5, android-arm64) plus its config inside the APK so the app exposes a
 * Frida listener the host CLI can attach to — no root, no frida-server, because
 * the gadget runs inside the app itself.
 *
 * The gadget listens on `127.0.0.1:27042` (`libfridagadget.config.so`:
 * `interaction.type = listen`, `on_load = resume`). Probe from the host:
 *
 * ```
 * adb forward tcp:27042 tcp:27042
 * frida -H 127.0.0.1 Gadget      # or: frida -H 127.0.0.1 -n com.thina.welovedeals
 * ```
 *
 * The companion [WldFridaProbeLoadPatch] makes the app `System.loadLibrary()`
 * this at process start, so the listener is up before any Dart code runs.
 *
 * Why the gadget instead of the patched-in trampolines: the redeem screen's paywall
 * pre-check bool could not be pinned statically (the closure context slot is reused
 * in `build`), and a live attach reads the object chain directly. Once the class is
 * identified live, the real patch is a bytecode change and this whole patch and the
 * 39 MB gadget payload are deleted.
 */
/** Resource-loader holder for the probe payloads (a val can't reference itself). */
private object ProbeResources

@Suppress("unused")
val wldFridaProbeResourcePatch = rawResourcePatch(
    name = "WLD Frida probe resources (EXPERIMENTAL)",
    description = "Ships an embedded Frida gadget listener (127.0.0.1:27042) plus config. " +
        "Developer probing aid only — never ship; the payload is ~39 MB and turns the app " +
        "into an attachable target.",
    default = false,
) {
    compatibleWith(WE_LOVE_DEALS_COMPATIBILITY)

    execute {
        fun ship(name: String) {
            val out: File = get(name, true)
            if (out.length() == 0L) {
                val resource = "/welovedeals/probe/${name.substringAfterLast('/')}"
                val bytes = ProbeResources::class.java
                    .getResourceAsStream(resource)
                    ?.use { it.readBytes() }
                    ?: error("Missing probe resource $resource — run tools/refresh_probe_resources.sh")
                out.writeBytes(bytes)
                println("[wld-probe] shipped $name (${bytes.size} bytes)")
            } else {
                println("[wld-probe] $name already present, ${out.length()} bytes")
            }
        }
        ship("lib/arm64-v8a/libfridagadget.so")
        ship("lib/arm64-v8a/libfridagadget.config.so")
    }
}