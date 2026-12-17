package com.zdmgold.autoclickernega.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.zdmgold.autoclickernega.R
import com.zdmgold.autoclickernega.core.model.Action
import com.zdmgold.autoclickernega.core.model.CounterOpKind
import com.zdmgold.autoclickernega.core.model.Event
import com.zdmgold.autoclickernega.core.model.Script
import com.zdmgold.autoclickernega.ui.components.ChipIconButton
import com.zdmgold.autoclickernega.ui.components.EmptyState
import com.zdmgold.autoclickernega.ui.components.NegaCard
import com.zdmgold.autoclickernega.ui.components.NegaRow
import com.zdmgold.autoclickernega.ui.components.SecondaryButton
import com.zdmgold.autoclickernega.ui.components.SectionHeader
import com.zdmgold.autoclickernega.ui.icons.AppIcons
import com.zdmgold.autoclickernega.ui.theme.Tokens

/** Which sheet of the Smart editor is open. Only one is shown at a time, and each knows where Back goes. */
sealed interface SmartSheet {
    data object None : SmartSheet

    data class Event(
        val id: String,
    ) : SmartSheet

    data class Cond(
        val eventId: String,
        val index: Int,
    ) : SmartSheet

    data class Act(
        val eventId: String,
        val index: Int,
    ) : SmartSheet

    data class PickCond(
        val eventId: String,
    ) : SmartSheet

    data class PickAct(
        val eventId: String,
    ) : SmartSheet

    data class Language(
        val back: Cond,
    ) : SmartSheet

    data object Counters : SmartSheet

    data object Images : SmartSheet
}

/** Keeps the open Smart sheet across a rotation or a process restart, as plain values the system can store. */
val SmartSheetSaver: Saver<SmartSheet, List<Any>> =
    Saver(
        save = { sheet ->
            when (sheet) {
                SmartSheet.None -> listOf("none")
                is SmartSheet.Event -> listOf("event", sheet.id)
                is SmartSheet.Cond -> listOf("cond", sheet.eventId, sheet.index)
                is SmartSheet.Act -> listOf("act", sheet.eventId, sheet.index)
                is SmartSheet.PickCond -> listOf("pickCond", sheet.eventId)
                is SmartSheet.PickAct -> listOf("pickAct", sheet.eventId)
                is SmartSheet.Language -> listOf("language", sheet.back.eventId, sheet.back.index)
                SmartSheet.Counters -> listOf("counters")
                SmartSheet.Images -> listOf("images")
            }
        },
        restore = { saved ->
            when (saved.firstOrNull()) {
                "event" -> SmartSheet.Event(saved[1] as String)
                "cond" -> SmartSheet.Cond(saved[1] as String, saved[2] as Int)
                "act" -> SmartSheet.Act(saved[1] as String, saved[2] as Int)
                "pickCond" -> SmartSheet.PickCond(saved[1] as String)
                "pickAct" -> SmartSheet.PickAct(saved[1] as String)
                "language" -> SmartSheet.Language(SmartSheet.Cond(saved[1] as String, saved[2] as Int))
                "counters" -> SmartSheet.Counters
                "images" -> SmartSheet.Images
                else -> SmartSheet.None
            }
        },
    )

private const val QUARTER_TURN = 90f

/** The event name, or "Event 3" for one without a name. */
@Composable
fun eventTitle(
    event: Event,
    index: Int,
): String = event.name.ifBlank { stringResource(R.string.smart_event_default, index + 1) }

/** The one-line name of an action in an event. */
@Composable
fun actionTitle(
    action: Action,
    script: Script,
): String =
    when (action) {
        is Action.Tap, is Action.Swipe, is Action.Curve, is Action.Multi, is Action.Wait -> {
            stepTitle(action)
        }

        is Action.CounterOp -> {
            val name =
                script.counters
                    .firstOrNull { it.id == action.id }
                    ?.name
                    .orEmpty()
            when (action.op) {
                CounterOpKind.Add -> stringResource(R.string.act_counter_add, name, action.value)
                CounterOpKind.Subtract -> stringResource(R.string.act_counter_sub_title, name, action.value)
                CounterOpKind.Set -> stringResource(R.string.act_counter_set, name, action.value)
            }
        }

        is Action.RunScript -> {
            stringResource(R.string.act_run_title, action.scriptId.ifBlank { stringResource(R.string.act_run_none) })
        }

        Action.Stop -> {
            stringResource(R.string.act_stop_title)
        }
    }

/** The icon of an action. */
fun Action.iconRes(): Int =
    when (this) {
        is Action.Tap -> AppIcons.Tap
        is Action.Swipe -> AppIcons.Swipe
        is Action.Curve -> AppIcons.Curve
        is Action.Multi -> AppIcons.Multi
        is Action.Wait -> AppIcons.Timer
        is Action.CounterOp -> AppIcons.Counter
        is Action.RunScript -> AppIcons.Branch
        Action.Stop -> AppIcons.Stop
    }

/** The list part of the Smart editor: events with priority controls, then the counters and images shelves. */
fun LazyListScope.smartItems(
    script: Script,
    onSheet: (SmartSheet) -> Unit,
    onAddEvent: () -> Unit,
    onMoveEvent: (String, Int) -> Unit,
) {
    val events = SmartEditing.events(script)
    item(key = "events-header") { SectionHeader(stringResource(R.string.smart_events_header)) }
    if (events.isEmpty()) {
        item(
            key = "events-empty",
        ) { EmptyState(title = stringResource(R.string.smart_no_events), icon = AppIcons.Branch) }
    }
    itemsIndexed(events, key = { _, e -> "event-${e.id}" }) { index, event ->
        EventRow(
            event,
            index,
            index == 0,
            index == events.lastIndex,
            { onSheet(SmartSheet.Event(event.id)) },
        ) { delta ->
            onMoveEvent(event.id, delta)
        }
    }
    item(key = "add-event") {
        SecondaryButton(
            label = stringResource(R.string.smart_add_event),
            onClick = onAddEvent,
            modifier = Modifier.fillMaxWidth(),
            enabled = SmartEditing.canAddEvent(script),
            icon = AppIcons.Add,
        )
    }
    item(key = "shelves") { Shelves(script, onSheet) }
}

@Composable
private fun EventRow(
    event: Event,
    index: Int,
    first: Boolean,
    last: Boolean,
    onOpen: () -> Unit,
    onMove: (Int) -> Unit,
) {
    val resources = LocalContext.current.resources
    val conditions = event.whenExpr.items.size
    val actions = event.actions.size
    val summary =
        listOf(
            resources.getQuantityString(R.plurals.smart_conditions, conditions, conditions),
            resources.getQuantityString(R.plurals.smart_actions, actions, actions),
        ).joinToString(" · ")
    NegaCard(Modifier.fillMaxWidth()) {
        NegaRow(
            title = eventTitle(event, index),
            subtitle = if (event.enabled) summary else summary + " · " + stringResource(R.string.smart_event_off),
            icon = AppIcons.Branch,
            onClick = onOpen,
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Spacing.xs)) {
                    ChipIconButton(
                        AppIcons.ChevronLeft,
                        stringResource(R.string.action_move_up),
                        { onMove(-1) },
                        Modifier.rotate(QUARTER_TURN),
                        enabled = !first,
                    )
                    ChipIconButton(
                        AppIcons.ChevronRight,
                        stringResource(R.string.action_move_down),
                        { onMove(1) },
                        Modifier.rotate(QUARTER_TURN),
                        enabled = !last,
                    )
                }
            },
        )
    }
}

@Composable
private fun Shelves(
    script: Script,
    onSheet: (SmartSheet) -> Unit,
) {
    val resources = LocalContext.current.resources
    val counters = script.counters.size
    val images = script.templates.size
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.Spacing.s)) {
        NegaCard(Modifier.fillMaxWidth()) {
            NegaRow(
                title = stringResource(R.string.smart_counters),
                subtitle = resources.getQuantityString(R.plurals.smart_counter_count, counters, counters),
                icon = AppIcons.Counter,
                onClick = { onSheet(SmartSheet.Counters) },
            )
        }
        NegaCard(Modifier.fillMaxWidth()) {
            NegaRow(
                title = stringResource(R.string.smart_images),
                subtitle = resources.getQuantityString(R.plurals.smart_image_count, images, images),
                icon = AppIcons.ImageTarget,
                onClick = { onSheet(SmartSheet.Images) },
            )
        }
    }
}
