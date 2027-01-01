/*
 * File purpose: Presents Android defaults, privacy controls, standards guidance, and app information.
 * Primary components: SettingsScreen, option pickers, linked accessibility references.
 * Inputs/outputs: Reads and updates DataStore preferences; opens external standards links on explicit taps.
 */
package app.alttextstudio.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.alttextstudio.android.AltTextApp
import app.alttextstudio.android.BuildConfig
import app.alttextstudio.android.R
import app.alttextstudio.android.core.models.ImageTypeOverride
import app.alttextstudio.android.core.models.IncludeOCR
import app.alttextstudio.android.core.models.LengthPreset
import app.alttextstudio.android.core.models.Tone
import app.alttextstudio.android.core.models.LocalBackend
import app.alttextstudio.android.ui.components.GemmaControls
import app.alttextstudio.android.core.standards.WAIRules
import app.alttextstudio.android.data.DescribePreferences
import app.alttextstudio.android.ui.components.LengthPresetPicker
import app.alttextstudio.android.ui.components.ReferenceLink
import app.alttextstudio.android.ui.components.openLink
import kotlinx.coroutines.launch

internal const val PRIVACY_POLICY_URL = "https://github.com/lukeslp/alt-text-android#privacy"

internal fun appVersionLabel(versionName: String, versionCode: Int): String =
    "Version $versionName ($versionCode)"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    app: AltTextApp,
    modifier: Modifier = Modifier,
) {
    val prefs by app.preferences.flow.collectAsState(initial = DescribePreferences.Snapshot())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column {
            Text(
                stringResource(R.string.tab_settings),
                fontSize = 28.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                "Defaults, privacy, standards.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SettingsPanel(title = "Describe defaults") {
            LengthPresetPicker(
                selected = prefs.lengthPreset,
                onSelect = { scope.launch { app.preferences.setLength(it) } },
                initiallyExpanded = true,
            )
            Spacer(Modifier.height(8.dp))
            ChoiceGrid(
                title = "Tone",
                choices = Tone.entries.map { it.label to it },
                selected = prefs.tone,
                onSelect = { scope.launch { app.preferences.setTone(it) } },
            )
            ChoiceGrid(
                title = "Text in image",
                choices = IncludeOCR.entries.map { it.label to it },
                selected = prefs.includeOCR,
                onSelect = { scope.launch { app.preferences.setIncludeOCR(it) } },
            )
            ChoiceGrid(
                title = "Image type",
                choices = ImageTypeOverride.entries.map { it.label to it },
                selected = prefs.imageTypeOverride,
                onSelect = { scope.launch { app.preferences.setImageType(it) } },
            )
        }

        SettingsPanel(title = "Offline descriptions") {
            ChoiceGrid(title = "Local descriptions", choices = LocalBackend.entries.map { it.label to it },
                selected = prefs.localBackend,
                onSelect = { scope.launch { app.preferences.setLocalBackend(it) } })
            GemmaControls(app)
        }

        SettingsPanel(title = "My server") {
            ServerSettings(app.visionServer)
        }

        SettingsPanel(title = "Privacy") {
            Text(
                "Write your own alt text or ask Gemma for a draft. Both work offline. You can import the model from a file or download it from Hugging Face.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "My server sends a fresh JPEG and description instructions to your chosen address after you confirm. Your draft and History stay on this phone.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                "Check generated descriptions for mistakes. To report one, tap Report this description under a result, or the flag beside an entry in History.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            TextButton(
                onClick = {
                    openLink(context, PRIVACY_POLICY_URL)
                },
            ) {
                Text("Privacy policy")
            }

        }

        SettingsPanel(title = "Length & platform guidelines") {
            LengthPreset.allGuidelines.forEach { preset ->
                Column(Modifier.padding(vertical = 4.dp)) {
                    Text(
                        "${preset.groupLabel} · ${preset.chipLabel}",
                        fontWeight = if (preset == prefs.lengthPreset) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (preset == prefs.lengthPreset) {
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

        SettingsPanel(title = "Accessibility rules (WAI / WCAG)") {
            WAIRules.allRules.forEach { rule ->
                Column(Modifier.padding(vertical = 6.dp)) {
                    Text(rule.userMessage, fontWeight = FontWeight.SemiBold)
                    ReferenceLink(rule.citation.standard, rule.citation.url)
                }
            }
        }

        SettingsPanel(title = "About") {
            Text("Alt Text Intelligence", fontWeight = FontWeight.Bold)
            Text(
                appVersionLabel(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Luke Steuber",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "This app uses Jetpack Compose, Room and LiteRT-LM. Gemma 4 E2B is optional.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SettingsPanel(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() },
            )
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChoiceGrid(
    title: String,
    choices: List<Pair<String, T>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.forEach { (label, value) ->
                FilterChip(
                    selected = selected == value,
                    onClick = { onSelect(value) },
                    label = { Text(label) },
                )
            }
        }
    }
}
