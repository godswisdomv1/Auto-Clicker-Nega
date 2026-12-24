package com.zdmgold.autoclickernega.testing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.zdmgold.autoclickernega.ui.theme.NegaTheme

/** The app's theme in the look a test class runs in: light or dark, and at the given font scale. */
@Composable
fun TestLook(
    dark: Boolean,
    fontScale: Float,
    content: @Composable () -> Unit,
) {
    NegaTheme(darkTheme = dark) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) { content() }
    }
}
