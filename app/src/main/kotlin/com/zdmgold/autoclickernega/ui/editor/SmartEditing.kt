package com.zdmgold.autoclickernega.ui.editor

import com.zdmgold.autoclickernega.core.model.Action
import com.zdmgold.autoclickernega.core.model.AppSettings
import com.zdmgold.autoclickernega.core.model.BoolOp
import com.zdmgold.autoclickernega.core.model.Comparison
import com.zdmgold.autoclickernega.core.model.Condition
import com.zdmgold.autoclickernega.core.model.CounterDef
import com.zdmgold.autoclickernega.core.model.CounterOpKind
import com.zdmgold.autoclickernega.core.model.Event
import com.zdmgold.autoclickernega.core.model.Expr
import com.zdmgold.autoclickernega.core.model.Limits
import com.zdmgold.autoclickernega.core.model.Point
import com.zdmgold.autoclickernega.core.model.Rect
import com.zdmgold.autoclickernega.core.model.ScreenSpec
import com.zdmgold.autoclickernega.core.model.Script
import com.zdmgold.autoclickernega.core.model.ScriptBody
import com.zdmgold.autoclickernega.core.model.Target
import com.zdmgold.autoclickernega.core.model.TemplateRef
import com.zdmgold.autoclickernega.core.model.TimerSince

/** The kinds of condition an event can use. */
enum class ConditionKind { Image, Text, Color, Number, Timer, Counter }

fun Condition.conditionKind(): ConditionKind =
    when (this) {
        is Condition.Image -> ConditionKind.Image
        is Condition.Text -> ConditionKind.Text
        is Condition.Color -> ConditionKind.Color
        is Condition.Number -> ConditionKind.Number
        is Condition.Timer -> ConditionKind.Timer
        is Condition.Counter -> ConditionKind.Counter
    }

/** The kinds of action an event can run, which adds the match tap, counters, other scripts and stop to the steps. */
enum class ActionKind { Tap, TapMatch, Swipe, Curve, Multi, Wait, Counter, RunScript, Stop }

fun Action.actionKind(): ActionKind =
    when (this) {
        is Action.Tap -> if (at is Target.AtMatch) ActionKind.TapMatch else ActionKind.Tap
        is Action.Swipe -> ActionKind.Swipe
        is Action.Curve -> ActionKind.Curve
        is Action.Multi -> ActionKind.Multi
        is Action.Wait -> ActionKind.Wait
        is Action.CounterOp -> ActionKind.Counter
        is Action.RunScript -> ActionKind.RunScript
        Action.Stop -> ActionKind.Stop
    }

/**
 * Editing a Smart script as plain functions on immutable data. Events are kept in priority order and renumbered
 * after every change. Removing something that others depend on takes the dependants with it, so a script that was
 * valid stays valid.
 */
@Suppress("TooManyFunctions") // A table of small pure editing rules, each tested on its own.
object SmartEditing {
    private const val DEFAULT_TIMER_MS = 1000L
    private const val NUMBER_REGION_LEFT = 0.25
    private const val NUMBER_REGION_RIGHT = 0.75
    private const val NUMBER_REGION_TOP = 0.45
    private const val NUMBER_REGION_BOTTOM = 0.55
    private const val WHITE = 0xFFFFFF
    private const val HALF = 0.5

    fun events(script: Script): List<Event> = (script.body as? ScriptBody.Smart)?.events.orEmpty()

    /** True for an event with a positive image or text condition, the only kind that can tap "at the match". */
    fun hasAnchor(event: Event): Boolean =
        event.whenExpr.items.any { (it is Condition.Image || it is Condition.Text) && !it.negate }

    fun canAddEvent(script: Script): Boolean = events(script).size < Limits.MAX_ITEMS

    /** The id the next new event will get. */
    fun nextEventId(script: Script): String = nextId("e", events(script).map { it.id }.toSet())

    private fun nextId(
        prefix: String,
        used: Set<String>,
    ): String = generateSequence(1) { it + 1 }.map { "$prefix$it" }.first { it !in used }

    /** Puts the events in order, renumbers priorities from 1, and settles actions that lost their anchor. */
    private fun withEvents(
        script: Script,
        events: List<Event>,
    ): Script =
        script.copy(
            body = ScriptBody.Smart(events.mapIndexed { i, e -> settle(script.screen, e.copy(priority = i + 1)) }),
        )

    /** An event without an image or text anchor cannot tap at a match, so those taps move to the screen centre. */
    private fun settle(
        screen: ScreenSpec,
        event: Event,
    ): Event {
        if (hasAnchor(event)) return event
        val centre = Target.At(Point((screen.w * HALF).toInt(), (screen.h * HALF).toInt()))
        return event.copy(
            actions =
                event.actions.map { a ->
                    if (a is Action.Tap && a.at is Target.AtMatch) a.copy(at = centre) else a
                },
        )
    }

    private fun updateEvent(
        script: Script,
        eventId: String,
        transform: (Event) -> Event,
    ): Script {
        val list = events(script)
        if (list.none { it.id == eventId }) return script
        return withEvents(script, list.map { if (it.id == eventId) transform(it) else it })
    }

    fun event(
        script: Script,
        eventId: String,
    ): Event? = events(script).firstOrNull { it.id == eventId }

    // Events

    /** A new event last in priority, with a condition that is already true so it is valid until edited. */
    fun addEvent(
        script: Script,
        name: String,
    ): Script {
        if (!canAddEvent(script)) return script
        val event =
            Event(
                id = nextEventId(script),
                name = name,
                priority = events(script).size + 1,
                whenExpr = Expr(BoolOp.And, listOf(defaultTimer())),
                actions = emptyList(),
            )
        return withEvents(script, events(script) + event)
    }

    fun replaceEvent(
        script: Script,
        event: Event,
    ): Script = updateEvent(script, event.id) { event }

    /** Removes the event, and the timer conditions of other events that waited on it. */
    fun removeEvent(
        script: Script,
        eventId: String,
    ): Script {
        val rest = events(script).filter { it.id != eventId }.map { dropEventReferences(it, eventId) }
        return withEvents(script, rest)
    }

    private fun dropEventReferences(
        event: Event,
        eventId: String,
    ): Event {
        val kept =
            event.whenExpr.items.filterNot {
                it is Condition.Timer &&
                    (it.since as? TimerSince.EventFired)?.eventId == eventId
            }
        return if (kept.size == event.whenExpr.items.size) {
            event
        } else {
            event.copy(whenExpr = event.whenExpr.copy(items = kept.ifEmpty { listOf(defaultTimer()) }))
        }
    }

    /** Moves an event up (negative) or down (positive) in priority. Edges do nothing. */
    fun moveEvent(
        script: Script,
        eventId: String,
        delta: Int,
    ): Script {
        val list = events(script)
        val index = list.indexOfFirst { it.id == eventId }
        val target = index + delta
        if (index < 0 || target !in list.indices) return script
        val moved = list.toMutableList()
        moved.add(target, moved.removeAt(index))
        return withEvents(script, moved)
    }

    fun setCooldown(
        script: Script,
        eventId: String,
        ms: Long,
    ): Script = updateEvent(script, eventId) { it.copy(cooldownMs = ms.coerceAtLeast(0)) }

    fun setEnabled(
        script: Script,
        eventId: String,
        enabled: Boolean,
    ): Script = updateEvent(script, eventId) { it.copy(enabled = enabled) }

    fun rename(
        script: Script,
        eventId: String,
        name: String,
    ): Script = updateEvent(script, eventId) { it.copy(name = name) }

    // Conditions

    private fun defaultTimer() = Condition.Timer(TimerSince.RunStart, Comparison.Gte, DEFAULT_TIMER_MS)

    fun canAddCondition(event: Event): Boolean = event.whenExpr.items.size < Limits.MAX_CONDITIONS + 1

    fun setOp(
        script: Script,
        eventId: String,
        op: BoolOp,
    ): Script = updateEvent(script, eventId) { it.copy(whenExpr = it.whenExpr.copy(op = op)) }

    fun addCondition(
        script: Script,
        eventId: String,
        condition: Condition,
    ): Script =
        updateEvent(script, eventId) {
            if (canAddCondition(it)) it.copy(whenExpr = it.whenExpr.copy(items = it.whenExpr.items + condition)) else it
        }

    fun replaceCondition(
        script: Script,
        eventId: String,
        index: Int,
        condition: Condition,
    ): Script =
        updateEvent(script, eventId) { e ->
            if (index !in e.whenExpr.items.indices) {
                e
            } else {
                e.copy(
                    whenExpr =
                        e.whenExpr.copy(
                            items =
                                e.whenExpr.items
                                    .toMutableList()
                                    .also { it[index] = condition },
                        ),
                )
            }
        }

    /** Removes a condition. An event always keeps at least one, so the last one cannot be removed. */
    fun removeCondition(
        script: Script,
        eventId: String,
        index: Int,
    ): Script =
        updateEvent(script, eventId) { e ->
            val items = e.whenExpr.items
            if (index !in items.indices ||
                items.size <= 1
            ) {
                e
            } else {
                e.copy(whenExpr = e.whenExpr.copy(items = items - items[index]))
            }
        }

    // Actions

    fun addAction(
        script: Script,
        eventId: String,
        action: Action,
    ): Script =
        updateEvent(script, eventId) {
            if (it.actions.size < Limits.MAX_ITEMS) it.copy(actions = it.actions + action) else it
        }

    fun replaceAction(
        script: Script,
        eventId: String,
        index: Int,
        action: Action,
    ): Script =
        updateEvent(script, eventId) { e ->
            if (index !in
                e.actions.indices
            ) {
                e
            } else {
                e.copy(actions = e.actions.toMutableList().also { it[index] = action })
            }
        }

    fun removeAction(
        script: Script,
        eventId: String,
        index: Int,
    ): Script =
        updateEvent(script, eventId) { e ->
            if (index !in
                e.actions.indices
            ) {
                e
            } else {
                e.copy(actions = e.actions.toMutableList().also { it.removeAt(index) })
            }
        }

    fun moveAction(
        script: Script,
        eventId: String,
        index: Int,
        delta: Int,
    ): Script =
        updateEvent(script, eventId) { e ->
            val target = index + delta
            if (index !in e.actions.indices || target !in e.actions.indices) {
                e
            } else {
                e.copy(actions = e.actions.toMutableList().also { it.add(target, it.removeAt(index)) })
            }
        }

    // Counters

    fun canAddCounter(script: Script): Boolean = script.counters.size < Limits.MAX_ITEMS

    fun addCounter(
        script: Script,
        name: String,
    ): Script {
        if (!canAddCounter(script)) return script
        val id = nextId("c", script.counters.map { it.id }.toSet())
        return script.copy(counters = script.counters + CounterDef(id, name))
    }

    /** A script with at least one counter, creating one named [defaultName] when there is none. */
    fun ensureCounter(
        script: Script,
        defaultName: String,
    ): Script = if (script.counters.isEmpty()) addCounter(script, defaultName) else script

    fun renameCounter(
        script: Script,
        id: String,
        name: String,
    ): Script = script.copy(counters = script.counters.map { if (it.id == id) it.copy(name = name) else it })

    fun setCounterStart(
        script: Script,
        id: String,
        start: Int,
    ): Script = script.copy(counters = script.counters.map { if (it.id == id) it.copy(start = start) else it })

    /** Removes a counter, the conditions that compared it and the actions that changed it. */
    fun removeCounter(
        script: Script,
        id: String,
    ): Script {
        val without = script.copy(counters = script.counters.filterNot { it.id == id })
        val cleaned =
            events(without).map { e ->
                val items = e.whenExpr.items.filterNot { it is Condition.Counter && it.id == id }
                e.copy(
                    whenExpr = e.whenExpr.copy(items = items.ifEmpty { listOf(defaultTimer()) }),
                    actions = e.actions.filterNot { it is Action.CounterOp && it.id == id },
                )
            }
        return withEvents(without, cleaned)
    }

    /** How many conditions and actions use the counter, to warn before removing it. */
    fun counterUses(
        script: Script,
        id: String,
    ): Int =
        events(script).sumOf { e ->
            e.whenExpr.items.count { it is Condition.Counter && it.id == id } +
                e.actions.count { it is Action.CounterOp && it.id == id }
        }

    // Image targets

    fun canAddTemplate(script: Script): Boolean = script.templates.size < Limits.MAX_TEMPLATES

    /** The id for the next captured image. */
    fun nextTemplateId(script: Script): String = nextId("t", script.templates.keys)

    fun addTemplate(
        script: Script,
        ref: TemplateRef,
    ): Script = if (canAddTemplate(script)) script.copy(templates = script.templates + (ref.id to ref)) else script

    /** Removes an image, and every image condition that looked for it. */
    fun removeTemplate(
        script: Script,
        id: String,
    ): Script {
        val without = script.copy(templates = script.templates - id)
        val cleaned =
            events(without).map { e ->
                val items = e.whenExpr.items.filterNot { it is Condition.Image && it.template == id }
                e.copy(whenExpr = e.whenExpr.copy(items = items.ifEmpty { listOf(defaultTimer()) }))
            }
        return withEvents(without, cleaned)
    }

    fun templateUses(
        script: Script,
        id: String,
    ): Int = events(script).sumOf { e -> e.whenExpr.items.count { it is Condition.Image && it.template == id } }

    // New things

    /** A new condition of [kind] with sensible values. Null for an image or a counter when the script has none yet. */
    fun blankCondition(
        kind: ConditionKind,
        script: Script,
    ): Condition? {
        val s = script.screen
        return when (kind) {
            ConditionKind.Image -> {
                script.templates.keys
                    .firstOrNull()
                    ?.let { Condition.Image(it) }
            }

            ConditionKind.Text -> {
                Condition.Text(text = "")
            }

            ConditionKind.Color -> {
                Condition.Color(Point((s.w * HALF).toInt(), (s.h * HALF).toInt()), WHITE)
            }

            ConditionKind.Number -> {
                Condition.Number(
                    Rect(
                        (s.w * NUMBER_REGION_LEFT).toInt(),
                        (s.h * NUMBER_REGION_TOP).toInt(),
                        (s.w * NUMBER_REGION_RIGHT).toInt(),
                        (s.h * NUMBER_REGION_BOTTOM).toInt(),
                    ),
                    Comparison.Gte,
                    0.0,
                )
            }

            ConditionKind.Timer -> {
                defaultTimer()
            }

            ConditionKind.Counter -> {
                script.counters.firstOrNull()?.let { Condition.Counter(it.id, Comparison.Lt, 1) }
            }
        }
    }

    /** A new action of [kind]. Null for a counter action when the script has no counter yet. */
    fun blankAction(
        kind: ActionKind,
        script: Script,
        defaults: AppSettings,
    ): Action? =
        when (kind) {
            ActionKind.Tap -> {
                SimpleEditing.blankStep(StepKind.Tap, script.screen, defaults)
            }

            ActionKind.TapMatch -> {
                Action.Tap(
                    at = Target.AtMatch(Point(0, 0)),
                    intervalMs = Limits.clampInterval(defaults.defaultIntervalMs),
                )
            }

            ActionKind.Swipe -> {
                SimpleEditing.blankStep(StepKind.Swipe, script.screen, defaults)
            }

            ActionKind.Curve -> {
                SimpleEditing.blankStep(StepKind.Curve, script.screen, defaults)
            }

            ActionKind.Multi -> {
                SimpleEditing.blankStep(StepKind.Multi, script.screen, defaults)
            }

            ActionKind.Wait -> {
                SimpleEditing.blankStep(StepKind.Wait, script.screen, defaults)
            }

            ActionKind.Counter -> {
                script.counters.firstOrNull()?.let { Action.CounterOp(it.id, CounterOpKind.Add, 1) }
            }

            ActionKind.RunScript -> {
                Action.RunScript("")
            }

            ActionKind.Stop -> {
                Action.Stop
            }
        }

    /** An empty Smart script with the user's defaults. */
    fun newScript(
        name: String,
        screen: ScreenSpec,
        defaults: AppSettings,
    ): Script = SimpleEditing.newScript(name, screen, defaults).copy(body = ScriptBody.Smart(emptyList()))
}
