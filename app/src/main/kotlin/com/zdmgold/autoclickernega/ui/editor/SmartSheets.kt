package com.zdmgold.autoclickernega.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import com.zdmgold.autoclickernega.R
import com.zdmgold.autoclickernega.core.model.BoolOp
import com.zdmgold.autoclickernega.core.model.Condition
import com.zdmgold.autoclickernega.core.model.Event
import com.zdmgold.autoclickernega.core.model.Script
import com.zdmgold.autoclickernega.ui.components.ChipIconButton
import com.zdmgold.autoclickernega.ui.components.ConditionChip
import com.zdmgold.autoclickernega.ui.components.NegaCard
import com.zdmgold.autoclickernega.ui.components.NegaRow
import com.zdmgold.autoclickernega.ui.components.NegaSheet
import com.zdmgold.autoclickernega.ui.components.NegaText
import com.zdmgold.autoclickernega.ui.components.NegaTextField
import com.zdmgold.autoclickernega.ui.components.PrimaryButton
import com.zdmgold.autoclickernega.ui.components.SecondaryButton
import com.zdmgold.autoclickernega.ui.components.Segmented
import com.zdmgold.autoclickernega.ui.components.pressable
import com.zdmgold.autoclickernega.ui.icons.AppIcons
import com.zdmgold.autoclickernega.ui.theme.NegaTheme
import com.zdmgold.autoclickernega.ui.theme.Tokens

private const val QUARTER_TURN = 90f

/** Shows whichever sheet of the Smart editor is open. Each sheet edits the script through [EditorViewModel.update]. */
@Composable
fun SmartSheets(
    viewModel: EditorViewModel,
    state: EditorUiState,
    script: Script,
    sheet: SmartSheet,
    onSheet: (SmartSheet) -> Unit,
) {
    when (sheet) {
        SmartSheet.None -> Unit
        is SmartSheet.Event -> EventSheet(viewModel, script, sheet.id, onSheet)
        is SmartSheet.PickCond -> ConditionKindSheet(viewModel, script, sheet.eventId, onSheet)
        is SmartSheet.Cond -> ConditionSheet(viewModel, state, script, sheet, onSheet)
        is SmartSheet.Language -> LanguageSheet(viewModel, script, sheet, onSheet)
        is SmartSheet.PickAct -> ActionKindSheet(viewModel, script, state, sheet.eventId, onSheet)
        is SmartSheet.Act -> ActionSheet(viewModel, script, sheet, onSheet)
        SmartSheet.Counters -> CountersSheet(viewModel, script) { onSheet(SmartSheet.None) }
        SmartSheet.Images -> ImagesSheet(viewModel, state, script) { onSheet(SmartSheet.None) }
    }
}

@Composable
private fun EventSheet(
    viewModel: EditorViewModel,
    script: Script,
    eventId: String,
    onSheet: (SmartSheet) -> Unit,
) {
    val event = SmartEditing.event(script, eventId)
    if (event == null) {
        onSheet(SmartSheet.None)
        return
    }
    val index = SmartEditing.events(script).indexOfFirst { it.id == eventId }
    NegaSheet(visible = true, onDismiss = { onSheet(SmartSheet.None) }) {
        SheetColumn {
            NegaText(eventTitle(event, index), style = NegaTheme.typography.title1)
            NegaTextField(
                value = event.name,
                onValueChange = { v -> viewModel.update { SmartEditing.rename(it, eventId, v) } },
                modifier = Modifier.fillMaxWidth(),
                label = stringResource(R.string.event_name),
            )
            NumberField(
                stringResource(R.string.event_cooldown),
                event.cooldownMs,
                { v -> viewModel.update { SmartEditing.setCooldown(it, eventId, v) } },
                resetKey = eventId,
            )
            ToggleRow(stringResource(R.string.event_enabled), event.enabled) { on ->
                viewModel.update { SmartEditing.setEnabled(it, eventId, on) }
            }
            SectionLabel(stringResource(R.string.event_priority_hint))
            ConditionsSection(viewModel, event, onSheet)
            ActionsSection(viewModel, script, event, onSheet)
            SecondaryButton(
                stringResource(R.string.event_delete),
                {
                    viewModel.update { SmartEditing.removeEvent(it, eventId) }
                    onSheet(SmartSheet.None)
                },
                Modifier.fillMaxWidth(),
                destructive = true,
                icon = AppIcons.Trash,
            )
            PrimaryButton(stringResource(R.string.action_done), { onSheet(SmartSheet.None) }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ColumnScope.ConditionsSection(
    viewModel: EditorViewModel,
    event: Event,
    onSheet: (SmartSheet) -> Unit,
) {
    SectionLabel(stringResource(R.string.event_conditions))
    if (event.whenExpr.items.size > 1) {
        Segmented(
            options = listOf(stringResource(R.string.event_op_and), stringResource(R.string.event_op_or)),
            selectedIndex = event.whenExpr.op.ordinal,
            onSelect = { i -> viewModel.update { SmartEditing.setOp(it, event.id, BoolOp.entries[i]) } },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    event.whenExpr.items.forEachIndexed { i, condition ->
        NegaCard(Modifier.fillMaxWidth()) {
            ConditionLine(condition) { onSheet(SmartSheet.Cond(event.id, i)) }
        }
    }
    SecondaryButton(
        stringResource(R.string.event_add_condition),
        { onSheet(SmartSheet.PickCond(event.id)) },
        Modifier.fillMaxWidth(),
        enabled = SmartEditing.canAddCondition(event),
        icon = AppIcons.Add,
    )
    if (!SmartEditing.canAddCondition(event)) SectionLabel(stringResource(R.string.event_condition_limit))
}

@Composable
private fun ConditionLine(
    condition: Condition,
    onClick: () -> Unit,
) {
    Box(Modifier.fillMaxWidth().pressable(onClick = onClick).padding(Tokens.Spacing.m)) {
        ConditionChip(condition)
    }
}

@Composable
private fun ColumnScope.ActionsSection(
    viewModel: EditorViewModel,
    script: Script,
    event: Event,
    onSheet: (SmartSheet) -> Unit,
) {
    SectionLabel(stringResource(R.string.event_actions))
    event.actions.forEachIndexed { i, action ->
        NegaCard(Modifier.fillMaxWidth()) {
            NegaRow(
                title = actionTitle(action, script),
                icon = action.iconRes(),
                onClick = { onSheet(SmartSheet.Act(event.id, i)) },
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Spacing.xs)) {
                        ChipIconButton(
                            AppIcons.ChevronLeft,
                            stringResource(R.string.action_move_up),
                            { viewModel.update { SmartEditing.moveAction(it, event.id, i, -1) } },
                            Modifier.rotate(QUARTER_TURN),
                            enabled = i > 0,
                        )
                        ChipIconButton(
                            AppIcons.ChevronRight,
                            stringResource(R.string.action_move_down),
                            { viewModel.update { SmartEditing.moveAction(it, event.id, i, 1) } },
                            Modifier.rotate(QUARTER_TURN),
                            enabled = i < event.actions.lastIndex,
                        )
                    }
                },
            )
        }
    }
    SecondaryButton(
        stringResource(R.string.event_add_action),
        { onSheet(SmartSheet.PickAct(event.id)) },
        Modifier.fillMaxWidth(),
        icon = AppIcons.Add,
    )
}

private val ConditionKindSubtitle =
    mapOf(
        ConditionKind.Image to R.string.cond_image_sub,
        ConditionKind.Text to R.string.cond_text_sub,
        ConditionKind.Color to R.string.cond_color_sub,
        ConditionKind.Number to R.string.cond_number_sub,
        ConditionKind.Timer to R.string.cond_timer_sub,
        ConditionKind.Counter to R.string.cond_counter_sub,
    )

fun ConditionKind.titleRes(): Int =
    when (this) {
        ConditionKind.Image -> R.string.cond_image
        ConditionKind.Text -> R.string.cond_text
        ConditionKind.Color -> R.string.cond_color
        ConditionKind.Number -> R.string.cond_number
        ConditionKind.Timer -> R.string.cond_timer
        ConditionKind.Counter -> R.string.cond_counter
    }

fun ConditionKind.iconRes(): Int =
    when (this) {
        ConditionKind.Image -> AppIcons.ImageTarget
        ConditionKind.Text -> AppIcons.TextTarget
        ConditionKind.Color -> AppIcons.ColorTarget
        ConditionKind.Number -> AppIcons.Search
        ConditionKind.Timer -> AppIcons.Timer
        ConditionKind.Counter -> AppIcons.Counter
    }

/** Choosing the kind of a new condition. An image needs a captured image, a counter condition needs a counter. */
@Composable
private fun ConditionKindSheet(
    viewModel: EditorViewModel,
    script: Script,
    eventId: String,
    onSheet: (SmartSheet) -> Unit,
) {
    val counterName = stringResource(R.string.counter_default, script.counters.size + 1)
    NegaSheet(visible = true, onDismiss = { onSheet(SmartSheet.Event(eventId)) }) {
        SheetColumn {
            NegaText(stringResource(R.string.cond_pick_title), style = NegaTheme.typography.title1)
            ConditionKind.entries.forEach { kind ->
                NegaCard(Modifier.fillMaxWidth()) {
                    NegaRow(
                        title = stringResource(kind.titleRes()),
                        subtitle = stringResource(ConditionKindSubtitle.getValue(kind)),
                        icon = kind.iconRes(),
                        onClick = {
                            if (kind == ConditionKind.Image && script.templates.isEmpty()) {
                                onSheet(SmartSheet.Images)
                            } else {
                                viewModel.update { s ->
                                    val base =
                                        if (kind ==
                                            ConditionKind.Counter
                                        ) {
                                            SmartEditing.ensureCounter(s, counterName)
                                        } else {
                                            s
                                        }
                                    SmartEditing
                                        .blankCondition(
                                            kind,
                                            base,
                                        )?.let { SmartEditing.addCondition(base, eventId, it) }
                                        ?: base
                                }
                                val count =
                                    SmartEditing
                                        .event(script, eventId)
                                        ?.whenExpr
                                        ?.items
                                        ?.size ?: 0
                                onSheet(SmartSheet.Cond(eventId, count))
                            }
                        },
                    )
                }
            }
        }
    }
}
