package com.zdmgold.autoclickernega.ui.nav

/**
 * Turns the back stack into plain text the system can keep across a process death, and back. A saved entry that is not
 * understood (for example from a newer version of the app) makes the whole saved stack unusable rather than half of it.
 */
object RouteCodec {
    private const val EDITOR = "editor"
    private const val SEPARATOR = ':'
    private const val EDITOR_PARTS = 3

    fun encode(route: Route): String =
        when (route) {
            Route.Onboarding -> "onboarding"
            Route.Home -> "home"
            is Route.Editor -> "$EDITOR$SEPARATOR${route.smart}$SEPARATOR${route.scriptId.orEmpty()}"
            Route.QuickScenario -> "wizard"
            Route.Settings -> "settings"
            Route.Help -> "help"
            Route.About -> "about"
            Route.Paywall -> "paywall"
            Route.Lab -> "lab"
        }

    fun decode(text: String): Route? =
        when {
            text == "onboarding" -> Route.Onboarding
            text == "home" -> Route.Home
            text == "wizard" -> Route.QuickScenario
            text == "settings" -> Route.Settings
            text == "help" -> Route.Help
            text == "about" -> Route.About
            text == "paywall" -> Route.Paywall
            text == "lab" -> Route.Lab
            text.startsWith("$EDITOR$SEPARATOR") -> decodeEditor(text)
            else -> null
        }

    private fun decodeEditor(text: String): Route? {
        val parts = text.split(SEPARATOR, limit = EDITOR_PARTS)
        val smart = parts.getOrNull(1)?.toBooleanStrictOrNull() ?: return null
        return Route.Editor(parts.getOrNull(2)?.takeIf { it.isNotEmpty() }, smart)
    }

    fun encodeStack(stack: BackStack): ArrayList<String> = ArrayList(stack.items.map(::encode))

    /** The stack as it was, or null when there is nothing saved or any entry cannot be read. */
    fun decodeStack(saved: List<String>?): BackStack? {
        val routes = saved?.map { decode(it) ?: return null }.orEmpty()
        return if (routes.isEmpty()) null else BackStack(routes, NavDirection.Reset)
    }
}
