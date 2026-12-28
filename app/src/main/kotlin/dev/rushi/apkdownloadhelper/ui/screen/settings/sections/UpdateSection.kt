package dev.rushi.apkdownloadhelper.ui.screen.settings.sections

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.storage.HelperSettings
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsGroup
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsItem
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSection
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSwitchItem

// ==========================================
// UPDATE SECTION (main settings page)
// Same cards in normal and search mode. Subpage: UpdateSettings.kt
// ==========================================
@Composable
internal fun UpdateSection(
    settings: HelperSettings,
    onSettingsChange: (HelperSettings) -> Unit,
    onOpenUpdates: () -> Unit
) {
    SettingsSection(title = stringResource(R.string.settings_update_section), icon = Icons.Outlined.SystemUpdate) {
        SettingsGroup {
            SettingsItem(
                icon = Icons.Outlined.SystemUpdate,
                title = stringResource(R.string.settings_update_title),
                subtitle = stringResource(R.string.settings_update_summary_desc),
                onClick = onOpenUpdates
            )
            SettingsSwitchItem(
                icon = Icons.Outlined.Refresh,
                title = stringResource(R.string.settings_update_auto_check),
                subtitle = stringResource(R.string.settings_update_auto_check_desc),
                checked = settings.checkUpdates,
                onToggle = { onSettingsChange(settings.copy(checkUpdates = !settings.checkUpdates)) }
            )
        }
    }
}