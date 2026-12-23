package app.alttextstudio.android.ui.components

import android.content.Intent
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.alttextstudio.android.AltTextApp
import app.alttextstudio.android.core.models.LocalBackend
import app.alttextstudio.android.core.pipeline.GemmaArtifact
import app.alttextstudio.android.core.pipeline.GemmaStage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Native, naturally wrapping controls; stage changes announce without reading every timer tick. */
@Composable
fun GemmaControls(app: AltTextApp, modifier: Modifier = Modifier, onUseEditor: (() -> Unit)? = null) {
    val state by app.gemma.state.collectAsState()
    val scope = rememberCoroutineScope()
    var confirmRemove by remember { mutableStateOf(false) }
    var confirmDownload by remember { mutableStateOf(false) }
    var elapsed by remember { mutableLongStateOf(0L) }
    LaunchedEffect(state.stage, state.startedAt) {
        while (state.busy) {
            elapsed = (SystemClock.elapsedRealtime() - state.startedAt) / 1000
            delay(1000)
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            app.gemma.importModel(uri)
        }
    }
    val heading = when (state.stage) {
        GemmaStage.CHECKING -> "Checking Gemma files"
        GemmaStage.MISSING -> "Gemma is not downloaded"
        GemmaStage.UNVERIFIED -> "Gemma file needs verification"
        GemmaStage.DOWNLOADING -> "Downloading Gemma"
        GemmaStage.IMPORTING -> "Importing Gemma"
        GemmaStage.VERIFYING -> "Checking the model file"
        GemmaStage.COLD -> "Gemma downloaded · not loaded"
        GemmaStage.PREPARING -> "Preparing Gemma"
        GemmaStage.READY -> "Gemma loaded · offline"
        GemmaStage.DESCRIBING -> "Writing with Gemma"
        GemmaStage.STOPPING -> "Stopping local work"
        GemmaStage.FAILED -> "Gemma needs attention"
    }
    Surface(modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Gemma 4 E2B", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(heading, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            Text("Photos stay on this phone. After the model is unloaded or the app restarts, the first description can take about a minute. Later descriptions were around 3–7 seconds on tested phones; timing varies with the image and phone.",
                style = MaterialTheme.typography.bodySmall)
            if (state.message.isNotBlank()) Text(state.message, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.busy) {
                if (state.stage in setOf(GemmaStage.DOWNLOADING, GemmaStage.IMPORTING)) {
                    LinearProgressIndicator(progress = { (state.bytes.toFloat() / GemmaArtifact.BYTES).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth())
                    Text("${state.bytes / 1_000_000} / 2,588 MB", style = MaterialTheme.typography.bodySmall)
                } else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text("${elapsed}s elapsed", style = MaterialTheme.typography.bodySmall)
                if (state.stage != GemmaStage.CHECKING && state.stage != GemmaStage.STOPPING) {
                    OutlinedButton(onClick = { app.gemma.cancel() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("Cancel local work")
                    }
                }
            } else {
                when {
                    state.stage == GemmaStage.UNVERIFIED -> OutlinedButton(onClick = app.gemma::verifyInstalledFile,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Verify existing model") }
                    !state.installed -> {
                        Button(onClick = { confirmDownload = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text("Download or resume · 2.59 GB")
                        }
                        OutlinedButton(onClick = { importer.launch(arrayOf("*/*")) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Import model file") }
                    }
                    state.stage == GemmaStage.READY -> OutlinedButton(onClick = app.gemma::unload,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Free model memory") }
                    else -> Button(onClick = {
                        scope.launch { app.preferences.setLocalBackend(LocalBackend.GEMMA); app.gemma.prepare() }
                    }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Prepare Gemma") }
                }
                // Offer removal only when a model file or partial download exists.
                if (state.hasFiles) TextButton(onClick = { confirmRemove = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Remove model files")
                }
            }
            if (onUseEditor != null) OutlinedButton(onClick = onUseEditor,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Write by hand") }
            Text("Freeing memory keeps the download. The app also releases model memory after two minutes in the background or when Android requests memory.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (confirmDownload) AlertDialog(onDismissRequest = { confirmDownload = false },
        title = { Text("Download Gemma?") },
        text = { Text("This downloads 2.59 GB from Hugging Face. Wi-Fi is recommended. No photos are sent. You can cancel and resume the download.") },
        confirmButton = { TextButton(onClick = { confirmDownload = false; app.gemma.download() }) { Text("Download") } },
        dismissButton = { TextButton(onClick = { confirmDownload = false }) { Text("Cancel") } })
    if (confirmRemove) AlertDialog(onDismissRequest = { confirmRemove = false },
        title = { Text("Remove Gemma model files?") },
        text = { Text("This removes the downloaded model and any partial download. Your photos and history stay here. You can download it again.") },
        confirmButton = { TextButton(onClick = { confirmRemove = false; app.gemma.remove() }) { Text("Remove model") } },
        dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Keep model") } })
}
