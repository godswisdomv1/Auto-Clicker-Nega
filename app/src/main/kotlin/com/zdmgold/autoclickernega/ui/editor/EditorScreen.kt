package com.zdmgold.autoclickernega.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zdmgold.autoclickernega.R
import com.zdmgold.autoclickernega.core.error.AppError
import com.zdmgold.autoclickernega.core.model.Action
import com.zdmgold.autoclickernega.core.model.RunConfig
import com.zdmgold.autoclickernega.core.model.ScreenSpec
import com.zdmgold.autoclickernega.core.model.ScriptBody
import com.zdmgold.autoclickernega.ui.components.NavBar
import com.zdmgold.autoclickernega.ui.components.NavBarBack
import com.zdmgold.autoclickernega.ui.components.NegaCard
import com.zdmgold.autoclickernega.ui.components.NegaDialog
import com.zdmgold.autoclickernega.ui.components.NegaRow
import com.zdmgold.autoclickernega.ui.components.NegaSheet
import com.zdmgold.autoclickernega.ui.components.NegaText
import com.zdmgold.autoclickernega.ui.components.NegaTextField
import com.zdmgold.autoclickernega.ui.components.PrimaryButton
import com.zdmgold.autoclickernega.ui.components.SecondaryButton
import com.zdmgold.autoclickernega.ui.components.UndoBanner
import com.zdmgold.autoclickernega.ui.icons.AppIcons
import com.zdmgold.autoclickernega.ui.messageRes
import com.zdmgold.autoclickernega.ui.theme.NegaTheme
import com.zdmgold.autoclickernega.ui.theme.Tokens

/**
 * The script editor, for both kinds of script: name, run settings, then the steps of a Simple script or the events of
 * a Smart one, and a Save button that stays at the bottom. There is no ad anywhere in the editor.
 */
@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    screen: ScreenSpec,
    onClose: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.finished) { if (state.finished) onClose() }
    BackHandler { viewModel.onBack() }
    var openStep by rememberSaveable { mutableStateOf<Int?>(null) }
    var choosingKind by rememberSaveable { mutableStateOf(false) }
    var pickingWait by rememberSaveable { mutableStateOf(false) }
    var smartSheet by rememberSaveable(stateSaver = SmartSheetSaver) { mutableStateOf<SmartSheet>(SmartSheet.None) }
    val script = state.script
    val smart = script?.body is ScriptBody.Smart
    val newEventName =
        stringResource(
            R.string.smart_event_default,
            (script?.let { SmartEditing.events(it).size } ?: 0) + 1,
        )

    Column(Modifier.fillMaxSize()) {
        NavBar(
            title = if (state.isNew) stringResource(R.string.editor_title_new) else script?.name.orEmpty(),
            leading = { NavBarBack(viewModel::onBack) },
        )
        if (script == null) return@Column
        state.message?.let { message ->
            Column(Modifier.padding(horizontal = Tokens.Spacing.m)) { EditorBanner(message, viewModel::dismissMessage) }
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = Tokens.Spacing.m, vertical = Tokens.Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Tokens.Spacing.s),
        ) {
            item(key = "name") {
                NegaTextField(
                    value = script.name,
                    onValueChange = viewModel::setName,
                    modifier = Modifier.fillMaxWidth(),
                    label = stringResource(R.string.editor_name),
                )
            }
            item(key = "run") {
                RunSettingsCard(
                    script.run,
                    viewModel::setRun,
                    onOpenStartWait = { pickingWait = true },
                    showLoops = !smart,
                )
            }
            if (smart) {
                smartItems(
                    script = script,
                    onSheet = { smartSheet = it },
                    onAddEvent = {
                        val id = SmartEditing.nextEventId(script)
                        viewModel.update { SmartEditing.addEvent(it, newEventName) }
                        smartSheet = SmartSheet.Event(id)
                    },
                    onMoveEvent = { id, delta -> viewModel.update { SmartEditing.moveEvent(it, id, delta) } },
                )
            } else {
                simpleItems(
                    script = script,
                    onOpenStep = { openStep = it },
                    onMoveStep = { index, delta -> viewModel.update { SimpleEditing.move(it, index, delta) } },
                    onAddStep = { choosingKind = true },
                )
            }
            if (!state.isNew) {
                item(key = "export") {
                    SecondaryButton(
                        label = stringResource(R.string.export_action),
                        onClick = { viewModel.export() },
                        modifier = Modifier.fillMaxWidth(),
                        icon = AppIcons.Export,
                    )
                }
                item(key = "duplicate") {
                    val copyName = stringResource(R.string.duplicate_name, script.name)
                    SecondaryButton(
                        label = stringResource(R.string.duplicate_action),
                        onClick = { viewModel.duplicate(copyName) },
                        modifier = Modifier.fillMaxWidth(),
                        icon = AppIcons.Copy,
                    )
                }
                item(key = "delete") {
                    SecondaryButton(
                        label = stringResource(R.string.action_delete),
                        onClick = viewModel::askDelete,
                        modifier = Modifier.fillMaxWidth(),
                        destructive = true,
                        icon = AppIcons.Trash,
                    )
                }
            }
        }
        SaveBar(state, onSave = viewModel::save)
    }

    EditorSheets(
        viewModel = viewModel,
        state = state,
        screen = screen,
        openStep = openStep,
        onOpenStep = { openStep = it },
        choosingKind = choosingKind,
        onChoosingKind = { choosingKind = it },
        pickingWait = pickingWait,
        onPickingWait = { pickingWait = it },
        smartSheet = smartSheet,
        onSmartSheet = { smartSheet = it },
    )
    EditorDialogs(viewModel, state)
}

/** Every sheet of the editor, drawn over the whole screen. */
@Composable
private fun EditorSheets(
    viewModel: EditorViewModel,
    state: EditorUiState,
    screen: ScreenSpec,
    openStep: Int?,
    onOpenStep: (Int?) -> Unit,
    choosingKind: Boolean,
    onChoosingKind: (Boolean) -> Unit,
    pickingWait: Boolean,
    onPickingWait: (Boolean) -> Unit,
    smartSheet: SmartSheet,
    onSmartSheet: (SmartSheet) -> Unit,
) {
    val script = state.script
    StartWaitSheet(
        visible = pickingWait,
        run = script?.run ?: RunConfig(),
        onPick = { ms -> viewModel.setRun { RunSettingsEditing.startWait(it, ms) } },
        onDismiss = { onPickingWait(false) },
    )
    KindSheet(
        visible = choosingKind,
        onPick = { kind ->
            onChoosingKind(false)
            viewModel.update { SimpleEditing.add(it, SimpleEditing.blankStep(kind, screen, state.defaults)) }
        },
        onDismiss = { onChoosingKind(false) },
    )
    val current = openStep?.let { index -> script?.let { SimpleEditing.steps(it).getOrNull(index) } }
    StepSheet(
        step = current,
        index = openStep ?: 0,
        onChange = { changed -> openStep?.let { i -> viewModel.update { SimpleEditing.replace(it, i, changed) } } },
        onDuplicate = {
            openStep?.let { i -> viewModel.update { SimpleEditing.duplicate(it, i) } }
            onOpenStep(null)
        },
        onDelete = {
            openStep?.let { i -> viewModel.update { SimpleEditing.remove(it, i) } }
            onOpenStep(null)
        },
        onDismiss = { onOpenStep(null) },
    )
    if (script != null && script.body is ScriptBody.Smart) {
        SmartSheets(viewModel, state, script, smartSheet, onSmartSheet)
    }
}

@Composable
private fun EditorDialogs(
    viewModel: EditorViewModel,
    state: EditorUiState,
) {
    val context = LocalContext.current
    val shareTitle = stringResource(R.string.export_share_title)
    LaunchedEffect(state.share) {
        state.share?.let { request ->
            context.startActivity(viewModel.shareIntent(request, shareTitle))
            viewModel.shareHandled()
        }
    }
    NegaDialog(
        visible = state.confirmExport,
        title = stringResource(R.string.export_warn_title),
        message = stringResource(R.string.export_warn_message),
        confirmLabel = stringResource(R.string.export_warn_confirm),
        dismissLabel = stringResource(R.string.action_cancel),
        onConfirm = { viewModel.export(confirmed = true) },
        onDismiss = viewModel::dismissDialog,
    )
    NegaDialog(
        visible = state.confirmDiscard,
        title = stringResource(R.string.editor_discard_title),
        message = stringResource(R.string.editor_discard_message),
        confirmLabel = stringResource(R.string.action_discard),
        dismissLabel = stringResource(R.string.action_keep_editing),
        onConfirm = viewModel::discard,
        onDismiss = viewModel::dismissDialog,
        destructive = true,
    )
    NegaDialog(
        visible = state.confirmDelete,
        title = stringResource(R.string.editor_delete_title),
        message = stringResource(R.string.editor_delete_message),
        confirmLabel = stringResource(R.string.action_delete),
        dismissLabel = stringResource(R.string.action_cancel),
        onConfirm = viewModel::confirmDelete,
        onDismiss = viewModel::dismissDialog,
        destructive = true,
    )
}

@Composable
private fun EditorBanner(
    message: EditorMessage,
    onDismiss: () -> Unit,
) {
    val text =
        when (message) {
            EditorMessage.Saved -> stringResource(R.string.msg_saved)
            is EditorMessage.Duplicated -> stringResource(R.string.msg_duplicated, message.name)
            is EditorMessage.Failed -> stringResource(message.error.messageRes())
        }
    UndoBanner(text, stringResource(R.string.action_ok), onDismiss)
}

/** The fixed bottom area: why Save is refused, if it is, and the Save button. */
@Composable
private fun SaveBar(
    state: EditorUiState,
    onSave: () -> Unit,
) {
    Column(Modifier.padding(Tokens.Spacing.m), verticalArrangement = Arrangement.spacedBy(Tokens.Spacing.s)) {
        state.problem?.let { problem ->
            val detail = (problem as? AppError.MalformedImport)?.detail.orEmpty()
            NegaText(
                stringResource(
                    R.string.editor_problem,
                    if (detail.isBlank()) stringResource(problem.messageRes()) else detail,
                ),
                style = NegaTheme.typography.footnote,
                color = NegaTheme.colors.error,
            )
        }
        PrimaryButton(stringResource(R.string.action_save), onSave, Modifier.fillMaxWidth(), enabled = state.canSave)
    }
}

@Composable
private fun KindSheet(
    visible: Boolean,
    onPick: (StepKind) -> Unit,
    onDismiss: () -> Unit,
) {
    NegaSheet(visible = visible, onDismiss = onDismiss) {
        SheetColumn {
            NegaText(stringResource(R.string.editor_add_step_title), style = NegaTheme.typography.title1)
            StepKind.entries.forEach { kind ->
                NegaCard(Modifier.fillMaxWidth()) {
                    NegaRow(
                        title = stringResource(kind.titleRes()),
                        subtitle = stringResource(kind.subtitleRes()),
                        icon = kind.iconRes(),
                        onClick = { onPick(kind) },
                    )
                }
            }
        }
    }
}

private fun StepKind.titleRes(): Int =
    when (this) {
        StepKind.Tap -> R.string.kind_tap
        StepKind.Swipe -> R.string.kind_swipe
        StepKind.Curve -> R.string.kind_curve
        StepKind.Multi -> R.string.kind_multi
        StepKind.Wait -> R.string.kind_wait
    }

private fun StepKind.subtitleRes(): Int =
    when (this) {
        StepKind.Tap -> R.string.kind_tap_sub
        StepKind.Swipe -> R.string.kind_swipe_sub
        StepKind.Curve -> R.string.kind_curve_sub
        StepKind.Multi -> R.string.kind_multi_sub
        StepKind.Wait -> R.string.kind_wait_sub
    }

/** The fields of one step, with Duplicate and Delete. Changes apply as they are typed. */
@Composable
private fun StepSheet(
    step: Action?,
    index: Int,
    onChange: (Action) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    NegaSheet(visible = step != null, onDismiss = onDismiss) {
        if (step != null) {
            SheetColumn {
                NegaText(stepTitle(step), style = NegaTheme.typography.title1)
                StepForm(step, index, onChange)
                SecondaryButton(
                    stringResource(R.string.action_duplicate),
                    onDuplicate,
                    Modifier.fillMaxWidth(),
                    icon = AppIcons.Copy,
                )
                SecondaryButton(
                    stringResource(R.string.action_delete),
                    onDelete,
                    Modifier.fillMaxWidth(),
                    destructive = true,
                    icon = AppIcons.Trash,
                )
                PrimaryButton(stringResource(R.string.action_done), onDismiss, Modifier.fillMaxWidth())
            }
        }
    }
}
