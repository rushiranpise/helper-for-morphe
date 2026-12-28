package dev.rushi.apkdownloadhelper.ui.screen.settings.subpages

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.storage.*
import dev.rushi.apkdownloadhelper.ui.shared.selection.SelectorOption
import dev.rushi.apkdownloadhelper.ui.shared.selection.SelectorRow
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsGroup
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSection
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSwitchItem

// ==========================================
// 4. SYSTEM & LOGS TAB
// ==========================================
internal enum class LogsSubTab(@StringRes val labelRes: Int, val icon: ImageVector) {
    HISTORY(R.string.settings_logs_tab_history, Icons.Outlined.History),
    LOGGING(R.string.logging, Icons.Outlined.BugReport),
    REQUEST_LOGS(R.string.request_logs, Icons.AutoMirrored.Outlined.ViewList)
}

@Composable
internal fun LogsTabContent(
    settings: HelperSettings,
    onSettingsChange: (HelperSettings) -> Unit
) {
    var subTab by rememberSaveable { mutableStateOf(LogsSubTab.HISTORY) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SettingsSection(title = stringResource(R.string.settings_logs_history_section), icon = Icons.AutoMirrored.Outlined.ViewList) {
            SelectorRow(
                options = LogsSubTab.entries.map { SelectorOption(label = stringResource(it.labelRes), icon = it.icon) },
                selectedIndex = LogsSubTab.entries.indexOf(subTab),
                onSelect = { subTab = LogsSubTab.entries[it] },
                labelStyle = MaterialTheme.typography.labelLarge
            )
            Spacer(Modifier.height(8.dp))

            when (subTab) {
                LogsSubTab.HISTORY -> HistoryTabContent()
                LogsSubTab.LOGGING -> SettingsGroup {
                    SettingsSwitchItem(
                        icon = Icons.Outlined.BugReport,
                        title = stringResource(R.string.log_to_logcat),
                        subtitle = stringResource(R.string.settings_log_to_logcat_desc),
                        checked = settings.logcatLogging,
                        onToggle = { onSettingsChange(settings.copy(logcatLogging = !settings.logcatLogging)) }
                    )
                }
                LogsSubTab.REQUEST_LOGS -> RequestLogsTabContent()
            }
        }
    }
}
