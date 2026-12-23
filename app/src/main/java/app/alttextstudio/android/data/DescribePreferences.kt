package app.alttextstudio.android.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.alttextstudio.android.core.models.ImageTypeOverride
import app.alttextstudio.android.core.models.IncludeOCR
import app.alttextstudio.android.core.models.LengthPreset
import app.alttextstudio.android.core.models.Tone
import app.alttextstudio.android.core.models.LocalBackend
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore("describe_prefs")

class DescribePreferences(private val context: Context) {
    private val lengthKey = stringPreferencesKey("length_preset")
    private val toneKey = stringPreferencesKey("tone")
    private val ocrKey = stringPreferencesKey("include_ocr")
    private val imageTypeKey = stringPreferencesKey("image_type")
    private val localBackendKey = stringPreferencesKey("local_backend")

    data class Snapshot(
        val lengthPreset: LengthPreset = LengthPreset.DETAILED_WAI,
        val tone: Tone = Tone.NEUTRAL,
        val includeOCR: IncludeOCR = IncludeOCR.WHEN_MEANINGFUL,
        val imageTypeOverride: ImageTypeOverride = ImageTypeOverride.AUTO,
        val localBackend: LocalBackend = LocalBackend.MANUAL,
    )

    val flow: Flow<Snapshot> = context.dataStore.data.map { prefs ->
        Snapshot(
            lengthPreset = prefs[lengthKey]?.let { runCatching { LengthPreset.valueOf(it) }.getOrNull() }
                ?: LengthPreset.DETAILED_WAI,
            tone = prefs[toneKey]?.let { runCatching { Tone.valueOf(it) }.getOrNull() } ?: Tone.NEUTRAL,
            includeOCR = prefs[ocrKey]?.let { runCatching { IncludeOCR.valueOf(it) }.getOrNull() }
                ?: IncludeOCR.WHEN_MEANINGFUL,
            imageTypeOverride = prefs[imageTypeKey]?.let {
                runCatching { ImageTypeOverride.valueOf(it) }.getOrNull()
            } ?: ImageTypeOverride.AUTO,
            localBackend = prefs[localBackendKey]?.let { runCatching { LocalBackend.valueOf(it) }.getOrNull() }
                ?: LocalBackend.MANUAL,
        )
    }

    suspend fun setLength(preset: LengthPreset) {
        context.dataStore.edit { it[lengthKey] = preset.name }
    }

    suspend fun setLocalBackend(backend: LocalBackend) {
        context.dataStore.edit { it[localBackendKey] = backend.name }
    }

    suspend fun setTone(tone: Tone) {
        context.dataStore.edit { it[toneKey] = tone.name }
    }

    suspend fun setIncludeOCR(value: IncludeOCR) {
        context.dataStore.edit { it[ocrKey] = value.name }
    }

    suspend fun setImageType(value: ImageTypeOverride) {
        context.dataStore.edit { it[imageTypeKey] = value.name }
    }
}
