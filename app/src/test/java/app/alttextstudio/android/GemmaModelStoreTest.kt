package app.alttextstudio.android

import app.alttextstudio.android.core.pipeline.GemmaModelStore
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.MessageDigest

class GemmaModelStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val data = "verified model fixture".toByteArray()
    private fun store() = GemmaModelStore(folder.root, data.size.toLong(),
        MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) })

    @Test fun removalIsOfferedOnlyWhenAFileExists() {
        val store = store()
        assertFalse(store.hasFiles())
        store.partial.writeBytes(ByteArray(4))
        assertTrue("a partial download can be removed", store.hasFiles())
        store.remove()
        assertFalse(store.hasFiles())
    }

    @Test fun importsAndVerifiesBeforeActivation() {
        val store = store()
        store.importModel(data.inputStream(), {}, { assertFalse(store.isInstalled()) }, {})
        assertTrue(store.isInstalled())
        assertFalse(store.partial.exists())
        assertArrayEquals(data, store.model.readBytes())
    }

    @Test fun wrongImportsNeverSeedOrReplaceADownload() {
        val store = store()
        for (bad in listOf(ByteArray(4), ByteArray(data.size), ByteArray(data.size + 1))) {
            assertThrows(GemmaModelStore.WrongModel::class.java) {
                store.importModel(bad.inputStream(), {}, {}, {})
            }
            assertFalse(store.hasFiles())
        }
        store.partial.writeText("resume")
        assertThrows(InterruptedException::class.java) {
            store.importModel(data.inputStream(), { throw InterruptedException() }, {}, {})
        }
        assertEquals("resume", store.partial.readText())
        assertEquals(listOf(store.partial), folder.root.listFiles()!!.toList())
    }

    @Test fun upgradingNeverResumesAnOldImport() {
        val store = store()
        folder.newFile(store.model.name + ".part").writeText("PNG")
        folder.newFile(store.model.name + ".import").writeText("interrupted")
        store.cleanInterruptedImport()
        assertFalse(store.hasFiles())
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }

    @Test fun invalidReplacementPreservesVerifiedModel() {
        val store = store()
        store.model.writeBytes(data)
        store.verifyExisting()
        store.partial.writeBytes(ByteArray(data.size))
        assertThrows(IllegalStateException::class.java) { store.activate() }
        assertTrue(store.isInstalled())
        assertArrayEquals(data, store.model.readBytes())
    }

    @Test fun cancellationCannotActivatePartialFile() {
        val store = store()
        store.partial.writeBytes(data)
        assertThrows(InterruptedException::class.java) {
            store.activate { throw InterruptedException() }
        }
        assertFalse(store.isInstalled())
        assertFalse(store.model.exists())
    }

    @Test fun sizeAndTimestampChangesInvalidateReceipt() {
        val store = store()
        store.model.writeBytes(data)
        store.verifyExisting()
        assertTrue(store.isInstalled())
        assertTrue(store.model.setLastModified(store.model.lastModified() + 10_000))
        assertFalse(store.isInstalled())
        store.verifyExisting()
        store.model.appendText("changed")
        assertFalse(store.isInstalled())
    }

    @Test fun removalPreservesOtherAppFiles() {
        val unrelated = folder.newFile("history.db").apply { writeText("keep") }
        val store = store()
        store.model.writeBytes(data)
        store.verifyExisting()
        store.remove()
        assertFalse(store.isInstalled())
        assertEquals("keep", unrelated.readText())
    }
}
