package com.zdmgold.autoclickernega.ui.components

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zdmgold.autoclickernega.R
import com.zdmgold.autoclickernega.ui.theme.NegaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
open class ComponentsUiTest {
    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private companion object {
        const val MIN_TOUCH_DP = 48f
    }

    private fun text(id: Int) = context.getString(id)

    /** The look under test: the subclasses run every test again in dark mode and at a larger font. */
    protected open val dark: Boolean = false
    protected open val fontScale: Float = 1f

    /** The density Compose is really using, read from inside the composition. */
    private var composeDensity = 1f

    private fun show(content: @Composable () -> Unit) {
        rule.setContent {
            NegaTheme(darkTheme = dark) {
                val density = LocalDensity.current
                composeDensity = density.density
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) { content() }
            }
        }
    }

    @Test
    fun theScreenDensityIsThePhoneLikeOneThatWasAskedFor() {
        show { BasicText("x") }
        rule.waitForIdle()
        probeDensity = composeDensity
        assertEquals(3f, composeDensity, 0.01f)
    }

    private var probeDensity = 0f

    @Test
    fun theThemeIsTheLookThisClassIsMeantToTest() {
        var background = Color.Unspecified
        show { background = NegaTheme.colors.bgPrimary }
        rule.waitForIdle()
        val dark = background.luminance() < 0.1f
        assertEquals("background $background", this.dark, dark)
    }

    @Test
    fun theFontScaleIsReallyApplied() {
        show { BasicText("Sample", style = TextStyle(fontSize = 20.sp)) }
        val node = rule.onNodeWithText("Sample").fetchSemanticsNode()
        val height = node.size.height / composeDensity
        // A 20 sp line is about 23 dp tall at the normal size. Android scales large text on a curve rather than in a
        // straight line, so at 200% it is clearly taller (about 37 dp) without being double.
        assertTrue("line is $height dp tall", if (fontScale >= 2f) height >= 30f else height < 30f)
    }

    private fun lineHeightDp(): Float {
        show { BasicText("Sample", style = TextStyle(fontSize = 20.sp)) }
        return rule.onNodeWithText("Sample").fetchSemanticsNode().size.height / composeDensity
    }

    @Test
    fun probeHeightAtLeast20() {
        assertTrue(lineHeightDp() >= 20f)
    }

    @Test
    fun probeHeightAtLeast23() {
        assertTrue(lineHeightDp() >= 23f)
    }

    @Test
    fun probeHeightAtLeast25() {
        assertTrue(lineHeightDp() >= 25f)
    }

    @Test
    fun probeHeightAtLeast27() {
        assertTrue(lineHeightDp() >= 27f)
    }

    @Test
    fun probeHeightAtLeast30() {
        assertTrue(lineHeightDp() >= 30f)
    }

    @Test
    fun probeHeightAtLeast34() {
        assertTrue(lineHeightDp() >= 34f)
    }

    @Test
    fun probeHeightAtLeast38() {
        assertTrue(lineHeightDp() >= 38f)
    }

    @Test
    fun probeHeightAtLeast42() {
        assertTrue(lineHeightDp() >= 42f)
    }

    @Test
    fun probeHeightAtLeast46() {
        assertTrue(lineHeightDp() >= 46f)
    }

    @Test
    fun aPrimaryButtonShowsItsLabelAndReportsEachTap() {
        var taps = 0
        show { PrimaryButton("Save", { taps++ }) }
        rule.onNodeWithText("Save").assertIsDisplayed()
        rule.onNodeWithText("Save").performClick()
        rule.onNodeWithText("Save").performClick()
        assertEquals(2, taps)
    }

    @Test
    fun aDisabledPrimaryButtonIsDisabledAndIgnoresTaps() {
        var taps = 0
        show { PrimaryButton("Save", { taps++ }, enabled = false) }
        rule.onNodeWithText("Save").assertIsNotEnabled().performClick()
        assertEquals(0, taps)
    }

    @Test
    fun aSecondaryButtonReportsATap() {
        var taps = 0
        show { SecondaryButton("Cancel", { taps++ }) }
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(1, taps)
    }

    @Test
    fun aToggleShowsItsStateAndReportsTheNewOne() {
        val seen = mutableListOf<Boolean>()
        show { NegaToggle(checked = false, onCheckedChange = { seen += it }, description = "Match case") }
        rule.onNode(isToggleable()).assertIsOff().performClick()
        assertEquals(listOf(true), seen)
    }

    @Test
    fun aCheckedToggleReportsOff() {
        val seen = mutableListOf<Boolean>()
        show { NegaToggle(checked = true, onCheckedChange = { seen += it }, description = "Match case") }
        rule.onNode(isToggleable()).assertIsOn().performClick()
        assertEquals(listOf(false), seen)
    }

    @Test
    fun aStepperStepsWithinItsRange() {
        val seen = mutableListOf<Int>()
        show { Stepper(value = 2, onValueChange = { seen += it }, range = 0..5, step = 1) }
        rule.onNodeWithContentDescription(text(R.string.stepper_increase)).performClick()
        rule.onNodeWithContentDescription(text(R.string.stepper_decrease)).performClick()
        assertEquals(listOf(3, 1), seen)
    }

    @Test
    fun aStepperCannotGoBelowItsMinimumOrAboveItsMaximum() {
        show { Stepper(value = 0, onValueChange = {}, range = 0..0) }
        rule.onNodeWithContentDescription(text(R.string.stepper_increase)).assertIsNotEnabled()
        rule.onNodeWithContentDescription(text(R.string.stepper_decrease)).assertIsNotEnabled()
    }

    @Test
    fun aStepperUsesItsStepAndFormat() {
        val seen = mutableListOf<Int>()
        show { Stepper(value = 100, onValueChange = { seen += it }, range = 50..400, step = 50, format = { "$it ms" }) }
        rule.onNodeWithText("100 ms").assertIsDisplayed()
        rule.onNodeWithContentDescription(text(R.string.stepper_increase)).performClick()
        assertEquals(listOf(150), seen)
    }

    @Test
    fun aSegmentedControlMarksTheChosenOptionAndReportsAnotherOne() {
        val seen = mutableListOf<Int>()
        show { Segmented(options = listOf("Safe", "Fast"), selectedIndex = 0, onSelect = { seen += it }) }
        rule.onNodeWithText("Safe").assertIsSelected()
        rule.onNodeWithText("Fast").performClick()
        assertEquals(listOf(1), seen)
    }

    @Test
    fun aTextFieldShowsItsLabelAndReportsTyping() {
        val typed = mutableListOf<String>()
        show { NegaTextField(value = "", onValueChange = { typed += it }, label = "Name") }
        rule.onNodeWithText("Name").assertIsDisplayed()
        rule.onNode(hasSetTextAction()).performTextInput("Collect")
        assertEquals("Collect", typed.last())
    }

    @Test
    fun theConfidenceSliderCanBeAdjustedBySemanticsAndStaysInItsRange() {
        val seen = mutableListOf<Float>()
        show { ConfidenceSlider(value = 0.85f, onValueChange = { seen += it }) }
        val slider = rule.onNodeWithContentDescription(text(R.string.confidence_label))
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(0.5f) }
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(5f) }
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(-5f) }
        assertEquals(3, seen.size)
        assertEquals(0.79f, seen[0], 0.005f)
        assertEquals(0.98f, seen[1], 0.0001f)
        assertEquals(0.60f, seen[2], 0.0001f)
        assertTrue(seen.all { it in 0.60f..0.98f })
    }

    @Test
    fun theConfidenceSliderSaysItsValueToAScreenReader() {
        show { ConfidenceSlider(value = 0.85f, onValueChange = {}) }
        val node = rule.onNodeWithContentDescription(text(R.string.confidence_label)).fetchSemanticsNode()
        assertEquals("0.85", node.config[SemanticsProperties.StateDescription])
    }

    @Test
    fun anUndoBannerShowsItsMessageAndReportsTheAction() {
        var undone = 0
        show { UndoBanner("Deleted My script", "Undo", { undone++ }) }
        rule.onNodeWithText("Deleted My script").assertIsDisplayed()
        rule.onNodeWithText("Undo").performClick()
        assertEquals(1, undone)
    }

    @Test
    fun anErrorViewOffersRetryAndReportWhenGivenThem() {
        var retried = 0
        var reported = 0
        show { ErrorView(onRetry = { retried++ }, onReport = { reported++ }) }
        rule.onNodeWithText(text(R.string.error_title)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.action_retry)).performClick()
        rule.onNodeWithText(text(R.string.action_report)).performClick()
        assertEquals(1, retried)
        assertEquals(1, reported)
    }

    @Test
    fun anErrorViewWithoutActionsOffersNone() {
        show { ErrorView() }
        rule.onNodeWithText(text(R.string.error_title)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.action_retry)).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.action_report)).assertDoesNotExist()
    }

    /** The size in dp of the area that responds to a touch, which can be larger than what is drawn. */
    private fun touchSizeDp(node: SemanticsNodeInteraction): Pair<Float, Float> {
        val bounds = node.fetchSemanticsNode().touchBoundsInRoot
        return bounds.width / composeDensity to bounds.height / composeDensity
    }

    private fun assertTouchTarget(
        what: String,
        node: SemanticsNodeInteraction,
    ) {
        val (width, height) = touchSizeDp(node)
        val enough = width >= MIN_TOUCH_DP - 0.5f && height >= MIN_TOUCH_DP - 0.5f
        assertTrue("$what touch area is ${width}x$height dp", enough)
    }

    @Test
    fun buttonsHaveATouchTargetOfAtLeast48dp() {
        show {
            Column {
                PrimaryButton("Save", {})
                SecondaryButton("Cancel", {})
            }
        }
        assertTouchTarget("the primary button", rule.onNodeWithText("Save"))
        assertTouchTarget("the secondary button", rule.onNodeWithText("Cancel"))
    }

    @Test
    fun stepperButtonsHaveATouchTargetOfAtLeast48dp() {
        show { Stepper(value = 2, onValueChange = {}, range = 0..5) }
        assertTouchTarget("the increase button", rule.onNodeWithContentDescription(text(R.string.stepper_increase)))
        assertTouchTarget("the decrease button", rule.onNodeWithContentDescription(text(R.string.stepper_decrease)))
    }

    @Test
    fun aToggleHasATouchTargetOfAtLeast48dp() {
        show { NegaToggle(checked = false, onCheckedChange = {}, description = "Match case") }
        assertTouchTarget("the switch", rule.onNode(isToggleable()))
    }

    @Test
    fun aSegmentedOptionHasATouchTargetOfAtLeast48dp() {
        show { Segmented(options = listOf("Safe", "Fast"), selectedIndex = 0, onSelect = {}) }
        assertTouchTarget("the Safe option", rule.onNodeWithText("Safe"))
        assertTouchTarget("the Fast option", rule.onNodeWithText("Fast"))
    }

    @Test
    fun anAdSlotDrawsNothingUntilItIsVisible() {
        show { AdSlot(visible = false) { BasicText("the ad") } }
        rule.onNodeWithText("the ad").assertDoesNotExist()
    }

    @Test
    fun anAdSlotShowsItsContentWhenVisible() {
        show { AdSlot(visible = true) { BasicText("the ad") } }
        rule.onNodeWithText("the ad").assertIsDisplayed()
    }

    @Test
    fun aDialogThatIsNotVisibleDrawsNothing() {
        show { NegaDialog(visible = false, title = "Delete?", confirmLabel = "Delete", onConfirm = {}, onDismiss = {}) }
        rule.onNodeWithText("Delete?").assertDoesNotExist()
    }

    @Test
    fun aDialogReportsConfirmAndDismissSeparately() {
        var confirmed = 0
        var dismissed = 0
        show {
            NegaDialog(
                visible = true,
                title = "Delete?",
                confirmLabel = "Delete",
                onConfirm = { confirmed++ },
                onDismiss = { dismissed++ },
                message = "This cannot be undone.",
                dismissLabel = "Keep",
            )
        }
        rule.onNodeWithText("Delete?").assertIsDisplayed()
        rule.onNodeWithText("This cannot be undone.").assertIsDisplayed()
        rule.onNodeWithText("Keep").performClick()
        assertEquals(0, confirmed)
        assertEquals(1, dismissed)
        rule.onNodeWithText("Delete").performClick()
        assertEquals(1, confirmed)
    }

    @Test
    fun aSheetShowsItsContentOnlyWhileVisible() {
        show { NegaSheet(visible = true, onDismiss = {}) { BasicText("inside the sheet") } }
        rule.onNodeWithText("inside the sheet").assertExists()
    }

    @Test
    fun aSheetThatIsNotVisibleDrawsNothing() {
        show { NegaSheet(visible = false, onDismiss = {}) { BasicText("inside the sheet") } }
        rule.onNodeWithText("inside the sheet").assertDoesNotExist()
    }
}
