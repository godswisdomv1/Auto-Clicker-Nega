package com.zdmgold.autoclickernega.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zdmgold.autoclickernega.R
import com.zdmgold.autoclickernega.core.model.Action
import com.zdmgold.autoclickernega.core.model.CounterOpKind
import com.zdmgold.autoclickernega.core.model.Point
import com.zdmgold.autoclickernega.core.model.Script
import com.zdmgold.autoclickernega.core.model.Target
import com.zdmgold.autoclickernega.ui.components.NegaCard
import com.zdmgold.autoclickernega.ui.components.NegaRow
import com.zdmgold.autoclickernega.ui.components.NegaSheet
import com.zdmgold.autoclickernega.ui.components.NegaText
import com.zdmgold.autoclickernega.ui.components.PrimaryButton
import com.zdmgold.autoclickernega.ui.components.SecondaryButton
import com.zdmgold.autoclickernega.ui.components.Segmented
import com.zdmgold.autoclickernega.ui.icons.AppIcons
import com.zdmgold.autoclickernega.ui.theme.NegaTheme
import com.zdmgold.autoclickernega.ui.theme.Tokens

private fun ActionKind.titleRes(): Int =
    when (this) {
        ActionKind.Tap -> R.string.act_tap
        ActionKind.TapMatch -> R.string.act_tap_match
        ActionKind.Swipe -> R.string.act_swipe
        ActionKind.Curve -> R.string.act_curve
        ActionKind.Multi -> R.string.act_multi
        ActionKind.Wait -> R.string.act_wait
        ActionKind.Counter -> R.string.act_counter
        ActionKind.RunScript -> R.string.act_run_script
        ActionKind.Stop -> R.string.act_stop
    }

private fun ActionKind.subtitleRes(): Int =
    when (this) {
        ActionKind.Tap -> R.string.act_tap_sub
        ActionKind.TapMatch -> R.string.act_tap_match_sub
        ActionKind.Swipe -> R.string.act_swipe_sub
        ActionKind.Curve -> R.string.act_curve_sub
        ActionKind.Multi -> R.string.act_multi_sub
        ActionKind.Wait -> R.string.act_wait_sub
        ActionKind.Counter -> R.string.act_counter_sub
        ActionKind.RunScript -> R.string.act_run_script_sub
        ActionKind.Stop -> R.string.act_stop_sub
    }

private fun ActionKind.iconRes(): Int =
    when (this) {
        ActionKind.Tap, ActionKind.TapMatch -> AppIcons.Tap
        ActionKind.Swipe -> AppIcons.Swipe
        ActionKind.Curve -> AppIcons.Curve
        ActionKind.Multi -> AppIcons.Multi
        ActionKind.Wait -> AppIcons.Timer
        ActionKind.Counter -> AppIcons.Counter
        ActionKind.RunScript -> AppIcons.Branch
        ActionKind.Stop -> AppIcons.Stop
    }

/** Choosing the kind of a new action. Tapping the match needs an image or text condition in the event. */
@Composable
fun ActionKindSheet(
    viewModel: EditorViewModel,
    script: Script,
    state: EditorUiState,
    eventId: String,
    onSheet: (SmartSheet) -> Unit,
) {
    val event = SmartEditing.event(script, eventId)
    val counterName = stringResource(R.string.counter_default, script.counters.size + 1)
    NegaSheet(visible = true, onDismiss = { onSheet(SmartSheet.Event(eventId)) }) {
        SheetColumn {
            NegaText(stringResource(R.string.act_pick_title), style = NegaTheme.typography.title1)
            ActionKind.entries.forEach { kind ->
                val allowed = kind != ActionKind.TapMatch || (event != null && SmartEditing.hasAnchor(event))
                NegaCard(Modifier.fillMaxWidth()) {
                    NegaRow(
                        title = stringResource(kind.titleRes()),
                        subtitle = stringResource(if (allowed) kind.subtitleRes() else R.string.act_needs_anchor),
                        icon = kind.iconRes(),
                        onClick = {
                            if (allowed) {
                                val defaults = state.defaults
                                viewModel.update { s ->
                                    val base =
                                        if (kind ==
                                            ActionKind.Counter
                                        ) {
                                            SmartEditing.ensureCounter(s, counterName)
                                        } else {
                                            s
                                        }
                                    SmartEditing
                                        .blankAction(
                                            kind,
                                            base,
                                            defaults,
                                        )?.let { SmartEditing.addAction(base, eventId, it) }
                                        ?: base
                                }
                                onSheet(SmartSheet.Act(eventId, event?.actions?.size ?: 0))
                            }
                        },
                    )
                }
            }
        }
    }
}

/** The fields of one action of an event. Gestures reuse the step forms of the Simple editor. */
@Composable
fun ActionSheet(
    viewModel: EditorViewModel,
    script: Script,
    sheet: SmartSheet.Act,
    onSheet: (SmartSheet) -> Unit,
) {
    val event = SmartEditing.event(script, sheet.eventId)
    val action = event?.actions?.getOrNull(sheet.index)
    if (event == null || action == null) {
        onSheet(SmartSheet.None)
        return
    }
    val key = "${sheet.eventId}-act-${sheet.index}"
    val change: (Action) -> Unit = { updated ->
        viewModel.update { SmartEditing.replaceAction(it, sheet.eventId, sheet.index, updated) }
    }
    val back = { onSheet(SmartSheet.Event(sheet.eventId)) }
    NegaSheet(visible = true, onDismiss = back) {
        SheetColumn {
            NegaText(actionTitle(action, script), style = NegaTheme.typography.title1)
            when (action) {
                is Action.Tap -> {
                    if (action.at is Target.AtMatch) {
                        TapMatchForm(
                            action,
                            key,
                            change,
                        )
                    } else {
                        StepForm(action, key, change)
                    }
                }

                is Action.Swipe, is Action.Curve, is Action.Multi, is Action.Wait -> {
                    StepForm(action, key, change)
                }

                is Action.CounterOp -> {
                    CounterActionForm(script, action, key, change)
                }

                is Action.RunScript -> {
                    RunScriptForm(viewModel, script, action, change)
                }

                Action.Stop -> {
                    NegaText(stringResource(R.string.act_stop_info), color = NegaTheme.colors.textSecondary)
                }
            }
            SecondaryButton(
                stringResource(R.string.act_remove),
                {
                    viewModel.update { SmartEditing.removeAction(it, sheet.eventId, sheet.index) }
                    back()
                },
                Modifier.fillMaxWidth(),
                destructive = true,
                icon = AppIcons.Trash,
            )
            PrimaryButton(stringResource(R.string.action_done), back, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun TapMatchForm(
    step: Action.Tap,
    key: Any,
    onChange: (Action) -> Unit,
) {
    val offset = (step.at as? Target.AtMatch)?.offset ?: Point(0, 0)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.Spacing.s)) {
        NumberField(
            stringResource(R.string.field_offset_x),
            offset.x,
            { onChange(step.copy(at = Target.AtMatch(Point(it, offset.y)))) },
            Modifier.weight(1f),
            key,
        )
        NumberField(
            stringResource(R.string.field_offset_y),
            offset.y,
            { onChange(step.copy(at = Target.AtMatch(Point(offset.x, it)))) },
            Modifier.weight(1f),
            key,
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.Spacing.s)) {
        NumberField(stringResource(R.string.field_hold), step.holdMs, {
            onChange(step.copy(holdMs = it))
        }, Modifier.weight(1f), key)
        NumberField(stringResource(R.string.field_interval), step.intervalMs, {
            onChange(step.copy(intervalMs = it))
        }, Modifier.weight(1f), key)
    }
}

@Composable
private fun ColumnScope.CounterActionForm(
    script: Script,
    action: Action.CounterOp,
    key: Any,
    onChange: (Action) -> Unit,
) {
    SectionLabel(stringResource(R.string.cond_counter_pick))
    script.counters.forEach { c ->
        OptionRow(c.name, action.id == c.id, { onChange(action.copy(id = c.id)) })
    }
    Segmented(
        options =
            listOf(
                stringResource(R.string.op_set),
                stringResource(R.string.op_add),
                stringResource(R.string.op_subtract),
            ),
        selectedIndex = action.op.ordinal,
        onSelect = { onChange(action.copy(op = CounterOpKind.entries[it])) },
        modifier = Modifier.fillMaxWidth(),
    )
    NumberField(stringResource(R.string.cond_number_value), action.value, {
        onChange(action.copy(value = it))
    }, resetKey = key)
}

@Composable
private fun ColumnScope.RunScriptForm(
    viewModel: EditorViewModel,
    script: Script,
    action: Action.RunScript,
    onChange: (Action) -> Unit,
) {
    val library by viewModel.library.collectAsStateWithLifecycle()
    SectionLabel(stringResource(R.string.act_run_pick))
    library.filter { it.id != script.id }.forEach { entry ->
        OptionRow(entry.name, action.scriptId == entry.id, { onChange(action.copy(scriptId = entry.id)) })
    }
}
