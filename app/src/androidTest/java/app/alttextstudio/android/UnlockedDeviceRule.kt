package app.alttextstudio.android

import android.app.KeyguardManager
import android.os.PowerManager
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.ExternalResource

/** Fail with an actionable device prerequisite, not a misleading missing-Compose error. */
class UnlockedDeviceRule : ExternalResource() {
    override fun before() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.getSystemService(PowerManager::class.java).isInteractive) {
            "Wake and unlock the test phone before running foreground device tests."
        }
        check(!context.getSystemService(KeyguardManager::class.java).isDeviceLocked) {
            "Unlock the test phone before running foreground device tests."
        }
    }
}
