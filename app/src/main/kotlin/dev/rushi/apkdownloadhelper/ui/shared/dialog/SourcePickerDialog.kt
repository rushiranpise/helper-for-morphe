package dev.rushi.apkdownloadhelper.ui.shared.dialog

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.ui.shared.source.SourcePickerState

@Composable
internal fun SourcePickerDialog(state: SourcePickerState) {
    if (!state.sourcesExpanded || state.groups.isEmpty()) return

    SettingsChoiceDialog(
        title = stringResource(R.string.source_picker_title),
        choices = state.groups.map { it.source.toSettingsChoice() },
        selectedIndex = state.currentPage,
        onSelect = { state.onSelectPage(it) },
        onDismiss = { state.onSourcesExpandedChange(false) }
    )
}