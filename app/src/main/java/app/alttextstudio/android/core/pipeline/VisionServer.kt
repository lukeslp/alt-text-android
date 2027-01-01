package app.alttextstudio.android.core.pipeline

import app.alttextstudio.android.core.models.AltTextOptions
import app.alttextstudio.android.core.models.AltTextResult
import app.alttextstudio.android.core.models.ComposerKind
import app.alttextstudio.android.core.models.ImageTypeOverride
import app.alttextstudio.android.core.vision.NormalizedImage
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URI
import java.util.Base64

/** One immutable destination and credential. Never include the key in a generated toString. */
class VisionServer private constructor(val endpoint: URI, val model: String, internal val token: String) {
    val loopback get() = endpoint.scheme == "http"
    val usesKey get() = token.isNotEmpty()

    companion object {
        fun create(address: String, model: String, key: String): VisionServer {
            val input = address.trim().trimEnd('/')
            val uri = runCatching { URI(input) }.getOrNull()
            require(uri != null && uri.host != null && uri.rawUserInfo == null &&
                uri.rawQuery == null && uri.rawFragment == null && uri.port in -1..65535 &&
                uri.port != 0 && uri.rawPath.matches(Regex("(/[A-Za-z0-9_./-]*)?")) &&
                uri.normalize() == uri && input.length <= 1024) {
                "Enter a server URL without credentials, a query or a fragment."
            }
            val local = uri.scheme == "http" && uri.host == "127.0.0.1" && uri.port > 0
            require(uri.scheme == "https" || local) {
                "Use HTTPS or http://127.0.0.1 with a port on this phone."
            }
            val token = key.trim()
            require(!local || token.isEmpty()) { "Use HTTPS to send an API key." }
            require(token.length <= 4096 && token.all { it in '!'..'~' }) { "Check the API key for spaces or line breaks." }
            val name = model.trim()
            require(name.length in 1..200 && name.all { it in '!'..'~' }) { "Enter the vision model ID from your server." }
            val url = when {
                uri.path.endsWith("/chat/completions") -> input
                uri.path.isEmpty() -> "$input/v1/chat/completions"
                else -> "$input/chat/completions"
            }
            return VisionServer(URI(url), name, token)
        }
    }
}

class VisionServerError(val explanation: String) : Exception(explanation)

internal object VisionClient {
    fun describe(server: VisionServer, image: NormalizedImage, options: AltTextOptions): AltTextResult {
        require(options.imageTypeOverride != ImageTypeOverride.DECORATIVE)
        val jpeg = PhotoUploadCodec.prepare(image).bytes
        val encoded = Base64.getEncoder().encodeToString(jpeg)
        val content = JSONArray()
            .put(JSONObject().put("type", "text").put("text", DeviceModelPrompt.forOptions(options)))
            .put(JSONObject().put("type", "image_url").put("image_url",
                JSONObject().put("url", "data:image/jpeg;base64,$encoded")))
        val message = JSONObject().put("role", "user").put("content", content)
        val body = JSONObject().put("model", server.model)
            .put("messages", JSONArray().put(message)).put("stream", false)
            .toString().toByteArray()
        val response = post(server, body)
        val text = runCatching {
            JSONObject(response).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").get("content") as? String
        }.getOrNull()
        val result = PostDecodeValidator.validate(
            AltTextResult(text.orEmpty(), confidence = null, composerKind = ComposerKind.SERVER), options,
        )
        if (result.outputText.isBlank()) throw VisionServerError("No description came back. Check that the model supports images.")
        return result
    }

    internal fun configure(server: VisionServer, connection: HttpURLConnection, length: Int) {
        require(connection.url.toExternalForm() == server.endpoint.toString())
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.connectTimeout = 15_000
        connection.readTimeout = 90_000
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setFixedLengthStreamingMode(length)
        connection.setRequestProperty("Content-Type", "application/json")
        if (server.usesKey) connection.setRequestProperty("Authorization", "Bearer ${server.token}")
    }

    private fun post(server: VisionServer, body: ByteArray): String {
        val url = server.endpoint.toURL()
        val connection = (if (server.loopback) url.openConnection(Proxy.NO_PROXY) else url.openConnection()) as HttpURLConnection
        try {
            configure(server, connection, body.size)
            connection.outputStream.use { it.write(body) }
            when (connection.responseCode) {
                in 200..299 -> Unit
                in 300..399 -> throw VisionServerError("The server redirected the request. Enter the final URL in Settings.")
                401, 403 -> throw VisionServerError("The server refused access. Check your API key.")
                429 -> throw VisionServerError("Your server is rate limited. Try again later.")
                else -> throw VisionServerError("Check the server address and vision model ID in Settings.")
            }
            // Never display, persist or log an error body, which could echo credentials.
            return connection.inputStream.use { input ->
                val buffer = ByteArray(8192)
                val output = ByteArrayOutputStream()
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    if (output.size() + n > 1_048_576) throw VisionServerError("The server response was too large.")
                    output.write(buffer, 0, n)
                }
                output.toString("UTF-8")
            }
        } finally {
            connection.disconnect()
        }
    }
}
