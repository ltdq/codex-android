package com.cy.codex.ui

import android.app.Activity
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import org.junit.Assert.assertTrue
import org.junit.rules.ExternalResource

internal fun <T : Activity> startForegroundActivity(type: Class<T>): T {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val command = "am start -W -n ${instrumentation.targetContext.packageName}/${type.name}"
    ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use {
        val result = it.readText()
        assertTrue(result, "Status: ok" in result)
    }
    lateinit var activity: T
    instrumentation.runOnMainSync {
        val resumed = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
        activity = type.cast(resumed.single { it.javaClass == type })!!
    }
    return activity
}

class ForegroundComposeHost : ExternalResource() {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private var host: ComponentActivity? = null

    fun setContent(content: @Composable () -> Unit) {
        val activity = startForegroundActivity(ComponentActivity::class.java)
        instrumentation.runOnMainSync {
            host = activity
            activity.setContent(content = content)
        }
    }

    fun pressBack() {
        instrumentation.runOnMainSync { checkNotNull(host).onBackPressedDispatcher.onBackPressed() }
    }

    override fun after() {
        instrumentation.runOnMainSync { host?.finish() }
    }
}
