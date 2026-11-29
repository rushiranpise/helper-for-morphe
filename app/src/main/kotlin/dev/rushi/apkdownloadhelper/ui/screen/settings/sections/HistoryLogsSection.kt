package dev.rushi.apkdownloadhelper.ui.screen.settings.sections

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.storage.HelperSettings
import dev.rushi.apkdownloadhelper.ui.screen.settings.SettingsCategory
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsGroup
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsItem
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSection
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSwitchItem

// ==========================================
// HISTORY & LOGS SECTION (main settings page)
// Logcat switch lives here. Subpages: HistorySettings.kt, RequestLogsSettings.kt
// ==========================================
@Composable
internal fun HistoryLogsSection(
    settings: HelperSettings,
    onSettingsChange: (HelperSettings) -> Unit,
    onOpenCategory: (SettingsCategory) -> Unit,
    searchActive: Boolean
) {
    val logcatSwitch: @Composable () -> Unit = {
        SettingsSwitchItem(
            icon = Icons.Outlined.BugReport,
            title = stringResource(R.string.log_to_logcat),
            subtitle = "Write logs to the system log (adb logcat).",
            checked = settings.logcatLogging,
            onToggle = { onSettingsChange(settings.copy(logcatLogging = !settings.logcatLogging)) }
        )
    }

    if (!searchActive) {
        SettingsSection(title = "History & logs", icon = Icons.AutoMirrored.Outlined.ViewList) {
            SettingsGroup {
                listOf(
                    SettingsCategory.HISTORY,
                    SettingsCategory.REQUEST_LOGS
                ).forEach { categoryItem ->
                    SettingsItem(
                        onClick = { onOpenCategory(categoryItem) },
                        icon = categoryItem.icon,
                        title = categoryItem.title,
                        subtitle = categoryItem.subtitle
                    )
                }
                logcatSwitch()
            }
        }
    } else {
        // History and Request logs are not searchable; only the logcat switch is.
        SettingsSection(title = "System & logs", icon = Icons.AutoMirrored.Outlined.ViewList) {
            SettingsGroup {
                logcatSwitch()
            }
        }
    }
}