package app.alttextstudio.android

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.alttextstudio.android.ui.screens.ResultActions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

class ResultActionsRenderTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val device = RuleChain.outerRule(UnlockedDeviceRule()).around(compose)

    @Test
    fun actionsStayReadableAndTappableAcrossPhoneWidthsAndFontSizes() {
        compose.activityRule.scenario.onActivity {
            it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        val sizing = mutableStateOf(352f to 1f)
        val copied = mutableStateOf(false)
        val clicks = IntArray(4)
        compose.setContent {
            val baseDensity = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(baseDensity, sizing.value.second)) {
                MaterialTheme {
                    Box(Modifier.width(sizing.value.first.dp)) {
                        ResultActions(
                            justCopied = copied.value,
                            copyEnabled = true, shareEnabled = true,
                            againEnabled = true, serverEnabled = true,
                            onCopy = { clicks[0]++ }, onShare = { clicks[1]++ },
                            onAgain = { clicks[2]++ }, onServer = { clicks[3]++ },
                        )
                    }
                }
            }
        }
        var cases = 0
        for (width in listOf(260f, 279f, 280f, 319f, 320f, 352f)) {
            for (scale in listOf(1f, 1.29f, 1.3f, 2f)) {
                for (isCopied in listOf(false, true)) {
                    compose.runOnIdle { sizing.value = width to scale; copied.value = isCopied }
                    compose.mainClock.advanceTimeByFrame()
                    compose.waitForIdle()
                    val labels = listOf(if (isCopied) "Copied" else "Copy", "Share", "Use Gemma", "My server")
                    val bounds = labels.map { compose.onNodeWithText(it).fetchSemanticsNode().boundsInRoot }
                    labels.forEach { label ->
                        val button = compose.onNodeWithText(label)
                        button.assertHasClickAction().assertHeightIsAtLeast(48.dp).performClick()
                        val textLayouts = mutableListOf<TextLayoutResult>()
                        compose.onNodeWithText(label, useUnmergedTree = true)
                            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(textLayouts) }
                        assertTrue("Text layout missing: $label", textLayouts.isNotEmpty())
                        textLayouts.forEach {
                            assertEquals("Wrapped label: $label at $width/$scale", 1, it.lineCount)
                            // Compose may retain a wider paragraph layout after measuring a short
                            // label. Check the actual glyph/line bounds, not paragraph allocation.
                            assertTrue("Clipped label: $label at $width/$scale", it.getLineLeft(0) >= 0f && it.getLineRight(0) <= it.size.width + 1f)
                            assertFalse("Ellipsized label: $label at $width/$scale", it.isLineEllipsized(0))
                            assertFalse("Clipped label height: $label at $width/$scale", it.didOverflowHeight)
                        }
                    }
                    bounds.forEachIndexed { i, a ->
                        bounds.drop(i + 1).forEach { b -> assertFalse("Overlapping controls at $width/$scale: $a vs $b; all=$bounds", a.overlaps(b)) }
                    }
                    cases++
                }
            }
        }
        clicks.forEach { assertEquals(cases, it) }
    }
}
