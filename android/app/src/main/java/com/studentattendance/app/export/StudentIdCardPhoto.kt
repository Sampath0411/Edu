package com.studentattendance.app.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import com.studentattendance.app.util.studentIdPhotoFileName
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private fun photoDir(context: Context): File {
    val dir = File(context.filesDir, "student-id-photos")
    if (!dir.exists()) dir.mkdirs()
    return dir
}

private fun photoFile(context: Context, profileId: String): File =
    File(photoDir(context), studentIdPhotoFileName(profileId))

/** Optional local-only ID photo. Returns null when the student has not added one. */
fun loadStudentIdPhoto(context: Context, profileId: String): Bitmap? {
    val file = photoFile(context, profileId)
    if (!file.isFile) return null
    return try {
        BitmapFactory.decodeFile(file.absolutePath)
    } catch (_: Throwable) {
        null
    }
}

@RequiresApi(Build.VERSION_CODES.P)
private fun decodeWithImageDecoder(context: Context, uri: Uri): Bitmap? = try {
    val source = ImageDecoder.createSource(context.contentResolver, uri)
    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val width = info.size.width
        val height = info.size.height
        val longest = max(width, height)
        if (longest > 1024 && longest > 0) {
            val scale = 1024f / longest
            decoder.setTargetSize(
                (width * scale).roundToInt().coerceAtLeast(1),
                (height * scale).roundToInt().coerceAtLeast(1),
            )
        }
    }
} catch (_: Throwable) {
    null
}

private fun decodeLegacy(context: Context, uri: Uri): Bitmap? {
    val resolver = context.contentResolver
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) return null
        var sample = 1
        while (max(width, height) / (sample * 2) >= 1024) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    } catch (_: Throwable) {
        null
    }
}

private fun decodePickedImage(context: Context, uri: Uri): Bitmap? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) decodeWithImageDecoder(context, uri) else decodeLegacy(context, uri)

private fun squareBitmap(source: Bitmap, size: Int): Bitmap {
    val dim = min(source.width, source.height)
    val left = (source.width - dim) / 2
    val top = (source.height - dim) / 2
    val square = Bitmap.createBitmap(source, left, top, dim, dim)
    return if (square.width == size) square else Bitmap.createScaledBitmap(square, size, size, true)
}

/** Decode a picked image, centre-crop it to 512px square and save it privately. */
fun importStudentIdPhoto(context: Context, profileId: String, uri: Uri): Boolean {
    val decoded = decodePickedImage(context, uri) ?: return false
    val square = try {
        squareBitmap(decoded, 512)
    } catch (_: Throwable) {
        return false
    }
    val file = photoFile(context, profileId)
    val ok = try {
        FileOutputStream(file).use { out -> square.compress(Bitmap.CompressFormat.JPEG, 86, out) }
    } catch (_: Throwable) {
        false
    }
    if (!ok) {
        file.delete()
        return false
    }
    return true
}

fun removeStudentIdPhoto(context: Context, profileId: String) {
    try {
        photoFile(context, profileId).delete()
    } catch (_: Throwable) {
    }
}
