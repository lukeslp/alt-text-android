package app.alttextstudio.android

import android.content.SharedPreferences
import app.alttextstudio.android.core.models.AltTextOptions
import app.alttextstudio.android.core.models.LengthPreset
import app.alttextstudio.android.core.pipeline.DreamerAltTextClient
import app.alttextstudio.android.core.pipeline.DreamerAltTextComposer
import app.alttextstudio.android.core.pipeline.DreamerAltTextError
import app.alttextstudio.android.core.pipeline.DreamerGenerationBudget
import app.alttextstudio.android.core.pipeline.DreamerImageMediaType
import app.alttextstudio.android.core.pipeline.DreamerRemoteFailure
import app.alttextstudio.android.core.pipeline.DreamerUploadPayload
import app.alttextstudio.android.core.pipeline.HTTPFetching
import app.alttextstudio.android.core.pipeline.HttpRequest
import app.alttextstudio.android.core.pipeline.JsonLite
import app.alttextstudio.android.core.vision.NormalizedImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

class DreamerClientTest {
    @Test fun decodesEscapedAccentsAndEmojiOnlyOnce() {
        val json = """{"description":"child\u2019s caf\u00e9 Z\u00fcrich \uD83D\uDDBC \\u0021"}"""
        assertEquals("child’s café Zürich 🖼 \\u0021", JsonLite.stringField(json, "description"))
        assertEquals("Café Zürich", JsonLite.stringField("""{"description":"Café Zürich"}""", "description"))
    }


    @Test
    fun mediaTypeDetectsJpegPng() {
        assertEquals("image/jpeg", DreamerImageMediaType.detect(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())))
        assertEquals(
            "image/png",
            DreamerImageMediaType.detect(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)),
        )
    }

    @Test
    fun mediaTypeDetectsHeicBrand() {
        // Minimal ftyp/heic header (not a valid image; type sniff only).
        val heic = ByteArray(12)
        // size placeholder
        "ftyp".toByteArray().copyInto(heic, 4)
        "heic".toByteArray().copyInto(heic, 8)
        assertEquals("image/heic", DreamerImageMediaType.detect(heic))
        assertFalse(DreamerImageMediaType.isGatewaySupported("image/heic"))
        assertTrue(DreamerImageMediaType.isGatewaySupported("image/jpeg"))
    }

    @Test
    fun clientPostsBase64AndDecodesDescription() {
        var captured: HttpRequest? = null
        val fetcher = HTTPFetching { req ->
            captured = req
            """{"description":"A red bicycle leaning on a brick wall.","model":"test-model"}"""
                .toByteArray()
        }
        val client = DreamerAltTextClient(fetcher = fetcher)
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0x00)
        val result = client.describe(
            imageData = jpeg,
            mediaType = "image/jpeg",
            detail = "brief",
            cap = 120,
            tone = "descriptive",
            includeOCR = "never",
            imageType = "functional",
            deviceID = "device-1",
        )

        assertEquals("A red bicycle leaning on a brick wall.", result.outputText)
        assertEquals("test-model", result.model)
        val req = captured!!
        assertEquals(DreamerAltTextClient.DEFAULT_ENDPOINT, req.url)
        assertEquals("POST", req.method)
        assertEquals("device-1", req.headers["X-Device-Id"])
        val body = req.body!!.toString(Charsets.UTF_8)
        assertEquals(Base64.getEncoder().encodeToString(jpeg), JsonLite.stringField(body, "image"))
        assertEquals("brief", JsonLite.stringField(body, "detail"))
        assertTrue(body.contains("\"cap\":120"))
        assertEquals("descriptive", JsonLite.stringField(body, "tone"))
        assertEquals("never", JsonLite.stringField(body, "include_ocr"))
        assertEquals("functional", JsonLite.stringField(body, "image_type"))
        assertFalse(body.contains("\"prompt\""))
    }

    @Test
    fun budgetResetsAcrossDays() {
        val store = MemoryPrefs()
        var now = 1_700_000_000_000L // fixed
        val budget = DreamerGenerationBudget(store, limit = 10, nowMs = { now })
        assertEquals(10, budget.remaining())
        budget.record(3)
        assertEquals(7, budget.remaining())
        // Jump 2 days
        now += 2L * 24 * 60 * 60 * 1000
        assertEquals(10, budget.remaining())
    }

    @Test
    fun composerRecordsBudgetAndRejectsWhenExhausted() {
        val store = MemoryPrefs()
        val budget = DreamerGenerationBudget(store, limit = 1)
        val fetcher = HTTPFetching {
            """{"alt_text":"A grey tabby cat on a sill."}""".toByteArray()
        }
        val composer = DreamerAltTextComposer(
            client = DreamerAltTextClient(fetcher = fetcher),
            budget = budget,
            prepareUpload = ::fakeUpload,
        )
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x00)
        val first = composer.describe(jpeg, options = AltTextOptions(lengthPreset = LengthPreset.DETAILED_WAI))
        assertTrue(first.outputText.contains("cat", ignoreCase = true))
        assertEquals(0, budget.remaining())
        try {
            composer.describe(jpeg, options = AltTextOptions())
            fail("expected quota exhausted")
        } catch (_: DreamerAltTextError.QuotaExhausted) {
            // expected
        }
    }

    @Test
    fun composerDoesNotSpendQuotaOnOutputEmptiedByValidation() {
        val budget = DreamerGenerationBudget(MemoryPrefs(), limit = 1)
        val composer = DreamerAltTextComposer(
            client = DreamerAltTextClient(
                fetcher = HTTPFetching { """{"description":"Asian"}""".toByteArray() },
            ),
            budget = budget,
            prepareUpload = ::fakeUpload,
        )

        try {
            composer.describe(
                byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x00),
                options = AltTextOptions(),
            )
            fail("expected empty response")
        } catch (_: DreamerAltTextError.EmptyResponse) {
            // expected
        }
        assertEquals(1, budget.remaining())
    }

    @Test
    fun composerUploadsTheCodecOutputNeverTheSourceBytes() {
        // Source bytes stand in for a camera JPEG with embedded metadata. The
        // codec's own pixel-encoding is checked on a device in
        // DreamerUploadCodecTest; here the composer must send only what the
        // codec returns.
        val source = "FixtureMaker FixtureModel GPS".toByteArray()
        var codecInput: ByteArray? = null
        var captured: HttpRequest? = null
        val composer = DreamerAltTextComposer(
            client = DreamerAltTextClient(
                fetcher = HTTPFetching { req ->
                    captured = req
                    """{"description":"A blue panel beside a cream panel."}""".toByteArray()
                },
            ),
            budget = DreamerGenerationBudget(MemoryPrefs(), limit = 1),
            prepareUpload = { bytes, normalized ->
                codecInput = bytes
                fakeUpload(bytes, normalized)
            },
        )

        composer.describe(source, mediaType = "image/png", options = AltTextOptions())

        assertTrue(source.contentEquals(codecInput))
        val body = captured!!.body!!.toString(Charsets.UTF_8)
        assertEquals(
            Base64.getEncoder().encodeToString(FAKE_UPLOAD),
            JsonLite.stringField(body, "image"),
        )
        assertEquals("image/jpeg", JsonLite.stringField(body, "media_type"))
        assertFalse(body.contains(Base64.getEncoder().encodeToString(source)))
    }

    @Test
    fun composerDoesNotCallTheGatewayWhenTheImageCannotBeEncoded() {
        var calls = 0
        val budget = DreamerGenerationBudget(MemoryPrefs(), limit = 1)
        val composer = DreamerAltTextComposer(
            client = DreamerAltTextClient(
                fetcher = HTTPFetching {
                    calls += 1
                    """{"description":"Should not be used."}""".toByteArray()
                },
            ),
            budget = budget,
            prepareUpload = { _, _ -> throw DreamerAltTextError.EmptyResponse },
        )

        try {
            composer.describe(byteArrayOf(0xFF.toByte(), 0xD8.toByte()), options = AltTextOptions())
            fail("expected empty response")
        } catch (_: DreamerAltTextError.EmptyResponse) {
            // expected
        }
        assertEquals(0, calls)
        assertEquals(1, budget.remaining())
    }

    @Test
    fun promptIncludesLengthAndTone() {
        val prompt = DreamerAltTextComposer.promptFor(
            AltTextOptions(lengthPreset = LengthPreset.INSTAGRAM_THREADS),
        )
        assertTrue(prompt.contains("100"))
        assertTrue(prompt.contains("accessible alt text"))
        assertFalse(prompt.contains("Apple Intelligence"))
    }

    @Test
    fun gatewayDetailTracksSelectedLengthTier() {
        assertEquals(
            "brief",
            DreamerAltTextComposer.detailFor(AltTextOptions(lengthPreset = LengthPreset.BRIEF_WAI)),
        )
        assertEquals(
            "standard",
            DreamerAltTextComposer.detailFor(AltTextOptions(lengthPreset = LengthPreset.STANDARD_WAI)),
        )
        assertEquals(
            "detailed",
            DreamerAltTextComposer.detailFor(AltTextOptions(lengthPreset = LengthPreset.BLUESKY)),
        )
    }

    @Test
    fun userMessagesNeverSurfaceProviderBillingDetail() {
        val billing = DreamerAltTextError.RemoteFailure(
            DreamerRemoteFailure(400, "The upstream account balance is unavailable.", null),
        )
        assertEquals(DreamerAltTextError.GENERIC_SERVER_ISSUE, billing.userMessage)
        assertFalse(billing.userMessage.lowercase().contains("balance"))
        assertFalse(billing.userMessage.lowercase().contains("funds"))

        val withRef = DreamerAltTextError.RemoteFailure(
            DreamerRemoteFailure(500, "upstream account limit reached", "abc-123"),
        )
        assertTrue(withRef.userMessage.contains("Reference: abc-123"))
        assertFalse(withRef.userMessage.lowercase().contains("account"))
        assertFalse(withRef.userMessage.lowercase().contains("quota"))

        val rate = DreamerAltTextError.RemoteFailure(
            DreamerRemoteFailure(429, "Rate limited by provider", null),
        )
        assertEquals(DreamerAltTextError.RATE_LIMITED, rate.userMessage)
    }

    /**
     * Stand-in for DreamerUploadCodec.prepare, which needs Bitmap and so a
     * device. Returns a fixed JPEG-looking payload.
     */
    private fun fakeUpload(
        @Suppress("UNUSED_PARAMETER") source: ByteArray,
        @Suppress("UNUSED_PARAMETER") normalized: NormalizedImage?,
    ): DreamerUploadPayload = DreamerUploadPayload(FAKE_UPLOAD, "image/jpeg")

    private companion object {
        val FAKE_UPLOAD = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10)
    }

    /** Minimal SharedPreferences stand-in for JVM unit tests. */
    private class MemoryPrefs : SharedPreferences {
        private val map = ConcurrentHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = map
        override fun getString(key: String?, defValue: String?): String? =
            map[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            @Suppress("UNCHECKED_CAST")
            (map[key] as? MutableSet<String>) ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = map[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = map[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = map[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            map[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any?>()
            private var clearAll = false
            override fun putString(key: String?, value: String?): SharedPreferences.Editor {
                pending[key!!] = value; return this
            }
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor {
                pending[key!!] = values; return this
            }
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor {
                pending[key!!] = value; return this
            }
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor {
                pending[key!!] = value; return this
            }
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor {
                pending[key!!] = value; return this
            }
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor {
                pending[key!!] = value; return this
            }
            override fun remove(key: String?): SharedPreferences.Editor {
                pending[key!!] = REMOVED; return this
            }
            override fun clear(): SharedPreferences.Editor {
                clearAll = true; return this
            }
            override fun commit(): Boolean {
                apply(); return true
            }
            override fun apply() {
                if (clearAll) map.clear()
                pending.forEach { (k, v) ->
                    if (v === REMOVED) map.remove(k) else map[k] = v
                }
            }
        }
        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit

        companion object {
            private val REMOVED = Any()
        }
    }
}
