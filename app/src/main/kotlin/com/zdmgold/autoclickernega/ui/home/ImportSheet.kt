package com.zdmgold.autoclickernega.ui.home

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.zdmgold.autoclickernega.R
import com.zdmgold.autoclickernega.ui.components.NegaSheet
import com.zdmgold.autoclickernega.ui.components.NegaText
import com.zdmgold.autoclickernega.ui.components.NegaTextField
import com.zdmgold.autoclickernega.ui.components.PrimaryButton
import com.zdmgold.autoclickernega.ui.components.SecondaryButton
import com.zdmgold.autoclickernega.ui.editor.SheetColumn
import com.zdmgold.autoclickernega.ui.icons.AppIcons
import com.zdmgold.autoclickernega.ui.theme.NegaTheme

/** How a script comes in: a picked .json or .nega file, or pasted JSON text. */
@Composable
fun ImportSheet(
    visible: Boolean,
    onPickFile: () -> Unit,
    onImportText: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    NegaSheet(visible = visible, onDismiss = onDismiss) {
        SheetColumn {
            NegaText(stringResource(R.string.import_sheet_title), style = NegaTheme.typography.title1)
            SecondaryButton(
                label = stringResource(R.string.import_choose_file),
                onClick = onPickFile,
                modifier = Modifier.fillMaxWidth(),
                icon = AppIcons.Import,
            )
            NegaTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                label = stringResource(R.string.import_paste_label),
                placeholder = stringResource(R.string.import_paste_hint),
                singleLine = false,
            )
            PrimaryButton(
                label = stringResource(R.string.import_paste_action),
                onClick = {
                    onImportText(text)
                    text = ""
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = text.isNotBlank(),
            )
        }
    }
}
