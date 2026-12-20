package com.studentattendance.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdateModelsTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private val fullJson = """
        {
          "versionCode": 2,
          "versionName": "1.1.0",
          "apkUrl": "https://github.com/Sampath0411/Edu/releases/download/android-v1.1.0/app-release.apk",
          "sha256": "BA7816BF8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD",
          "sizeBytes": 12345678,
          "notes": "Faster attendance marking.\nBug fixes.",
          "publishedAt": "2026-12-20T10:00:00.000Z"
        }
    """.trimIndent()

    // --- UpdateJson.parse ---------------------------------------------------

    @Test
    fun parsesFullLatestJson() {
        val info = UpdateJson.parse(fullJson)
        assertNotNull(info)
        info!!
        assertEquals(2, info.versionCode)
        assertEquals("1.1.0", info.versionName)
        assertEquals("https://github.com/Sampath0411/Edu/releases/download/android-v1.1.0/app-release.apk", info.apkUrl)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", info.sha256)
        assertEquals(12345678L, info.sizeBytes)
        assertEquals("Faster attendance marking.\nBug fixes.", info.notes)
        assertEquals("2026-12-20T10:00:00.000Z", info.publishedAt)
        assertTrue(info.hasValidChecksum)
    }

    @Test
    fun ignoresUnknownKeys() {
        val info = UpdateJson.parse(
            """{"versionCode": 3, "versionName": "1.2.0", "futureField": {"nested": true}, "extra": [1,2,3]}""",
        )
        assertNotNull(info)
        assertEquals(3, info!!.versionCode)
        assertEquals("1.2.0", info.versionName)
        assertEquals("", info.apkUrl)
        assertEquals(0L, info.sizeBytes)
    }

    @Test
    fun missingOptionalFieldsFallBackToSafeDefaults() {
        val info = UpdateJson.parse("""{"versionCode": 5}""")
        assertNotNull(info)
        info!!
        assertEquals(5, info.versionCode)
        assertEquals("", info.versionName)
        assertEquals("", info.apkUrl)
        assertEquals("", info.sha256)
        assertEquals(0L, info.sizeBytes)
        assertEquals("", info.notes)
        assertEquals("", info.publishedAt)
        assertFalse(info.hasValidChecksum)
    }

    @Test
    fun nullAndWrongTypedFieldsFallBackToDefaults() {
        val info = UpdateJson.parse(
            """{"versionCode": 4, "versionName": null, "apkUrl": 42, "sha256": null, "sizeBytes": "not-a-number", "notes": {"a": 1}, "publishedAt": null}""",
        )
        assertNotNull(info)
        info!!
        assertEquals(4, info.versionCode)
        assertEquals("", info.versionName)
        assertEquals("", info.apkUrl)
        assertEquals("", info.sha256)
        assertEquals(0L, info.sizeBytes)
        assertEquals("", info.notes)
        assertEquals("", info.publishedAt)
    }

    @Test
    fun numericStringsAreCoerced() {
        val info = UpdateJson.parse("""{"versionCode": "7", "versionName": " 2.0.0 ", "sizeBytes": "2048"}""")
        assertNotNull(info)
        info!!
        assertEquals(7, info.versionCode)
        assertEquals("2.0.0", info.versionName)
        assertEquals(2048L, info.sizeBytes)
    }

    @Test
    fun nonStringValuesInTextFieldsFallBackToEmpty() {
        val info = UpdateJson.parse("""{"versionCode": 2, "versionName": 1.1, "apkUrl": 42, "notes": ["a"]}""")
        assertNotNull(info)
        assertEquals("", info!!.versionName)
        assertEquals("", info.apkUrl)
        assertEquals("", info.notes)
    }

    @Test
    fun normalizesChecksumFormatting() {
        val info = UpdateJson.parse(
            """{"versionCode": 2, "sha256": " sha256:BA7816BF8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD "}""",
        )
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", info!!.sha256)
        assertTrue(info.hasValidChecksum)
    }

    @Test
    fun toleratesBomAndSurroundingWhitespace() {
        val info = UpdateJson.parse("\uFEFF\n  {\"versionCode\": 2, \"versionName\": \"1.1.0\"}  \n")
        assertNotNull(info)
        assertEquals(2, info!!.versionCode)
    }

    @Test
    fun rejectsPayloadWithoutPositiveVersionCode() {
        assertNull(UpdateJson.parse(null))
        assertNull(UpdateJson.parse(""))
        assertNull(UpdateJson.parse("   "))
        assertNull(UpdateJson.parse("not json"))
        assertNull(UpdateJson.parse("<html>404</html>"))
        assertNull(UpdateJson.parse("[1, 2, 3]"))
        assertNull(UpdateJson.parse("\"text\""))
        assertNull(UpdateJson.parse("""{"versionName": "1.1.0"}"""))
        assertNull(UpdateJson.parse("""{"versionCode": 0}"""))
        assertNull(UpdateJson.parse("""{"versionCode": -3}"""))
        assertNull(UpdateJson.parse("""{"versionCode": null}"""))
        assertNull(UpdateJson.parse("""{"versionCode": "abc"}"""))
        assertNull(UpdateJson.parse("""{"versionCode": true}"""))
    }

    // --- Version comparison -------------------------------------------------

    @Test
    fun versionComparisonUsesVersionCodeOnly() {
        val info = UpdateInfo(versionCode = 2, versionName = "1.1.0")
        assertTrue(info.isNewerThan(1))
        assertFalse(info.isNewerThan(2))
        assertFalse(info.isNewerThan(3))
        // A nicer versionName alone never triggers an update.
        val sameCode = UpdateInfo(versionCode = 1, versionName = "9.9.9")
        assertFalse(sameCode.isNewerThan(1))
    }

    // --- UpdateFormat helpers -----------------------------------------------

    @Test
    fun sha256HexMatchesKnownVectors() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            UpdateFormat.sha256Hex("abc".toByteArray()),
        )
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            UpdateFormat.sha256Hex(ByteArray(0)),
        )
    }

    @Test
    fun validatesChecksumShape() {
        assertTrue(UpdateFormat.isValidSha256("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"))
        assertFalse(UpdateFormat.isValidSha256(""))
        assertFalse(UpdateFormat.isValidSha256("abc"))
        assertFalse(UpdateFormat.isValidSha256("BA7816BF8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD"))
        assertFalse(UpdateFormat.isValidSha256("z".repeat(64)))
    }

    @Test
    fun normalizesSha256Prefixes() {
        val hex = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        assertEquals(hex, UpdateFormat.normalizeSha256("  SHA256:$hex "))
        assertEquals(hex, UpdateFormat.normalizeSha256("sha256=$hex"))
        assertEquals(hex, UpdateFormat.normalizeSha256(hex.uppercase()))
    }

    @Test
    fun matchesSha256OnFiles() {
        val file = tempFolder.newFile("update.apk")
        file.writeBytes("abc".toByteArray())
        val expected = UpdateFormat.sha256Hex("abc".toByteArray())
        assertTrue(UpdateFormat.matchesSha256(file, expected))
        assertTrue(UpdateFormat.matchesSha256(file, expected.uppercase()))
        assertFalse(UpdateFormat.matchesSha256(file, "0".repeat(64)))
        assertFalse(UpdateFormat.matchesSha256(file, ""))
        assertFalse(UpdateFormat.matchesSha256(tempFolder.root.resolve("missing.apk"), expected))
    }

    @Test
    fun formatsByteSizes() {
        assertEquals("0 B", UpdateFormat.formatBytes(0))
        assertEquals("0 B", UpdateFormat.formatBytes(-5))
        assertEquals("512 B", UpdateFormat.formatBytes(512))
        assertEquals("1.0 KB", UpdateFormat.formatBytes(1024))
        assertEquals("1.5 KB", UpdateFormat.formatBytes(1536))
        assertEquals("11.8 MB", UpdateFormat.formatBytes(12_345_678))
        assertEquals("1.0 GB", UpdateFormat.formatBytes(1024L * 1024L * 1024L))
    }

    @Test
    fun stateHelpersExposeInfoAndBusyFlag() {
        val info = UpdateInfo(versionCode = 2, versionName = "1.1.0")
        assertNull(UpdateState.Idle.infoOrNull)
        assertNull(UpdateState.Checking.infoOrNull)
        assertEquals("1.1.0", UpdateState.Available(info).infoOrNull?.versionName)
        assertEquals("1.1.0", UpdateState.Downloading(info, 0.5f).infoOrNull?.versionName)
        assertEquals("1.1.0", UpdateState.ReadyToInstall(info, "/tmp/a.apk").infoOrNull?.versionName)
        assertEquals("1.1.0", UpdateState.NeedsPermission(info).infoOrNull?.versionName)
        assertEquals("1.1.0", UpdateState.Error("boom", info).infoOrNull?.versionName)
        assertNull(UpdateState.Error("boom").infoOrNull)

        assertTrue(UpdateState.Downloading(info, 0.1f).isBusy)
        assertTrue(UpdateState.Verifying(info).isBusy)
        assertTrue(UpdateState.Installing(info).isBusy)
        assertFalse(UpdateState.Available(info).isBusy)
        assertFalse(UpdateState.ReadyToInstall(info, "/tmp/a.apk").isBusy)
        assertFalse(UpdateState.UpToDate(info).isBusy)
    }
}
