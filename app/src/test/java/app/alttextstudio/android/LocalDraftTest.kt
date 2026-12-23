package app.alttextstudio.android

import app.alttextstudio.android.core.models.*
import app.alttextstudio.android.core.pipeline.PostDecodeValidator
import app.alttextstudio.android.core.pipeline.runDeviceModelAttempt
import app.alttextstudio.android.data.DescribePreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class LocalDraftTest {
    @Test fun editorIsTheDefault() {
        assertEquals(LocalBackend.MANUAL, DescribePreferences.Snapshot().localBackend)
        assertFalse(ComposerKind.MANUAL.isGeneratedProse)
    }

    @Test fun timeoutOrFailureDoesNotInventADraft() = runTest {
        assertNull(runDeviceModelAttempt(100) { delay(200); "too late" })
        assertNull(runDeviceModelAttempt<String>(100) { error("no model") })
    }

    @Test fun cancellationIsNotATimeout() = runTest {
        try {
            runDeviceModelAttempt<String>(100) { throw CancellationException() }
            fail("Cancellation was swallowed")
        } catch (_: CancellationException) {
            // The editor handles cancellation separately from an unavailable model.
        }
    }

    @Test fun generatedDraftKeepsObjectColors() {
        val raw = AltTextResult("Photo of a person in a black coat.", composerKind = ComposerKind.GEMMA)
        val result = PostDecodeValidator.validate(raw, AltTextOptions())
        assertEquals("A person in a black coat.", result.outputText)
    }
}
