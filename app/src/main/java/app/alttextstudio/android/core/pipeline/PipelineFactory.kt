package app.alttextstudio.android.core.pipeline

import app.alttextstudio.android.core.models.AltTextOptions
import app.alttextstudio.android.core.models.AltTextResult
import app.alttextstudio.android.core.models.ImageTypeOverride
import app.alttextstudio.android.core.vision.NormalizedImage

object PipelineFactory {
    /** A missing or failed model leaves the editor alone. Only an explicit request can upload. */
    suspend fun describe(
        image: NormalizedImage,
        options: AltTextOptions,
        deviceModel: DeviceModelRuntime?,
    ): AltTextResult? {
        if (deviceModel == null || options.imageTypeOverride == ImageTypeOverride.DECORATIVE) return null
        val output = runDeviceModelAttempt(deviceModel.timeoutMillis) {
            deviceModel.describe(image.bitmap, options)
        }?.takeIf { it.isNotBlank() } ?: return null
        return PostDecodeValidator.validate(
            AltTextResult(outputText = output, composerKind = deviceModel.composerKind),
            options,
        ).takeIf { it.outputText.isNotBlank() }
    }
}
