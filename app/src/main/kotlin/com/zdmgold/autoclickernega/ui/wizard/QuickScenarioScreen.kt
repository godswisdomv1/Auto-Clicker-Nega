package com.zdmgold.autoclickernega.ui.wizard

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zdmgold.autoclickernega.R
import com.zdmgold.autoclickernega.ui.components.NavBar
import com.zdmgold.autoclickernega.ui.components.NavBarBack
import com.zdmgold.autoclickernega.ui.components.NegaCard
import com.zdmgold.autoclickernega.ui.components.NegaRow
import com.zdmgold.autoclickernega.ui.components.NegaText
import com.zdmgold.autoclickernega.ui.components.NegaTextField
import com.zdmgold.autoclickernega.ui.components.PrimaryButton
import com.zdmgold.autoclickernega.ui.components.SecondaryButton
import com.zdmgold.autoclickernega.ui.components.UndoBanner
import com.zdmgold.autoclickernega.ui.icons.AppIcons
import com.zdmgold.autoclickernega.ui.messageRes
import com.zdmgold.autoclickernega.ui.theme.NegaTheme
import com.zdmgold.autoclickernega.ui.theme.Tokens

/** The Quick Scenario wizard: pick one of three scenarios, give it what it needs, and it is saved ready to run. */
@Composable
fun QuickScenarioScreen(
    viewModel: QuickScenarioViewModel,
    onClose: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.finished) { if (state.finished) onClose() }
    BackHandler { viewModel.onBack() }
    Column(Modifier.fillMaxSize()) {
        NavBar(
            title = stringResource(R.string.wizard_title),
            leading = { NavBarBack(viewModel::onBack) },
        )
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Tokens.Spacing.m, vertical = Tokens.Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Tokens.Spacing.s),
        ) {
            state.error?.let { error ->
                UndoBanner(
                    stringResource(error.messageRes()),
                    stringResource(R.string.action_ok),
                    viewModel::dismissError,
                )
            }
            val saved = state.saved
            when {
                saved != null -> SavedStep(saved, state.running, viewModel::stop, viewModel::run, viewModel::onBack)
                state.kind == null -> ChooseStep(viewModel::choose)
                state.kind == WizardKind.Text -> TextStep(state, viewModel::setText, viewModel::saveText)
                else -> CaptureStep(state, viewModel::setInterval, viewModel::capture)
            }
        }
    }
}

@Composable
private fun ChooseStep(onChoose: (WizardKind) -> Unit) {
    NegaText(stringResource(R.string.wizard_prompt), style = NegaTheme.typography.title1)
    ChoiceRow(R.string.wizard_choose_image, R.string.wizard_choose_image_sub, AppIcons.ImageTarget) {
        onChoose(WizardKind.Image)
    }
    ChoiceRow(R.string.wizard_choose_text, R.string.wizard_choose_text_sub, AppIcons.TextTarget) {
        onChoose(WizardKind.Text)
    }
    ChoiceRow(R.string.wizard_choose_every, R.string.wizard_choose_every_sub, AppIcons.Repeat) {
        onChoose(WizardKind.Every)
    }
}

@Composable
private fun ChoiceRow(
    title: Int,
    subtitle: Int,
    icon: Int,
    onClick: () -> Unit,
) {
    NegaCard(Modifier.fillMaxWidth()) {
        NegaRow(
            title = stringResource(title),
            subtitle = stringResource(subtitle),
            icon = icon,
            onClick = onClick,
        )
    }
}

@Composable
private fun CaptureStep(
    state: WizardUiState,
    onInterval: (String) -> Unit,
    onStart: () -> Unit,
) {
    val every = state.kind == WizardKind.Every
    NegaText(
        stringResource(if (every) R.string.wizard_choose_every else R.string.wizard_choose_image),
        style = NegaTheme.typography.title1,
    )
    if (every) {
        NegaTextField(
            value = state.intervalText,
            onValueChange = onInterval,
            modifier = Modifier.fillMaxWidth(),
            label = stringResource(R.string.wizard_interval_label),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
    }
    NegaText(
        stringResource(if (every) R.string.wizard_hint_every else R.string.wizard_hint_image),
        color = NegaTheme.colors.textSecondary,
    )
    if (state.capturing) {
        NegaText(stringResource(R.string.capture_waiting), color = NegaTheme.colors.accentText)
    }
    PrimaryButton(
        label = stringResource(R.string.wizard_start),
        onClick = onStart,
        modifier = Modifier.fillMaxWidth(),
        enabled = state.canCapture,
        icon = AppIcons.Crosshair,
    )
}

@Composable
private fun TextStep(
    state: WizardUiState,
    onText: (String) -> Unit,
    onSave: () -> Unit,
) {
    NegaText(stringResource(R.string.wizard_choose_text), style = NegaTheme.typography.title1)
    NegaTextField(
        value = state.text,
        onValueChange = onText,
        modifier = Modifier.fillMaxWidth(),
        label = stringResource(R.string.wizard_text_label),
        placeholder = stringResource(R.string.wizard_text_placeholder),
    )
    NegaText(stringResource(R.string.wizard_text_hint), color = NegaTheme.colors.textSecondary)
    PrimaryButton(
        label = stringResource(R.string.wizard_text_save),
        onClick = onSave,
        modifier = Modifier.fillMaxWidth(),
        enabled = state.canSaveText,
    )
}

@Composable
private fun SavedStep(
    saved: SavedScenario,
    running: Boolean,
    onStop: () -> Unit,
    onRun: () -> Unit,
    onDone: () -> Unit,
) {
    NegaText(stringResource(R.string.wizard_saved_title), style = NegaTheme.typography.title1)
    NegaText(stringResource(R.string.wizard_saved_message, saved.name), color = NegaTheme.colors.textSecondary)
    if (running) {
        NegaText(stringResource(R.string.run_running), style = NegaTheme.typography.title1)
    }
    PrimaryButton(
        label = stringResource(if (running) R.string.run_stop else R.string.wizard_run),
        onClick = if (running) onStop else onRun,
        modifier = Modifier.fillMaxWidth(),
        icon = AppIcons.Play,
    )
    SecondaryButton(
        label = stringResource(R.string.wizard_done),
        onClick = onDone,
        modifier = Modifier.fillMaxWidth(),
    )
}
