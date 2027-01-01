package app.alttextstudio.android

import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import app.alttextstudio.android.core.models.AltTextOptions
import app.alttextstudio.android.core.models.ComposerKind
import app.alttextstudio.android.core.pipeline.VisionClient
import app.alttextstudio.android.core.pipeline.VisionServer
import app.alttextstudio.android.core.pipeline.VisionServerError
import app.alttextstudio.android.core.vision.ImageNormalizer
import app.alttextstudio.android.data.VisionServerStore
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

class VisionClientTest {
    @Test fun encryptedRecordSurvivesReopenAndCanBeRemoved() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = VisionServerStore(context)
        val old = store.load()
        try {
            store.save(VisionServer.create("https://example.org", "test-vision", "fixture-only-token"))
            val bytes = File(context.noBackupFilesDir, "vision-server").readBytes()
            assertFalse(String(bytes).contains("fixture-only-token"))
            val restored = VisionServerStore(context).load()!!
            assertTrue(restored.token == "fixture-only-token")
            assertEquals("example.org", restored.endpoint.host)
            store.save(VisionServer.create("http://127.0.0.1:8080", "test-local", ""))
            assertFalse(store.load()!!.usesKey)
            store.forget()
            assertNull(store.load())
        } finally {
            if (old != null) store.save(old) else store.forget()
        }
    }

    private fun exchange(status: String, body: String, expectError: Boolean = false) {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { socket ->
            socket.soTimeout = 5000
            val uri = "http://127.0.0.1:${socket.localPort}"
            val reply = FutureTask {
                socket.accept().use { client ->
                    client.soTimeout = 5000
                    val reader = client.getInputStream().bufferedReader()
                    val headers = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                    val length = headers.single { it.startsWith("Content-Length:", true) }.substringAfter(':').trim().toInt()
                    val request = CharArray(length)
                    var offset = 0
                    while (offset < length) {
                        val n = reader.read(request, offset, length - offset)
                        check(n > 0)
                        offset += n
                    }
                    val response = "HTTP/1.1 $status\r\nLocation: $uri/other\r\nConnection: close\r\nContent-Length: ${body.toByteArray().size}\r\n\r\n$body"
                    client.getOutputStream().write(response.toByteArray())
                    headers to String(request)
                }
            }
            Thread(reply).start()
            val photo = ImageNormalizer.normalize(Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888))
            val server = VisionServer.create(uri, "vision", "")
            try {
                val result = VisionClient.describe(server, photo, AltTextOptions())
                assertFalse(expectError)
                assertEquals("Café 🖼", result.outputText)
                assertEquals(ComposerKind.SERVER, result.composerKind)
                assertNull(result.confidence)
            } catch (e: VisionServerError) {
                if (!expectError) throw e
                assertFalse(e.explanation.contains("private error"))
            }
            val (headers, data) = reply.get(6, TimeUnit.SECONDS)
            assertTrue(headers.first().startsWith("POST /v1/chat/completions "))
            assertFalse(headers.any { it.startsWith("Authorization:", true) || it.startsWith("X-Device-Id:", true) })
            val json = JSONObject(data)
            assertEquals("vision", json.getString("model"))
            val parts = json.getJSONArray("messages").getJSONObject(0).getJSONArray("content")
            assertTrue(parts.getJSONObject(0).getString("text").contains("alt text"))
            assertTrue(parts.getJSONObject(1).getJSONObject("image_url").getString("url").startsWith("data:image/jpeg;base64,/9j/"))
        }
    }

    @Test fun usesLocalVisionServerAndDecodesUnicode() =
        exchange("200 OK", """{"choices":[{"message":{"content":"Caf\u00e9 \uD83D\uDDBC"}}]}""")
    @Test fun refusesRedirect() = exchange("307 Temporary Redirect", "private error", true)
    @Test fun doesNotExposeProviderErrors() = exchange("401 Unauthorized", "private error", true)
    @Test fun emptyResultIsNotADraft() = exchange("200 OK", """{"choices":[]}""", true)
}
