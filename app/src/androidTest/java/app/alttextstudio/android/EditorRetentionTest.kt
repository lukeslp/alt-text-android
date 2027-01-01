package app.alttextstudio.android

import android.content.Intent
import app.alttextstudio.android.core.pipeline.VisionServer
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import app.alttextstudio.android.core.models.AltTextResult
import app.alttextstudio.android.core.models.ComposerKind
import app.alttextstudio.android.core.models.Confidence
import app.alttextstudio.android.core.models.LengthPreset
import app.alttextstudio.android.ui.screens.EditorDraftViewModel
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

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
                val historyCount = runBlocking { app.database.historyDao().getAll().size }
                assertEquals(initialCount, historyCount)
                test(scenario)
                compose.waitForIdle()
                assertEquals(historyCount, runBlocking { app.database.historyDao().getAll().size })
            }
        } finally {
            bitmap.recycle()
            fixture.delete()
            runBlocking { app.preferences.setLength(originalLength) }
        }
    }

    @Test
    fun editsAndRecoveryUpdateVisibleAndSpokenLabels() = withEditedPhoto { scenario ->
        val original = "A red circle on a blue background."
        scenario.onActivity {
            val editor = ViewModelProvider(it)[EditorDraftViewModel::class.java]
            // Even an older result with a score must not imply a cloud rating.
            editor.result.value = AltTextResult(
                outputText = original,
                composerKind = ComposerKind.REMOTE,
                confidence = Confidence.HIGH,
            )
            editor.altText.value = original
        }
        compose.onNodeWithText("Cloud").assertExists()
        compose.onNodeWithText("Confidence", substring = true).assertDoesNotExist()
        val review = compose.onNodeWithText("Review last draft").performScrollTo().assertIsDisplayed()
        val field = compose.onNode(hasSetTextAction())
        val gap = field.fetchSemanticsNode().positionInRoot.y - review.fetchSemanticsNode().positionInRoot.y
        assertTrue(gap > 0 && gap < review.fetchSemanticsNode().size.height * 2)
        review.performClick()
        compose.onNodeWithText("Use for this photo").performScrollTo().performClick()
        compose.onNodeWithText(EDITED_TEXT).assertExists()
        compose.onNodeWithText("Manual").assertExists()
        compose.onNodeWithContentDescription("Written by hand").assertExists()
        compose.onNodeWithText("Cloud").assertDoesNotExist()
        field.performScrollTo().performTextReplacement(original)
        compose.onNodeWithText("Cloud").assertExists()
        field.performTextReplacement("My replacement text")
        compose.onNodeWithText("Manual").assertExists()
        compose.onNodeWithContentDescription("Description ready. Cloud description.").assertDoesNotExist()
        compose.onNodeWithText("Confidence", substring = true).assertDoesNotExist()
    }

    private fun withServer(test: () -> Unit) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as AltTextApp
        val store = app.visionServer
        val old = store.load()
        try {
            store.save(VisionServer.create("https://example.org/v1", "vision", "test-only"))
            withEditedPhoto { test() }
        } finally {
            if (old == null) store.forget() else store.save(old)
        }
    }

    private fun requestServer() {
        compose.onNodeWithText("My server").performScrollTo().performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun serverWarningAndCancelAreReachableByTouch() = withServer {
        requestServer()
        val scroller = compose.onNode(hasScrollAction() and hasAnyAncestor(isDialog()))
        // Run in landscape at 200% as well as on a normal portrait screen.
        for (text in listOf("example.org", "will replace your draft", "may charge you", "Cancel")) {
            val target = compose.onNodeWithText(text, substring = true)
            fun fullyVisible(): Boolean {
                val node = target.fetchSemanticsNode()
                return node.boundsInRoot.height >= node.size.height - 1f && node.size.height > 0
            }
            for (step in 1..12) {
                if (fullyVisible()) break
                scroller.performTouchInput { swipeUp(startY = height * .8f, endY = height * .55f, durationMillis = 450) }
                compose.waitForIdle()
            }
            assertTrue("Could not scroll to $text", fullyVisible())
        }
        compose.onNodeWithText("Cancel").performTouchInput { click() }
        compose.onNodeWithText("Send this photo?").assertDoesNotExist()
        compose.onNodeWithText(EDITED_TEXT).assertExists()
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
    fun cancelServerKeepsDraft() = withServer {
        requestServer()
        compose.onNodeWithText("Cancel").performScrollTo().performClick()
        compose.onNodeWithText(EDITED_TEXT).assertExists()
    }

    @Test
    fun savedMessageTracksTheTextInHistory() = withEditedPhoto { scenario ->
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as AltTextApp
        val dao = app.database.historyDao()
        val before = runBlocking { dao.getAll().map { it.id }.toSet() }
        val field = compose.onNode(hasSetTextAction())
        val save = compose.onNodeWithText("Save to History")
        val saved = compose.onNodeWithText("Saved to History.")
        val unsaved = compose.onNodeWithText("Changes haven’t been saved to History.")
        val revision = "$EDITED_TEXT Free entry."
        fun awaitSaved() {
            compose.waitUntil(timeoutMillis = 5_000) {
                compose.onAllNodes(hasText("Saved to History.")).fetchSemanticsNodes().isNotEmpty()
            }
            save.assertIsNotEnabled()
            unsaved.assertDoesNotExist()
        }
        fun saveAndWait() {
            save.performScrollTo().assertIsEnabled().performClick()
            awaitSaved()
        }
        try {
            saveAndWait()
            compose.onNodeWithText("History").performClick()
            compose.onNodeWithText("Alt Text").performClick()
            awaitSaved()
            field.performScrollTo().performTextReplacement(revision)
            saved.assertDoesNotExist()
            unsaved.assertExists()
            save.assertIsEnabled()
            scenario.recreate()
            saved.assertDoesNotExist()
            unsaved.assertExists()
            scenario.onActivity {
                assertEquals(revision, ViewModelProvider(it)[EditorDraftViewModel::class.java].lastEdit.value)
            }
            assertEquals(EDITED_TEXT, runBlocking { dao.getAll().single { it.id !in before }.describeText })
            field.performScrollTo().performTextReplacement(EDITED_TEXT)
            awaitSaved()
            field.performTextReplacement(revision)
            saveAndWait()
            val rows = runBlocking { dao.getAll().filter { it.id !in before } }
            assertEquals(listOf(EDITED_TEXT, revision).sorted(), rows.map { it.describeText }.sorted())
            runBlocking { dao.delete(rows.single { it.describeText == revision }.id) }
            compose.waitUntil(timeoutMillis = 5_000) {
                compose.onAllNodes(hasText("Saved to History.")).fetchSemanticsNodes().isEmpty()
            }
            save.assertIsEnabled()
            compose.onNodeWithText(revision).assertExists()
            saveAndWait()
        } finally {
            runBlocking { dao.getAll().filter { it.id !in before }.forEach { dao.delete(it.id) } }
        }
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
            compose.onNodeWithText("Review last draft").assertIsDisplayed().performClick()
            compose.onNodeWithText(EDITED_TEXT).assertExists()
            compose.onNodeWithText("Use for this photo").assertDoesNotExist()
            compose.onNodeWithText("Discard").performScrollTo().performClick()
            compose.onNodeWithText("Review last draft").assertDoesNotExist()
        }
    }

    private companion object {
        const val EDITED_TEXT = "An edited description of a red circle on blue."
    }
}
