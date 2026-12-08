package util

import com.google.gson.JsonParser
import java.util.jar.JarFile
import java.util.jar.JarOutputStream
import java.util.zip.ZipEntry
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BundleVerifierTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `dex validation rejects a missing payload`() {
        val jar = temp.newFile("missing.mpp")
        JarOutputStream(jar.outputStream()).use { }

        JarFile(jar).use {
            assertThrows(IllegalArgumentException::class.java) {
                BundleVerifier.requireDexEntries(it, listOf("classes.dex"))
            }
        }
    }

    @Test
    fun `dex validation rejects a non dex payload`() {
        val jar = temp.newFile("invalid.mpp")
        JarOutputStream(jar.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("classes.dex"))
            out.write(ByteArray(100))
            out.closeEntry()
        }

        JarFile(jar).use {
            assertThrows(IllegalArgumentException::class.java) {
                BundleVerifier.requireDexEntries(it, listOf("classes.dex"))
            }
        }
    }

    @Test
    fun `dex validation accepts a non empty dex payload`() {
        val jar = temp.newFile("valid.mpp")
        val dex = ByteArray(100)
        byteArrayOf(100, 101, 120, 10).copyInto(dex)
        dex[96] = 1
        JarOutputStream(jar.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("classes.dex"))
            out.write(dex)
            out.closeEntry()
        }

        JarFile(jar).use { BundleVerifier.requireDexEntries(it, listOf("classes.dex")) }
    }

    @Test
    fun `catalogue validation accepts identical cross app patch names when counts match`() {
        val metadata = JsonParser.parseString(
            """{"version":"1.0","patches":[{"name":"One"},{"name":"One"}]}""",
        ).asJsonObject

        BundleVerifier.requireCatalogue(metadata, listOf("One", "One"), "1.0")
    }

    @Test
    fun `catalogue validation rejects a different duplicate count`() {
        val metadata = JsonParser.parseString(
            """{"version":"1.0","patches":[{"name":"One"},{"name":"One"}]}""",
        ).asJsonObject

        assertThrows(IllegalArgumentException::class.java) {
            BundleVerifier.requireCatalogue(metadata, listOf("One"), "1.0")
        }
    }

    @Test
    fun `catalogue validation rejects bundle and metadata disagreement`() {
        val metadata = JsonParser.parseString(
            """{"version":"1.0","patches":[{"name":"One"}]}""",
        ).asJsonObject

        assertThrows(IllegalArgumentException::class.java) {
            BundleVerifier.requireCatalogue(metadata, listOf("Two"), "1.0")
        }
    }
}
