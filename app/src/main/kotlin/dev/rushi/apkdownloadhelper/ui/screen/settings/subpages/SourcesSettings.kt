package dev.rushi.apkdownloadhelper.ui.screen.settings.subpages

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.storage.DEFAULT_SOURCE_ORDER
import dev.rushi.apkdownloadhelper.storage.HelperSettings
import dev.rushi.apkdownloadhelper.storage.orderedSources
import dev.rushi.apkdownloadhelper.ui.shared.settings.REORDER_HOLD_DURATION_MS
import dev.rushi.apkdownloadhelper.ui.shared.settings.ReorderableSettingsGroup
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsItem
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSection
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsValueText
import dev.rushi.apkdownloadhelper.ui.shared.source.SourceAvatar
import dev.rushi.apkdownloadhelper.ui.theme.AppDefaults

@Composable
internal fun SourcesSettingsScreen(
    settings: HelperSettings,
    onSettingsChange: (HelperSettings) -> Unit,
    parentScrollState: ScrollState? = null
) {
    val latestSettings by rememberUpdatedState(settings)
    var localOrder by remember(settings.sourceOrder) {
        mutableStateOf(settings.orderedSources)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SettingsSection(title = stringResource(R.string.settings_cat_sources_title), icon = Icons.Outlined.Dns) {
            ReorderableSettingsGroup(
                items = localOrder,
                keyOf = { it },
                parentScrollState = parentScrollState,
                holdDurationMs = REORDER_HOLD_DURATION_MS,
                onMove = { fromIndex, toIndex ->
                    val updated = localOrder.toMutableList().apply {
                        val item = removeAt(fromIndex)
                        add(toIndex, item)
                    }
                    localOrder = updated
                    onSettingsChange(latestSettings.copy(sourceOrder = updated))
                },
                footerContent = {
                    SettingsItem(
                        icon = Icons.Outlined.Refresh,
                        title = stringResource(R.string.settings_sources_reset_title),
                        subtitle = stringResource(R.string.settings_sources_reset_desc),
                        onClick = {
                            localOrder = DEFAULT_SOURCE_ORDER
                            onSettingsChange(latestSettings.copy(sourceOrder = DEFAULT_SOURCE_ORDER))
                        },
                        trailingContent = { SettingsValueText(stringResource(R.string.settings_sources_reset_action)) }
                    )
                }
            ) { index, source, isDragging, anyDragging, dragHandleModifier ->
                val enabled = source !in settings.disabledSources
                val enabledText = stringResource(R.string.enabled)
                val disabledText = stringResource(R.string.disabled)
                SettingsItem(
                    leadingContent = { SourceAvatar(source = source, size = AppDefaults.IconSize) },
                    title = source.label,
                    subtitle = when {
                        !enabled -> disabledText
                        index == 0 && !anyDragging -> stringResource(R.string.settings_sources_tried_first)
                        else -> null
                    },
                    onClick = {
                        onSettingsChange(
                            settings.copy(
                                disabledSources = if (enabled) settings.disabledSources + source else settings.disabledSources - source
                            )
                        )
                    },
                    trailingContent = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Switch(
                                checked = enabled,
                                onCheckedChange = { isChecked ->
                                    onSettingsChange(
                                        settings.copy(
                                            disabledSources = if (isChecked) settings.disabledSources - source else settings.disabledSources + source
                                        )
                                    )
                                },
                                modifier = Modifier.semantics {
                                    stateDescription = if (enabled) enabledText else disabledText
                                },
                                thumbContent = {
                                    Icon(
                                        imageVector = if (enabled) Icons.Outlined.Check else Icons.Outlined.Close,
                                        contentDescription = null,
                                        modifier = Modifier.size(SwitchDefaults.IconSize)
                                    )
                                }
                            )
                            Icon(
                                imageVector = Icons.Outlined.DragHandle,
                                contentDescription = stringResource(R.string.hold_and_drag_to_reorder, source.label),
                                tint = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(28.dp)
                                    .then(dragHandleModifier)
                            )
                        }
                    }
                )
            }
        }
    }
}
