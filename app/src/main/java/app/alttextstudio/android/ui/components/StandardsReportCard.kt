package app.alttextstudio.android.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.alttextstudio.android.core.models.LengthPreset
import app.alttextstudio.android.core.models.StandardsNote
import app.alttextstudio.android.core.standards.WAIRules

/**
 * Post-generation standards report: active length/platform ceiling with
 * citation, composer rule notes, linked standards, and platform publishing
 * quirks. Inputs come from the shared standards model; outputs are browser
 * links and accessible text.
 */
@Composable
fun StandardsReportCard(
    lengthPreset: LengthPreset,
    notes: List<StandardsNote>,
    charCount: Int,
    modifier: Modifier = Modifier,
) {
    var showAllGuidelines by remember { mutableStateOf(false) }
    val overCeiling = charCount > lengthPreset.maxLength

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "Standards report",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            // Active ceiling
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "Length / platform",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "${lengthPreset.groupLabel}: ${lengthPreset.chipLabel}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    lengthPreset.sourceCitation,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    if (overCeiling) {
                        "You’re ${charCount - lengthPreset.maxLength} characters over the limit."
                    } else {
                        "$charCount of ${lengthPreset.maxLength} characters."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (overCeiling) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            // Composer-cited accessibility rules
            if (notes.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Why this output",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    notes.forEach { note ->
                        val rule = WAIRules.allRules.firstOrNull { it.id.key == note.ruleId }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "• ${note.userMessage}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            if (rule != null) {
                                ReferenceLink(rule.citation.standard, rule.citation.url, modifier = Modifier.padding(start = 12.dp))
                            }
                        }
                    }
                }
            }

            TextButton(onClick = { showAllGuidelines = !showAllGuidelines }) {
                Text(
                    if (showAllGuidelines) "Hide all length guidelines"
                    else "Show all length & platform guidelines",
                )
            }

            AnimatedVisibility(visible = showAllGuidelines) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Writing guidelines",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    LengthPreset.waiCases.forEach { preset ->
                        GuidelineRow(preset, active = preset == lengthPreset)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Platform limits",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    LengthPreset.platformCases.forEach { preset ->
                        GuidelineRow(preset, active = preset == lengthPreset)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Standards & publishing notes",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    WAIRules.referenceLibrary.forEach { citation ->
                        ReferenceLink(citation.standard, citation.url)
                    }
                    Text(
                        "Character counters are destination-specific. Unicode treats an emoji sequence as one user-perceived character, but a service may use a different implementation; always trust its live counter.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun GuidelineRow(preset: LengthPreset, active: Boolean) {
    Column(Modifier.padding(vertical = 2.dp)) {
        Text(
            preset.chipLabel + if (active) "  · active" else "",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = if (active) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        )
        ReferenceLink(preset.sourceCitation, preset.sourceUrl)
        preset.platformQuirk?.let { quirk ->
            Text(
                quirk,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
