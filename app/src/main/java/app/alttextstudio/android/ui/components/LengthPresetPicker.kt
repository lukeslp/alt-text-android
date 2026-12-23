package app.alttextstudio.android.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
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

/**
 * Length / platform ceiling picker.
 *
 * Primary row: WAI Brief / Standard / Detailed.
 * Advanced (expandable): every platform ceiling plus citations for each
 * guideline so users can match Bluesky, Mastodon, X, LinkedIn, Insta/Threads.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LengthPresetPicker(
    selected: LengthPreset,
    onSelect: (LengthPreset) -> Unit,
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = false,
    showSelectedCitation: Boolean = true,
) {
    var advancedOpen by remember { mutableStateOf(initiallyExpanded) }
    val advancedSelected = selected in LengthPreset.platformCases

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            "Character limit",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Pick a length or choose the site where you’ll post.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))

        Text(
            "Suggested lengths",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            LengthPreset.waiCases.forEach { preset ->
                FilterChip(
                    selected = selected == preset,
                    onClick = { onSelect(preset) },
                    label = { Text(preset.chipLabel) },
                )
            }
        }

        TextButton(onClick = { advancedOpen = !advancedOpen }) {
            Text(
                if (advancedOpen) "Hide platforms"
                else if (advancedSelected) "Platform (${selected.label})"
                else "Choose a platform",
            )
        }

        AnimatedVisibility(visible = advancedOpen || advancedSelected) {
            Column {
                Text(
                    "Platform limits",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    LengthPreset.platformCases.forEach { preset ->
                        FilterChip(
                            selected = selected == preset,
                            onClick = { onSelect(preset) },
                            label = { Text(preset.chipLabel) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                // Full list with citations for every guideline.
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "All limits",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        LengthPreset.allGuidelines.forEach { preset ->
                            val active = selected == preset
                            Column {
                                Text(
                                    "${preset.groupLabel} · ${preset.chipLabel}",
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
                    }
                }
            }
        }

        if (showSelectedCitation) {
            Spacer(Modifier.height(6.dp))
            Text(
                "${selected.chipLabel} · ${selected.sourceCitation}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
