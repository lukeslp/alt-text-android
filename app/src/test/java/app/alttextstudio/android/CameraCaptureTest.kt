package app.alttextstudio.android

import app.alttextstudio.android.ui.screens.readCapturedPhoto
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class CameraCaptureTest {
    @get:Rule val files = TemporaryFolder()

    @Test
    fun successfulReadRemovesOnlyItsOwnCapture() = runTest {
        val first = files.newFile("first.jpg")
        val second = files.newFile("second.jpg")
        val bytes = byteArrayOf(1, 2, 3)
        assertArrayEquals(bytes, readCapturedPhoto(first) { bytes })
        assertFalse(first.exists())
        assertTrue(second.exists())
    }

    @Test
    fun cancelledReadStillRemovesOnlyItsOwnCapture() = runTest {
        val first = files.newFile("first.jpg")
        val second = files.newFile("second.jpg")
        val request = launch { readCapturedPhoto(first) { awaitCancellation() } }
        runCurrent()
        request.cancelAndJoin()
        assertFalse(first.exists())
        assertTrue(second.exists())
    }

    @Test
    fun failedReadRemovesCaptureWithoutHidingTheError() = runTest {
        val capture = files.newFile("failed.jpg")
        val failure = runCatching { readCapturedPhoto(capture) { error("read failed") } }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertFalse(capture.exists())
    }
}
