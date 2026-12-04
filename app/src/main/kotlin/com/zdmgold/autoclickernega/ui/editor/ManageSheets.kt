package com.zdmgold.autoclickernega.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.zdmgold.autoclickernega.R
import com.zdmgold.autoclickernega.core.model.Script
import com.zdmgold.autoclickernega.ui.components.ChipIconButton
import com.zdmgold.autoclickernega.ui.components.NegaCard
import com.zdmgold.autoclickernega.ui.components.NegaRow
import com.zdmgold.autoclickernega.ui.components.NegaSheet
import com.zdmgold.autoclickernega.ui.components.NegaText
import com.zdmgold.autoclickernega.ui.components.NegaTextField
import com.zdmgold.autoclickernega.ui.components.PrimaryButton
import com.zdmgold.autoclickernega.ui.components.SecondaryButton
import com.zdmgold.autoclickernega.ui.icons.AppIcons
import com.zdmgold.autoclickernega.ui.theme.NegaTheme
import com.zdmgold.autoclickernega.ui.theme.Tokens

/** The counters of a script: a name and a starting value each, and how many places use them. */
@Composable
fun CountersSheet(
    viewModel: EditorViewModel,
    script: Script,
    onClose: () -> Unit,
) {
    val nextName = stringResource(R.string.counter_default, script.counters.size + 1)
    NegaSheet(visible = true, onDismiss = onClose) {
        SheetColumn {
            NegaText(stringResource(R.string.counters_title), style = NegaTheme.typography.title1)
            if (script.counters.isEmpty()) SectionLabel(stringResource(R.string.counter_none))
            script.counters.forEach { counter ->
                NegaCard(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.padding(Tokens.Spacing.m),
                        verticalArrangement = Arrangement.spacedBy(Tokens.Spacing.s),
                    ) {
                        NegaTextField(
                            value = counter.name,
                            onValueChange = { v -> viewModel.update { SmartEditing.renameCounter(it, counter.id, v) } },
                            modifier = Modifier.fillMaxWidth(),
                            label = stringResource(R.string.counter_name),
                        )
                        NumberField(
                            stringResource(R.string.counter_start),
                            counter.start,
                            { v -> viewModel.update { SmartEditing.setCounterStart(it, counter.id, v) } },
                            resetKey = counter.id,
                        )
                        SectionLabel(
                            stringResource(R.string.counter_used, SmartEditing.counterUses(script, counter.id)),
                        )
                        SecondaryButton(
                            stringResource(R.string.counter_remove),
                            { viewModel.update { SmartEditing.removeCounter(it, counter.id) } },
                            Modifier.fillMaxWidth(),
                            destructive = true,
                            icon = AppIcons.Trash,
                        )
                    }
                }
            }
            SecondaryButton(
                stringResource(R.string.counter_add),
                { viewModel.update { SmartEditing.addCounter(it, nextName) } },
                Modifier.fillMaxWidth(),
                enabled = SmartEditing.canAddCounter(script),
                icon = AppIcons.Add,
            )
            PrimaryButton(stringResource(R.string.action_done), onClose, Modifier.fillMaxWidth())
        }
    }
}

/** The images of a script, with a way to capture a new one by leaving the app and dragging over the screen. */
@Composable
fun ImagesSheet(
    viewModel: EditorViewModel,
    state: EditorUiState,
    script: Script,
    onClose: () -> Unit,
) {
    NegaSheet(visible = true, onDismiss = onClose) {
        SheetColumn {
            NegaText(stringResource(R.string.images_title), style = NegaTheme.typography.title1)
            if (script.templates.isEmpty()) SectionLabel(stringResource(R.string.image_none))
            script.templates.values.forEach { ref ->
                NegaCard(Modifier.fillMaxWidth()) {
                    NegaRow(
                        title = ref.id,
                        subtitle =
                            stringResource(R.string.image_size, ref.w, ref.h) + " · " +
                                stringResource(R.string.image_used, SmartEditing.templateUses(script, ref.id)),
                        showChevron = false,
                        trailing = {
                            Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Spacing.s)) {
                                TemplateThumb(viewModel, ref.id)
                                ChipIconButton(
                                    AppIcons.Trash,
                                    stringResource(R.string.image_remove),
                                    { viewModel.removeImage(ref.id) },
                                )
                            }
                        },
                    )
                }
            }
            state.countdown?.let { left ->
                NegaText(stringResource(R.string.image_capturing, left), color = NegaTheme.colors.accentText)
            }
            SectionLabel(stringResource(R.string.image_capture_hint))
            PrimaryButton(
                stringResource(R.string.image_capture),
                viewModel::captureImage,
                Modifier.fillMaxWidth(),
                enabled = state.countdown == null && SmartEditing.canAddTemplate(script),
            )
        }
    }
}
