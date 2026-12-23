/*
 * File purpose: Verifies what a description report contains before it is handed to an email app.
 * Primary components: buildDescriptionReport.
 * Inputs/outputs: Supplies a generated description and build facts; asserts the drafted email text.
 */
package app.alttextstudio.android

import app.alttextstudio.android.ui.components.ReportReason
import app.alttextstudio.android.ui.components.buildDescriptionReport
import app.alttextstudio.android.ui.screens.lengthLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DescriptionReportTest {
    @Test
    fun reportCarriesReasonEngineVersionAndTheDescription() {
        val report = buildDescriptionReport(
            reason = ReportReason.INACCURATE,
            description = "  A poster for summer concerts.  ",
            engineLabel = "Cloud description",
            versionName = "1.0.9",
            versionCode = 17,
            androidRelease = "16",
        )
        assertEquals("Alt Text Intelligence: report a description", report.subject)
        val lines = report.body.lines()
        assertEquals("Reason: Wrong or misleading", lines[0])
        assertEquals("Written by: Cloud description", lines[1])
        assertEquals("App: Alt Text Intelligence 1.0.9 (17), Android 16", lines[2])
        assertTrue(report.body.contains("\nA poster for summer concerts.\n"))
        assertTrue(report.body.contains("The photo is not attached."))
    }

    @Test
    fun everyReasonHasAPlainLabel() {
        assertEquals(
            listOf("Offensive or harmful", "Wrong or misleading", "Something else"),
            ReportReason.entries.map { it.label },
        )
    }

    @Test
    fun historyShowsLengthLabelsNotEnumNames() {
        assertEquals("Detailed", lengthLabel("DETAILED_WAI"))
        assertEquals("Bluesky", lengthLabel("BLUESKY"))
        assertEquals("retired preset", lengthLabel("RETIRED_PRESET"))
    }
}
