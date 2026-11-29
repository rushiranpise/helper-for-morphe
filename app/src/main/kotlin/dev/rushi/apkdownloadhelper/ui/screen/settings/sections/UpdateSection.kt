package dev.rushi.apkdownloadhelper.ui.screen.settings.sections

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.runtime.Composable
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
    SettingsSection(title = "Update", icon = Icons.Outlined.SystemUpdate) {
        SettingsGroup {
            SettingsItem(
                icon = Icons.Outlined.SystemUpdate,
                title = "Check for updates & changelog",
                subtitle = "View latest release and install",
                onClick = onOpenUpdates
            )
            SettingsSwitchItem(
                icon = Icons.Outlined.Refresh,
                title = "Check automatically",
                subtitle = "Look for a newer release when the helper starts.",
                checked = settings.checkUpdates,
                onToggle = { onSettingsChange(settings.copy(checkUpdates = !settings.checkUpdates)) }
            )
        }
    }
}