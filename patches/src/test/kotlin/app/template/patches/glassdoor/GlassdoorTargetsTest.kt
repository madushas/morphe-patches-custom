package app.template.patches.glassdoor

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.SupportedAbi
import app.template.patches.shared.Constants.GLASSDOOR_COMPATIBILITY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassdoorTargetsTest {
    @Test
    fun `compatibility targets the analyzed Glassdoor builds`() {
        assertEquals("com.glassdoor.app", GLASSDOOR_COMPATIBILITY.packageName)
        assertEquals(ApkFileType.APKS, GLASSDOOR_COMPATIBILITY.apkFileType)
        val targets = GLASSDOOR_COMPATIBILITY.targets.associateBy { it.version }
        assertEquals(setOf("13.15.1", "13.16.0", "13.18.1"), targets.keys)
        val target = targets.getValue("13.18.1")
        assertTrue(target.versionCodes.orEmpty().containsValue(125682))
        assertEquals(32, target.minSdk)
        assertEquals(
            "417fbc259ee23a858641efaed3229cdca31cd9b514086c91fbe041b5c15fa952",
            GLASSDOOR_COMPATIBILITY.signatures.orEmpty().single(),
        )
        assertTrue(targets.getValue("13.16.0").versionCodes.orEmpty().containsValue(125340))
        assertTrue(targets.getValue("13.15.1").versionCodes.orEmpty().containsValue(125125))
    }
}
