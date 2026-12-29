package app.alttextstudio.android.ui.screens

import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateOf
import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import app.alttextstudio.android.core.models.AltTextOptions
import app.alttextstudio.android.core.models.AltTextResult
import app.alttextstudio.android.core.models.LengthPreset
import app.alttextstudio.android.core.vision.NormalizedImage

/**
 * One activity's in-memory image/description draft. Configuration and tab changes
 * retain the same normalized image and edits; no photo bytes enter a saved-state
 * Bundle or persistent draft store. Closing the activity releases this state.
 * Generation jobs and upload confirmation remain scoped to the visible screen.
 */
class EditorDraftViewModel(application: Application) : AndroidViewModel(application) {
    // Keep only the last manual edit. Never attach it to a newly shared image automatically.
    private val recovery = application.getSharedPreferences("editor_recovery", Context.MODE_PRIVATE)
    val lastEdit = mutableStateOf(recovery.getString("text", "").orEmpty())

    fun rememberEdit(text: String) {
        lastEdit.value = text
        recovery.edit().putString("text", text.takeIf { it.isNotBlank() }).apply()
    }

    val thumbnail = mutableStateOf<Bitmap?>(null)
    val normalized = mutableStateOf<NormalizedImage?>(null)
    val sourceData = mutableStateOf<ByteArray?>(null)
    val altText = mutableStateOf("")
    val result = mutableStateOf<AltTextResult?>(null)
    val manualHistoryId = mutableStateOf<String?>(null)
    val selectedPlatform = mutableStateOf<LengthPreset?>(null)
    val errorMessage = mutableStateOf<String?>(null)
    val cameraError = mutableStateOf<String?>(null)
    val fallbackNote = mutableStateOf<String?>(null)
    val photoSaveMessage = mutableStateOf<String?>(null)
    var lastObservedOptions: AltTextOptions? = null
}
