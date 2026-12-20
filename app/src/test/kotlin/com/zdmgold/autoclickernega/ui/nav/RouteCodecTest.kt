package com.zdmgold.autoclickernega.ui.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RouteCodecTest {
    private val everyRoute =
        listOf(
            Route.Onboarding,
            Route.Home,
            Route.Editor(null, false),
            Route.Editor(null, true),
            Route.Editor("3f2a-9c", false),
            Route.Editor("3f2a-9c", true),
            Route.QuickScenario,
            Route.Settings,
            Route.Help,
            Route.About,
            Route.Paywall,
            Route.Lab,
        )

    @Test
    fun everyRouteSurvivesBeingSavedAndRead() {
        for (route in everyRoute) {
            assertEquals(route, RouteCodec.decode(RouteCodec.encode(route)))
        }
    }

    @Test
    fun aScriptIdWithTheSeparatorInItIsKeptWhole() {
        val route = Route.Editor("a:b:c", true)
        assertEquals(route, RouteCodec.decode(RouteCodec.encode(route)))
    }

    @Test
    fun aStackSurvivesBeingSavedAndRead() {
        val stack = BackStack(listOf(Route.Home, Route.Editor("id-1", false), Route.QuickScenario), NavDirection.Push)
        val back = RouteCodec.decodeStack(RouteCodec.encodeStack(stack))
        assertEquals(stack.items, back?.items)
        assertEquals(NavDirection.Reset, back?.direction)
    }

    @Test
    fun theSavedFormIsPlainTextTheSystemCanStore() {
        val saved = RouteCodec.encodeStack(BackStack(listOf(Route.Home, Route.Editor("id", true))))
        assertEquals(listOf("home", "editor:true:id"), saved)
    }

    @Test
    fun nothingSavedMeansNoStack() {
        assertNull(RouteCodec.decodeStack(null))
        assertNull(RouteCodec.decodeStack(emptyList()))
    }

    @Test
    fun oneUnreadableEntryMakesTheWholeSavedStackUnusable() {
        assertNull(RouteCodec.decodeStack(listOf("home", "somewhere-new")))
        assertNull(RouteCodec.decodeStack(listOf("home", "editor:maybe:id")))
        assertNull(RouteCodec.decodeStack(listOf("")))
    }

    @Test
    fun garbageDecodesToNothing() {
        for (text in listOf("", "Home", "editor", "editor:", "editor:maybe", "wizard ", ":::")) {
            assertNull("read $text", RouteCodec.decode(text))
        }
    }

    @Test
    fun anEditorWithNoIdIsANewScript() {
        assertEquals(Route.Editor(null, true), RouteCodec.decode("editor:true"))
        assertEquals(Route.Editor(null, false), RouteCodec.decode("editor:false:"))
    }
}
