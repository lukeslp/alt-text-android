package app.alttextstudio.android.core.pipeline

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import app.alttextstudio.android.core.models.AltTextOptions
import app.alttextstudio.android.core.models.ComposerKind
import com.google.ai.edge.litertlm.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.delay
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

enum class GemmaStage { CHECKING, MISSING, UNVERIFIED, DOWNLOADING, IMPORTING, VERIFYING, COLD, PREPARING, READY, DESCRIBING, STOPPING, FAILED }

data class GemmaStatus(
    val stage: GemmaStage,
    val message: String = "",
    val bytes: Long = 0,
    val startedAt: Long = SystemClock.elapsedRealtime(),
    val installed: Boolean = false,
    /** True when a model file, partial download or receipt exists, so there is something to remove. */
    val hasFiles: Boolean = false,
) {
    val busy: Boolean get() = stage in setOf(GemmaStage.CHECKING, GemmaStage.DOWNLOADING,
        GemmaStage.IMPORTING, GemmaStage.VERIFYING, GemmaStage.PREPARING, GemmaStage.DESCRIBING, GemmaStage.STOPPING)
}

/** One native owner per app process. UI cancellation never closes an active native handle. */
class GemmaRuntime(private val context: Context) : DeviceModelRuntime {
    override val composerKind = ComposerKind.GEMMA
    override val timeoutMillis = 240_000L
    private val store = GemmaModelStore(context.noBackupFilesDir)
    private val worker = Executors.newSingleThreadExecutor()
    private val interrupter = Executors.newSingleThreadExecutor()
    private val occupied = AtomicBoolean(false)
    private val cancelled = AtomicBoolean(false)
    private val releaseRequested = AtomicBoolean(false)
    private val sessionLock = Any()
    private val operationId = AtomicLong()
    private var engine: Engine? = null // worker thread only
    private var conversation: Conversation? = null // guarded by sessionLock
    @Volatile private var connection: HttpURLConnection? = null
    private val mutableState = MutableStateFlow(GemmaStatus(GemmaStage.CHECKING))
    val state = mutableState.asStateFlow()

    init { refresh() }

    private fun status(stage: GemmaStage, message: String = "", bytes: Long = 0) {
        val next = GemmaStatus(stage, message, bytes, installed = store.isInstalled(), hasFiles = store.hasFiles())
        mutableState.value = if (cancelled.get() && next.busy) next.copy(stage = GemmaStage.STOPPING,
            message = "Your request is canceled. Waiting for native work to stop before releasing memory.") else next
    }

    private fun claim(): Long? = synchronized(sessionLock) {
        if (!occupied.compareAndSet(false, true)) null
        else { cancelled.set(false); operationId.incrementAndGet() }
    }

    private fun finish(failure: String? = null) = synchronized(sessionLock) {
        status(if (failure == null) restingStatus() else GemmaStage.FAILED, failure.orEmpty())
        occupied.set(false)
    }

    private fun restingStatus() = when {
        engine != null -> GemmaStage.READY
        store.isInstalled() -> GemmaStage.COLD
        store.model.exists() -> GemmaStage.UNVERIFIED
        else -> GemmaStage.MISSING
    }

    fun refresh() {
        if (claim() == null) return
        worker.execute {
            finish()
        }
    }

    private fun checkCancelled() {
        if (cancelled.get()) throw CancellationException("Local operation cancelled")
    }

    fun cancel() = cancel(operationId.get())

    private fun cancel(id: Long) {
        synchronized(sessionLock) {
            if (!occupied.get() || operationId.get() != id) return
            cancelled.set(true)
            mutableState.value = mutableState.value.copy(stage = GemmaStage.STOPPING,
                message = "Your request is canceled. Waiting for native work to stop before releasing memory.")
        }
        interrupter.execute {
            val transfer = connection
            if (operationId.get() == id) transfer?.disconnect()
            synchronized(sessionLock) {
                if (operationId.get() == id) runCatching { conversation?.cancelProcess() }
            }
        }
    }

    /** Stops accepting work immediately; actual native release is serialized by the worker. */
    fun unload() {
        releaseRequested.set(true)
        worker.execute {
            closeEngine()
            releaseRequested.set(false)
            if (!occupied.get()) status(restingStatus())
        }
    }

    private fun closeEngine() {
        engine?.close()
        engine = null
    }

    private fun command(action: () -> Unit) {
        if (claim() == null) return
        worker.execute {
            var failure: String? = null
            try { action() }
            catch (_: CancellationException) { closeEngine() }
            catch (error: Exception) {
                closeEngine()
                if (!cancelled.get()) failure = when {
                    error is GemmaModelStore.WrongModel -> error.message
                    error.message?.contains("checksum", true) == true -> "The model checksum did not match. Remove model files, then download or import again."
                    error.message?.contains("storage", true) == true -> "Not enough free storage. Free about 2.9 GB for the model and retry."
                    else -> "Gemma could not complete this step. Check the connection, storage and model file, then retry. You can still write by hand."
                }
            }
            finally {
                connection?.disconnect(); connection = null
                if (releaseRequested.getAndSet(false)) closeEngine()
                finish(failure)
            }
        }
    }

    fun verifyInstalledFile() = command {
        status(GemmaStage.VERIFYING)
        store.verifyExisting(::checkCancelled)
    }

    fun importModel(uri: Uri) = command {
        closeEngine()
        store.cleanInterruptedImport()
        check(context.noBackupFilesDir.usableSpace >= GemmaArtifact.BYTES + 256L * 1024 * 1024) { "Not enough storage" }
        status(GemmaStage.IMPORTING)
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                store.importModel(input, ::checkCancelled, { status(GemmaStage.VERIFYING) }) { bytes ->
                    mutableState.value = mutableState.value.copy(bytes = bytes)
                }
            } ?: error("Model file unavailable")
        } finally {
            runCatching { context.contentResolver.releasePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
    }

    fun download() = command {
        closeEngine()
        store.cleanInterruptedImport()
        if (store.isInstalled()) return@command
        store.partial.parentFile!!.mkdirs()
        var offset = store.partial.takeIf { it.isFile }?.length() ?: 0L
        if (offset > GemmaArtifact.BYTES) { check(store.partial.delete()); offset = 0 }
        check(context.noBackupFilesDir.usableSpace >= GemmaArtifact.BYTES - offset + 256L * 1024 * 1024) { "Not enough storage" }
        if (offset < GemmaArtifact.BYTES) {
            status(GemmaStage.DOWNLOADING, bytes = offset)
            var url = URL(GemmaArtifact.URL)
            var response: HttpURLConnection? = null
            for (redirect in 0..6) {
                checkCancelled()
                check(url.protocol == "https" && (url.host == "huggingface.co" ||
                    url.host.endsWith(".huggingface.co") || url.host.endsWith(".hf.co")))
                val candidate = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000; readTimeout = 30_000
                    instanceFollowRedirects = false
                    setRequestProperty("Accept-Encoding", "identity")
                    if (offset > 0) setRequestProperty("Range", "bytes=$offset-")
                }
                connection = candidate
                val code = candidate.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val location = candidate.getHeaderField("Location") ?: error("Missing redirect")
                    candidate.disconnect()
                    url = URL(url, location)
                } else { response = candidate; break }
            }
            val responseConnection = response ?: error("Too many redirects")
            try {
                when (responseConnection.responseCode) {
                    200 -> offset = 0L
                    206 -> check(responseConnection.getHeaderField("Content-Range") ==
                        "bytes $offset-${GemmaArtifact.BYTES - 1}/${GemmaArtifact.BYTES}")
                    else -> error("Model download unavailable")
                }
                responseConnection.inputStream.buffered().use { input ->
                    java.io.FileOutputStream(store.partial, offset > 0).buffered().use { output ->
                        val buffer = ByteArray(1024 * 1024)
                        var total = offset
                        while (true) {
                            checkCancelled()
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            check(total <= GemmaArtifact.BYTES)
                            output.write(buffer, 0, count)
                            mutableState.value = mutableState.value.copy(bytes = total)
                        }
                    }
                }
            } finally { responseConnection.disconnect(); connection = null }
        }
        status(GemmaStage.VERIFYING)
        store.activate(::checkCancelled)
    }

    fun remove() = command { closeEngine(); store.remove() }

    fun prepare() = command { initialize(); checkCancelled() }

    private fun initialize() {
        check(store.isInstalled()) { "Install and verify Gemma first" }
        if (engine != null) return
        status(GemmaStage.PREPARING)
        val pending = Engine(EngineConfig(
            modelPath = store.model.absolutePath,
            backend = Backend.GPU(), visionBackend = Backend.GPU(),
            maxNumTokens = 2048, maxNumImages = 1,
            cacheDir = File(context.cacheDir, "gemma-${GemmaArtifact.REVISION}").apply { mkdirs() }.absolutePath,
        ))
        try { pending.initialize(); engine = pending }
        catch (error: Throwable) { pending.close(); throw error }
    }

    override suspend fun describe(image: Bitmap, options: AltTextOptions): String? {
        // An explicit Prepare may overlap photo acquisition; reuse its engine once ready.
        if (state.value.stage == GemmaStage.PREPARING) {
            while (occupied.get() && !cancelled.get()) delay(100)
        }
        return suspendCancellableCoroutine { continuation ->
            val id = claim()
            if (id == null) { continuation.resume(null); return@suspendCancellableCoroutine }
            continuation.invokeOnCancellation { cancel(id) }
            worker.execute {
                var output: String? = null
                var failure: String? = null
                try {
                    checkCancelled()
                    initialize()
                    checkCancelled()
                    status(GemmaStage.DESCRIBING)
                    val bytes = ByteArrayOutputStream().use {
                        check(image.compress(Bitmap.CompressFormat.JPEG, 90, it))
                        it.toByteArray()
                    }
                    val session = synchronized(sessionLock) {
                        engine!!.createConversation(ConversationConfig(
                            samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
                        )).also { conversation = it }
                    }
                    try {
                        checkCancelled()
                        output = session.sendMessage(Contents.of(Content.ImageBytes(bytes),
                            Content.Text(DeviceModelPrompt.forOptions(options))))
                            .contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }.trim()
                        checkCancelled()
                    } finally {
                        synchronized(sessionLock) { conversation = null; session.close() }
                    }
                } catch (_: CancellationException) { output = null; closeEngine() }
                catch (_: Exception) {
                    output = null; closeEngine()
                    failure = "Gemma could not describe this image. Try again or write by hand."
                } finally {
                    val wasCancelled = cancelled.get()
                    if (releaseRequested.getAndSet(false) || wasCancelled) closeEngine()
                    if (wasCancelled) continuation.cancel(CancellationException("Local operation cancelled"))
                    finish(failure)
                    if (continuation.isActive) continuation.resume(output?.takeIf { it.isNotBlank() })
                }
            }
        }
    }
}
