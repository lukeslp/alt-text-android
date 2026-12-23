/*
 * File purpose: Initializes process-wide Android app dependencies.
 * Primary components: AltTextApp database, preferences, Dreamer budget, and device-model runtime.
 * Inputs/outputs: Android Application startup creates shared local service instances for Compose screens.
 */
package app.alttextstudio.android

import android.app.Application
import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.content.ComponentCallbacks2
import app.alttextstudio.android.core.pipeline.GemmaRuntime
import app.alttextstudio.android.core.pipeline.DeviceModelRuntime
import app.alttextstudio.android.core.models.LocalBackend
import app.alttextstudio.android.core.pipeline.DreamerGenerationBudget
import app.alttextstudio.android.data.AppDatabase
import app.alttextstudio.android.data.DescribePreferences

class AltTextApp : Application() {
    lateinit var database: AppDatabase
        private set
    lateinit var preferences: DescribePreferences
        private set
    lateinit var dreamerBudget: DreamerGenerationBudget
        private set
    lateinit var gemma: GemmaRuntime
        private set

    fun localRuntime(backend: LocalBackend): DeviceModelRuntime? = when (backend) {
        LocalBackend.GEMMA -> gemma
        LocalBackend.MANUAL -> null
    }

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.get(this)
        preferences = DescribePreferences(this)
        dreamerBudget = DreamerGenerationBudget.create(this)
        gemma = GemmaRuntime(this)
        val handler = Handler(Looper.getMainLooper())
        val release = Runnable { gemma.unload() }
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            private var started = 0
            override fun onActivityStarted(activity: Activity) { started++; handler.removeCallbacks(release) }
            override fun onActivityStopped(activity: Activity) {
                started--
                if (started == 0 && !activity.isChangingConfigurations) handler.postDelayed(release, 120_000)
            }
            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::gemma.isInitialized && level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW &&
            level != ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) gemma.unload()
    }
}
