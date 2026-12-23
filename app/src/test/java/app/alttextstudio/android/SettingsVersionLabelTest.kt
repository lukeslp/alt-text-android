/*
 * File purpose: Keeps the Settings version label derived from build metadata.
 * Primary component: appVersionLabel.
 * Inputs/outputs: Supplies version name/code and asserts the visible label.
 */
package app.alttextstudio.android

import app.alttextstudio.android.ui.screens.appVersionLabel
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsVersionLabelTest {
    @Test
    fun formatsVersionNameAndCodeFromBuildMetadata() {
        assertEquals("Version 1.0.5 (10)", appVersionLabel("1.0.5", 10))
    }
}
