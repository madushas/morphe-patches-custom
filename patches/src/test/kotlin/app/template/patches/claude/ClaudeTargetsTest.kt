package app.template.patches.claude

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.ApkFileType
import app.template.patches.shared.Constants.CLAUDE_COMPATIBILITY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

class ClaudeTargetsTest {
    private val manifest = """
        <manifest xmlns:android="http://schemas.android.com/apk/res/android"
            package="com.anthropic.claude">
            <uses-permission android:name="android.permission.INTERNET" />
            <uses-permission android:name="android.permission.WRITE_EXTERNAL_STORAGE"
                android:maxSdkVersion="28" />
            <uses-permission android:name="com.google.android.finsky.permission.BIND_GET_INSTALL_REFERRER_SERVICE" />
            <uses-permission android:name="com.google.android.gms.permission.AD_ID" />
            <application android:label="Claude">
                <activity android:name="com.anthropic.claude.mainactivity.MainActivity" />
                <provider android:name="io.sentry.android.core.SentryInitProvider" />
                <provider android:name="io.sentry.android.core.SentryPerformanceProvider" />
                <provider android:name="com.datadog.android.profiling.DdProfilingContentProvider" />
                <provider android:name="com.datadog.android.rum.DdRumContentProvider" />
                <receiver android:name="androidx.work.impl.diagnostics.DiagnosticsReceiver"
                    android:exported="true" />
            </application>
        </manifest>
    """.trimIndent()

    private fun parse(): Document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(ByteArrayInputStream(manifest.toByteArray()))

    private fun Document.elements(tag: String): List<Element> {
        val nodes = getElementsByTagName(tag)
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    @Test
    fun `compatibility targets the analyzed Claude APKS build`() {
        assertEquals("Claude", CLAUDE_COMPATIBILITY.name)
        assertEquals("com.anthropic.claude", CLAUDE_COMPATIBILITY.packageName)
        assertEquals(ApkFileType.APKS, CLAUDE_COMPATIBILITY.apkFileType)
        assertEquals(
            setOf("305a1e8a432e5ec0c612b2465359c3b88e3c95d6253599ac6088562b818b64a0"),
            CLAUDE_COMPATIBILITY.signatures,
        )
        val target = CLAUDE_COMPATIBILITY.targets.single()
        assertEquals("1.261225.19", target.version)
        assertTrue(target.versionCodes.orEmpty().containsValue(26122519))
        assertEquals(29, target.minSdk)
    }

    @Test
    fun `all Claude anchors use the verified class and method shapes`() {
        assertFingerprint(
            claudeMainActivityOnCreate,
            "Lcom/anthropic/claude/mainactivity/MainActivity;",
            "onCreate",
            "V",
        )
        assertFingerprint(claudeSettingsDestinationRenderer, "Ll35/b1;", "B", "V")
        assertFingerprint(claudeSentryInitializer, "Lj56/c4;", "B", "V")
        assertFingerprint(claudeDatadogInitializer, "Lh00/c;", "V", "V")
        assertFingerprint(
            claudeEventFlushWorkerDoWork,
            "Lcom/anthropic/claude/observability/EventFlushWorker;",
            "H",
            "Ljava/lang/Object;",
        )
        assertFingerprint(
            claudeApplicationOnCreate,
            "Lcom/anthropic/claude/application/ClaudeApplication;",
            "onCreate",
            "V",
        )
        assertFingerprint(claudeAccountSelection, "Lg78/b8;", "C0", "V")
        assertTrue(CLAUDE_TRACKER_COMPONENTS.containsAll(
            setOf(
                "io.sentry.android.core.SentryInitProvider",
                "io.sentry.android.core.SentryPerformanceProvider",
                "com.datadog.android.profiling.DdProfilingContentProvider",
                "com.datadog.android.rum.DdRumContentProvider",
            ),
        ))
    }

    @Test
    fun `credential provider matchers accept only the Google-capable onGetCredential`() {
        assertTrue(matchesClaudeCredentialFramework(
            "Lr7/t;", "onGetCredential", "V", CLAUDE_CREDENTIAL_PROVIDER_PARAMS,
        ))
        assertTrue(matchesClaudeCredentialPlayServices(
            "Landroidx/credentials/playservices/CredentialProviderPlayServicesImpl;",
            "onGetCredential",
            "V",
            CLAUDE_CREDENTIAL_PROVIDER_PARAMS,
        ))
        // The digital-credential overload takes r7/b2 instead of r7/w and must stay stock.
        assertFalse(matchesClaudeCredentialPlayServices(
            "Landroidx/credentials/playservices/CredentialProviderPlayServicesImpl;",
            "onGetCredential",
            "V",
            listOf(
                "Landroid/content/Context;",
                "Lr7/b2;",
                "Landroid/os/CancellationSignal;",
                "Ljava/util/concurrent/Executor;",
                "Lr7/m;",
            ),
        ))
        assertFalse(matchesClaudeCredentialFramework(
            "Lr7/t;", "onCreateCredential", "V", CLAUDE_CREDENTIAL_PROVIDER_PARAMS,
        ))
    }

    @Test
    fun `settings manifest registers provider and activity once`() {
        val document = parse()
        applyClaudeSettingsManifest(document)
        applyClaudeSettingsManifest(document)
        assertEquals(1, document.elements("provider").count {
            it.getAttribute("android:name") == "app.template.extension.phaseai.PhaseAiInitProvider"
        })
        val activity = document.elements("activity").single {
            it.getAttribute("android:name") == CLAUDE_SETTINGS_ACTIVITY
        }
        assertEquals("false", activity.getAttribute("android:exported"))
        assertEquals("Morphe Settings", activity.getAttribute("android:label"))
        assertTrue(document.elements("activity").any {
            it.getAttribute("android:name") == "com.anthropic.claude.mainactivity.MainActivity"
        })
    }

    @Test
    fun `telemetry manifest strips attribution permissions and disables startup providers`() {
        val document = parse()
        applyClaudeTelemetryManifest(document)
        val permissions = document.elements("uses-permission")
            .map { it.getAttribute("android:name") }
        assertFalse(permissions.contains("com.google.android.finsky.permission.BIND_GET_INSTALL_REFERRER_SERVICE"))
        assertFalse(permissions.contains("com.google.android.gms.permission.AD_ID"))
        assertTrue(permissions.contains("android.permission.INTERNET"))
        for (name in CLAUDE_TRACKER_COMPONENTS) {
            val provider = document.elements("provider").single {
                it.getAttribute("android:name") == name
            }
            assertEquals(name, "false", provider.getAttribute("android:enabled"))
            assertEquals(name, "false", provider.getAttribute("android:exported"))
        }
    }

    @Test
    fun `debloat removes inert storage and disables diagnostics receiver only`() {
        val document = parse()
        applyClaudeDebloatManifest(document)
        val permissions = document.elements("uses-permission")
            .map { it.getAttribute("android:name") }
        assertFalse(permissions.contains(CLAUDE_INERT_STORAGE_PERMISSION))
        val receiver = document.elements("receiver").single {
            it.getAttribute("android:name") == CLAUDE_WORK_DIAGNOSTICS_RECEIVER
        }
        assertEquals("false", receiver.getAttribute("android:enabled"))
    }

    @Test
    fun `debloat keeps storage permission when maxSdk is missing or above 28`() {
        val xml = """
            <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                package="com.anthropic.claude">
                <uses-permission android:name="android.permission.WRITE_EXTERNAL_STORAGE"
                    android:maxSdkVersion="29" />
                <uses-permission android:name="android.permission.WRITE_EXTERNAL_STORAGE" />
                <application />
            </manifest>
        """.trimIndent()
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(ByteArrayInputStream(xml.toByteArray()))
        applyClaudeDebloatManifest(document)
        assertEquals(
            2,
            document.elements("uses-permission").count {
                it.getAttribute("android:name") == CLAUDE_INERT_STORAGE_PERMISSION
            },
        )
    }

    @Test
    fun `sign-in manifest adds one transparent private activity`() {
        val document = parse()
        applyClaudeSignInManifest(document)
        applyClaudeSignInManifest(document)
        val activity = document.elements("activity").single {
            it.getAttribute("android:name") == CLAUDE_GOOGLE_SIGN_IN_ACTIVITY
        }
        assertEquals("false", activity.getAttribute("android:exported"))
        assertEquals("true", activity.getAttribute("android:excludeFromRecents"))
        assertEquals("@android:style/Theme.Translucent.NoTitleBar", activity.getAttribute("android:theme"))
    }

    private fun assertFingerprint(
        fingerprint: Fingerprint,
        owner: String,
        name: String,
        returnType: String,
    ) {
        val description = fingerprint.toString()
        assertTrue(description.contains(owner))
        assertTrue(description.contains("name=$name"))
        assertTrue(description.contains(returnType))
    }
}
