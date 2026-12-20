package com.studentattendance.app.update

import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

/**
 * Reads the signer certificate digests directly from an APK's APK Signing Block
 * (Signature Scheme v2 / v3 / v3.1).
 *
 * PackageManager.getPackageArchiveInfo() runs in system_server and can fail (return null)
 * when the APK lives in the app's private cache directory, which happens on some Android 10
 * devices. Parsing the signing block from the app process only needs read access to the
 * file the app itself downloaded, so it works on every supported Android version.
 */
object ApkSigningCertificates {
    private const val EOCD_SIGNATURE = 0x06054b50
    private const val V2_BLOCK_ID = 0x7109871a
    private const val V3_BLOCK_ID = 0xf05368c0.toInt()
    private const val V31_BLOCK_ID = 0x1b93ad61
    private val MAGIC = "APK Sig Block 42".toByteArray(Charsets.US_ASCII)

    /** Returns lowercase SHA-256 hex digests of every signer certificate, or empty when unreadable. */
    fun certificateDigests(apk: File): Set<String> {
        return try {
            if (!apk.isFile || apk.length() < 32L) return emptySet()
            RandomAccessFile(apk, "r").use { raf -> readDigests(raf) }
        } catch (_: Throwable) {
            emptySet()
        }
    }

    private fun readDigests(raf: RandomAccessFile): Set<String> {
        val fileLength = raf.length()
        val centralDirOffset = findCentralDirectoryOffset(raf, fileLength) ?: return emptySet()
        if (centralDirOffset < 32L || centralDirOffset > fileLength) return emptySet()

        raf.seek(centralDirOffset - 24L)
        val blockSize = raf.readLeLong()
        val magic = ByteArray(16)
        raf.readFully(magic)
        if (!magic.contentEquals(MAGIC)) return emptySet()
        if (blockSize < 24L || blockSize > centralDirOffset - 8L) return emptySet()

        val blockStart = centralDirOffset - (blockSize + 8L)
        raf.seek(blockStart)
        if (raf.readLeLong() != blockSize) return emptySet()

        val pairsEnd = centralDirOffset - 24L
        var pos = blockStart + 8L
        while (pos + 12L <= pairsEnd) {
            raf.seek(pos)
            val pairLength = raf.readLeLong()
            val pairStart = pos + 8L
            if (pairLength < 4L || pairStart + pairLength > pairsEnd) break
            val id = raf.readLeInt()
            val valueLength = pairLength - 4L
            if ((id == V2_BLOCK_ID || id == V3_BLOCK_ID || id == V31_BLOCK_ID) && valueLength in 4L..Int.MAX_VALUE.toLong()) {
                val value = ByteArray(valueLength.toInt())
                raf.readFully(value)
                val certs = parseCertificates(value)
                if (certs.isNotEmpty()) {
                    return certs.mapTo(LinkedHashSet()) { sha256Hex(it) }
                }
            }
            pos = pairStart + pairLength
        }
        return emptySet()
    }

    private fun findCentralDirectoryOffset(raf: RandomAccessFile, fileLength: Long): Long? {
        if (fileLength < 22L) return null
        val tailLength = minOf(fileLength, 22L + 65535L).toInt()
        val tail = ByteArray(tailLength)
        raf.seek(fileLength - tailLength)
        raf.readFully(tail)
        for (i in tail.size - 22 downTo 0) {
            if (le32(tail, i) != EOCD_SIGNATURE) continue
            val commentLength = le16(tail, i + 20)
            if (i + 22 + commentLength != tail.size) continue
            val offset = le32(tail, i + 16).toLong() and 0xFFFFFFFFL
            return if (offset > 0L && offset < fileLength) offset else null
        }
        return null
    }

    /** Parses the v2/v3 signer block up to the first certificate of each signer. */
    private fun parseCertificates(block: ByteArray): List<ByteArray> {
        val out = ArrayList<ByteArray>(1)
        var pos = 0
        if (pos + 4 > block.size) return out
        val signersLength = le32(block, pos)
        pos += 4
        if (signersLength < 0 || pos + signersLength > block.size) return out
        val signersEnd = pos + signersLength
        while (pos + 4 <= signersEnd) {
            val signerLength = le32(block, pos)
            pos += 4
            if (signerLength <= 0 || pos + signerLength > signersEnd) break
            val signerEnd = pos + signerLength
            val signedDataLength = le32(block, pos)
            pos += 4
            if (signedDataLength > 0 && pos + signedDataLength <= signerEnd) {
                firstCertificate(block, pos, pos + signedDataLength)?.let { out.add(it) }
            }
            pos = signerEnd
        }
        return out
    }

    private fun firstCertificate(data: ByteArray, start: Int, end: Int): ByteArray? {
        var pos = start
        if (pos + 4 > end) return null
        val digestsLength = le32(data, pos)
        pos += 4
        if (digestsLength < 0 || pos + digestsLength > end) return null
        pos += digestsLength
        if (pos + 4 > end) return null
        val certificatesLength = le32(data, pos)
        pos += 4
        if (certificatesLength <= 0 || pos + certificatesLength > end) return null
        val certificatesEnd = pos + certificatesLength
        if (pos + 4 > certificatesEnd) return null
        val certificateLength = le32(data, pos)
        pos += 4
        if (certificateLength <= 0 || pos + certificateLength > certificatesEnd) return null
        return data.copyOfRange(pos, pos + certificateLength)
    }

    private fun RandomAccessFile.readLeInt(): Int {
        val b0 = read()
        val b1 = read()
        val b2 = read()
        val b3 = read()
        if ((b0 or b1 or b2 or b3) < 0) throw java.io.EOFException()
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    private fun RandomAccessFile.readLeLong(): Long {
        var value = 0L
        for (i in 0 until 8) {
            val b = read()
            if (b < 0) throw java.io.EOFException()
            value = value or (b.toLong() shl (8 * i))
        }
        return value
    }

    private fun le16(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)

    private fun le32(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 0xFF) or
            ((data[offset + 1].toInt() and 0xFF) shl 8) or
            ((data[offset + 2].toInt() and 0xFF) shl 16) or
            ((data[offset + 3].toInt() and 0xFF) shl 24)

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val out = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            out.append("0123456789abcdef"[v ushr 4]).append("0123456789abcdef"[v and 0x0F])
        }
        return out.toString()
    }
}
