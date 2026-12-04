package com.zdmgold.autoclickernega.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.zdmgold.autoclickernega.R
import com.zdmgold.autoclickernega.core.model.Rect
import com.zdmgold.autoclickernega.ui.components.Metrics
import com.zdmgold.autoclickernega.ui.components.NegaCard
import com.zdmgold.autoclickernega.ui.components.NegaRow
import com.zdmgold.autoclickernega.ui.components.NegaText
import com.zdmgold.autoclickernega.ui.components.NegaTextField
import com.zdmgold.autoclickernega.ui.components.NegaToggle
import com.zdmgold.autoclickernega.ui.icons.AppIcons
import com.zdmgold.autoclickernega.ui.theme.NegaTheme
import com.zdmgold.autoclickernega.ui.theme.Tokens

/** The scrolling column inside a sheet, never taller than [Metrics.sheetMaxHeight]. */
@Composable
fun SheetColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .padding(horizontal = Tokens.Spacing.m)
            .heightIn(max = Metrics.sheetMaxHeight)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Tokens.Spacing.s),
        content = content,
    )
}

@Composable
fun SectionLabel(text: String) {
    NegaText(text, style = NegaTheme.typography.footnote, color = NegaTheme.colors.textSecondary)
}

@Composable
fun ToggleRow(
    label: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        NegaText(label, modifier = Modifier.weight(1f))
        NegaToggle(checked, onChecked, description = label)
    }
}

/** A row in a list of choices, with a tick on the chosen one. */
@Composable
fun OptionRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    subtitle: String? = null,
) {
    NegaCard(Modifier.fillMaxWidth()) {
        NegaRow(
            title = title,
            subtitle = subtitle,
            icon = if (selected) AppIcons.Check else null,
            onClick = onClick,
            showChevron = false,
        )
    }
}

/** The four edges of an area. When [optional], a switch turns the area on and off. */
@Composable
fun RegionFields(
    region: Rect?,
    fallback: Rect,
    optional: Boolean,
    key: Any,
    onChange: (Rect?) -> Unit,
) {
    if (optional) {
        ToggleRow(
            stringResource(R.string.cond_limit_area),
            region != null,
        ) { on -> onChange(if (on) fallback else null) }
    }
    val area = region ?: return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.Spacing.s)) {
        NumberField(
            stringResource(R.string.field_left),
            area.l,
            { onChange(area.copy(l = it)) },
            Modifier.weight(1f),
            key,
        )
        NumberField(
            stringResource(R.string.field_top),
            area.t,
            { onChange(area.copy(t = it)) },
            Modifier.weight(1f),
            key,
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.Spacing.s)) {
        NumberField(
            stringResource(R.string.field_right),
            area.r,
            { onChange(area.copy(r = it)) },
            Modifier.weight(1f),
            key,
        )
        NumberField(
            stringResource(R.string.field_bottom),
            area.b,
            { onChange(area.copy(b = it)) },
            Modifier.weight(1f),
            key,
        )
    }
}

private const val DECIMAL_CHARS = "0123456789.-"
private const val MAX_FIELD_CHARS = 14
private const val HEX_DIGITS = 6
private const val HEX_RADIX = 16
private const val RGB_MASK = 0xFFFFFF

/** A number with an optional decimal point and minus sign. The text is kept apart from the value while typing. */
@Composable
fun DecimalField(
    label: String,
    value: Double,
    onValue: (Double) -> Unit,
    key: Any,
    modifier: Modifier = Modifier,
) {
    var text by remember(key) {
        mutableStateOf(
            if (value % 1.0 ==
                0.0
            ) {
                value.toLong().toString()
            } else {
                value.toString()
            },
        )
    }
    NegaTextField(
        value = text,
        onValueChange = { raw ->
            val cleaned = raw.filter { it in DECIMAL_CHARS }.take(MAX_FIELD_CHARS)
            text = cleaned
            cleaned.toDoubleOrNull()?.let(onValue)
        },
        modifier = modifier,
        label = label,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

/** A colour as six hex digits, without the leading hash. */
@Composable
fun HexField(
    label: String,
    rgb: Int,
    onValue: (Int) -> Unit,
    key: Any,
    modifier: Modifier = Modifier,
) {
    var text by remember(key) { mutableStateOf("%06X".format(rgb and RGB_MASK)) }
    NegaTextField(
        value = text,
        onValueChange = { raw ->
            val cleaned = raw.filter { it.isDigit() || it.lowercaseChar() in 'a'..'f' }.take(HEX_DIGITS).uppercase()
            text = cleaned
            if (cleaned.length == HEX_DIGITS) onValue(cleaned.toInt(HEX_RADIX))
        },
        modifier = modifier,
        label = label,
    )
}
