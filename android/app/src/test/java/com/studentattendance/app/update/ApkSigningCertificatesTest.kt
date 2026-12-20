package com.studentattendance.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ApkSigningCertificatesTest {
    @Test
    fun returnsEmptyForPlainZipWithoutSigningBlock() {
        val file = File.createTempFile("unsigned", ".zip")
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("AndroidManifest.xml"))
                zip.write(byteArrayOf(1, 2, 3))
                zip.closeEntry()
            }
            assertTrue(ApkSigningCertificates.certificateDigests(file).isEmpty())
        } finally {
            file.delete()
        }
    }

    @Test
    fun returnsEmptyForMissingFile() {
        assertTrue(ApkSigningCertificates.certificateDigests(File("does-not-exist.apk")).isEmpty())
    }

    @Test
    fun readsCertificateFromSyntheticV2SigningBlock() {
        val cert = ByteArray(48) { (it + 1).toByte() }
        val apk = File.createTempFile("v2-signed", ".apk")
        try {
            writeFakeV2Apk(apk, cert)
            val digests = ApkSigningCertificates.certificateDigests(apk)
            assertEquals(setOf(UpdateFormat.sha256Hex(cert)), digests)
        } finally {
            apk.delete()
        }
    }

    @Test
    fun readsDigestFromRealApkWhenSampleProvided() {
        val sample = System.getenv("UPDATE_APK_SAMPLE")?.trim().orEmpty()
        if (sample.isEmpty()) return
        val expected = System.getenv("UPDATE_APK_CERT_SHA256")?.trim()?.lowercase().orEmpty()
        val digests = ApkSigningCertificates.certificateDigests(File(sample))
        assertTrue("no certificate read from $sample", digests.isNotEmpty())
        if (expected.isNotEmpty()) assertTrue("digests=$digests expected=$expected", expected in digests)
    }

    private fun writeFakeV2Apk(target: File, cert: ByteArray) {
        // Build: ZIP content (local file + central directory + EOCD) followed by an APK
        // Signing Block inserted immediately before the central directory.
        val local = buffer()
        local.putInt(0x04034b50)
        local.putShort(20)
        local.putShort(0)
        local.putShort(0)
        local.putShort(0)
        local.putShort(0)
        local.putInt(0)
        local.putInt(0)
        local.putInt(3)
        local.putShort(8)
        local.putShort(0)
        local.put("a.txt".toByteArray())
        local.put("abc".toByteArray())
        val localBytes = local.sliceBytes()

        val central = buffer()
        central.putInt(0x02014b50)
        central.putShort(20)
        central.putShort(20)
        central.putShort(0)
        central.putShort(0)
        central.putShort(0)
        central.putShort(0)
        central.putInt(0)
        central.putInt(3)
        central.putInt(0)
        central.putShort(5)
        central.putShort(0)
        central.putShort(0)
        central.putShort(0)
        central.putShort(0)
        central.putInt(0)
        central.putInt(0)
        central.put("a.txt".toByteArray())
        val centralBytes = central.sliceBytes()

        val eocd = buffer()
        eocd.putInt(0x06054b50)
        eocd.putShort(0)
        eocd.putShort(0)
        eocd.putShort(1)
        eocd.putShort(1)
        eocd.putInt(centralBytes.size)
        eocd.putInt(localBytes.size) // central directory offset
        eocd.putShort(0)
        val eocdBytes = eocd.sliceBytes()

        // Signed data: digests (empty seq) + certificates (one cert) + empty attrs
        val signedData = buffer()
        signedData.putInt(0) // digests length
        val certsSeq = buffer()
        certsSeq.putInt(cert.size)
        certsSeq.put(cert)
        signedData.putInt(certsSeq.position())
        signedData.put(certsSeq.array(), 0, certsSeq.position())
        signedData.putInt(0) // additional attributes length
        val signedDataBytes = signedData.sliceBytes()

        val signer = buffer()
        signer.putInt(signedDataBytes.size)
        signer.put(signedDataBytes)
        signer.putInt(0) // signatures
        signer.putInt(0) // public key
        val signerBytes = signer.sliceBytes()

        val signers = buffer()
        signers.putInt(signerBytes.size)
        signers.put(signerBytes)
        val signersBytes = signers.sliceBytes()

        val pairValue = buffer()
        pairValue.putInt(signersBytes.size)
        pairValue.put(signersBytes)
        val pairValueBytes = pairValue.sliceBytes()

        val pair = buffer()
        pair.putLong((4 + pairValueBytes.size).toLong())
        pair.putInt(0x7109871a)
        pair.put(pairValueBytes)
        val pairBytes = pair.sliceBytes()

        val blockWithoutHeader = buffer()
        blockWithoutHeader.put(pairBytes)
        val blockSize = (blockWithoutHeader.position() + 8 + 16).toLong() // pairs + footer size + magic
        // Per spec: size field counts everything after the leading size field (pairs + size + magic).
        val block = buffer()
        block.putLong(blockSize)
        block.put(pairBytes)
        block.putLong(blockSize)
        block.put("APK Sig Block 42".toByteArray(Charsets.US_ASCII))
        val blockBytes = block.sliceBytes()

        val totalCdOffset = localBytes.size.toLong() + blockBytes.size.toLong()
        // Patch EOCD central directory offset.
        val cdOffsetPos = eocdBytes.size - 6
        ByteBuffer.wrap(eocdBytes).order(ByteOrder.LITTLE_ENDIAN).putInt(cdOffsetPos, totalCdOffset.toInt())

        target.outputStream().use { out ->
            out.write(localBytes)
            out.write(blockBytes)
            out.write(centralBytes)
            out.write(eocdBytes)
        }
    }

    private fun buffer() = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN)

    private fun ByteBuffer.sliceBytes(): ByteArray = array().copyOf(position())
}
