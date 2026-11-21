package app.template.patches.adidas.pairip

import app.morphe.patcher.patch.resourcePatch
import app.template.patches.shared.Constants.ADIDAS_RUNNING_COMPATIBILITY
import org.w3c.dom.Element

/**
 * Marks the patched adidas build `android:debuggable="true"`.
 *
 * DIAGNOSTIC PATCH — not part of the shipped set (default = false). It exists so the
 * crash inside the PairIP VM can be traced with `am start -D` + jdb: a debuggable app
 * waits for a JDWP attach before running, which turns the 1-second SIGSEGV into a
 * traceable sequence (breakpoints on MessageDigest.digest / FileInputStream reads /
 * VMRunner.invoke reveal what the integrity-check program actually reads).
 *
 * debuggable also enables `am dumpheap` on the live process, for capturing the VM's
 * populated string holders before the crash.
 */
@Suppress("unused")
val adidasMakeDebuggablePatch = resourcePatch(
    name = "adidas debuggable (diagnostic)",
    description = "Marks the patched build debuggable so the PairIP VM crash can be " +
        "traced with jdb/am dumpheap. Diagnostic only - do not ship.",
    default = false,
) {
    compatibleWith(ADIDAS_RUNNING_COMPATIBILITY)

    execute {
        document("AndroidManifest.xml").use { doc ->
            val application = doc.getElementsByTagName("application").item(0) as Element
            application.setAttribute("android:debuggable", "true")
        }
    }
}