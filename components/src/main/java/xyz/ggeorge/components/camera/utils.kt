package xyz.ggeorge.components.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.File
import java.io.FileOutputStream

private const val MAX_DIMENSION = 1024

/** Reduce la foto y la deja derecha: al recomprimir se pierde la orientación EXIF. */
fun compressImage(file: File): File? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    val largestSide = maxOf(bounds.outWidth, bounds.outHeight)
    if (largestSide <= 0) return null

    // Decodifica ya reducida para no cargar en memoria la foto a resolución completa.
    var sample = 1
    while (largestSide / (sample * 2) >= MAX_DIMENSION) sample *= 2
    val bitmap = BitmapFactory.decodeFile(
        file.absolutePath,
        BitmapFactory.Options().apply { inSampleSize = sample }
    ) ?: return null

    val scale = (MAX_DIMENSION.toFloat() / maxOf(bitmap.width, bitmap.height)).coerceAtMost(1f)
    val matrix = Matrix().apply {
        postScale(scale, scale)
        postRotate(rotationDegrees(file))
    }
    val upright = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)

    val compressedFile = File(file.parent, "compressed_${file.name}")
    FileOutputStream(compressedFile).use {
        upright.compress(Bitmap.CompressFormat.JPEG, 70, it)
    }
    return compressedFile
}

private fun rotationDegrees(file: File): Float {
    val orientation = ExifInterface(file.absolutePath)
        .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    return when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }
}
