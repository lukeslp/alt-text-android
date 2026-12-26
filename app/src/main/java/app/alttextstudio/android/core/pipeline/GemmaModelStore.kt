package app.alttextstudio.android.core.pipeline

import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/** Pinned data, never downloaded executable code. All files are app-private. */
object GemmaArtifact {
    const val NAME = "gemma-4-E2B-it.litertlm"
    const val BYTES = 2_588_147_712L
    const val SHA256 = "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c"
    const val REVISION = "b3ca0d2f076785a8f4b2219ddbd2bdb99954eae1"
    const val URL = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/$REVISION/$NAME"
}

/** A receipt avoids rehashing gigabytes per photo; any file replacement invalidates it. */
internal class GemmaModelStore(
    directory: File,
    private val expectedBytes: Long = GemmaArtifact.BYTES,
    private val expectedSha: String = GemmaArtifact.SHA256,
) {
    val model = File(directory, GemmaArtifact.NAME)
    // Older versions also wrote untrusted imports to .part, so never resume those bytes.
    private val legacy = File(directory, "${GemmaArtifact.NAME}.part")
    private val incoming = File(directory, "${GemmaArtifact.NAME}.import")
    val partial = File(directory, "${GemmaArtifact.NAME}.download")

    fun cleanInterruptedImport() {
        for (file in listOf(legacy, incoming)) {
            check(!file.exists() || file.delete()) { "Could not clean up the previous transfer." }
        }
    }

    private val receipt = File(directory, "${GemmaArtifact.NAME}.verified")

    fun isInstalled(): Boolean = model.isFile && model.length() == expectedBytes &&
        receipt.isFile && runCatching { receipt.readText() == receiptText() }.getOrDefault(false)

    private fun receiptText() = "$expectedSha\n$expectedBytes\n${model.lastModified()}\n"

    fun verifyExisting(checkCancelled: () -> Unit = {}) {
        verify(model, checkCancelled)
        writeReceipt()
    }

    fun activate(checkCancelled: () -> Unit = {}) {
        install(partial, checkCancelled)
    }

    private fun install(source: File, checkCancelled: () -> Unit) {
        verify(source, checkCancelled)
        checkCancelled()
        // Never destroy a valid installation to activate another copy of the same pinned model.
        if (isInstalled()) {
            check(source.delete()) { "Could not remove duplicate model transfer." }
            return
        }
        model.parentFile!!.mkdirs()
        // Atomic same-directory replacement on Android/Linux; no delete-before-rename window.
        java.nio.file.Files.move(source.toPath(), model.toPath(),
            java.nio.file.StandardCopyOption.ATOMIC_MOVE,
            java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        writeReceipt()
    }

    class WrongModel : IllegalStateException("Choose the original ${GemmaArtifact.NAME} file. This file is incomplete or is a different model.")

    fun importModel(input: InputStream, checkCancelled: () -> Unit, verifying: () -> Unit, progress: (Long) -> Unit) {
        incoming.parentFile!!.mkdirs()
        try {
            copyImport(input, checkCancelled, progress)
            verifying()
            install(incoming, checkCancelled)
            partial.delete()
        } finally {
            incoming.delete()
        }
    }

    private fun copyImport(input: InputStream, checkCancelled: () -> Unit, progress: (Long) -> Unit) {
        incoming.outputStream().buffered().use { output ->
            val buffer = ByteArray(1024 * 1024)
            var total = 0L
            while (true) {
                checkCancelled()
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > expectedBytes) throw WrongModel()
                output.write(buffer, 0, count)
                progress(total)
            }
        }
    }

    private fun verify(file: File, checkCancelled: () -> Unit) {
        if (file == incoming && file.length() != expectedBytes) throw WrongModel()
        check(file.isFile && file.length() == expectedBytes) { "The model file is incomplete or has the wrong size." }
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                checkCancelled()
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        val matches = MessageDigest.isEqual(actual.toByteArray(), expectedSha.toByteArray())
        if (!matches && file == incoming) throw WrongModel()
        check(matches) {
            "The model checksum did not match. Remove the partial download and retry."
        }
    }

    private fun writeReceipt() {
        val pending = File(receipt.parentFile, "${receipt.name}.new")
        pending.writeText(receiptText())
        java.nio.file.Files.move(pending.toPath(), receipt.toPath(),
            java.nio.file.StandardCopyOption.ATOMIC_MOVE,
            java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }

    fun hasFiles(): Boolean = listOf(receipt, partial, model, legacy, incoming).any { it.exists() }

    fun remove() {
        listOf(receipt, partial, model, legacy, incoming).forEach { file ->
            check(!file.exists() || file.delete()) { "Could not remove the local model file." }
        }
    }
}
