package com.zdmgold.autoclickernega.ui.editor

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import com.zdmgold.autoclickernega.R
import com.zdmgold.autoclickernega.core.model.Comparison
import com.zdmgold.autoclickernega.core.model.Condition
import com.zdmgold.autoclickernega.core.model.MatchMode
import com.zdmgold.autoclickernega.core.model.Point
import com.zdmgold.autoclickernega.core.model.Rect
import com.zdmgold.autoclickernega.core.model.Script
import com.zdmgold.autoclickernega.core.model.TextMatchKind
import com.zdmgold.autoclickernega.core.model.TimerSince
import com.zdmgold.autoclickernega.core.ocr.OcrLanguages
import com.zdmgold.autoclickernega.ui.components.ConfidenceSlider
import com.zdmgold.autoclickernega.ui.components.NegaCard
import com.zdmgold.autoclickernega.ui.components.NegaRow
import com.zdmgold.autoclickernega.ui.components.NegaSheet
import com.zdmgold.autoclickernega.ui.components.NegaText
import com.zdmgold.autoclickernega.ui.components.NegaTextField
import com.zdmgold.autoclickernega.ui.components.PrimaryButton
import com.zdmgold.autoclickernega.ui.components.SecondaryButton
import com.zdmgold.autoclickernega.ui.components.Segmented
import com.zdmgold.autoclickernega.ui.components.Stepper
import com.zdmgold.autoclickernega.ui.components.currentLocale
import com.zdmgold.autoclickernega.ui.icons.AppIcons
import com.zdmgold.autoclickernega.ui.theme.NegaTheme
import com.zdmgold.autoclickernega.ui.theme.Tokens
import java.util.Locale

private const val MAX_TOLERANCE = 255
private val ThumbSize = Tokens.Spacing.xxl + Tokens.Spacing.m
private const val AREA_QUARTER = 0.25
private const val OPAQUE = 0xFF000000
private const val RGB = 0xFFFFFF

/** The fields of one condition, with the switch that turns it around ("not found") and a way to remove it. */
@Composable
fun ConditionSheet(
    viewModel: EditorViewModel,
    state: EditorUiState,
    script: Script,
    sheet: SmartSheet.Cond,
    onSheet: (SmartSheet) -> Unit,
) {
    val event = SmartEditing.event(script, sheet.eventId)
    val condition = event?.whenExpr?.items?.getOrNull(sheet.index)
    if (event == null || condition == null) {
        onSheet(SmartSheet.None)
        return
    }
    val target = "${sheet.eventId}-${sheet.index}"
    val key = "$target-${state.picks}"
    val change: (Condition) -> Unit = { updated ->
        viewModel.update { SmartEditing.replaceCondition(it, sheet.eventId, sheet.index, updated) }
    }
    val back = { onSheet(SmartSheet.Event(sheet.eventId)) }
    LaunchedEffect(state.pick) {
        state.pick?.takeIf { it.target == target }?.let { pick ->
            change(applyPick(condition, pick.box, middleColour(pick.png), pick.device, script.screen))
            viewModel.clearCapture()
        }
    }
    NegaSheet(visible = true, onDismiss = back) {
        SheetColumn {
            NegaText(stringResource(condition.conditionKind().titleRes()), style = NegaTheme.typography.title1)
            if (condition !is Condition.Timer && condition !is Condition.Counter) {
                PickButton(condition is Condition.Color, state.countdown) { viewModel.capture(target) }
            }
            when (condition) {
                is Condition.Image -> {
                    ImageForm(viewModel, state, script, condition, key, change, onSheet)
                }

                is Condition.Text -> {
                    TextForm(script, condition, key, change) { onSheet(SmartSheet.Language(sheet)) }
                }

                is Condition.Color -> {
                    ColorForm(script, condition, key, change)
                }

                is Condition.Number -> {
                    NumberForm(
                        script,
                        condition,
                        key,
                        change,
                    ) { onSheet(SmartSheet.Language(sheet)) }
                }

                is Condition.Timer -> {
                    TimerForm(script, sheet.eventId, condition, key, change)
                }

                is Condition.Counter -> {
                    CounterForm(script, condition, key, change)
                }
            }
            ToggleRow(
                stringResource(R.string.cond_negate),
                condition.negate,
            ) { on -> change(withNegate(condition, on)) }
            SecondaryButton(
                stringResource(R.string.cond_remove),
                {
                    viewModel.update { SmartEditing.removeCondition(it, sheet.eventId, sheet.index) }
                    back()
                },
                Modifier.fillMaxWidth(),
                enabled = event.whenExpr.items.size > 1,
                destructive = true,
                icon = AppIcons.Trash,
            )
            PrimaryButton(stringResource(R.string.action_done), back, Modifier.fillMaxWidth())
        }
    }
}

private fun middleColour(png: ByteArray): Int? =
    BitmapFactory.decodeByteArray(png, 0, png.size)?.let { it.getPixel(it.width / 2, it.height / 2) and RGB }

@Composable
private fun PickButton(
    colour: Boolean,
    countdown: Int?,
    onClick: () -> Unit,
) {
    val label =
        when {
            countdown != null -> stringResource(R.string.pick_countdown, countdown)
            colour -> stringResource(R.string.pick_colour)
            else -> stringResource(R.string.pick_area)
        }
    SecondaryButton(
        label,
        onClick,
        Modifier.fillMaxWidth(),
        enabled = countdown == null,
        icon = if (colour) AppIcons.ColorTarget else AppIcons.ImageTarget,
    )
}

private fun withNegate(
    condition: Condition,
    negate: Boolean,
): Condition =
    when (condition) {
        is Condition.Image -> condition.copy(negate = negate)
        is Condition.Text -> condition.copy(negate = negate)
        is Condition.Color -> condition.copy(negate = negate)
        is Condition.Number -> condition.copy(negate = negate)
        is Condition.Timer -> condition.copy(negate = negate)
        is Condition.Counter -> condition.copy(negate = negate)
    }

private fun centreArea(script: Script): Rect {
    val s = script.screen
    return Rect(
        (s.w * AREA_QUARTER).toInt(),
        (s.h * AREA_QUARTER).toInt(),
        (s.w * (1 - AREA_QUARTER)).toInt(),
        (s.h * (1 - AREA_QUARTER)).toInt(),
    )
}

@Composable
private fun ColumnScope.CompareChoice(
    cmp: Comparison,
    onChange: (Comparison) -> Unit,
) {
    SectionLabel(stringResource(R.string.cond_compare))
    Segmented(
        options = Comparison.entries.map { it.symbol },
        selectedIndex = cmp.ordinal,
        onSelect = { onChange(Comparison.entries[it]) },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ColumnScope.ImageForm(
    viewModel: EditorViewModel,
    state: EditorUiState,
    script: Script,
    condition: Condition.Image,
    key: Any,
    onChange: (Condition) -> Unit,
    onSheet: (SmartSheet) -> Unit,
) {
    LaunchedEffect(state.capturedTemplate) {
        state.capturedTemplate?.let {
            onChange(condition.copy(template = it))
            viewModel.clearCapture()
        }
    }
    if (script.templates.isEmpty()) SectionLabel(stringResource(R.string.cond_image_none))
    script.templates.keys.forEach { id ->
        NegaCard(Modifier.fillMaxWidth()) {
            NegaRow(
                title = id,
                subtitle = script.templates.getValue(id).let { stringResource(R.string.image_size, it.w, it.h) },
                icon = if (condition.template == id) AppIcons.Check else null,
                onClick = { onChange(condition.copy(template = id)) },
                showChevron = false,
                trailing = { TemplateThumb(viewModel, id) },
            )
        }
    }
    SecondaryButton(
        stringResource(R.string.image_capture),
        { onSheet(SmartSheet.Images) },
        Modifier.fillMaxWidth(),
        icon = AppIcons.ImageTarget,
    )
    SectionLabel(stringResource(R.string.cond_confidence))
    ConfidenceSlider(condition.confidence, { onChange(condition.copy(confidence = it)) }, Modifier.fillMaxWidth())
    SectionLabel(stringResource(R.string.cond_mode))
    Segmented(
        options = listOf(stringResource(R.string.mode_safe), stringResource(R.string.mode_fast)),
        selectedIndex = condition.mode.ordinal,
        onSelect = { onChange(condition.copy(mode = MatchMode.entries[it])) },
        modifier = Modifier.fillMaxWidth(),
    )
    RegionFields(
        condition.region,
        centreArea(script),
        optional = true,
        key = key,
    ) { onChange(condition.copy(region = it)) }
}

/** A small preview of a captured image. */
@Composable
fun TemplateThumb(
    viewModel: EditorViewModel,
    id: String,
) {
    val png by produceState<ByteArray?>(null, id) { value = viewModel.templatePng(id) }
    val bitmap =
        remember(png) {
            png?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap()
        }
    Box(
        Modifier
            .size(ThumbSize)
            .clip(RoundedCornerShape(Tokens.Radius.chip))
            .background(NegaTheme.colors.bgTertiary),
    ) {
        if (bitmap !=
            null
        ) {
            Image(
                bitmap,
                contentDescription = id,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(ThumbSize),
            )
        }
    }
}

@Composable
private fun ColumnScope.TextForm(
    script: Script,
    condition: Condition.Text,
    key: Any,
    onChange: (Condition) -> Unit,
    onLanguage: () -> Unit,
) {
    NegaTextField(
        value = condition.text,
        onValueChange = { onChange(condition.copy(text = it)) },
        modifier = Modifier.fillMaxWidth(),
        label = stringResource(R.string.cond_text_value),
    )
    Segmented(
        options = listOf(stringResource(R.string.text_contains), stringResource(R.string.text_equals)),
        selectedIndex = condition.kind.ordinal,
        onSelect = { onChange(condition.copy(kind = TextMatchKind.entries[it])) },
        modifier = Modifier.fillMaxWidth(),
    )
    ToggleRow(
        stringResource(R.string.cond_case),
        condition.caseSensitive,
    ) { onChange(condition.copy(caseSensitive = it)) }
    LanguageRow(condition.lang, onLanguage)
    RegionFields(
        condition.region,
        centreArea(script),
        optional = true,
        key = key,
    ) { onChange(condition.copy(region = it)) }
}

@Composable
private fun LanguageRow(
    code: String,
    onClick: () -> Unit,
) {
    NegaCard(Modifier.fillMaxWidth()) {
        NegaRow(
            title = stringResource(R.string.cond_language),
            subtitle = languageName(code),
            icon = AppIcons.TextTarget,
            onClick = onClick,
        )
    }
}

@Composable
private fun languageName(code: String): String {
    val locale = currentLocale()
    return Locale.forLanguageTag(code).getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }
}

@Composable
private fun ColumnScope.ColorForm(
    script: Script,
    condition: Condition.Color,
    key: Any,
    onChange: (Condition) -> Unit,
) {
    val point = condition.point
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.Spacing.s)) {
        NumberField(stringResource(R.string.field_x), point.x, {
            onChange(condition.copy(point = Point(it, point.y)))
        }, Modifier.weight(1f), key)
        NumberField(stringResource(R.string.field_y), point.y, {
            onChange(condition.copy(point = Point(point.x, it)))
        }, Modifier.weight(1f), key)
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Tokens.Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HexField(stringResource(R.string.cond_colour_hex), condition.rgb, {
            onChange(condition.copy(rgb = it))
        }, key, Modifier.weight(1f))
        Box(
            Modifier
                .size(ThumbSize)
                .clip(RoundedCornerShape(Tokens.Radius.chip))
                .background(Color((OPAQUE or condition.rgb.toLong()).toInt())),
        )
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NegaText(stringResource(R.string.cond_tolerance), modifier = Modifier.weight(1f))
        Stepper(
            condition.tolerance,
            { onChange(condition.copy(tolerance = it)) },
            0..MAX_TOLERANCE,
            format = { it.toString() },
        )
    }
    RegionFields(
        condition.region,
        centreArea(script),
        optional = true,
        key = key,
    ) { onChange(condition.copy(region = it)) }
}

@Composable
private fun ColumnScope.NumberForm(
    script: Script,
    condition: Condition.Number,
    key: Any,
    onChange: (Condition) -> Unit,
    onLanguage: () -> Unit,
) {
    RegionFields(condition.region, centreArea(script), optional = false, key = key) { area ->
        area?.let { onChange(condition.copy(region = it)) }
    }
    CompareChoice(condition.cmp) { onChange(condition.copy(cmp = it)) }
    DecimalField(
        stringResource(R.string.cond_number_value),
        condition.value,
        { onChange(condition.copy(value = it)) },
        key,
    )
    LanguageRow(condition.lang, onLanguage)
}

@Composable
private fun ColumnScope.TimerForm(
    script: Script,
    eventId: String,
    condition: Condition.Timer,
    key: Any,
    onChange: (Condition) -> Unit,
) {
    SectionLabel(stringResource(R.string.cond_since))
    val onEvent = condition.since is TimerSince.EventFired
    Segmented(
        options = listOf(stringResource(R.string.since_run), stringResource(R.string.since_event)),
        selectedIndex = if (onEvent) 1 else 0,
        onSelect = { i ->
            val other = SmartEditing.events(script).firstOrNull { it.id != eventId }
            onChange(
                condition.copy(
                    since =
                        if (i == 1 &&
                            other != null
                        ) {
                            TimerSince.EventFired(other.id)
                        } else {
                            TimerSince.RunStart
                        },
                ),
            )
        },
        modifier = Modifier.fillMaxWidth(),
    )
    (condition.since as? TimerSince.EventFired)?.let { since ->
        SectionLabel(stringResource(R.string.cond_pick_event))
        SmartEditing.events(script).filter { it.id != eventId }.forEachIndexed { i, e ->
            OptionRow(
                eventTitle(e, i),
                since.eventId == e.id,
                { onChange(condition.copy(since = TimerSince.EventFired(e.id))) },
            )
        }
    }
    CompareChoice(condition.cmp) { onChange(condition.copy(cmp = it)) }
    NumberField(
        stringResource(R.string.field_wait),
        condition.ms,
        { onChange(condition.copy(ms = it)) },
        resetKey = key,
    )
}

@Composable
private fun ColumnScope.CounterForm(
    script: Script,
    condition: Condition.Counter,
    key: Any,
    onChange: (Condition) -> Unit,
) {
    SectionLabel(stringResource(R.string.cond_counter_pick))
    script.counters.forEach { c ->
        OptionRow(c.name, condition.id == c.id, { onChange(condition.copy(id = c.id)) })
    }
    CompareChoice(condition.cmp) { onChange(condition.copy(cmp = it)) }
    NumberField(stringResource(R.string.cond_number_value), condition.value, {
        onChange(condition.copy(value = it))
    }, resetKey = key)
}

/** The recognition languages, for text and number conditions. Choosing one returns to the condition. */
@Composable
fun LanguageSheet(
    viewModel: EditorViewModel,
    script: Script,
    sheet: SmartSheet.Language,
    onSheet: (SmartSheet) -> Unit,
) {
    val current =
        SmartEditing
            .event(script, sheet.back.eventId)
            ?.whenExpr
            ?.items
            ?.getOrNull(sheet.back.index)
    val currentLang =
        when (current) {
            is Condition.Text -> current.lang
            is Condition.Number -> current.lang
            else -> null
        }
    NegaSheet(visible = true, onDismiss = { onSheet(sheet.back) }) {
        SheetColumn {
            NegaText(stringResource(R.string.cond_language), style = NegaTheme.typography.title1)
            OcrLanguages.all.forEach { code ->
                OptionRow(languageName(code), currentLang == code, {
                    val updated =
                        when (current) {
                            is Condition.Text -> current.copy(lang = code)
                            is Condition.Number -> current.copy(lang = code)
                            else -> current
                        }
                    updated?.let { c ->
                        viewModel.update { SmartEditing.replaceCondition(it, sheet.back.eventId, sheet.back.index, c) }
                    }
                    onSheet(sheet.back)
                })
            }
        }
    }
}
