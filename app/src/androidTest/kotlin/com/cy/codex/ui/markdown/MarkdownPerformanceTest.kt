package com.cy.codex.ui.markdown

import android.app.Instrumentation
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cy.codex.ui.screen.ConversationFrame
import com.cy.codex.ui.startForegroundActivity
import com.cy.codex.ui.theme.CodexTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text

@RunWith(AndroidJUnit4::class)
class MarkdownPerformanceTest {
    @Test
    fun longReplyStreamingAndScroll() {
        val activity = startForegroundActivity(ComponentActivity::class.java)
        val scroll = ScrollState(0)
        var reply by mutableStateOf((1..84).joinToString("\n\n", transform = ::paragraph))
        // Keep real display vsync. The Compose test clock would drive scroll animations synthetically.
        runBlocking(AndroidUiDispatcher.Main) {
            try {
                withTimeout(60_000) {
                    val start = SystemClock.elapsedRealtime()
                    activity.setContent {
                        CodexTheme(dynamicColor = false) {
                            Scaffold {
                                ConversationFrame(
                                    footerVisibility = { 0f },
                                    header = { Text("会话渲染分析", Modifier.weight(1f)) },
                                    notices = {},
                                ) { _, padding ->
                                    CodexMarkdown(
                                        text = reply,
                                        streaming = true,
                                        modifier =
                                            Modifier
                                                .widthIn(max = 800.dp)
                                                .fillMaxSize()
                                                .verticalScroll(scroll)
                                                .padding(padding)
                                                .padding(horizontal = 20.dp),
                                    )
                                }
                            }
                        }
                    }
                    val range = snapshotFlow { scroll.maxValue }
                    range.first { it in 1 until Int.MAX_VALUE }
                    val firstLayout = SystemClock.elapsedRealtime() - start
                    report("paragraphs=84 chars=${reply.length} firstLayoutMs=$firstLayout scrollRangePx=${scroll.maxValue}")
                    scroll.scrollTo(scroll.maxValue)
                    withFrameNanos { }
                    val latency = mutableListOf<Long>()
                    measureFrames(activity.window, "append") {
                        for (index in 85..100) {
                            val previous = scroll.maxValue
                            val sent = SystemClock.elapsedRealtime()
                            reply += "\n\n" + paragraph(index)
                            range.first { it > previous }
                            latency += SystemClock.elapsedRealtime() - sent
                            scroll.scrollTo(scroll.maxValue)
                        }
                    }
                    latency.sort()
                    report("appends=${latency.size} layoutMs p50=${latency[7]} p95=${latency.last()}")
                    val end = scroll.maxValue
                    val distance = minOf(end, scroll.viewportSize * 4)
                    val motion = tween<Float>(durationMillis = 2_000, easing = LinearEasing)
                    measureFrames(activity.window, "scroll") {
                        scroll.animateScrollTo(end - distance, motion)
                        assertEquals(end - distance, scroll.value)
                        scroll.animateScrollTo(end, motion)
                        assertEquals(end, scroll.value)
                    }
                }
            } finally {
                activity.finish()
            }
        }
    }

    private suspend fun measureFrames(
        window: Window,
        phase: String,
        block: suspend () -> Unit,
    ) {
        val durations = mutableListOf<Long>()
        var missed = 0
        var droppedReports = 0
        val listener =
            Window.OnFrameMetricsAvailableListener { _, metrics, dropped ->
                val duration = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
                durations += duration
                if (duration > metrics.getMetric(FrameMetrics.DEADLINE)) missed++
                droppedReports += dropped
            }
        window.addOnFrameMetricsAvailableListener(listener, Handler(Looper.getMainLooper()))
        try {
            block()
            repeat(2) { withFrameNanos { } }
        } finally {
            window.removeOnFrameMetricsAvailableListener(listener)
        }
        assertTrue("No frame metrics for $phase", durations.isNotEmpty())
        durations.sort()
        val p95 = durations[(durations.size * 95 - 1) / 100] / 1_000_000.0
        report("$phase frames=${durations.size} missedDeadline=$missed droppedReports=$droppedReports p95Ms=$p95")
    }

    private fun report(message: String) {
        Log.i("MarkdownPerf", message)
        val output = Bundle().apply { putString(Instrumentation.REPORT_KEY_STREAMRESULT, "\nMarkdownPerf $message\n") }
        InstrumentationRegistry.getInstrumentation().sendStatus(2, output)
    }

    private fun paragraph(index: Int): String =
        when (index % 12) {
            0 -> {
                "### 第 ${index / 12} 轮测量\n\n计算平均耗时：\n\n\$\$\n\\bar t = \\frac{1}{n} \\sum_{i=1}^{n} t_i\n\$\$"
            }

            1 -> {
                "```kotlin\nval sample = durations.takeLast($index)\nval average = sample.average()\n```"
            }

            2 -> {
                "- 保存第 $index 组数据。\n- 比较滚动前后的帧耗时。"
            }

            else -> {
                "**样本 $index** 记录从收到消息到完成排版的时间。先对齐 `frameId`，再按显示器的实际刷新周期检查每一帧是否按时提交。" +
                    "连续追加回复时，读者仍然可以滚动到上文查看代码和计算过程。"
            }
        }
}
