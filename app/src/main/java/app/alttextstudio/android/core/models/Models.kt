/*
 * File purpose: Defines shared alt-text options, provenance, confidence, and pipeline result types.
 * Primary components: ComposerKind, AltTextOptions, AltTextResult, platform length presets.
 * Inputs/outputs: UI and pipelines exchange immutable generation settings and validated results.
 */
package app.alttextstudio.android.core.models

enum class Confidence {
    LOW, MEDIUM, HIGH;

    val label: String
        get() = when (this) {
            LOW -> "Low"
            MEDIUM -> "Medium"
            HIGH -> "High"
        }

    val rank: Int
        get() = when (this) {
            LOW -> 0
            MEDIUM -> 1
            HIGH -> 2
        }

    fun coerceAtMost(other: Confidence): Confidence =
        if (rank <= other.rank) this else other
}

enum class ComposerKind {
    MANUAL,
    GEMMA,
    REMOTE,
    SERVER;

    val label: String
        get() = when (this) {
            MANUAL -> "Written by hand"
            GEMMA -> "Gemma offline description"
            REMOTE -> "Cloud description"
            SERVER -> "Custom server description"
        }

    val chipLabel: String
        get() = when (this) {
            MANUAL -> "Manual"
            GEMMA -> "Gemma · offline"
            REMOTE -> "Cloud"
            SERVER -> "Server"
        }

    val isGeneratedProse: Boolean
        get() = this != MANUAL
}

enum class LocalBackend(val label: String) {
    MANUAL("Write by hand"), GEMMA("Gemma · offline")
}

enum class Tone {
    NEUTRAL, DESCRIPTIVE, LITERARY;

    val label: String
        get() = when (this) {
            NEUTRAL -> "Neutral"
            DESCRIPTIVE -> "Descriptive"
            LITERARY -> "Literary"
        }

    val systemPromptLine: String
        get() = when (this) {
            NEUTRAL -> "Plain, factual prose. No metaphor."
            DESCRIPTIVE -> "Concrete and detailed. Names colors, materials, spatial relationships."
            LITERARY -> "Evocative and concise. Permits one figurative move per description."
        }
}

enum class IncludeOCR {
    ALWAYS, WHEN_MEANINGFUL, NEVER;

    val label: String
        get() = when (this) {
            ALWAYS -> "Always"
            WHEN_MEANINGFUL -> "When meaningful"
            NEVER -> "Never"
        }

    val guidanceLine: String
        get() = when (this) {
            ALWAYS -> "If the image contains text, copy it verbatim into the alt."
            WHEN_MEANINGFUL -> "If the image contains text that carries meaning, copy it into the alt."
            NEVER -> "Do not copy any image text into the alt."
        }
}

enum class ImageTypeOverride {
    AUTO, DECORATIVE, FUNCTIONAL, INFORMATIVE, COMPLEX;

    val label: String
        get() = when (this) {
            AUTO -> "Auto"
            DECORATIVE -> "Decorative"
            FUNCTIONAL -> "Functional"
            INFORMATIVE -> "Informative"
            COMPLEX -> "Complex"
        }

    val hint: String
        get() = when (this) {
            AUTO -> "Choose based on the image."
            DECORATIVE -> "Force empty alt — image carries no information."
            FUNCTIONAL -> "Force action-verb framing — image is a button or link."
            INFORMATIVE -> "Force standard prose — image conveys content."
            COMPLEX -> "Force short alt + longer description — chart or infographic."
        }

    val apiValue: String
        get() = when (this) {
            AUTO -> "auto"
            DECORATIVE -> "decorative"
            FUNCTIONAL -> "functional"
            INFORMATIVE -> "informative"
            COMPLEX -> "complex"
        }
}

enum class LengthPreset {
    BRIEF_WAI,
    STANDARD_WAI,
    DETAILED_WAI,
    BLUESKY,
    MASTODON,
    X,
    LINKED_IN,
    INSTAGRAM_THREADS;

    val maxLength: Int
        get() = when (this) {
            BRIEF_WAI -> PlatformLimits.waiShort
            STANDARD_WAI -> PlatformLimits.waiStandard
            DETAILED_WAI -> PlatformLimits.waiDetailed
            BLUESKY -> PlatformLimits.bluesky
            MASTODON -> PlatformLimits.mastodon
            X -> PlatformLimits.x
            LINKED_IN -> PlatformLimits.linkedIn
            INSTAGRAM_THREADS -> PlatformLimits.instagramThreads
        }

    val label: String
        get() = when (this) {
            BRIEF_WAI -> "Brief"
            STANDARD_WAI -> "Standard"
            DETAILED_WAI -> "Detailed"
            BLUESKY -> "Bluesky"
            MASTODON -> "Mastodon"
            X -> "X"
            LINKED_IN -> "LinkedIn"
            INSTAGRAM_THREADS -> "Instagram / Threads"
        }

    /** Short chip label including the character ceiling. */
    val chipLabel: String get() = "$label ($maxLength)"

    /**
     * Source of the ceiling / guidance — shown in advanced pickers and
     * the post-generation standards report.
     */
    val sourceCitation: String
        get() = when (this) {
            BRIEF_WAI -> "W3C Technique G94: equivalent short text alternatives"
            STANDARD_WAI -> "WAI Tutorials: informative-image guidance"
            DETAILED_WAI -> "WAI Tutorials: complex-image short summary length"
            BLUESKY -> "Bluesky app: 2,000-character alt-text limit"
            MASTODON -> "Mastodon API: instance configuration"
            X -> "X Help: picture descriptions"
            LINKED_IN -> "LinkedIn Help: add alternative text to images"
            INSTAGRAM_THREADS -> "Instagram Help Center: verify current alt-text behavior"
        }

    /** Canonical source for this working budget or guidance. */
    val sourceUrl: String
        get() = when (this) {
            BRIEF_WAI -> "https://www.w3.org/WAI/WCAG22/Techniques/general/G94"
            STANDARD_WAI -> "https://www.w3.org/WAI/tutorials/images/informative/"
            DETAILED_WAI -> "https://www.w3.org/WAI/tutorials/images/complex/"
            BLUESKY -> "https://github.com/bluesky-social/social-app/blob/main/src/lib/constants.ts"
            MASTODON -> "https://docs.joinmastodon.org/methods/instance/"
            X -> "https://help.x.com/en/using-x/picture-descriptions"
            LINKED_IN -> "https://www.linkedin.com/help/linkedin/answer/a519856"
            INSTAGRAM_THREADS -> "https://help.instagram.com/"
        }

    /** Publishing behavior that may vary by implementation or service. */
    val platformQuirk: String?
        get() = when (this) {
            BLUESKY -> "The post composer counts 300 Unicode grapheme clusters; image alt has a separate 2,000-character app limit, while its schema does not define an alt-text metric. Trust the live counter."
            MASTODON -> "1,500 is a common default, not a network-wide guarantee. A Mastodon server can configure its media-description limit."
            X -> "X’s Help page is the reference, but its current limit and emoji metric were not independently verified. Check the live composer before publishing."
            LINKED_IN -> "LinkedIn’s public help describes alt text but does not state a feed-post maximum. Confirm in the composer."
            INSTAGRAM_THREADS -> "This is a conservative working budget, not a verified platform maximum. Instagram and Threads can differ by surface and release; confirm in the app."
            BRIEF_WAI, STANDARD_WAI, DETAILED_WAI -> null
        }

    val groupLabel: String
        get() = when (this) {
            BRIEF_WAI, STANDARD_WAI, DETAILED_WAI -> "WAI guidance"
            else -> "Platform working budget"
        }

    companion object {
        val platformCases = listOf(BLUESKY, MASTODON, X, LINKED_IN, INSTAGRAM_THREADS)
        val waiCases = listOf(BRIEF_WAI, STANDARD_WAI, DETAILED_WAI)
        /** Every standard and platform ceiling, WAI first then platforms. */
        val allGuidelines: List<LengthPreset> = waiCases + platformCases
    }
}

object PlatformLimits {
    const val bluesky = 2000
    const val mastodon = 1500
    const val x = 1000
    const val linkedIn = 120
    const val instagramThreads = 100
    const val waiShort = 150
    const val waiStandard = 600
    const val waiDetailed = 2000
}

data class AltTextOptions(
    val lengthPreset: LengthPreset = LengthPreset.DETAILED_WAI,
    val tone: Tone = Tone.NEUTRAL,
    val includeOCR: IncludeOCR = IncludeOCR.WHEN_MEANINGFUL,
    val imageTypeOverride: ImageTypeOverride = ImageTypeOverride.AUTO,
)

data class StandardsNote(
    val ruleId: String,
    val userMessage: String,
)

data class AltTextResult(
    val outputText: String,
    val longDescription: String? = null,
    val isLikelyDecorative: Boolean = false,
    val containsText: Boolean = false,
    val extractedText: String? = null,
    val detectedSubjects: List<String> = emptyList(),
    val confidence: Confidence? = Confidence.MEDIUM,
    val standardsNotes: List<StandardsNote> = emptyList(),
    val composerKind: ComposerKind,
)

sealed class PipelineError(message: String) : Exception(message) {
    data class ImageTooLarge(val bytes: Int) :
        PipelineError("Image is too large (${bytes / (1024 * 1024)} MB). Max is 50 MB.")

    data object ImageUnreadable : PipelineError("Could not read that image.")
    data object ComposerProducedEmpty : PipelineError("Composer produced empty alt text.")
    data class Unknown(val detail: String) : PipelineError(detail)
}
