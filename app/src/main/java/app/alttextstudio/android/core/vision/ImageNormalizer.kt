package app.alttextstudio.android.core.vision

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import app.alttextstudio.android.core.models.PipelineError
import java.io.ByteArrayInputStream
import kotlin.math.max
import kotlin.math.roundToInt

data class NormalizedImage(
    val bitmap: Bitmap,
    val originalWidth: Int,
    val originalHeight: Int,
    val wasDownsampled: Boolean,
    val sourceBytes: ByteArray? = null,
)

/**
 * Pixel guard: every consumer receives a NormalizedImage, not a raw URI.
 * Longest edge capped at 1536 — enough for labeling + OCR, light on memory.
 */
object ImageNormalizer {
    const val MAX_BYTES_ON_DISK = 50 * 1024 * 1024
    const val MAX_LONGEST_EDGE = 1536

    fun normalize(bytes: ByteArray): NormalizedImage {
        if (bytes.size > MAX_BYTES_ON_DISK) {
            throw PipelineError.ImageTooLarge(bytes.size)
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw PipelineError.ImageUnreadable
        }
        val originalW = bounds.outWidth
        val originalH = bounds.outHeight
        val longest = max(originalW, originalH)
        val sample = sampleSize(longest, MAX_LONGEST_EDGE)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            ?: throw PipelineError.ImageUnreadable
        val oriented = applyExifOrientation(decoded, bytes)
        val scaled = scaleToMaxEdge(oriented, MAX_LONGEST_EDGE)
        if (scaled !== oriented && oriented !== decoded) {
            oriented.recycle()
        } else if (scaled !== decoded && oriented === decoded) {
            // scaled is a new bitmap; recycle original if different
        }
        if (scaled !== decoded && oriented === decoded) {
            // decoded was kept as oriented; scaled may be new
            if (scaled !== oriented) decoded.recycle()
        } else if (scaled !== oriented) {
            // already handled recycle of intermediate
        }
        val wasDownsampled = originalW > MAX_LONGEST_EDGE || originalH > MAX_LONGEST_EDGE
        return NormalizedImage(
            bitmap = scaled,
            originalWidth = originalW,
            originalHeight = originalH,
            wasDownsampled = wasDownsampled,
            sourceBytes = bytes,
        )
    }

    fun normalize(bitmap: Bitmap): NormalizedImage {
        val scaled = scaleToMaxEdge(bitmap, MAX_LONGEST_EDGE)
        return NormalizedImage(
            bitmap = scaled,
            originalWidth = bitmap.width,
            originalHeight = bitmap.height,
            wasDownsampled = bitmap.width > MAX_LONGEST_EDGE || bitmap.height > MAX_LONGEST_EDGE,
        )
    }

    private fun sampleSize(longest: Int, maxEdge: Int): Int {
        var size = 1
        var edge = longest
        while (edge / 2 >= maxEdge) {
            size *= 2
            edge /= 2
        }
        return size.coerceAtLeast(1)
    }

    private fun scaleToMaxEdge(source: Bitmap, maxEdge: Int): Bitmap {
        val longest = max(source.width, source.height)
        if (longest <= maxEdge) return source
        val scale = maxEdge.toFloat() / longest
        val w = (source.width * scale).roundToInt().coerceAtLeast(1)
        val h = (source.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, w, h, true)
    }

    private fun applyExifOrientation(bitmap: Bitmap, bytes: ByteArray): Bitmap {
        val orientation = try {
            ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
