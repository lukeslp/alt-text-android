package app.alttextstudio.android.core.pipeline

import android.graphics.Bitmap
import app.alttextstudio.android.core.models.AltTextOptions
import app.alttextstudio.android.core.models.ComposerKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

interface DeviceModelRuntime {
    val composerKind: ComposerKind
    val timeoutMillis: Long
    suspend fun describe(image: Bitmap, options: AltTextOptions): String?
}

internal suspend fun <T> runDeviceModelAttempt(timeoutMillis: Long, attempt: suspend () -> T?): T? =
    try {
        withTimeoutOrNull(timeoutMillis) { attempt() }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

/** Builds the constrained instruction sent with the image to the local model. */
object DeviceModelPrompt {
    fun forOptions(options: AltTextOptions): String = buildString {
        append("Write accessible alt text for this image. ")
        append("Return only the alt text, with no title or explanation. ")
        append("Stay under ${options.lengthPreset.maxLength} characters. ")
        append("Do not start with 'image of', 'photo of', or similar. ")
        append(options.tone.systemPromptLine)
        append(' ')
        append(options.includeOCR.guidanceLine)
        if (options.imageTypeOverride != app.alttextstudio.android.core.models.ImageTypeOverride.AUTO) {
            append(" The user classified this image as ")
            append(options.imageTypeOverride.apiValue)
            append(": ")
            append(options.imageTypeOverride.hint)
        }
    }
}
