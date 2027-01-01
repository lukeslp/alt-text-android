package app.alttextstudio.android

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import app.alttextstudio.android.core.pipeline.VisionServer
import app.alttextstudio.android.data.VisionServerStore
import app.alttextstudio.android.ui.screens.EditorDialog
import app.alttextstudio.android.ui.screens.ServerSettings
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

class ServerSettingsTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val device = RuleChain.outerRule(UnlockedDeviceRule()).around(compose)

    @Test fun changingServersClearsStoredAndNewlyTypedKeys() {
        val store = VisionServerStore(compose.activity)
        val old = store.load()
        try {
            store.save(VisionServer.create("https://example.org", "vision", "original-fixture"))
            compose.setContent {
                MaterialTheme { EditorDialog("Setup", {}) { ServerSettings(store) } }
            }
            compose.waitUntil(5000) {
                compose.onAllNodes(androidx.compose.ui.test.hasText("Leave blank", substring = true))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            val fields = compose.onAllNodes(hasSetTextAction())
            fields[2].performScrollTo().performTextReplacement("replacement-fixture")
            fields[0].performScrollTo().performTextReplacement("https://other.example.org/v1")
            compose.onNodeWithText("Save server").performScrollTo().performClick()
            compose.waitUntil(5000) { store.load()?.endpoint?.host == "other.example.org" }
            assertFalse(store.load()!!.usesKey)
            compose.onNodeWithText("Use a server on this phone").performScrollTo().performClick()
            compose.onNodeWithText("Save server").performScrollTo().performClick()
            compose.waitUntil(5000) { store.load()?.loopback == true }
            assertFalse(store.load()!!.usesKey)
        } finally {
            if (old != null) store.save(old) else store.forget()
        }
    }
}
