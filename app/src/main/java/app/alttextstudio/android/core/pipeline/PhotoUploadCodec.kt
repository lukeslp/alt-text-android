package app.alttextstudio.android.core.pipeline

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import app.alttextstudio.android.core.models.PipelineError
import app.alttextstudio.android.core.vision.ImageNormalizer
import app.alttextstudio.android.core.vision.NormalizedImage
import java.io.ByteArrayOutputStream
import kotlin.math.max

object ImageMediaType {
    fun detect(data: ByteArray): String {
        if (data.size >= 2 && data[0] == 0xFF.toByte() && data[1] == 0xD8.toByte()) {
            return "image/jpeg"
        }
        if (data.size >= 4 &&
            data[0] == 0x89.toByte() && data[1] == 0x50.toByte() &&
            data[2] == 0x4E.toByte() && data[3] == 0x47.toByte()
        ) {
            return "image/png"
        }
        if (data.size >= 6) {
            val head = data.copyOfRange(0, 6).toString(Charsets.US_ASCII)
            if (head == "GIF87a" || head == "GIF89a") return "image/gif"
        }
        if (data.size >= 12) {
            // ISO BMFF: bytes 4-7 = "ftyp", 8-11 = brand
            val box = data.copyOfRange(4, 8).toString(Charsets.US_ASCII)
            if (box == "ftyp") {
                val brand = data.copyOfRange(8, 12).toString(Charsets.US_ASCII)
                if (brand in listOf("heic", "heix", "hevc", "hevx", "heif", "mif1", "msf1")) {
                    return "image/heic"
                }
                if (brand == "avif" || brand == "avis") return "image/avif"
            }
        }
        // RIFF....WEBP
        if (data.size >= 12 &&
            data.copyOfRange(0, 4).toString(Charsets.US_ASCII) == "RIFF" &&
            data.copyOfRange(8, 12).toString(Charsets.US_ASCII) == "WEBP"
        ) {
            return "image/webp"
        }
        return "image/jpeg"
    }

}

data class PhotoUploadPayload(
    val bytes: ByteArray,
    val mediaType: String,
)

/**
 * Builds every server request as a new JPEG from decoded pixels, so the request
 * never carries the source file's bytes. EXIF (including GPS location, capture
 * time and camera make and model), XMP and any other data embedded in the
 * original file stay on the phone; [Bitmap.compress] writes no EXIF block.
 *
 * Orientation is baked into the pixels, the long edge is capped at
 * [ImageNormalizer.MAX_LONGEST_EDGE], transparent areas are flattened onto
 * white because JPEG has no alpha channel, and an animated GIF or WebP sends
 * its first frame, which is the frame the local pipeline describes. HEIC and
 * AVIF take the same path.
 */
object PhotoUploadCodec {
    const val JPEG_QUALITY = 88

    fun prepare(image: NormalizedImage): PhotoUploadPayload {
        val jpeg = encodeJpeg(image.bitmap, JPEG_QUALITY)
        if (jpeg.isEmpty()) throw PipelineError.ImageUnreadable
        return PhotoUploadPayload(jpeg, "image/jpeg")
    }

    private fun encodeJpeg(bitmap: Bitmap, quality: Int): ByteArray {
        // A software canvas cannot draw hardware bitmaps.
        val source = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return ByteArray(0)
        } else {
            bitmap
        }
        // Pad very small dimensions for vision models.
        val width = max(source.width, 8)
        val height = max(source.height, 8)
        // JPEG has no alpha channel. Draw onto opaque white so transparent
        // PNG, GIF and WebP areas do not encode as black.
        val opaque = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(opaque).apply {
            drawColor(Color.WHITE)
            drawBitmap(source, null, Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return try {
            ByteArrayOutputStream().use { out ->
                opaque.compress(Bitmap.CompressFormat.JPEG, quality, out)
                out.toByteArray()
            }
        } finally {
            opaque.recycle()
        }
    }
}
