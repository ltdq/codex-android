package com.cy.codex.ui.screen

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ThreadGoal
import com.cy.codex.state.TurnPlan
import com.cy.codex.ui.markdown.CodexMarkdown
import com.cy.codex.ui.styles.GlassCard
import com.cy.codex.ui.styles.GlassCardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Compass
import top.yukonga.miuix.kmp.icon.symbol.ExpandLess
import top.yukonga.miuix.kmp.icon.symbol.Tasks
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ComposerProgress(
    plan: TurnPlan?,
    goal: ThreadGoal?,
    maxDetailHeight: Dp,
    backdrop: Backdrop,
) {
    if (plan == null && goal == null) return
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    GlassCard(
        style = GlassCardDefaults.style(backdrop),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
    ) {
        Column {
            if (goal != null) {
                val title =
                    stringResource(
                        when (goal.status) {
                            "paused" -> R.string.goal_paused
                            "blocked" -> R.string.goal_blocked
                            "usageLimited" -> R.string.goal_usage_limited
                            "budgetLimited" -> R.string.goal_budget_limited
                            "complete" -> R.string.goal_complete
                            "active" -> R.string.goal_active
                            else -> R.string.conversation_goal
                        },
                    )
                ProgressRow(
                    MiuixIcons.Symbol.Compass,
                    title,
                    goal.objective,
                    if (goal.timeUsedSeconds > 0) DateUtils.formatElapsedTime(goal.timeUsedSeconds) else "",
                    expanded == "goal",
                    modifier = Modifier.testTag("composer-goal"),
                    onClick = { expanded = if (expanded == "goal") null else "goal" },
                )
                if (expanded == "goal") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxDetailHeight)
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                    ) {
                        Text(goal.objective, style = MiuixTheme.textStyles.body2)
                        goal.tokenBudget?.let {
                            Text(stringResource(R.string.goal_tokens, goal.tokensUsed, it), style = MiuixTheme.textStyles.footnote1)
                        }
                    }
                }
            }
            if (plan != null) {
                key(plan.turnId) {
                    if (goal != null) HorizontalDivider(Modifier.padding(horizontal = 12.dp))
                    val currentStep =
                        plan.steps.firstOrNull { it.status == "inProgress" } ?: plan.steps.firstOrNull { it.status == "pending" }
                    val preview =
                        currentStep?.step ?: plan.explanation ?: plan.steps.lastOrNull()?.step ?: plan.markdown
                            .orEmpty()
                            .trim()
                            .lineSequence()
                            .first()
                            .trimStart('#', ' ')
                    val count = if (plan.steps.isEmpty()) "" else "${plan.steps.count { it.status == "completed" }}/${plan.steps.size}"
                    ProgressRow(
                        MiuixIcons.Symbol.Tasks,
                        stringResource(R.string.conversation_plan),
                        preview,
                        count,
                        expanded == "plan",
                        modifier = Modifier.testTag("composer-plan"),
                        onClick = { expanded = if (expanded == "plan") null else "plan" },
                    )
                    if (expanded == "plan") {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(max = maxDetailHeight)
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            plan.markdown?.let { CodexMarkdown(it) }
                            plan.explanation?.let { Text(it, style = MiuixTheme.textStyles.body2) }
                            plan.steps.forEach { step ->
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(step.step, Modifier.weight(1f), style = MiuixTheme.textStyles.body2)
                                    Text(
                                        stringResource(
                                            when (step.status) {
                                                "completed" -> R.string.status_completed
                                                "inProgress" -> R.string.progress_in_progress
                                                else -> R.string.progress_pending
                                            },
                                        ),
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ProgressRow(
    symbol: VariableSymbol,
    title: String,
    summary: String,
    value: String,
    expanded: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val expansion = stringResource(if (expanded) R.string.progress_expanded else R.string.progress_collapsed)
    Row(
        modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { stateDescription = expansion }
            .heightIn(min = 40.dp)
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val muted = MiuixTheme.colorScheme.onSurfaceVariantSummary
        Icon(rememberSymbolPainter(symbol), null, Modifier.size(16.dp), tint = muted)
        Text(title, style = MiuixTheme.textStyles.footnote1, fontWeight = FontWeight.Medium)
        Text(
            summary,
            Modifier.weight(1f),
            style = MiuixTheme.textStyles.footnote1,
            color = muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (value.isNotEmpty()) Text(value, style = MiuixTheme.textStyles.footnote1, color = muted)
        Icon(
            rememberSymbolPainter(MiuixIcons.Symbol.ExpandLess),
            null,
            Modifier.size(14.dp).rotate(if (expanded) 180f else 0f),
            tint = muted,
        )
    }
}
