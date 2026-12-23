package app.alttextstudio.android.core.standards

import app.alttextstudio.android.core.models.LengthPreset
import app.alttextstudio.android.core.models.StandardsNote

/**
 * Rule library for the heuristic composer and Standards notes UI.
 * Paraphrased guidance only — full WCAG/WAI normative text is not reproduced.
 */
object WAIRules {
    enum class Id(val key: String) {
        DECORATIVE("decorative"),
        FUNCTIONAL("functional"),
        INFORMATIVE("informative"),
        COMPLEX("complex"),
        TEXT_IN_IMAGE("textInImage"),
        NO_IMAGE_OF_PREFIX("noImageOfPrefix"),
        NO_NAMED_IDENTIFICATION("noNamedIdentification"),
        NO_PROTECTED_ATTRIBUTE_INFER("noProtectedAttributeInfer"),
        LENGTH_CEILING("lengthCeiling"),
        REDUNDANCY_AVOIDANCE("redundancyAvoidance"),
    }

    data class Rule(
        val id: Id,
        val summary: String,
        val userMessage: String,
        val citation: Citation,
    )

    data class Citation(val standard: String, val url: String)

    private val waiDecorative = Citation(
        "W3C WAI: Decorative Images",
        "https://www.w3.org/WAI/tutorials/images/decorative/",
    )
    private val waiFunctional = Citation(
        "W3C WAI: Functional Images",
        "https://www.w3.org/WAI/tutorials/images/functional/",
    )
    private val waiInformative = Citation(
        "W3C WAI: Informative Images",
        "https://www.w3.org/WAI/tutorials/images/informative/",
    )
    private val waiComplex = Citation(
        "W3C WAI: Complex Images",
        "https://www.w3.org/WAI/tutorials/images/complex/",
    )
    private val waiTextImages = Citation(
        "W3C WAI: Images of Text",
        "https://www.w3.org/WAI/tutorials/images/textual/",
    )
    private val waiImagesTutorial = Citation(
        "W3C WAI Tutorials: Images",
        "https://www.w3.org/WAI/tutorials/images/",
    )
    private val wcag22_111 = Citation(
        "WCAG 2.2 SC 1.1.1 Non-text Content",
        "https://www.w3.org/TR/WCAG22/#non-text-content",
    )
    private val wcag22Understanding111 = Citation(
        "W3C Understanding SC 1.1.1",
        "https://www.w3.org/WAI/WCAG22/Understanding/non-text-content.html",
    )
    private val waiDecisionTree = Citation(
        "W3C WAI: An alt Decision Tree",
        "https://www.w3.org/WAI/tutorials/images/decision-tree/",
    )
    private val waiG94 = Citation(
        "W3C Technique G94: equivalent short text alternatives",
        "https://www.w3.org/WAI/WCAG22/Techniques/general/G94",
    )
    private val unicodeEmoji = Citation(
        "Unicode UTS #51: Emoji",
        "https://unicode.org/reports/tr51/",
    )
    private val govUKImages = Citation(
        "GOV.UK Design System: Images",
        "https://design-system.service.gov.uk/styles/images/",
    )
    private val bbcImageAlternatives = Citation(
        "BBC Accessibility: Image alternatives",
        "https://www.bbc.co.uk/accessibility/forproducts/guides/html/image-alternatives/",
    )

    /** Linked from the standards report; these complement WAI with the
     * normative WCAG requirement, an implementation technique, and Unicode's
     * user-perceived character model. */
    val referenceLibrary: List<Citation> = listOf(
        wcag22_111,
        wcag22Understanding111,
        waiDecisionTree,
        waiG94,
        unicodeEmoji,
        govUKImages,
        bbcImageAlternatives,
    )

    val allRules: List<Rule> = listOf(
        Rule(
            Id.DECORATIVE,
            "If the image carries no information beyond visual decoration, expose it with an empty alt and let assistive tech skip it.",
            "Looks decorative. Consider an empty alt so screen readers skip it.",
            waiDecorative,
        ),
        Rule(
            Id.FUNCTIONAL,
            "If the image acts as a control or link, describe the action it triggers, not its appearance.",
            "If this image is a button or link, describe what it does.",
            waiFunctional,
        ),
        Rule(
            Id.INFORMATIVE,
            "If the image conveys information, communicate the equivalent meaning concisely.",
            "Convey the information the image carries, not its visual style.",
            waiInformative,
        ),
        Rule(
            Id.COMPLEX,
            "Charts, diagrams, and infographics need a short alt plus a longer description placed nearby.",
            "Complex image. Add a short alt plus a longer description nearby.",
            waiComplex,
        ),
        Rule(
            Id.TEXT_IN_IMAGE,
            "Words rendered as pixels should appear verbatim in the alt so they remain readable and searchable.",
            "Includes text — copy it into the alt.",
            waiTextImages,
        ),
        Rule(
            Id.NO_IMAGE_OF_PREFIX,
            "Skip prefixes like \"image of\" or \"photo of\" — the user already knows it is an image.",
            "Skip \"image of …\" and similar prefixes.",
            waiImagesTutorial,
        ),
        Rule(
            Id.NO_NAMED_IDENTIFICATION,
            "Do not name individuals unless the post itself names them and consent is implied.",
            "Don't name people unless the post does and consent is clear.",
            waiImagesTutorial,
        ),
        Rule(
            Id.NO_PROTECTED_ATTRIBUTE_INFER,
            "Do not infer race, religion, gender, age, sexuality, or disability from appearance alone.",
            "Don't infer race, gender, or other attributes from appearance.",
            waiImagesTutorial,
        ),
        Rule(
            Id.LENGTH_CEILING,
            "Keep the alt within the platform ceiling, leaving room for context.",
            "Stay within the platform limit, leaving room for context.",
            waiImagesTutorial,
        ),
        Rule(
            Id.REDUNDANCY_AVOIDANCE,
            "Do not repeat information already in the surrounding caption or body text.",
            "Don't repeat what the caption already says.",
            wcag22_111,
        ),
    )

    fun rule(id: Id): Rule = allRules.first { it.id == id }

    fun userMessage(id: Id): String = rule(id).userMessage

    fun maxLength(preset: LengthPreset): Int = preset.maxLength

    fun note(id: Id): StandardsNote = StandardsNote(id.key, userMessage(id))
}
