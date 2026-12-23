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

    fun describeWithDreamer(
        sourceData: ByteArray,
        mediaType: String? = null,
        options: AltTextOptions,
        dreamerClient: DreamerAltTextClient = DreamerAltTextClient(),
        dreamerBudget: DreamerGenerationBudget,
        /** Prefer passing the already-normalized image so the upload skips a second decode. */
        normalized: NormalizedImage? = null,
    ): AltTextResult {
        if (sourceData.isEmpty()) throw DreamerAltTextError.EmptyResponse
        if (options.imageTypeOverride == ImageTypeOverride.DECORATIVE) {
            throw DreamerAltTextError.EmptyResponse
        }
        return DreamerAltTextComposer(client = dreamerClient, budget = dreamerBudget).describe(
            imageData = sourceData,
            mediaType = mediaType ?: DreamerImageMediaType.detect(sourceData),
            options = options,
            normalized = normalized,
        )
    }
}
