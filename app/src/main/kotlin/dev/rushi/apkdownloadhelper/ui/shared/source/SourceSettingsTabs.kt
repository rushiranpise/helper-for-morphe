package dev.rushi.apkdownloadhelper.ui.shared.source

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.ui.shared.selection.SelectorOption
import dev.rushi.apkdownloadhelper.ui.shared.selection.SelectorRow

/**
 * Settings tabs, mirroring the manager's three-tab organisation: appearance,
 * how files come and go, and the troubleshooting/scanning corner.
 */
internal enum class SettingsTab(
    @param:StringRes val labelRes: Int,
    val icon: ImageVector
) {
    APPEARANCE(R.string.settings_cat_appearance_title, Icons.Outlined.Palette),
    SYSTEM(R.string.settings_theme_system_title, Icons.Outlined.PhoneAndroid),
    ADVANCED(R.string.settings_tab_advanced, Icons.Outlined.Tune),
    // Request logs get a tab of their own: in Advanced they sat under the
    // scanning settings and made that tab scroll for pages.
    LOGS(R.string.settings_tab_logs, Icons.Outlined.BugReport)
}

@Composable
internal fun SettingsTabRow(
    selected: SettingsTab,
    onSelect: (SettingsTab) -> Unit
) {
    SelectorRow(
        options = SettingsTab.entries.map { SelectorOption(label = stringResource(it.labelRes), icon = it.icon) },
        selectedIndex = SettingsTab.entries.indexOf(selected),
        onSelect = { onSelect(SettingsTab.entries[it]) },
        // Four tabs across, so keep the labels on the smaller step.
        labelStyle = MaterialTheme.typography.labelLarge
    )
}
