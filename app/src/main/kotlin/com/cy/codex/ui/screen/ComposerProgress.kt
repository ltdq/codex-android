package com.cy.codex.ui.screen

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ThreadGoal
import com.cy.codex.state.TurnPlan
import com.cy.codex.ui.component.ClientGlyph
import com.cy.codex.ui.component.ClientIcon
import com.cy.codex.ui.markdown.CodexMarkdown
import com.cy.codex.ui.styles.WorkspaceCard
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.LocationPositioning
import top.yukonga.miuix.kmp.icon.symbol.OrderedList
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val ProgressOverlap = 24.dp

private enum class ProgressSection { Goal, Plan }

@Composable
internal fun ComposerProgress(
    plan: TurnPlan?,
    goal: ThreadGoal?,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
) {
    if (plan == null && goal == null) return
    var expanded by rememberSaveable(plan?.turnId) { mutableStateOf<ProgressSection?>(null) }
    WorkspaceCard(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp),
        backdrop = backdrop,
        cornerRadius = ComposerControlRadius,
        recessed = true,
    ) {
        Column(Modifier.padding(bottom = ProgressOverlap)) {
            if (goal != null) {
                val open = expanded == ProgressSection.Goal
                ProgressStrip(
                    modifier = if (open) Modifier.weight(1f, fill = false) else Modifier,
                    tag = "composer-goal",
                    symbol = MiuixIcons.Symbol.LocationPositioning,
                    title = stringResource(R.string.conversation_goal),
                    preview = goal.objective,
                    indicator = if (open) null else goal.statusLabel(),
                    expanded = open,
                    onClick = { expanded = if (open) null else ProgressSection.Goal },
                ) { GoalDetails(goal) }
            }
            if (plan != null) {
                if (goal != null) HorizontalDivider(Modifier.padding(horizontal = 16.dp).height(0.5.dp))
                val open = expanded == ProgressSection.Plan
                val steps = plan.steps
                val preview =
                    steps.firstOrNull { it.status == "inProgress" }?.step
                        ?: steps.firstOrNull { it.status == "pending" }?.step
                        ?: plan.explanation
                        ?: steps.lastOrNull()?.step
                        ?: plan.markdown
                            ?.trimStart()
                            ?.substringBefore('\n')
                            ?.trimStart('#', ' ')
                ProgressStrip(
                    modifier = if (open) Modifier.weight(1f, fill = false) else Modifier,
                    tag = "composer-plan",
                    symbol = MiuixIcons.Symbol.OrderedList,
                    title = stringResource(R.string.conversation_plan),
                    preview = preview,
                    indicator = if (steps.isEmpty()) null else "${steps.count { it.status == "completed" }}/${steps.size}",
                    expanded = open,
                    onClick = { expanded = if (open) null else ProgressSection.Plan },
                ) { PlanDetails(plan) }
            }
        }
    }
}

@Composable
private fun ProgressStrip(
    modifier: Modifier,
    tag: String,
    symbol: VariableSymbol,
    title: String,
    preview: String?,
    indicator: String?,
    expanded: Boolean,
    onClick: () -> Unit,
    details: @Composable () -> Unit,
) {
    val expansion = stringResource(if (expanded) R.string.progress_expanded else R.string.progress_collapsed)
    val muted = MiuixTheme.colorScheme.onSurfaceVariantSummary
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag(tag)
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick)
                .semantics { stateDescription = expansion }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painter = rememberSymbolPainter(symbol, weight = 360f),
                contentDescription = title,
                modifier = Modifier.size(18.dp),
                tint = muted,
            )
            Text(
                if (expanded || preview.isNullOrBlank()) title else preview,
                modifier = Modifier.weight(1f),
                style = MiuixTheme.textStyles.body2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (indicator != null) {
                Text(indicator, style = MiuixTheme.textStyles.footnote1, color = muted, maxLines = 1)
            }
            ClientIcon(ClientGlyph.EXPAND, Modifier.size(16.dp).rotate(if (expanded) 180f else 0f), color = muted)
        }
        if (expanded) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .testTag("$tag-details")
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) { details() }
        }
    }
}

@Composable
private fun PlanDetails(plan: TurnPlan) {
    val muted = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val steps = plan.steps
    plan.markdown?.let { CodexMarkdown(it) }
    plan.explanation?.let { Text(it, style = MiuixTheme.textStyles.body2) }
    steps.forEachIndexed { index, step ->
        val active = step.status == "inProgress"
        val color = if (active) MiuixTheme.colorScheme.primary else muted
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("${index + 1}.", style = MiuixTheme.textStyles.body2, color = color)
            Text(
                step.step,
                modifier = Modifier.weight(1f),
                style = if (active) MiuixTheme.textStyles.subtitle else MiuixTheme.textStyles.body2,
                color = if (step.status == "completed") muted else MiuixTheme.colorScheme.onSurface,
            )
            Text(
                stringResource(
                    when (step.status) {
                        "completed" -> R.string.status_completed
                        "inProgress" -> R.string.progress_in_progress
                        else -> R.string.progress_pending
                    },
                ),
                style = MiuixTheme.textStyles.footnote1,
                color = color,
            )
        }
    }
}

@Composable
private fun GoalDetails(goal: ThreadGoal) {
    Text(goal.objective, style = MiuixTheme.textStyles.headline2)
    val muted = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val style = MiuixTheme.textStyles.footnote1
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(goal.statusLabel(), style = style, color = muted)
        Text(stringResource(R.string.goal_elapsed, DateUtils.formatElapsedTime(goal.timeUsedSeconds)), style = style, color = muted)
        val budget = goal.tokenBudget
        val usage =
            if (budget != null) {
                stringResource(R.string.goal_tokens, goal.tokensUsed, budget)
            } else {
                stringResource(R.string.goal_tokens_used, goal.tokensUsed)
            }
        Text(usage, style = style, color = muted)
    }
}

@Composable
private fun ThreadGoal.statusLabel(): String =
    stringResource(
        when (status) {
            "paused" -> R.string.goal_paused
            "blocked" -> R.string.goal_blocked
            "usageLimited" -> R.string.goal_usage_limited
            "budgetLimited" -> R.string.goal_budget_limited
            "complete" -> R.string.goal_complete
            "active" -> R.string.goal_active
            else -> R.string.conversation_goal
        },
    )
