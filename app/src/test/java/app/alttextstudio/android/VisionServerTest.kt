package app.alttextstudio.android

import app.alttextstudio.android.core.pipeline.ImageMediaType
import app.alttextstudio.android.core.pipeline.VisionServer
import app.alttextstudio.android.core.pipeline.VisionClient
import java.net.HttpURLConnection
import org.junit.Assert.*
import org.junit.Test

class VisionServerTest {
    @Test
    fun mediaTypeDetectsJpegPng() {
        assertEquals("image/jpeg", ImageMediaType.detect(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())))
        assertEquals(
            "image/png",
            ImageMediaType.detect(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)),
        )
    }

    @Test
    fun mediaTypeDetectsHeicBrand() {
        // Minimal ftyp/heic header (not a valid image; type sniff only).
        val heic = ByteArray(12)
        // size placeholder
        "ftyp".toByteArray().copyInto(heic, 4)
        "heic".toByteArray().copyInto(heic, 8)
        assertEquals("image/heic", ImageMediaType.detect(heic))
    }

    private fun connect(url: String, key: String = "", model: String = "org/vision:8b") =
        VisionServer.create(url, model, key)

    @Test fun addsChatPathOnce() {
        val expected = "https://example.org/v1/chat/completions"
        for (url in listOf("https://example.org", "https://example.org/v1/", expected)) {
            assertEquals(expected, connect(url).endpoint.toString())
        }
    }

    @Test fun customBaseAndModelArePreserved() {
        val target = connect("https://example.org:8080/api/v1")
        assertEquals("/api/v1/chat/completions", target.endpoint.path)
        assertEquals("org/vision:8b", target.model)
        assertEquals(8080, target.endpoint.port)
    }

    @Test fun onlyLiteralLoopbackAllowsHttp() {
        assertTrue(connect("http://127.0.0.1:11434/v1").loopback)
        for (url in listOf("http://example.org", "http://127.0.0.1.example.org:80", "http://localhost:80",
            "http://127.0.0.1", "http://192.168.1.1:80", "http://127.0.0.1:0")) {
            assertThrows(IllegalArgumentException::class.java) { connect(url) }
        }
    }

    @Test fun neverUsesKeyOverCleartext() {
        assertThrows(IllegalArgumentException::class.java) { connect("http://127.0.0.1:11434", "example") }
    }

    @Test fun rejectsAmbiguousEndpoints() {
        for (url in listOf("", "not a URL", "file:///tmp/local", "https://token@example.org",
            "https://example.org?key=x", "https://example.org#secret", "https://example.org:65536",
            "https://example.org/a/../b", "https://example.org/%2F", "https://example.org\\@other.org")) {
            assertThrows(IllegalArgumentException::class.java) { connect(url) }
        }
    }

    @Test fun rejectsLineBreaksAndWhitespaceInKeys() {
        for (key in listOf("key\nvalue", "key value", "key\rvalue")) {
            assertThrows(IllegalArgumentException::class.java) { connect("https://example.org", key) }
        }
    }

    @Test fun credentialsNotInDisplayOrUrl() {
        val target = connect("https://example.org", "test-only-value")
        assertTrue(target.usesKey)
        assertFalse(target.toString().contains("test-only-value"))
        assertFalse(target.endpoint.toString().contains("test-only-value"))
    }

    @Test fun modelRequired() {
        assertThrows(IllegalArgumentException::class.java) { connect("https://example.org", model = "  ") }
    }

    @Test fun bearerKeyOnlyGoesToTheConfiguredEndpoint() {
        fun stub(server: VisionServer) = object : HttpURLConnection(server.endpoint.toURL()) {
            override fun disconnect() = Unit
            override fun connect() = Unit
            override fun usingProxy() = false
        }
        val target = connect("https://example.org", "test-only-value")
        val request = stub(target)
        VisionClient.configure(target, request, 10)
        assertEquals("Bearer test-only-value", request.getRequestProperty("Authorization"))
        assertFalse(request.instanceFollowRedirects)
        val other = stub(connect("https://other.example.org"))
        assertThrows(IllegalArgumentException::class.java) { VisionClient.configure(target, other, 10) }
        assertNull(other.getRequestProperty("Authorization"))
    }
}
