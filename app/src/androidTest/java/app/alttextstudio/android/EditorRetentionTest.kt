package app.alttextstudio.android

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.WindowManager
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import app.alttextstudio.android.core.models.LengthPreset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import java.io.File

/** Exercises normal image intake and edits without sending any image to cloud. */
class EditorRetentionTest {
    private val compose = createEmptyComposeRule()
    @get:Rule val device = RuleChain.outerRule(UnlockedDeviceRule()).around(compose)
    private fun withEditedPhoto(test: (ActivityScenario<MainActivity>) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as AltTextApp
        val originalLength = runBlocking { app.preferences.flow.first().lengthPreset }
        // Non-default preferences catch a loading placeholder overwriting edits
        // after recreation as well as loss of the draft object itself.
        runBlocking { app.preferences.setLength(LengthPreset.BRIEF_WAI) }
        val initialCount = runBlocking { app.database.historyDao().getAll().size }
        val directory = File(context.cacheDir, "camera").apply { mkdirs() }
        val fixture = File(directory, "retention-test.png")
        val bitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.BLUE)
            Canvas(bitmap).drawCircle(128f, 128f, 64f, Paint().apply { color = Color.RED })
            fixture.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", fixture)
            // Launch with the share Intent so ActivityScenario tracks the same
            // lifecycle Intent through recreation and cleanup.
            val intent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_SEND
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                scenario.onActivity { it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
                compose.waitUntil(timeoutMillis = 60_000) {
                    compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNode(hasSetTextAction()).performScrollTo().performTextReplacement(EDITED_TEXT)
                val quota = app.dreamerBudget.remaining()
                val historyCount = runBlocking { app.database.historyDao().getAll().size }
                assertEquals(initialCount, historyCount)
                test(scenario)
                compose.waitForIdle()
                assertEquals(quota, app.dreamerBudget.remaining())
                assertEquals(historyCount, runBlocking { app.database.historyDao().getAll().size })
            }
        } finally {
            bitmap.recycle()
            fixture.delete()
            runBlocking { app.preferences.setLength(originalLength) }
        }
    }

    @Test
    fun editedPhotoSurvivesActivityRecreation() = withEditedPhoto { scenario ->
        scenario.recreate()
        compose.onNodeWithContentDescription("Selected photo").assertExists()
        compose.onNodeWithText(EDITED_TEXT).assertExists()
    }

    @Test
    fun editedPhotoSurvivesHistoryRoundTrip() = withEditedPhoto {
        compose.onNodeWithText("History").performClick()
        compose.onNodeWithText("Alt Text").performClick()
        compose.onNodeWithContentDescription("Selected photo").assertExists()
        compose.onNodeWithText(EDITED_TEXT).assertExists()
    }

    @Test
    fun editedPhotoSurvivesSettingsRoundTrip() = withEditedPhoto {
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Alt Text").performClick()
        compose.onNodeWithContentDescription("Selected photo").assertExists()
        compose.onNodeWithText(EDITED_TEXT).assertExists()
    }

    @Test
    fun cancelCloudKeepsDraftAndQuota() = withEditedPhoto {
        compose.onNodeWithText("Use cloud").performScrollTo().performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText(EDITED_TEXT).assertExists()
    }

    @Test
    fun saveHandwrittenDraftOnce() = withEditedPhoto {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as AltTextApp
        val dao = app.database.historyDao()
        val before = runBlocking { dao.getAll().map { it.id }.toSet() }
        compose.onNodeWithText("Save to History").performScrollTo().performClick()
        compose.waitUntil(timeoutMillis = 5_000) { runBlocking { dao.getAll().size > before.size } }
        val row = runBlocking { dao.getAll().single { it.id !in before } }
        try {
            assertEquals("MANUAL", row.composerKind)
            assertEquals(EDITED_TEXT, row.describeText)
            compose.onNodeWithText("History").performClick()
            compose.onNodeWithText(EDITED_TEXT).assertExists()
            compose.onNodeWithContentDescription("Report this description").assertDoesNotExist()
        } finally {
            runBlocking { dao.delete(row.id) }
        }
    }

    @Test
    fun closingAndReopeningRecoversOnlyText() {
        withEditedPhoto { }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use {
            compose.onNodeWithText("Review last draft").performScrollTo().performClick()
            compose.onNodeWithText(EDITED_TEXT).assertExists()
            compose.onNodeWithText("Use for this photo").assertDoesNotExist()
            compose.onNodeWithText("Discard").performClick()
            compose.onNodeWithText("Review last draft").assertDoesNotExist()
        }
    }

    private companion object {
        const val EDITED_TEXT = "An edited description of a red circle on blue."
    }
}
