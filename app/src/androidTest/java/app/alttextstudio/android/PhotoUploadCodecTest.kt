package app.alttextstudio.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.exifinterface.media.ExifInterface
import androidx.test.platform.app.InstrumentationRegistry
import app.alttextstudio.android.core.pipeline.PhotoUploadCodec
import app.alttextstudio.android.core.vision.ImageNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * The cloud upload must be built from pixels so no embedded photo metadata
 * (location, capture time, camera, XMP) leaves the phone. Bitmap encoding
 * needs a device, so these run as instrumented tests. Fixtures are built in
 * code; no real photo is used.
 */
class PhotoUploadCodecTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun jpegWithLocationAndCameraTagsUploadsWithoutThem() {
        val source = jpegWithPhotoMetadata(width = 64, height = 32)

        // The fixture really carries the tags, and it is a small, upright
        // JPEG: the kind of file that used to go as is.
        val sourceExif = ExifInterface(ByteArrayInputStream(source))
        assertNotNull(sourceExif.latLong)
        assertEquals(MAKE, sourceExif.getAttribute(ExifInterface.TAG_MAKE))
        assertEquals(MODEL, sourceExif.getAttribute(ExifInterface.TAG_MODEL))
        assertTrue(source.contains(CREATOR_TOOL))

        val payload = PhotoUploadCodec.prepare(ImageNormalizer.normalize(source))

        assertEquals("image/jpeg", payload.mediaType)
        assertFalse(payload.bytes.contentEquals(source))
        assertEquals(64 to 32, size(payload.bytes))
        assertNoPhotoMetadata(payload.bytes)
    }

    @Test
    fun normalizedImageUploadCarriesNoSourceMetadata() {
        val source = jpegWithPhotoMetadata(width = 64, height = 32)

        val payload = PhotoUploadCodec.prepare(ImageNormalizer.normalize(source))

        assertEquals("image/jpeg", payload.mediaType)
        assertNoPhotoMetadata(payload.bytes)
    }

    @Test
    fun exifOrientationIsBakedIntoThePixels() {
        val source = jpegWithPhotoMetadata(
            width = 64,
            height = 32,
            orientation = ExifInterface.ORIENTATION_ROTATE_90,
        )

        val payload = PhotoUploadCodec.prepare(ImageNormalizer.normalize(source))

        assertEquals(32 to 64, size(payload.bytes))
        val orientation = ExifInterface(ByteArrayInputStream(payload.bytes)).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_UNDEFINED,
        )
        assertTrue(
            orientation == ExifInterface.ORIENTATION_UNDEFINED ||
                orientation == ExifInterface.ORIENTATION_NORMAL,
        )
    }

    @Test
    fun transparentPngIsFlattenedOntoWhite() {
        // Left half opaque blue, right half fully transparent.
        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawRect(
            0f,
            0f,
            16f,
            32f,
            Paint().apply { color = Color.rgb(38, 90, 217) },
        )
        val png = ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }

        val payload = PhotoUploadCodec.prepare(ImageNormalizer.normalize(png))

        assertEquals("image/jpeg", payload.mediaType)
        val decoded = BitmapFactory.decodeByteArray(payload.bytes, 0, payload.bytes.size)
        val transparentArea = decoded.getPixel(26, 16)
        assertTrue(Color.red(transparentArea) > 240)
        assertTrue(Color.green(transparentArea) > 240)
        assertTrue(Color.blue(transparentArea) > 240)
        val opaqueArea = decoded.getPixel(5, 16)
        assertTrue(Color.red(opaqueArea) < 100)
        assertTrue(Color.blue(opaqueArea) > 150)
    }

    /**
     * A JPEG with EXIF GPS, make, model, capture time and lens, and an XMP
     * packet naming a creator tool.
     */
    private fun jpegWithPhotoMetadata(
        width: Int,
        height: Int,
        orientation: Int = ExifInterface.ORIENTATION_NORMAL,
    ): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(Color.rgb(242, 230, 204))
            drawRect(
                0f,
                0f,
                width / 2f,
                height.toFloat(),
                Paint().apply { color = Color.rgb(38, 90, 217) },
            )
        }
        val directory = File(context.cacheDir, "upload-codec-test").apply { mkdirs() }
        val file = File(directory, "fixture.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        ExifInterface(file.absolutePath).apply {
            setAttribute(ExifInterface.TAG_MAKE, MAKE)
            setAttribute(ExifInterface.TAG_MODEL, MODEL)
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, CAPTURE_TIME)
            setAttribute(ExifInterface.TAG_LENS_MODEL, LENS_MODEL)
            setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
            setLatLong(12.3456, -65.4321)
            saveAttributes()
        }
        val withExif = file.readBytes()
        file.delete()
        return withXmpSegment(withExif)
    }

    /** Inserts an APP1 XMP segment right after the JPEG SOI marker. */
    private fun withXmpSegment(jpeg: ByteArray): ByteArray {
        val packet = (
            "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF " +
                "xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">" +
                "<rdf:Description xmlns:xmp=\"http://ns.adobe.com/xap/1.0/\" " +
                "xmp:CreatorTool=\"$CREATOR_TOOL\"/></rdf:RDF></x:xmpmeta>"
            ).toByteArray(Charsets.UTF_8)
        val header = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(Charsets.US_ASCII)
        val length = 2 + header.size + packet.size
        val segment = byteArrayOf(
            0xFF.toByte(),
            0xE1.toByte(),
            (length shr 8).toByte(),
            (length and 0xFF).toByte(),
        ) + header + packet
        return jpeg.copyOfRange(0, 2) + segment + jpeg.copyOfRange(2, jpeg.size)
    }

    private fun assertNoPhotoMetadata(payload: ByteArray) {
        val exif = ExifInterface(ByteArrayInputStream(payload))
        assertNull(exif.latLong)
        assertNull(exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE))
        assertNull(exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE))
        assertNull(exif.getAttribute(ExifInterface.TAG_MAKE))
        assertNull(exif.getAttribute(ExifInterface.TAG_MODEL))
        assertNull(exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
        assertNull(exif.getAttribute(ExifInterface.TAG_LENS_MODEL))
        assertNull(exif.getAttribute(ExifInterface.TAG_XMP))
        // None of the fixture strings may survive anywhere in the file.
        for (value in listOf(MAKE, MODEL, CAPTURE_TIME, LENS_MODEL, CREATOR_TOOL)) {
            assertFalse("$value in payload bytes", payload.contains(value))
        }
    }

    private fun size(jpeg: ByteArray): Pair<Int, Int> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, bounds)
        return bounds.outWidth to bounds.outHeight
    }

    private fun ByteArray.contains(text: String): Boolean {
        val needle = text.toByteArray(Charsets.UTF_8)
        if (needle.isEmpty() || needle.size > size) return false
        outer@ for (start in 0..size - needle.size) {
            for (offset in needle.indices) {
                if (this[start + offset] != needle[offset]) continue@outer
            }
            return true
        }
        return false
    }

    private companion object {
        const val MAKE = "FixtureMaker"
        const val MODEL = "FixtureModel 7"
        const val LENS_MODEL = "FixtureLens 35mm"
        const val CREATOR_TOOL = "FixtureCreatorTool"
        const val CAPTURE_TIME = "2026:11:14 09:30:00"
    }
}
