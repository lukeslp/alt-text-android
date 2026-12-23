/*
 * File purpose: Guards the responsive result-action layout at compact widths and large font scales.
 * Inputs/outputs: Supplies available width and font scale; asserts the selected grid or stacked layout.
 */
package app.alttextstudio.android

import app.alttextstudio.android.ui.screens.ResultActionLayout
import app.alttextstudio.android.ui.screens.resultActionLayout
import org.junit.Assert.assertEquals
import org.junit.Test

class ResultActionLayoutTest {
    @Test
    fun usesTwoRowGridAtDefaultPhoneWidth() {
        assertEquals(ResultActionLayout.GRID, resultActionLayout(320f, 1f))
    }

    @Test
    fun stacksActionsAtCompactWidth() {
        assertEquals(ResultActionLayout.STACKED, resultActionLayout(279f, 1f))
    }

    @Test
    fun stacksActionsForLargeText() {
        assertEquals(ResultActionLayout.STACKED, resultActionLayout(320f, 2f))
    }

    @Test
    fun stacksBeforeLabelsWouldBeSqueezedIntoNarrowColumns() {
        assertEquals(ResultActionLayout.STACKED, resultActionLayout(319f, 1f))
        assertEquals(ResultActionLayout.GRID, resultActionLayout(320f, 1.29f))
        assertEquals(ResultActionLayout.STACKED, resultActionLayout(352f, 1.3f))
    }
}
