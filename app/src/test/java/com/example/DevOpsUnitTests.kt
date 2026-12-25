package com.example

import com.example.config.ArabicStrings
import com.example.config.EnglishStrings
import com.example.data.GitHubErrorMapper
import com.example.data.GitHubSecretCrypto
import com.example.model.DomainKind
import com.example.model.IssueSeverity
import com.example.model.RepoItemType
import com.example.model.RepoTreeItem
import com.example.utils.DomainDnsHelper
import com.example.utils.WorkflowInspector
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.bouncycastle.math.ec.rfc7748.X25519
import org.bouncycastle.util.encoders.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.security.SecureRandom

class DevOpsUnitTests {

    // --- DomainDnsHelper ---

    @Test
    fun domainValidation_acceptsValidAndRejectsInvalid() {
        assertTrue(DomainDnsHelper.isValidDomain("example.com"))
        assertTrue(DomainDnsHelper.isValidDomain("www.example.com"))
        assertTrue(DomainDnsHelper.isValidDomain("app.docs.example.co.uk"))
        assertTrue(DomainDnsHelper.isValidDomain("EXAMPLE.COM."))

        assertFalse(DomainDnsHelper.isValidDomain(""))
        assertFalse(DomainDnsHelper.isValidDomain("https://example.com"))
        assertFalse(DomainDnsHelper.isValidDomain("example.com/path"))
        assertFalse(DomainDnsHelper.isValidDomain("bad domain.com"))
        assertFalse(DomainDnsHelper.isValidDomain("localhost"))
        assertFalse(DomainDnsHelper.isValidDomain("185.199.108.153"))
    }

    @Test
    fun domainClassification_distinguishesApexAndSubdomainIncludingMultiPartTlds() {
        assertEquals(DomainKind.APEX, DomainDnsHelper.classifyDomain("example.com"))
        assertEquals(DomainKind.APEX, DomainDnsHelper.classifyDomain("example.co.uk"))
        assertEquals(DomainKind.APEX, DomainDnsHelper.classifyDomain("mybrand.com.sa"))
        assertEquals(DomainKind.APEX, DomainDnsHelper.classifyDomain("portal.com.eg"))

        assertEquals(DomainKind.SUBDOMAIN, DomainDnsHelper.classifyDomain("www.example.com"))
        assertEquals(DomainKind.SUBDOMAIN, DomainDnsHelper.classifyDomain("docs.example.co.uk"))
        assertEquals(DomainKind.SUBDOMAIN, DomainDnsHelper.classifyDomain("app.mybrand.com.sa"))
        assertEquals(DomainKind.INVALID, DomainDnsHelper.classifyDomain("https://bad.com"))
    }

    @Test
    fun requiredDnsRecords_apexHasOnlyAAndAaaa_subdomainHasOnlyCname() {
        val apexRecords = DomainDnsHelper.requiredDnsRecords("example.com", "yyrxx")
        assertEquals(8, apexRecords.size)
        assertTrue(apexRecords.any { it.type == "A" && it.value == "185.199.108.153" && it.host == "@" })
        assertTrue(apexRecords.any { it.type == "AAAA" && it.value == "2606:50c0:8000::153" && it.host == "@" })
        assertFalse(apexRecords.any { it.type == "CNAME" })

        val subRecords = DomainDnsHelper.requiredDnsRecords("docs.example.com", "Yyrxx")
        assertEquals(1, subRecords.size)
        assertEquals("CNAME", subRecords.first().type)
        assertEquals("docs", subRecords.first().host)
        assertEquals("yyrxx.github.io", subRecords.first().value)
        assertFalse(subRecords.any { it.type == "A" || it.type == "AAAA" })
    }

    @Test
    fun actionsNameValidation_enforcesGitHubRules() {
        assertTrue(DomainDnsHelper.isValidActionsName("KEYSTORE_BASE64"))
        assertTrue(DomainDnsHelper.isValidActionsName("APP_VERSION_CODE"))
        assertTrue(DomainDnsHelper.isValidActionsName("_CUSTOM_1"))

        assertFalse(DomainDnsHelper.isValidActionsName(""))
        assertFalse(DomainDnsHelper.isValidActionsName("GITHUB_TOKEN"))
        assertFalse(DomainDnsHelper.isValidActionsName("github_custom"))
        assertFalse(DomainDnsHelper.isValidActionsName("1_INVALID"))
        assertFalse(DomainDnsHelper.isValidActionsName("lowercase"))
        assertFalse(DomainDnsHelper.isValidActionsName("HAS-DASH"))
    }

    // --- WorkflowInspector ---

    private fun fileItem(path: String) = RepoTreeItem(
        path = path,
        name = path.substringAfterLast('/'),
        type = RepoItemType.FILE,
        sizeBytes = 100L,
        sha = "sha_$path"
    )

    @Test
    fun workflowInspector_validProjectAndWorkflowIsReadyToDispatch() {
        val tree = listOf(
            fileItem(".github/workflows/build.yml"),
            fileItem("gradlew"),
            fileItem("settings.gradle.kts"),
            fileItem("build.gradle.kts")
        )
        val yml = """
            name: Build APK
            on:
              workflow_dispatch:
              push:
                branches: [main]
            jobs:
              build:
                runs-on: ubuntu-latest
                steps:
                  - uses: actions/upload-artifact@v4
        """.trimIndent()

        val report = WorkflowInspector.inspect(tree, yml, "abc123", isArabic = false)
        assertTrue(report.existsInCorrectLocation)
        assertTrue(report.hasGradleWrapper)
        assertTrue(report.hasGradleBuildFiles)
        assertTrue(report.hasWorkflowDispatch)
        assertTrue(report.hasPushTrigger)
        assertTrue(report.hasUploadArtifactStep)
        assertTrue(report.canDispatch)
    }

    @Test
    fun workflowInspector_detectsMisplacedWorkflowAtRoot() {
        val tree = listOf(
            fileItem("build.yml"),
            fileItem("gradlew"),
            fileItem("settings.gradle.kts")
        )
        val report = WorkflowInspector.inspect(tree, null, null, isArabic = true)
        assertFalse(report.existsInCorrectLocation)
        assertFalse(report.canDispatch)
        assertEquals(listOf("build.yml"), report.misplacedWorkflowPaths)
        assertTrue(report.issues.any { it.severity == IssueSeverity.ERROR })
    }

    @Test
    fun workflowInspector_flagsMissingDispatchTriggerAndGradleFiles() {
        val tree = listOf(fileItem(".github/workflows/build.yml"))
        val yml = """
            on:
              push:
            jobs:
              build:
                runs-on: ubuntu-latest
        """.trimIndent()

        val report = WorkflowInspector.inspect(tree, yml, "sha", isArabic = false)
        assertTrue(report.existsInCorrectLocation)
        assertFalse(report.hasWorkflowDispatch)
        assertFalse(report.hasGradleBuildFiles)
        assertFalse(report.hasUploadArtifactStep)
        assertFalse(report.canDispatch)
    }

    @Test
    fun workflowInspector_acceptsAnyWorkflowNameInsideWorkflowsDir() {
        val tree = listOf(
            fileItem(".github/workflows/android-release.yaml"),
            fileItem("gradlew"),
            fileItem("settings.gradle.kts"),
            fileItem("build.gradle.kts")
        )
        val yml = """
            name: Release APK
            on:
              workflow_dispatch:
            jobs:
              release:
                runs-on: ubuntu-latest
                steps:
                  - uses: actions/upload-artifact@v4
        """.trimIndent()

        val report = WorkflowInspector.inspect(tree, yml, "sha_rel", isArabic = false)
        assertTrue(report.existsInCorrectLocation)
        assertEquals(".github/workflows/android-release.yaml", report.workflowPath)
        assertEquals(listOf(".github/workflows/android-release.yaml"), report.availableWorkflowPaths)
        assertTrue(report.canDispatch)
    }

    @Test
    fun workflowInspector_selectsPreferredAndAllowsCustomWorkflowSelection() {
        val tree = listOf(
            fileItem(".github/workflows/zeta.yml"),
            fileItem(".github/workflows/alpha.yaml"),
            fileItem(".github/workflows/build.yml"),
            fileItem("gradlew"),
            fileItem("build.gradle.kts")
        )
        val yml = "on:\n  workflow_dispatch:\n"

        val defaultReport = WorkflowInspector.inspect(tree, yml, "s1", isArabic = false)
        assertEquals(".github/workflows/build.yml", defaultReport.workflowPath)
        assertEquals(
            listOf(
                ".github/workflows/build.yml",
                ".github/workflows/alpha.yaml",
                ".github/workflows/zeta.yml"
            ),
            defaultReport.availableWorkflowPaths
        )

        val customReport = WorkflowInspector.inspect(
            tree,
            yml,
            "s2",
            isArabic = false,
            selectedWorkflowPath = ".github/workflows/alpha.yaml"
        )
        assertEquals(".github/workflows/alpha.yaml", customReport.workflowPath)
    }

    @Test
    fun workflowInspector_preservesFilenameWhenMovingMisplacedWorkflow() {
        assertEquals(
            ".github/workflows/android.yml",
            WorkflowInspector.targetPathForMisplaced("android.yml")
        )
        assertEquals(
            ".github/workflows/release.yaml",
            WorkflowInspector.targetPathForMisplaced("ci/release.yaml")
        )
    }

    // --- GitHubSecretCrypto (libsodium crypto_box_seal round-trip) ---

    @Test
    fun secretCrypto_sealedBoxRoundTrip_asciiArabicAndEmpty() {
        val sk = ByteArray(32)
        SecureRandom().nextBytes(sk)
        sk[0] = (sk[0].toInt() and 248).toByte()
        sk[31] = ((sk[31].toInt() and 127) or 64).toByte()
        val pk = ByteArray(32)
        X25519.scalarMultBase(sk, 0, pk, 0)
        val pkBase64 = Base64.toBase64String(pk)

        val testInputs = listOf(
            "super-secret-keystore-pass-!@#123",
            "كلمة-سر-عربية-تجريبية",
            ""
        )

        for (secret in testInputs) {
            val encryptedBase64 = GitHubSecretCrypto.encryptSecretForGitHub(secret, pkBase64)
            val sealedBytes = Base64.decode(encryptedBase64)
            val expectedLen = 32 + 16 + secret.toByteArray(Charsets.UTF_8).size
            assertEquals(expectedLen, sealedBytes.size)

            val decrypted = GitHubSecretCrypto.openSealedBox(sealedBytes, pk, sk)
            assertArrayEquals(secret.toByteArray(Charsets.UTF_8), decrypted)
        }
    }

    @Test
    fun secretCrypto_tamperedCiphertextRejected() {
        val sk = ByteArray(32)
        SecureRandom().nextBytes(sk)
        sk[0] = (sk[0].toInt() and 248).toByte()
        sk[31] = ((sk[31].toInt() and 127) or 64).toByte()
        val pk = ByteArray(32)
        X25519.scalarMultBase(sk, 0, pk, 0)

        val sealed = GitHubSecretCrypto.sealBox("topsecret".toByteArray(Charsets.UTF_8), pk)
        sealed[sealed.lastIndex] = (sealed[sealed.lastIndex].toInt() xor 0x01).toByte()

        try {
            GitHubSecretCrypto.openSealedBox(sealed, pk, sk)
            fail("Expected SecurityException on tampered sealed box")
        } catch (_: SecurityException) {
            // Expected
        }
    }

    // --- GitHubErrorMapper ---

    @Test
    fun errorMapper_mapsHttpCodesAndNetworkErrors() {
        fun httpErr(code: Int): HttpException {
            val body = "{}".toResponseBody("application/json".toMediaType())
            return HttpException(Response.error<Any>(code, body))
        }

        assertEquals(EnglishStrings.errUnauthorized, GitHubErrorMapper.map(httpErr(401), EnglishStrings))
        assertEquals(EnglishStrings.errForbiddenGeneric, GitHubErrorMapper.map(httpErr(403), EnglishStrings))
        assertEquals(EnglishStrings.errNotFound, GitHubErrorMapper.map(httpErr(404), EnglishStrings))
        assertEquals(EnglishStrings.errRateLimit, GitHubErrorMapper.map(httpErr(429), EnglishStrings))
        assertEquals(ArabicStrings.errNetwork, GitHubErrorMapper.map(IOException("timeout"), ArabicStrings))
    }
}
