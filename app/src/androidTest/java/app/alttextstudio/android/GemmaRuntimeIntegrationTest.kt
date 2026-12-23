package app.alttextstudio.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import app.alttextstudio.android.core.models.AltTextOptions
import app.alttextstudio.android.core.pipeline.GemmaStage
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

/** Exercises the real app owner with the previously staged, pinned private model. */
class GemmaRuntimeIntegrationTest {
    @Test fun verifiedModelReusesEngineAndCancelsWithoutResult() = runBlocking {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("runGemma") == "true")
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as AltTextApp
        val runtime = app.gemma
        suspend fun idle() = withTimeout(240_000) { runtime.state.first { !it.busy } }
        idle()
        if (runtime.state.value.stage == GemmaStage.UNVERIFIED) {
            runtime.verifyInstalledFile()
            withTimeout(240_000) { runtime.state.first { it.installed || it.stage == GemmaStage.FAILED } }
        }
        assertTrue("Pinned model must be staged", runtime.state.value.installed)
        val bitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(Color.BLUE)
            drawCircle(128f, 128f, 70f, Paint().apply { color = Color.RED })
        }
        repeat(2) { index ->
            val start = System.currentTimeMillis()
            val output = withTimeout(240_000) { runtime.describe(bitmap, AltTextOptions()) }
            Log.i("AltTextGemmaApp", "request=$index ms=${System.currentTimeMillis() - start}")
            assertFalse(output.isNullOrBlank())
            assertTrue(output!!.contains("red", true))
            assertTrue(output.contains("blue", true))
            assertEquals(GemmaStage.READY, runtime.state.value.stage)
        }
        val request = async { runtime.describe(bitmap, AltTextOptions()) }
        withTimeout(10_000) { runtime.state.first { it.stage == GemmaStage.DESCRIBING } }
        runtime.cancel()
        try { request.await(); fail("Cancellation must not return a fallback result") }
        catch (_: CancellationException) { }
        idle()
        assertEquals(GemmaStage.COLD, runtime.state.value.stage)
        bitmap.recycle()
    }
}
