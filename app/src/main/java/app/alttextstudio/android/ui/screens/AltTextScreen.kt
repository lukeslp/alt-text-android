/*
 * File purpose: Implements the primary Android image-to-alt-text Compose workflow.
 * Primary components: image intake, optional Gemma generation, explicit Dreamer consent, history saving.
 * Inputs/outputs: Accepts image bytes from picker, clipboard, and share intent; emits editable results and local history.
 */
package app.alttextstudio.android.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import app.alttextstudio.android.AltTextApp
import app.alttextstudio.android.R
import app.alttextstudio.android.core.models.AltTextOptions
import app.alttextstudio.android.core.models.AltTextResult
import app.alttextstudio.android.core.models.ComposerKind
import app.alttextstudio.android.core.models.ImageTypeOverride
import app.alttextstudio.android.core.models.LengthPreset
import app.alttextstudio.android.core.models.LocalBackend
import app.alttextstudio.android.core.pipeline.GemmaStage
import app.alttextstudio.android.ui.components.GemmaControls
import app.alttextstudio.android.core.models.PipelineError
import app.alttextstudio.android.core.pipeline.DreamerAltTextError
import app.alttextstudio.android.core.pipeline.DreamerGenerationBudget
import app.alttextstudio.android.core.pipeline.DreamerImageMediaType
import app.alttextstudio.android.core.pipeline.PipelineFactory
import app.alttextstudio.android.core.vision.ImageNormalizer
import app.alttextstudio.android.core.vision.NormalizedImage
import app.alttextstudio.android.data.DescribePreferences
import app.alttextstudio.android.data.HistoryEntity
import app.alttextstudio.android.ui.components.LengthPresetPicker
import app.alttextstudio.android.ui.components.ReportDescriptionDialog
import app.alttextstudio.android.ui.components.StandardsReportCard
import app.alttextstudio.android.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID

private enum class GenerationSource { CLOUD, ON_DEVICE }

internal enum class ResultActionLayout { GRID, STACKED }

internal fun resultActionLayout(availableWidthDp: Float, fontScale: Float): ResultActionLayout =
    if (availableWidthDp < 320f || fontScale >= 1.3f) {
        ResultActionLayout.STACKED
    } else {
        ResultActionLayout.GRID
    }

@Composable
fun AltTextScreen(
    app: AltTextApp,
    pendingSharedImage: ByteArray?,
    onSharedImageConsumed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val cameraCaptureFailedMessage = stringResource(R.string.camera_capture_failed)
    val cameraUnavailableMessage = stringResource(R.string.camera_unavailable)
    val photoSaveFailedMessage = stringResource(R.string.photo_save_failed)
    val photoSavedMessage = stringResource(R.string.photo_saved)
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val loadedPrefs by app.preferences.flow.collectAsState(initial = null)
    val prefs = loadedPrefs ?: DescribePreferences.Snapshot()
    val gemmaState by app.gemma.state.collectAsState()
    val budget = app.dreamerBudget

    val draft: EditorDraftViewModel = viewModel()
    var thumbnail by draft.thumbnail
    var normalized by draft.normalized
    var sourceData by draft.sourceData
    var altText by draft.altText
    var result by draft.result
    var isGenerating by remember { mutableStateOf(false) }
    var errorMessage by draft.errorMessage
    var cameraError by draft.cameraError
    var activeGeneration by remember { mutableStateOf<Job?>(null) }
    var fallbackNote by draft.fallbackNote
    var saving by remember { mutableStateOf(false) }
    var justCopied by remember { mutableStateOf(false) }
    var selectedPlatform by draft.selectedPlatform
    var dreamerRemaining by remember { mutableIntStateOf(budget.remaining()) }
    var generationSource by remember { mutableStateOf(GenerationSource.ON_DEVICE) }
    var progressStage by remember { mutableIntStateOf(0) }
    var cloudImage by remember { mutableStateOf<NormalizedImage?>(null) }
    var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    var photoSaveMessage by draft.photoSaveMessage
    var showReport by rememberSaveable { mutableStateOf(false) }
    var resultCardTop by remember { mutableIntStateOf(0) }
    val resultScrollMarginPx = with(LocalDensity.current) { 12.dp.roundToPx() }

    fun currentOptions(): AltTextOptions = AltTextOptions(
        lengthPreset = selectedPlatform ?: prefs.lengthPreset,
        tone = prefs.tone,
        includeOCR = prefs.includeOCR,
        imageTypeOverride = prefs.imageTypeOverride,
    )

    fun shouldAttemptCloud(): Boolean =
        dreamerRemaining > 0 && prefs.imageTypeOverride != ImageTypeOverride.DECORATIVE

    suspend fun generateOnDevice() {
        val norm = normalized ?: return
        val launchToken = System.identityHashCode(norm)
        if (isGenerating) return
        activeGeneration = currentCoroutineContext().job
        generationSource = GenerationSource.ON_DEVICE
        isGenerating = true
        errorMessage = null
        fallbackNote = null
        try {
            val options = currentOptions()
            val described = withContext(Dispatchers.Default) {
                PipelineFactory.describe(norm, options, app.localRuntime(prefs.localBackend))
            }
            if (System.identityHashCode(normalized) != launchToken) return
            if (described == null) {
                fallbackNote = "Gemma couldn’t finish. You can edit the text here or try again."
                return
            }
            result = described
            altText = described.outputText
            saveHistory(app, described, options, norm.bitmap)
        } catch (cancelled: CancellationException) {
            fallbackNote = "Local description canceled. No new upload was started."
            throw cancelled
        } catch (e: PipelineError) {
            if (System.identityHashCode(normalized) != launchToken) return
            errorMessage = e.message
        } catch (e: Exception) {
            if (System.identityHashCode(normalized) != launchToken) return
            errorMessage = e.message ?: "Something went wrong."
        } finally {
            dreamerRemaining = budget.remaining()
            isGenerating = false
            activeGeneration = null
        }
    }

    suspend fun runCloudDescribe() {
        // Snapshot at launch so a mid-flight Replace can't pair this response
        // with a different image's thumbnail / identity.
        val bytes = sourceData ?: return
        val launchNorm = normalized ?: return
        val launchBitmap = launchNorm.bitmap
        val launchToken = System.identityHashCode(launchNorm)
        if (isGenerating) return
        activeGeneration = currentCoroutineContext().job
        generationSource = GenerationSource.CLOUD
        isGenerating = true
        errorMessage = null
        fallbackNote = null
        try {
            val options = currentOptions()
            val described = withContext(Dispatchers.IO) {
                PipelineFactory.describeWithDreamer(
                    sourceData = bytes,
                    options = options,
                    dreamerBudget = budget,
                    // The upload is a JPEG encoded from these upright pixels,
                    // so no photo metadata leaves the phone.
                    normalized = launchNorm,
                )
            }
            // Drop stale completions if the user replaced the image mid-request.
            if (System.identityHashCode(normalized) != launchToken) return
            result = described
            altText = described.outputText
            saveHistory(app, described, options, launchBitmap)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            if (System.identityHashCode(normalized) != launchToken) return
            val reason = when (e) {
                is DreamerAltTextError -> e.userMessage
                is IOException -> "Cloud describe could not reach the server. Check your connection."
                else -> "Cloud describe could not finish."
            }
            isGenerating = false
            activeGeneration = null
            fallbackNote = "$reason You can keep editing here."
        } finally {
            dreamerRemaining = budget.remaining()
            isGenerating = false
            activeGeneration = null
        }
    }

    fun beginDescribeForLoadedImage() {
        scope.launch {
            if (normalized == null) return@launch
            generateOnDevice()
        }
    }

    fun requestCloudDescribe() {
        if (!shouldAttemptCloud()) {
            errorMessage = "You’ve used today’s cloud descriptions. You can still write here."
            return
        }
        // Every upload begins with an explicit action, even when the user has
        // previously granted consent. A local failure never reaches here.
        cloudImage = normalized
    }

    fun ingestBytes(bytes: ByteArray) {
        scope.launch {
            errorMessage = null
            cameraError = null
            photoSaveMessage = null
            fallbackNote = null
            cloudImage = null
            try {
                val norm = withContext(Dispatchers.Default) {
                    ImageNormalizer.normalize(bytes)
                }
                altText = ""
                result = null
                normalized = norm
                sourceData = bytes
                thumbnail = norm.bitmap
                if (prefs.localBackend == LocalBackend.GEMMA && gemmaState.installed &&
                    prefs.imageTypeOverride != ImageTypeOverride.DECORATIVE) beginDescribeForLoadedImage()
            } catch (e: PipelineError) {
                errorMessage = e.message
            } catch (e: Exception) {
                errorMessage = e.message ?: "Something went wrong."
            }
        }
    }

    fun clearPendingCameraFile() {
        pendingCameraPath?.let { path -> runCatching { File(path).delete() } }
        pendingCameraPath = null
        pendingCameraUri = null
    }

    val camera = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { captured: Boolean ->
        val uri = pendingCameraUri?.let(Uri::parse)
        val captureFile = pendingCameraPath?.let(::File)
        // Transfer ownership before suspending; a later capture owns a different file.
        pendingCameraPath = null
        pendingCameraUri = null
        if (!captured || uri == null || captureFile == null) {
            captureFile?.delete()
            if (captured) cameraError = cameraCaptureFailedMessage
            return@rememberLauncherForActivityResult
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val bytes = readCapturedPhoto(captureFile) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    }.getOrNull()
                }
            }
            if (bytes == null || bytes.isEmpty()) {
                cameraError = cameraCaptureFailedMessage
            } else {
                ingestBytes(bytes)
            }
        }
    }

    fun takePhoto() {
        errorMessage = null
        cameraError = null
        photoSaveMessage = null
        clearPendingCameraFile()
        runCatching {
            val directory = File(context.cacheDir, "camera").apply { mkdirs() }
            val file = File.createTempFile("alt-text-", ".jpg", directory)
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            pendingCameraPath = file.absolutePath
            pendingCameraUri = uri.toString()
            camera.launch(uri)
        }.onFailure {
            clearPendingCameraFile()
            cameraError = cameraUnavailableMessage
        }
    }

    val savePhoto = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/*"),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bytes = sourceData
        if (bytes == null) {
            errorMessage = photoSaveFailedMessage
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri, "w")?.use { output ->
                        output.write(bytes)
                    } ?: error("Unable to open the selected destination.")
                }.isSuccess
            }
            if (saved) {
                errorMessage = null
                photoSaveMessage = photoSavedMessage
            } else {
                photoSaveMessage = null
                errorMessage = photoSaveFailedMessage
            }
        }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }.getOrNull()
            }
            if (bytes == null) {
                errorMessage = "That photo could not be opened. Choose another one."
                return@launch
            }
            ingestBytes(bytes)
        }
    }

    LaunchedEffect(pendingSharedImage) {
        val bytes = pendingSharedImage ?: return@LaunchedEffect
        onSharedImageConsumed()
        ingestBytes(bytes)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        app.gemma.refresh()
    }

    // Re-compose when platform ceiling or defaults change while an image is loaded.
    LaunchedEffect(
        loadedPrefs,
        prefs.lengthPreset,
        prefs.tone,
        prefs.includeOCR,
        prefs.imageTypeOverride,
        selectedPlatform,
    ) {
        // Ignore the loading placeholder and unchanged preferences after a
        // recreation; neither may overwrite a retained, user-edited draft.
        if (loadedPrefs == null) return@LaunchedEffect
        val options = currentOptions()
        val previousOptions = draft.lastObservedOptions
        draft.lastObservedOptions = options
        if (previousOptions == null || previousOptions == options) return@LaunchedEffect
        if (normalized != null && !isGenerating) {
            fallbackNote = "Your new settings apply to the next description. Your draft is unchanged."
        }
    }

    LaunchedEffect(isGenerating, generationSource) {
        if (!isGenerating) {
            progressStage = 0
            return@LaunchedEffect
        }
        progressStage = 0
        delay(1_500)
        if (!isGenerating) return@LaunchedEffect
        progressStage = 1
        delay(4_000)
        if (!isGenerating) return@LaunchedEffect
        progressStage = 2
    }

    LaunchedEffect(isGenerating, normalized, result) {
        if (normalized == null) return@LaunchedEffect
        delay(100)
        // While working, show the progress line at the bottom. Once a result
        // is in, bring the description itself into view; scrolling to the very
        // bottom pushed the alt text off the top on shorter screens.
        val target = if (!isGenerating) {
            (resultCardTop - resultScrollMarginPx).coerceIn(0, scrollState.maxValue)
        } else {
            scrollState.maxValue
        }
        scrollState.animateScrollTo(target)
    }

    val progressLines = when (generationSource) {
        GenerationSource.CLOUD -> listOf(
            "Sending for analysis…",
            "Writing the description…",
            "Still working — the cloud service can take a few seconds…",
        )
        GenerationSource.ON_DEVICE -> listOf(
            "Looking at your image…",
            "Writing the on-device description…",
            "Starting the local model can take longer on the first try. You can cancel below.",
        )
    }

    if (cloudImage != null && cloudImage === normalized) {
        AlertDialog(
            onDismissRequest = { cloudImage = null },
            title = {
                Text(
                    if (dreamerRemaining > 0) {
                        "Cloud describe ($dreamerRemaining left today)"
                    } else {
                        "Cloud describe"
                    },
                )
            },
            text = {
                Text(
                    "Send this photo to Dreamer at api.dr.eamer.dev? A new description will replace your draft. " +
                        "You get ${DreamerGenerationBudget.DAILY_LIMIT} free cloud descriptions per day. " +
                        "Cancel to keep editing offline.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val confirmed = cloudImage
                        cloudImage = null
                        scope.launch {
                            if (confirmed === normalized) runCloudDescribe()
                        }
                    },
                    enabled = dreamerRemaining > 0 && !isGenerating,
                ) {
                    Text("Use cloud ($dreamerRemaining left)")
                }
            },
            dismissButton = {
                TextButton(onClick = { cloudImage = null }) { Text("Cancel") }
            },
        )
    }

    val reported = result
    if (showReport && reported != null) {
        ReportDescriptionDialog(
            // Report what the engine wrote, not the person's later edits.
            description = reported.outputText,
            engineLabel = reported.composerKind.label,
            onDismiss = { showReport = false },
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val lastEdit by draft.lastEdit
        var reviewing by remember { mutableStateOf(false) }
        if (lastEdit.isNotBlank() && lastEdit != altText) {
            OutlinedButton(onClick = { reviewing = true }) { Text("Review last draft") }
            if (reviewing) {
                AlertDialog(
                    onDismissRequest = { reviewing = false },
                    title = { Text("Last draft") },
                    text = {
                        Column {
                            Text("Only the text was kept on this device. Your next edit replaces it.")
                            OutlinedTextField(
                                value = lastEdit,
                                onValueChange = {},
                                readOnly = true,
                                maxLines = 6,
                                label = { Text("Previous description") },
                            )
                        }
                    },
                    confirmButton = {
                        if (normalized != null && !isGenerating) {
                            TextButton(onClick = {
                                altText = lastEdit
                                justCopied = false
                                reviewing = false
                            }) { Text("Use for this photo") }
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            draft.rememberEdit("")
                            reviewing = false
                        }) { Text("Discard") }
                        TextButton(onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("alt text", lastEdit))
                            reviewing = false
                        }) { Text("Copy draft") }
                        TextButton(onClick = { reviewing = false }) { Text("Close") }
                    },
                )
            }
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.app_name),
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(R.string.tagline),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Surface(
                color = MaterialTheme.colorScheme.onBackground,
                shape = RoundedCornerShape(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                        .semantics {
                            contentDescription = "$dreamerRemaining cloud descriptions remaining today"
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        Icons.Outlined.Cloud,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.background,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "$dreamerRemaining",
                        color = MaterialTheme.colorScheme.background,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                val thumb = thumbnail
                if (thumb != null) {
                    Box {
                        Image(
                            bitmap = thumb.asImageBitmap(),
                            contentDescription = "Selected photo",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(360.dp)
                                .clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Fit,
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.72f),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(10.dp),
                        ) {
                            Text(
                                text = sourceData?.let { DreamerImageMediaType.detect(it) } ?: "image",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                color = MaterialTheme.colorScheme.background,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(360.dp)
                            .border(
                                width = 1.5.dp,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(8.dp),
                            )
                            // The large area says "Choose a photo", so a tap on it opens the
                            // picker. Screen readers get the one named button below instead of
                            // hearing the same control twice.
                            .clearAndSetSemantics { }
                            .clickable(enabled = !isGenerating) {
                                picker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Outlined.AddPhotoAlternate,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                stringResource(R.string.choose_photo),
                                fontWeight = FontWeight.Black,
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Text(
                                stringResource(R.string.or_paste),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                Column(Modifier.padding(top = 12.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (thumbnail != null) {
                            OutlinedButton(
                                onClick = {
                                    picker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                                enabled = !isGenerating,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(R.string.replace))
                            }
                        } else {
                            Button(
                                onClick = {
                                    picker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.onBackground,
                                    contentColor = MaterialTheme.colorScheme.background,
                                ),
                                enabled = !isGenerating,
                                modifier = Modifier.heightIn(min = 48.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            ) {
                                Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null)
                                Spacer(Modifier.size(8.dp))
                                Text(stringResource(R.string.choose_photo))
                            }
                        }
                        OutlinedButton(
                            onClick = ::takePhoto,
                            enabled = !isGenerating,
                            modifier = Modifier.heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        ) {
                            Icon(Icons.Outlined.PhotoCamera, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.take_photo))
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val uri = clip.primaryClip?.getItemAt(0)?.uri
                                if (uri != null) {
                                    scope.launch {
                                        // A clipboard grant can expire; that must not crash the app.
                                        val bytes = withContext(Dispatchers.IO) {
                                            runCatching {
                                                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                            }.getOrNull()
                                        }
                                        if (bytes != null) ingestBytes(bytes)
                                        else errorMessage = "The clipboard image could not be read. Copy it again, then Paste."
                                    }
                                } else {
                                    errorMessage = "No image on the clipboard. Copy a photo first, then Paste."
                                }
                            },
                            enabled = !isGenerating,
                            modifier = Modifier.heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        ) {
                            Icon(Icons.Outlined.ContentPaste, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.paste))
                        }
                        OutlinedButton(
                            onClick = {
                                photoSaveMessage = null
                                val extension = when (sourceData?.let(DreamerImageMediaType::detect)) {
                                    "image/png" -> "png"
                                    "image/gif" -> "gif"
                                    "image/webp" -> "webp"
                                    "image/heic" -> "heic"
                                    "image/avif" -> "avif"
                                    else -> "jpg"
                                }
                                savePhoto.launch(
                                    "alt-text-photo-${System.currentTimeMillis()}.$extension",
                                )
                            },
                            enabled = sourceData != null && !isGenerating,
                            modifier = Modifier.heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.save_photo))
                        }
                    }

                    cameraError?.let { message ->
                        Text(
                            message,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 8.dp).semantics {
                                liveRegion = LiveRegionMode.Polite
                            },
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    Text(
                        when {
                            prefs.imageTypeOverride == ImageTypeOverride.DECORATIVE ->
                                "For a decorative image, leave the alt text empty."
                            prefs.localBackend == LocalBackend.GEMMA && gemmaState.installed ->
                                "Gemma drafts alt text on this phone. Check the details before you share it."
                            else ->
                                "Write your own alt text or set up Gemma for offline drafts. Dreamer asks before sending each photo."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            LengthPresetPicker(
                selected = selectedPlatform ?: prefs.lengthPreset,
                onSelect = { selectedPlatform = it },
                modifier = Modifier.padding(14.dp),
            )
        }

        if (prefs.localBackend == LocalBackend.GEMMA) GemmaControls(app, onUseEditor = {
            if (isGenerating && generationSource == GenerationSource.ON_DEVICE) {
                activeGeneration?.cancel()
                app.gemma.cancel()
            }
            scope.launch { app.preferences.setLocalBackend(LocalBackend.MANUAL) }
        })

        if (prefs.localBackend != LocalBackend.GEMMA) OutlinedButton(
            onClick = { scope.launch { app.preferences.setLocalBackend(LocalBackend.GEMMA) } },
            enabled = !isGenerating, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text("Set up Gemma offline descriptions") }

        errorMessage?.let { msg ->
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    msg,
                    modifier = Modifier.padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }

        photoSaveMessage?.let { msg ->
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    msg,
                    modifier = Modifier.padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }

        if (isGenerating) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    Spacer(Modifier.size(12.dp))
                    // Announce each stage once so a screen reader user knows work is under way.
                    Text(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, text = if (generationSource == GenerationSource.ON_DEVICE && prefs.localBackend == LocalBackend.GEMMA) {
                        when (gemmaState.stage) {
                            GemmaStage.PREPARING -> "Preparing Gemma. The first description can take about a minute."
                            GemmaStage.STOPPING -> "Stopping Gemma. No new upload has started."
                            GemmaStage.DESCRIBING -> "Writing with Gemma on this phone…"
                            else -> "Completing the local description…"
                        }
                    } else progressLines[progressStage.coerceIn(0, progressLines.lastIndex)])
                }
                if (generationSource == GenerationSource.ON_DEVICE) {
                    OutlinedButton(onClick = { activeGeneration?.cancel(); if (prefs.localBackend == LocalBackend.GEMMA) app.gemma.cancel() }) { Text("Cancel local description") }
                }
            }
        } else if (altText.isNotEmpty() || normalized != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { resultCardTop = it.positionInParent().y.toInt() },
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Keep the full frame in view while writing, including the edges.
                    thumbnail?.let { photo ->
                        Image(
                            bitmap = photo.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().height(180.dp),
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val kind = result?.composerKind
                        val chipColor = when (kind) {
                            ComposerKind.REMOTE -> Palette.Sage
                            ComposerKind.GEMMA -> MaterialTheme.colorScheme.primary
                            else -> Palette.HeuristicLight
                        }
                        Surface(
                            color = chipColor.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(
                                kind?.chipLabel ?: "Write by hand",
                                // Speaks once when a description arrives and says which engine wrote it.
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp).semantics {
                                    liveRegion = LiveRegionMode.Polite
                                    contentDescription = kind?.let { if (it == ComposerKind.MANUAL) it.label else "Description ready. ${it.label}." } ?: "Write by hand"
                                },
                                // The tint names the engine; the label itself stays ink
                                // on tint so it is readable (the tints alone are about 2:1).
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        result?.takeIf { it.composerKind.isGeneratedProse }?.confidence?.let {
                            Text(
                                "Confidence: ${it.label}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val activePreset = selectedPlatform ?: prefs.lengthPreset
                        val cap = activePreset.maxLength
                        Text(
                            "${altText.length}/$cap · ${activePreset.label}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (altText.length > cap) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }

                    if (result?.composerKind == ComposerKind.REMOTE) {
                        Text("Check names, spelling and accents against the photo before sharing.")
                    }
                    OutlinedTextField(
                        value = altText,
                        onValueChange = {
                            altText = it
                            draft.rememberEdit(it)
                            justCopied = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        maxLines = 10,
                        label = { Text("Alt text") },
                    )

                    fallbackNote?.let { note ->
                        Text(
                            note,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    result?.longDescription?.let { long ->
                        Text(
                            "Longer description",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(long, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    ResultActions(
                        justCopied = justCopied,
                        copyEnabled = altText.isNotEmpty(),
                        shareEnabled = altText.isNotEmpty(),
                        againEnabled = prefs.localBackend == LocalBackend.GEMMA && gemmaState.installed &&
                            !gemmaState.busy && normalized != null && !isGenerating &&
                            prefs.imageTypeOverride != ImageTypeOverride.DECORATIVE,
                        cloudEnabled = sourceData != null && shouldAttemptCloud() && !isGenerating,
                        onCopy = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("alt text", altText))
                            justCopied = true
                            scope.launch {
                                delay(1800)
                                justCopied = false
                            }
                        },
                        onShare = {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, altText)
                            }
                            context.startActivity(Intent.createChooser(send, "Share alt text"))
                        },
                        onAgain = { beginDescribeForLoadedImage() },
                        onCloud = ::requestCloudDescribe,
                    )

                    OutlinedButton(
                        enabled = !saving && altText.isNotBlank() && altText != result?.outputText,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        onClick = {
                            val image = normalized ?: return@OutlinedButton
                            val entry = AltTextResult(outputText = altText, composerKind = ComposerKind.MANUAL)
                            saving = true
                            scope.launch {
                                try {
                                    saveHistory(app, entry, currentOptions(), image.bitmap)
                                    if (normalized === image && altText == entry.outputText) {
                                        draft.rememberEdit("")
                                        result = entry
                                        fallbackNote = "Saved to History."
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    errorMessage = "Couldn’t save to History. Your text is still here."
                                } finally {
                                    saving = false
                                }
                            }
                        },
                    ) { Text("Save to History") }

                    if (result?.composerKind?.isGeneratedProse == true) {
                        TextButton(
                            onClick = { showReport = true },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Outlined.Flag, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text("Report this description")
                        }
                    }
                }
            }

            StandardsReportCard(
                lengthPreset = selectedPlatform ?: prefs.lengthPreset,
                notes = result?.standardsNotes.orEmpty(),
                charCount = altText.length,
            )
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
internal fun ResultActions(
    justCopied: Boolean,
    copyEnabled: Boolean,
    shareEnabled: Boolean,
    againEnabled: Boolean,
    cloudEnabled: Boolean,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onAgain: () -> Unit,
    onCloud: () -> Unit,
) {
    val fontScale = LocalDensity.current.fontScale

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        when (resultActionLayout(maxWidth.value, fontScale)) {
            ResultActionLayout.GRID -> Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CopyAction(
                        justCopied = justCopied,
                        enabled = copyEnabled,
                        onClick = onCopy,
                        modifier = Modifier.weight(1f),
                    )
                    ShareAction(
                        enabled = shareEnabled,
                        onClick = onShare,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onAgain,
                        enabled = againEnabled,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Text("Use Gemma")
                    }
                    OutlinedButton(
                        onClick = onCloud,
                        enabled = cloudEnabled,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Text("Use cloud")
                    }
                }
            }

            ResultActionLayout.STACKED -> Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CopyAction(
                    justCopied = justCopied,
                    enabled = copyEnabled,
                    onClick = onCopy,
                    modifier = Modifier.fillMaxWidth(),
                )
                ShareAction(
                    enabled = shareEnabled,
                    onClick = onShare,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = onAgain,
                    enabled = againEnabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text("Use Gemma")
                }
                OutlinedButton(
                    onClick = onCloud,
                    enabled = cloudEnabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text("Use cloud")
                }
            }
        }
    }
}

@Composable
private fun CopyAction(
    justCopied: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.onBackground,
            contentColor = MaterialTheme.colorScheme.background,
        ),
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Icon(Icons.Outlined.ContentCopy, contentDescription = null)
        Spacer(Modifier.size(8.dp))
        Text(
            if (justCopied) stringResource(R.string.copied)
            else stringResource(R.string.copy),
        )
    }
}

@Composable
private fun ShareAction(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Icon(Icons.Outlined.Share, contentDescription = null)
        Spacer(Modifier.size(8.dp))
        Text(stringResource(R.string.share))
    }
}

private suspend fun saveHistory(
    app: AltTextApp,
    result: AltTextResult,
    options: AltTextOptions,
    bitmap: Bitmap,
) {
    val thumbBytes = withContext(Dispatchers.Default) {
        val scaled = if (bitmap.width > 320 || bitmap.height > 320) {
            val scale = 320f / maxOf(bitmap.width, bitmap.height)
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            bitmap
        }
        ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 80, out)
            out.toByteArray()
        }
    }
    val subjectsJson = result.detectedSubjects.joinToString(
        prefix = "[",
        postfix = "]",
        separator = ",",
    ) { "\"${it.replace("\"", "\\\"")}\"" }
    app.database.historyDao().insert(
        HistoryEntity(
            id = UUID.randomUUID().toString(),
            createdAt = System.currentTimeMillis(),
            describeText = result.outputText,
            longDescription = result.longDescription,
            isLikelyDecorative = result.isLikelyDecorative,
            detectedSubjectsJson = subjectsJson,
            composerKind = result.composerKind.name,
            lengthPreset = options.lengthPreset.name,
            confidence = result.confidence.name,
            thumbnailJpeg = thumbBytes,
        ),
    )
}
