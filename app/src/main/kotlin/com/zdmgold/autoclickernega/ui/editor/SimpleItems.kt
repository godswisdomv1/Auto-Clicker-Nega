package com.zdmgold.autoclickernega.ui.editor

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.zdmgold.autoclickernega.R
import com.zdmgold.autoclickernega.core.model.Script
import com.zdmgold.autoclickernega.ui.components.EmptyState
import com.zdmgold.autoclickernega.ui.components.NegaText
import com.zdmgold.autoclickernega.ui.components.SecondaryButton
import com.zdmgold.autoclickernega.ui.components.SectionHeader
import com.zdmgold.autoclickernega.ui.icons.AppIcons
import com.zdmgold.autoclickernega.ui.theme.NegaTheme

/** The list part of the Simple editor: the steps with up and down controls, and the button to add one. */
fun LazyListScope.simpleItems(
    script: Script,
    onOpenStep: (Int) -> Unit,
    onMoveStep: (Int, Int) -> Unit,
    onAddStep: () -> Unit,
) {
    val steps = SimpleEditing.steps(script)
    item(key = "header") { SectionHeader(stringResource(R.string.editor_steps_header)) }
    if (steps.isEmpty()) {
        item(key = "empty") { EmptyState(title = stringResource(R.string.editor_no_steps), icon = AppIcons.Tap) }
    }
    itemsIndexed(steps, key = { index, _ -> "step-$index" }) { index, step ->
        StepRow(
            step = step,
            first = index == 0,
            last = index == steps.lastIndex,
            onOpen = { onOpenStep(index) },
            onMove = { delta -> onMoveStep(index, delta) },
        )
    }
    item(key = "add") {
        SecondaryButton(
            label = stringResource(R.string.editor_add_step),
            onClick = onAddStep,
            modifier = Modifier.fillMaxWidth(),
            enabled = SimpleEditing.canAdd(script),
            icon = AppIcons.Add,
        )
    }
    if (!SimpleEditing.canAdd(script)) {
        item(key = "full") {
            NegaText(
                stringResource(R.string.editor_full),
                style = NegaTheme.typography.footnote,
                color = NegaTheme.colors.textSecondary,
            )
        }
    }
}
