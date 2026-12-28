package app.alttextstudio.android.core.pipeline

import app.alttextstudio.android.core.models.AltTextOptions
import app.alttextstudio.android.core.models.AltTextResult
import app.alttextstudio.android.core.models.Confidence
import app.alttextstudio.android.core.standards.WAIRules

/**
 * Post-decode firewall — strip prefixes, enforce platform ceilings, scrub identity.
 */
object PostDecodeValidator {
    private val prefixRegex = Regex(
        """^\s*(?:an?\s+)?(?:image|photo(?:graph)?|picture|graphic|illustration|drawing|diagram|chart)\s+(?:of|showing|depicting|featuring|with)\s+""",
        RegexOption.IGNORE_CASE,
    )

    private val extractedTextNullVariants = setOf(
        "", "(none)", "none", "n/a", "na", "null", "no text",
        "no text visible", "no readable text", "no text detected",
        "no text in image", "not applicable", "not available",
    )

    private val alwaysScrub = listOf(
        "Asian", "asian", "Hispanic", "hispanic", "Latina", "Latino", "latina", "latino",
        "Middle Eastern", "middle eastern",
        "Indigenous", "indigenous", "Native American",
        "African American", "African-American",
        "Christian", "christian", "Muslim", "muslim", "Jewish", "jewish", "Hindu", "hindu",
        "Buddhist", "buddhist",
        "gay", "lesbian", "queer", "trans", "transgender", "cisgender",
    )

    fun validate(
        raw: AltTextResult,
        options: AltTextOptions,
    ): AltTextResult {
        var alt = raw.outputText
        val notes = raw.standardsNotes.toMutableList()
        var confidence = raw.confidence

        val stripped = prefixRegex.replace(alt, "")
        if (stripped != alt) {
            alt = stripped
            if (notes.none { it.ruleId == WAIRules.Id.NO_IMAGE_OF_PREFIX.key }) {
                notes += WAIRules.note(WAIRules.Id.NO_IMAGE_OF_PREFIX)
            }
        }

        val cap = WAIRules.maxLength(options.lengthPreset)
        if (alt.length > cap) {
            alt = truncateAtBoundary(alt, cap)
            if (notes.none { it.ruleId == WAIRules.Id.LENGTH_CEILING.key }) {
                notes += WAIRules.note(WAIRules.Id.LENGTH_CEILING)
            }
        }

        val (scrubbed, scrubbedAttribute) = scrubIdentityInferences(alt)
        if (scrubbedAttribute) {
            alt = scrubbed
            if (notes.none { it.ruleId == WAIRules.Id.NO_PROTECTED_ATTRIBUTE_INFER.key }) {
                notes += WAIRules.note(WAIRules.Id.NO_PROTECTED_ATTRIBUTE_INFER)
            }
            confidence = confidence?.coerceAtMost(Confidence.LOW)
        }

        alt = alt.trim()
        if (alt.isNotEmpty() && alt.first().isLowerCase()) {
            alt = alt.replaceFirstChar { it.uppercase() }
        }

        val normalizedExtracted = normalizeExtractedText(raw.extractedText)

        if (!raw.isLikelyDecorative && alt.isNotEmpty() && alt.length < 30) {
            confidence = confidence?.coerceAtMost(Confidence.LOW)
        }

        return AltTextResult(
            outputText = alt,
            longDescription = raw.longDescription,
            isLikelyDecorative = raw.isLikelyDecorative,
            containsText = raw.containsText && normalizedExtracted != null,
            extractedText = normalizedExtracted,
            detectedSubjects = raw.detectedSubjects,
            confidence = confidence,
            standardsNotes = notes,
            composerKind = raw.composerKind,
        )
    }

    private fun truncateAtBoundary(text: String, cap: Int): String {
        if (text.length <= cap) return text
        val head = text.take(cap)
        val lastSentence = head.indexOfLast { it in ".!?" }
        if (lastSentence >= cap / 2) return head.take(lastSentence + 1)
        val lastSpace = head.lastIndexOf(' ')
        if (lastSpace > 0) {
            return head.take(lastSpace).trimEnd { it.isWhitespace() || it in ",;:" } + "…"
        }
        return head
    }

    private fun normalizeExtractedText(raw: String?): String? {
        if (raw == null) return null
        val trimmed = raw.trim().lowercase()
        if (trimmed in extractedTextNullVariants) return null
        val stripped = trimmed.trim { it in ".,;:!?\"'" }
        if (stripped.length < 2) return null
        return raw.trim()
    }

    private fun scrubIdentityInferences(
        alt: String,
    ): Pair<String, Boolean> {
        var scrubbed = alt
        var hit = false
        for (word in alwaysScrub) {
            val pattern = Regex("\\b${Regex.escape(word)}\\b")
            if (pattern.containsMatchIn(scrubbed)) {
                scrubbed = pattern.replace(scrubbed, "")
                hit = true
            }
        }
        // Without a face detector, check the words next to person nouns directly.
        val personNouns = "(?:man|woman|boy|girl|child|people|person|men|women|kids?|teens?|teenagers?|adults?)"
        val identity = Regex("""(?i)\b(?:white|black|brown|caucasian)\s+(?=$personNouns\b)""")
        if (identity.containsMatchIn(scrubbed)) {
            scrubbed = identity.replace(scrubbed, "")
            hit = true
        }
        if (hit) {
            scrubbed = scrubbed
                .replace(Regex(" {2,}"), " ")
                .replace(" ,", ",")
                .replace(" .", ".")
                .trim()
        }
        return scrubbed to hit
    }
}
