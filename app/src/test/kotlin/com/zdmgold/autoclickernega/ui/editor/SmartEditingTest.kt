package com.zdmgold.autoclickernega.ui.editor

import com.zdmgold.autoclickernega.core.model.Action
import com.zdmgold.autoclickernega.core.model.AppSettings
import com.zdmgold.autoclickernega.core.model.BoolOp
import com.zdmgold.autoclickernega.core.model.Comparison
import com.zdmgold.autoclickernega.core.model.Condition
import com.zdmgold.autoclickernega.core.model.CounterOpKind
import com.zdmgold.autoclickernega.core.model.Limits
import com.zdmgold.autoclickernega.core.model.Point
import com.zdmgold.autoclickernega.core.model.ScreenSpec
import com.zdmgold.autoclickernega.core.model.Script
import com.zdmgold.autoclickernega.core.model.Target
import com.zdmgold.autoclickernega.core.model.TemplateRef
import com.zdmgold.autoclickernega.core.model.TimerSince
import com.zdmgold.autoclickernega.core.result.Outcome
import com.zdmgold.autoclickernega.core.script.ScriptValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartEditingTest {
    private val screen = ScreenSpec(1080, 2400, 420)
    private val defaults = AppSettings()
    private val empty = SmartEditing.newScript("Smart", screen, defaults)

    private fun withEvents(count: Int): Script {
        var s = empty
        repeat(count) { s = SmartEditing.addEvent(s, "Event ${it + 1}") }
        return s
    }

    private fun ids(s: Script) = SmartEditing.events(s).map { it.id }

    private fun valid(s: Script) = ScriptValidator.validate(s) is Outcome.Success

    private fun withImage(s: Script) = SmartEditing.addTemplate(s, TemplateRef("t1", "t1.png", 96, 64, 420))

    @Test
    fun aNewSmartScriptHasNoEvents() {
        assertTrue(SmartEditing.events(empty).isEmpty())
    }

    @Test
    fun aNewEventIsValidAtOnceAndLastInPriority() {
        val s = withEvents(3)
        assertEquals(listOf("e1", "e2", "e3"), ids(s))
        assertEquals(listOf(1, 2, 3), SmartEditing.events(s).map { it.priority })
        assertTrue(valid(s))
    }

    @Test
    fun eventIdsAreNotReusedWhileInUse() {
        val s = SmartEditing.addEvent(SmartEditing.removeEvent(withEvents(3), "e2"), "Again")
        assertEquals(listOf("e1", "e3", "e2"), ids(s))
    }

    @Test
    fun theNextEventIdIsTheOneAddEventUses() {
        val s = withEvents(2)
        val expected = SmartEditing.nextEventId(s)
        assertEquals(expected, SmartEditing.events(SmartEditing.addEvent(s, "x")).last().id)
    }

    @Test
    fun movingAnEventRenumbersPriorities() {
        val s = SmartEditing.moveEvent(withEvents(3), "e3", -2)
        assertEquals(listOf("e3", "e1", "e2"), ids(s))
        assertEquals(listOf(1, 2, 3), SmartEditing.events(s).map { it.priority })
        val same = withEvents(2)
        assertSame(same, SmartEditing.moveEvent(same, "e1", -1))
        assertSame(same, SmartEditing.moveEvent(same, "e9", 1))
    }

    @Test
    fun removingAnEventDropsTimersThatWaitedOnIt() {
        var s = withEvents(2)
        s = SmartEditing.addCondition(s, "e2", Condition.Timer(TimerSince.EventFired("e1"), Comparison.Lt, 5000))
        assertTrue(valid(s))
        val after = SmartEditing.removeEvent(s, "e1")
        assertEquals(1, SmartEditing.events(after).size)
        assertTrue(valid(after))
        assertTrue(
            SmartEditing.events(after).single().whenExpr.items.none {
                it is Condition.Timer &&
                    it.since is TimerSince.EventFired
            },
        )
    }

    @Test
    fun cooldownIsNeverNegativeAndEnabledAndNameChange() {
        var s = withEvents(1)
        s = SmartEditing.setCooldown(s, "e1", -5)
        assertEquals(0L, SmartEditing.event(s, "e1")!!.cooldownMs)
        s = SmartEditing.setCooldown(s, "e1", 750)
        s = SmartEditing.setEnabled(s, "e1", false)
        s = SmartEditing.rename(s, "e1", "Collect")
        val e = SmartEditing.event(s, "e1")!!
        assertEquals(750L, e.cooldownMs)
        assertFalse(e.enabled)
        assertEquals("Collect", e.name)
    }

    @Test
    fun anEventHoldsAtMostThreeConditionsAndAlwaysAtLeastOne() {
        var s = withEvents(1)
        repeat(5) { s = SmartEditing.addCondition(s, "e1", Condition.Timer(TimerSince.RunStart, Comparison.Gte, 10)) }
        assertEquals(
            Limits.MAX_CONDITIONS,
            SmartEditing
                .event(s, "e1")!!
                .whenExpr.items.size,
        )
        repeat(5) { s = SmartEditing.removeCondition(s, "e1", 0) }
        assertEquals(
            1,
            SmartEditing
                .event(s, "e1")!!
                .whenExpr.items.size,
        )
    }

    @Test
    fun theOperatorAndConditionReplacementWork() {
        var s = withEvents(1)
        s = SmartEditing.setOp(s, "e1", BoolOp.Or)
        s = SmartEditing.replaceCondition(s, "e1", 0, Condition.Text("Collect"))
        val e = SmartEditing.event(s, "e1")!!
        assertEquals(BoolOp.Or, e.whenExpr.op)
        assertEquals(Condition.Text("Collect"), e.whenExpr.items.single())
    }

    @Test
    fun actionsAddMoveReplaceRemove() {
        var s = withEvents(1)
        s = SmartEditing.addAction(s, "e1", Action.Wait(1))
        s = SmartEditing.addAction(s, "e1", Action.Wait(2))
        s = SmartEditing.addAction(s, "e1", Action.Wait(3))
        s = SmartEditing.moveAction(s, "e1", 2, -2)
        assertEquals(listOf(3L, 1L, 2L), SmartEditing.event(s, "e1")!!.actions.map { (it as Action.Wait).ms })
        s = SmartEditing.replaceAction(s, "e1", 0, Action.Wait(9))
        s = SmartEditing.removeAction(s, "e1", 1)
        assertEquals(listOf(9L, 2L), SmartEditing.event(s, "e1")!!.actions.map { (it as Action.Wait).ms })
    }

    @Test
    fun aTapAtTheMatchNeedsAPositiveImageOrTextAnchor() {
        var s = withImage(withEvents(1))
        s = SmartEditing.replaceCondition(s, "e1", 0, Condition.Image("t1"))
        s = SmartEditing.addAction(s, "e1", SmartEditing.blankAction(ActionKind.TapMatch, s, defaults)!!)
        assertTrue(valid(s))
        // Removing the anchor turns the tap at the match into a tap at the centre, so the script stays valid.
        val after = SmartEditing.replaceCondition(s, "e1", 0, Condition.Timer(TimerSince.RunStart, Comparison.Gte, 1))
        val tap = SmartEditing.event(after, "e1")!!.actions.single() as Action.Tap
        assertEquals(Target.At(Point(540, 1200)), tap.at)
        assertTrue(valid(after))
        // A negated image is not an anchor either.
        val negated = SmartEditing.replaceCondition(s, "e1", 0, Condition.Image("t1", negate = true))
        assertTrue((SmartEditing.event(negated, "e1")!!.actions.single() as Action.Tap).at is Target.At)
    }

    @Test
    fun countersGetUniqueIdsAndAreRenamedAndStarted() {
        var s = SmartEditing.addCounter(empty, "Collected")
        s = SmartEditing.addCounter(s, "Misses")
        assertEquals(listOf("c1", "c2"), s.counters.map { it.id })
        s = SmartEditing.renameCounter(s, "c1", "Rewards")
        s = SmartEditing.setCounterStart(s, "c1", 5)
        assertEquals("Rewards", s.counters[0].name)
        assertEquals(5, s.counters[0].start)
        assertSame(s, SmartEditing.ensureCounter(s, "x"))
        assertEquals(1, SmartEditing.ensureCounter(empty, "Counter 1").counters.size)
    }

    @Test
    fun removingACounterTakesItsConditionsAndActionsWithIt() {
        var s = SmartEditing.ensureCounter(withEvents(1), "Counter 1")
        s = SmartEditing.addCondition(s, "e1", Condition.Counter("c1", Comparison.Lt, 5))
        s = SmartEditing.addAction(s, "e1", Action.CounterOp("c1", CounterOpKind.Add, 1))
        assertEquals(2, SmartEditing.counterUses(s, "c1"))
        assertTrue(valid(s))
        val after = SmartEditing.removeCounter(s, "c1")
        assertTrue(after.counters.isEmpty())
        val e = SmartEditing.event(after, "e1")!!
        assertTrue(e.actions.isEmpty())
        assertTrue(e.whenExpr.items.none { it is Condition.Counter })
        assertTrue(valid(after))
    }

    @Test
    fun anEventThatOnlyUsedTheCounterGetsASafeCondition() {
        var s = SmartEditing.ensureCounter(withEvents(1), "Counter 1")
        s = SmartEditing.replaceCondition(s, "e1", 0, Condition.Counter("c1", Comparison.Gte, 3))
        val after = SmartEditing.removeCounter(s, "c1")
        assertEquals(
            1,
            SmartEditing
                .event(after, "e1")!!
                .whenExpr.items.size,
        )
        assertTrue(valid(after))
    }

    @Test
    fun imagesAreAddedWithNewIdsAndRemovedWithTheirConditions() {
        var s = withImage(withEvents(1))
        assertEquals("t2", SmartEditing.nextTemplateId(s))
        s = SmartEditing.replaceCondition(s, "e1", 0, Condition.Image("t1"))
        assertEquals(1, SmartEditing.templateUses(s, "t1"))
        assertTrue(valid(s))
        val after = SmartEditing.removeTemplate(s, "t1")
        assertTrue(after.templates.isEmpty())
        assertTrue(valid(after))
    }

    @Test
    fun templatesStopAtTheLimit() {
        var s = empty
        repeat(Limits.MAX_TEMPLATES + 3) { i ->
            s =
                SmartEditing.addTemplate(s, TemplateRef("t$i", "t$i.png", 10, 10, 420))
        }
        assertEquals(Limits.MAX_TEMPLATES, s.templates.size)
        assertFalse(SmartEditing.canAddTemplate(s))
    }

    @Test
    fun blankConditionsAndActionsExistOnlyWhenTheyCanBeValid() {
        assertNull(SmartEditing.blankCondition(ConditionKind.Image, empty))
        assertNotNull(SmartEditing.blankCondition(ConditionKind.Image, withImage(empty)))
        assertNull(SmartEditing.blankCondition(ConditionKind.Counter, empty))
        assertNull(SmartEditing.blankAction(ActionKind.Counter, empty, defaults))
        listOf(ConditionKind.Text, ConditionKind.Color, ConditionKind.Number, ConditionKind.Timer).forEach {
            assertNotNull("$it", SmartEditing.blankCondition(it, empty))
        }
    }

    @Test
    fun everyBlankConditionAndActionKeepsAFilledScriptValid() {
        var base = SmartEditing.ensureCounter(withImage(withEvents(1)), "Counter 1")
        base = SmartEditing.replaceCondition(base, "e1", 0, Condition.Image("t1"))
        ConditionKind.entries.forEach { kind ->
            val c = SmartEditing.blankCondition(kind, base) ?: error("no blank $kind")
            val filled = if (c is Condition.Text) c.copy(text = "ok") else c
            val s = SmartEditing.replaceCondition(base, "e1", 0, filled)
            assertTrue("$kind: ${ScriptValidator.validate(s)}", valid(s))
        }
        ActionKind.entries.filter { it != ActionKind.RunScript }.forEach { kind ->
            val a = SmartEditing.blankAction(kind, base, defaults) ?: error("no blank $kind")
            val s = SmartEditing.addAction(base, "e1", a)
            assertTrue("$kind: ${ScriptValidator.validate(s)}", valid(s))
        }
    }

    @Test
    fun theEventListHasALimit() {
        var s = empty
        repeat(Limits.MAX_ITEMS + 2) { s = SmartEditing.addEvent(s, "e") }
        assertEquals(Limits.MAX_ITEMS, SmartEditing.events(s).size)
        assertFalse(SmartEditing.canAddEvent(s))
    }

    @Test
    fun kindsAreReportedForEveryConditionAndAction() {
        assertEquals(ConditionKind.Image, Condition.Image("t").conditionKind())
        assertEquals(ConditionKind.Counter, Condition.Counter("c", Comparison.Eq, 1).conditionKind())
        assertEquals(ActionKind.TapMatch, Action.Tap(at = Target.AtMatch(Point(0, 0))).actionKind())
        assertEquals(ActionKind.Tap, Action.Tap(at = Target.At(Point(1, 1))).actionKind())
        assertEquals(ActionKind.Stop, Action.Stop.actionKind())
    }
}
