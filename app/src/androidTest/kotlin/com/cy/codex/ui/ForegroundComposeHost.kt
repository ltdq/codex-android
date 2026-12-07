package com.cy.codex.ui

import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import org.junit.Assert.assertTrue
import org.junit.rules.ExternalResource

class ForegroundComposeHost : ExternalResource() {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private var host: ComponentActivity? = null

    fun setContent(content: @Composable () -> Unit) {
        // HyperOS requires the test host to be launched by a foreground-capable caller.
        val command = "am start -W -n ${instrumentation.targetContext.packageName}/${ComponentActivity::class.java.name}"
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use {
            val result = it.readText()
            assertTrue(result, "Status: ok" in result)
        }
        instrumentation.runOnMainSync {
            val activity =
                ActivityLifecycleMonitorRegistry
                    .getInstance()
                    .getActivitiesInStage(Stage.RESUMED)
                    .single { it.javaClass == ComponentActivity::class.java } as ComponentActivity
            host = activity
            activity.setContent(content = content)
        }
    }

    override fun after() {
        instrumentation.runOnMainSync { host?.finish() }
    }
}
