package app.alttextstudio.android.core.pipeline

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import app.alttextstudio.android.core.models.AltTextOptions
import app.alttextstudio.android.core.models.AltTextResult
import app.alttextstudio.android.core.models.ComposerKind
import app.alttextstudio.android.core.models.Confidence
import app.alttextstudio.android.core.models.ImageTypeOverride
import app.alttextstudio.android.core.models.PipelineError
import app.alttextstudio.android.core.standards.WAIRules
import app.alttextstudio.android.core.vision.ImageNormalizer
import app.alttextstudio.android.core.vision.NormalizedImage
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import java.util.Calendar
import java.util.UUID
import kotlin.math.max

/**
 * Detects image media type from magic bytes. Mirrors iOS DreamerImageMediaType.
 *
 * Dreamer's `/v1/alt/describe` only accepts JPEG / PNG / GIF / WebP.
 * Pixel gallery photos are often HEIC — those must be re-encoded before upload.
 */
object DreamerImageMediaType {
    val gatewaySupported = setOf("image/jpeg", "image/png", "image/gif", "image/webp")

    /** Soft size floor under the gateway's ~5MB decoded / 7M base64-char ceiling. */
    const val MAX_UPLOAD_BYTES = 4_500_000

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

    fun isGatewaySupported(mediaType: String): Boolean = mediaType in gatewaySupported
}

data class DreamerRemoteFailure(
    val statusCode: Int,
    val message: String? = null,
    val correlationID: String? = null,
)

/**
 * Cloud-path errors. User-facing copy is deliberately generic: never surface
 * provider/billing/model strings from the gateway body (e.g. "out of funds on
 * upstream account errors). Server detail stays in logs only.
 */
sealed class DreamerAltTextError(message: String) : Exception(message) {
    data class HttpStatus(val status: Int) :
        DreamerAltTextError(publicMessage(statusCode = status, correlationID = null))

    data class RemoteFailure(val failure: DreamerRemoteFailure) :
        DreamerAltTextError(
            publicMessage(
                statusCode = failure.statusCode,
                correlationID = failure.correlationID,
            ),
        )

    data object ParseFailed :
        DreamerAltTextError(GENERIC_SERVER_ISSUE)

    data object EmptyResponse :
        DreamerAltTextError(GENERIC_SERVER_ISSUE)

    data object QuotaExhausted :
        DreamerAltTextError(LOCAL_QUOTA_EXHAUSTED)

    val userMessage: String get() = message ?: GENERIC_SERVER_ISSUE

    companion object {
        const val GENERIC_SERVER_ISSUE =
            "Cloud describe is having trouble right now. On-device describe still works. " +
                "If this keeps happening, email luke@lukesteuber.com."

        const val RATE_LIMITED =
            "Cloud describe is busy right now. Wait a minute and try again."

        const val LOCAL_QUOTA_EXHAUSTED =
            "Today's free cloud descriptions are used up. On-device describe still works."

        /**
         * Map any remote failure to safe UI copy. Never append the server
         * `error` body — it may name providers, models, or billing state.
         * Correlation IDs are ok (support only).
         */
        fun publicMessage(statusCode: Int?, correlationID: String?): String {
            val base = when (statusCode) {
                429 -> RATE_LIMITED
                else -> GENERIC_SERVER_ISSUE
            }
            val ref = correlationID?.trim()?.takeIf { it.isNotEmpty() }
            return if (ref != null) "$base Reference: $ref." else base
        }
    }
}

data class DreamerAltTextResult(
    val outputText: String,
    val model: String? = null,
)

fun interface HTTPFetching {
    fun data(forRequest: HttpRequest): ByteArray
}

data class HttpRequest(
    val url: String,
    val method: String,
    val headers: Map<String, String>,
    val body: ByteArray?,
)

/** Default fetcher via HttpURLConnection. */
class UrlConnectionFetcher(
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 60_000,
) : HTTPFetching {
    override fun data(forRequest: HttpRequest): ByteArray {
        val connection = (URL(forRequest.url).openConnection() as HttpURLConnection).apply {
            requestMethod = forRequest.method
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            doInput = true
            forRequest.headers.forEach { (k, v) -> setRequestProperty(k, v) }
            if (forRequest.body != null) {
                doOutput = true
                outputStream.use { it.write(forRequest.body) }
            }
        }
        return try {
            val code = connection.responseCode
            val stream = if (code in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream ?: connection.inputStream
            }
            val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            if (code !in 200..299) {
                val message = decodeErrorMessage(bytes)
                val correlation = connection.getHeaderField("x-correlation-id")
                throw DreamerAltTextError.RemoteFailure(
                    DreamerRemoteFailure(code, message, correlation?.ifBlank { null }),
                )
            }
            bytes
        } finally {
            connection.disconnect()
        }
    }

    private fun decodeErrorMessage(data: ByteArray): String? {
        val text = data.toString(Charsets.UTF_8).trim()
        if (text.isEmpty()) return null
        return JsonLite.stringField(text, "error")?.ifBlank { null }
            ?: text.take(240).ifBlank { null }
    }
}

/**
 * Client for POST https://api.dr.eamer.dev/v1/alt/describe.
 * Port of iOS DreamerAltTextClient.
 */
class DreamerAltTextClient(
    private val fetcher: HTTPFetching = UrlConnectionFetcher(),
    private val endpoint: String = DEFAULT_ENDPOINT,
) {
    fun describe(
        imageData: ByteArray,
        mediaType: String,
        detail: String,
        cap: Int,
        tone: String,
        includeOCR: String,
        imageType: String,
        deviceID: String?,
    ): DreamerAltTextResult {
        val fields = linkedMapOf<String, Any>(
            "image" to Base64.getEncoder().encodeToString(imageData),
            "media_type" to mediaType,
            "detail" to detail,
            "cap" to cap,
            "tone" to tone,
            "include_ocr" to includeOCR,
            "image_type" to imageType,
        )
        val body = JsonLite.objectOf(fields).toByteArray(Charsets.UTF_8)

        val headers = mutableMapOf(
            "Content-Type" to "application/json",
            "User-Agent" to USER_AGENT,
            "Accept" to "application/json",
        )
        if (!deviceID.isNullOrBlank()) {
            headers["X-Device-Id"] = deviceID
        }

        val data = fetcher.data(
            HttpRequest(
                url = endpoint,
                method = "POST",
                headers = headers,
                body = body,
            ),
        )
        return decodeResponse(data)
    }

    companion object {
        const val DEFAULT_ENDPOINT = "https://api.dr.eamer.dev/v1/alt/describe"
        private const val USER_AGENT =
            "AltTextIntelligence/1.0 (Android; https://lukesteuber.com; mailto:luke@lukesteuber.com)"

        fun decodeResponse(data: ByteArray): DreamerAltTextResult {
            return try {
                val raw = data.toString(Charsets.UTF_8)
                val text = sequenceOf(
                    JsonLite.stringField(raw, "description"),
                    JsonLite.stringField(raw, "alt_text"),
                ).mapNotNull { it?.trim() }.firstOrNull { it.isNotEmpty() }
                    ?: throw DreamerAltTextError.EmptyResponse
                DreamerAltTextResult(
                    outputText = text,
                    model = JsonLite.stringField(raw, "model")?.ifBlank { null },
                )
            } catch (e: DreamerAltTextError) {
                throw e
            } catch (_: Exception) {
                throw DreamerAltTextError.ParseFailed
            }
        }
    }
}

/** Minimal JSON helpers so unit tests do not need the Android org.json stubs. */
internal object JsonLite {
    fun objectOf(fields: Map<String, Any>): String =
        fields.entries.joinToString(prefix = "{", postfix = "}") { (k, v) ->
            val encoded = when (v) {
                is Number, is Boolean -> v.toString()
                else -> "\"${escape(v.toString())}\""
            }
            "\"${escape(k)}\":$encoded"
        }

    fun stringField(json: String, key: String): String? {
        // "key"\s*:\s*"value" with basic escape support for \" and \\.
        val keyPattern = Regex(""""${Regex.escape(key)}"\s*:\s*"((?:\\.|[^"\\])*)"""")
        val match = keyPattern.find(json) ?: return null
        return unescape(match.groupValues[1])
    }

    private fun escape(s: String): String = buildString(s.length + 8) {
        for (ch in s) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }

    private fun unescape(s: String): String = buildString(s.length) {
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (s[i + 1]) {
                    'b' -> append('\b')
                    'f' -> append('\u000c')
                    'u' -> {
                        // JSON uses UTF-16 code units, including adjacent surrogate pairs.
                        val hex = s.substring(i + 2, minOf(i + 6, s.length))
                        if (hex.length == 4 && hex.all { it.digitToIntOrNull(16) != null }) {
                            append(hex.toInt(16).toChar())
                            i += 4
                        } else {
                            append("\\u")
                        }
                    }
                    'n' -> append('\n')
                    'r' -> append('\r')
                    't' -> append('\t')
                    '"' -> append('"')
                    '\\' -> append('\\')
                    else -> append(s[i + 1])
                }
                i += 2
            } else {
                append(c)
                i++
            }
        }
    }
}

/**
 * Local UX counter for keyless Dreamer image descriptions.
 * Server-side enforcement still belongs to the gateway.
 */
class DreamerGenerationBudget(
    private val prefs: SharedPreferences,
    val limit: Int = DAILY_LIMIT,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    fun usedToday(): Int {
        if (prefs.getLong(DAY_KEY, -1L) != todayStartMs()) return 0
        return prefs.getInt(COUNT_KEY, 0)
    }

    fun remaining(): Int = maxOf(0, limit - usedToday())

    val isExhausted: Boolean get() = remaining() == 0

    fun record(count: Int = 1) {
        if (count <= 0) return
        val used = usedToday()
        prefs.edit()
            .putLong(DAY_KEY, todayStartMs())
            .putInt(COUNT_KEY, used + count)
            .apply()
    }

    fun deviceID(): String {
        val existing = prefs.getString(DEVICE_ID_KEY, null)
        if (!existing.isNullOrBlank()) return existing
        val generated = UUID.randomUUID().toString()
        prefs.edit().putString(DEVICE_ID_KEY, generated).apply()
        return generated
    }

    private fun todayStartMs(): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = nowMs()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    companion object {
        const val DAILY_LIMIT = 10
        private const val PREFS_NAME = "dreamer_budget"
        private const val DAY_KEY = "dreamerAltGenerationDay"
        private const val COUNT_KEY = "dreamerAltGenerationCount"
        private const val DEVICE_ID_KEY = "dreamerAltAnonymousDeviceID"

        fun create(context: Context): DreamerGenerationBudget =
            DreamerGenerationBudget(
                context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
            )
    }
}

class DreamerAltTextComposer(
    private val client: DreamerAltTextClient = DreamerAltTextClient(),
    private val budget: DreamerGenerationBudget,
    /**
     * Builds the upload from the source bytes or normalized pixels. JVM unit
     * tests replace it because Bitmap encoding needs a device.
     */
    private val prepareUpload: (ByteArray, NormalizedImage?) -> DreamerUploadPayload =
        DreamerUploadCodec::prepare,
) {
    fun describe(
        imageData: ByteArray,
        /** Ignored for the upload, which is always a JPEG built from pixels. */
        mediaType: String = DreamerImageMediaType.detect(imageData),
        options: AltTextOptions,
        /** Already-normalized, upright pixels; encoded instead of decoding [imageData] again. */
        normalized: NormalizedImage? = null,
    ): AltTextResult {
        if (budget.isExhausted) throw DreamerAltTextError.QuotaExhausted
        if (imageData.isEmpty()) throw DreamerAltTextError.EmptyResponse
        if (options.imageTypeOverride == ImageTypeOverride.DECORATIVE) {
            throw DreamerAltTextError.EmptyResponse
        }

        // Always re-encode from pixels: this strips embedded photo metadata
        // (location, camera, XMP) and converts HEIC/AVIF, which the gateway
        // does not accept.
        val payload = prepareUpload(imageData, normalized)
        val remote = client.describe(
            imageData = payload.bytes,
            mediaType = payload.mediaType,
            detail = detailFor(options),
            cap = options.lengthPreset.maxLength,
            tone = options.tone.name.lowercase(),
            includeOCR = options.includeOCR.name.lowercase(),
            imageType = options.imageTypeOverride.apiValue,
            deviceID = budget.deviceID(),
        )

        val raw = AltTextResult(
            outputText = remote.outputText,
            confidence = Confidence.HIGH,
            standardsNotes = listOf(
                WAIRules.note(WAIRules.Id.NO_IMAGE_OF_PREFIX),
                WAIRules.note(WAIRules.Id.LENGTH_CEILING),
            ),
            composerKind = ComposerKind.REMOTE,
        )
        val validated = PostDecodeValidator.validate(raw, options)
        if (validated.outputText.isBlank()) throw DreamerAltTextError.EmptyResponse
        budget.record()
        return validated
    }

    companion object {
        fun detailFor(options: AltTextOptions): String =
            when (options.lengthPreset.maxLength) {
                in 0..150 -> "brief"
                in 151..600 -> "standard"
                else -> "detailed"
            }

        fun promptFor(options: AltTextOptions): String {
            val lines = mutableListOf(
                "Write accessible alt text for this image.",
                "Stay under ${options.lengthPreset.maxLength} characters.",
                "Skip prefixes like image of or photo of.",
                options.tone.systemPromptLine,
                options.includeOCR.guidanceLine,
            )
            if (options.imageTypeOverride != ImageTypeOverride.AUTO) {
                lines += "The user classified this image as ${options.imageTypeOverride.apiValue}: ${options.imageTypeOverride.hint}"
            }
            return lines.joinToString(" ")
        }
    }
}

data class DreamerUploadPayload(
    val bytes: ByteArray,
    val mediaType: String,
)

/**
 * Builds every Dreamer upload as a new JPEG from decoded pixels, so the request
 * never carries the source file's bytes. EXIF (including GPS location, capture
 * time and camera make and model), XMP and any other data embedded in the
 * original file stay on the phone; [Bitmap.compress] writes no EXIF block.
 *
 * Orientation is baked into the pixels, the long edge is capped at
 * [ImageNormalizer.MAX_LONGEST_EDGE], transparent areas are flattened onto
 * white because JPEG has no alpha channel, and an animated GIF or WebP sends
 * its first frame, which is the frame the local pipeline describes. HEIC and
 * AVIF, which the gateway rejects, take the same path. Mirrors the iOS codec.
 */
object DreamerUploadCodec {
    const val JPEG_QUALITY = 88

    fun prepare(
        sourceData: ByteArray,
        normalized: NormalizedImage? = null,
    ): DreamerUploadPayload {
        val bitmap = normalized?.bitmap
            ?: decodeUpright(sourceData)
            ?: throw DreamerAltTextError.EmptyResponse
        val jpeg = encodeJpeg(bitmap, JPEG_QUALITY)
        if (jpeg.isEmpty()) throw DreamerAltTextError.EmptyResponse
        return DreamerUploadPayload(jpeg, "image/jpeg")
    }

    /** The local pipeline's decode: EXIF orientation applied, long edge capped. */
    private fun decodeUpright(bytes: ByteArray): Bitmap? =
        try {
            ImageNormalizer.normalize(bytes).bitmap
        } catch (_: PipelineError) {
            null
        }

    private fun encodeJpeg(bitmap: Bitmap, quality: Int): ByteArray {
        // A software canvas cannot draw hardware bitmaps.
        val source = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return ByteArray(0)
        } else {
            bitmap
        }
        // Remote image endpoints require each edge >= 8px.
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
