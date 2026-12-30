package dev.rushi.apkdownloadhelper.ui.shared.dialog

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Link
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.ui.shared.source.SourcePickerState

@Composable
internal fun SourcePickerDialog(state: SourcePickerState) {
    if (!state.sourcesExpanded || state.groups.isEmpty()) return
    val manualFallbackLabel = stringResource(R.string.manual_source_label)

    SettingsChoiceDialog(
        title = stringResource(R.string.source_picker_title),
        choices = state.groups.map { group ->
            if (group.isManualDirectGroup) {
                SettingsChoice(
                    icon = Icons.Outlined.Link,
                    title = group.customTitle ?: manualFallbackLabel,
                    description = group.manual.firstOrNull()?.url.orEmpty(),
                    expandableDescription = true
                )
            } else {
                group.source.toSettingsChoice()
            }
        },
        selectedIndex = state.currentPage,
        onSelect = { state.onSelectPage(it) },
        onDismiss = { state.onSourcesExpandedChange(false) }
    )
}