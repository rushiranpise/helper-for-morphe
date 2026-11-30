package dev.rushi.apkdownloadhelper.ui.shared.release

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsGroup
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsItem
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsItemCard
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSection
import dev.rushi.apkdownloadhelper.ui.util.openExternal
import dev.rushi.apkdownloadhelper.updater.UpdateInfo
import dev.rushi.apkdownloadhelper.updater.UpdateManager

// ==========================================
// APP CHANGELOG (shared)
// Latest cached release notes + "Open release page".
// Drop it into any settings page: AppChangeLog(onOpenUpdates = ...)
// ==========================================
@Composable
fun AppChangeLog(onOpenUpdates: () -> Unit) {
    val context = LocalContext.current
    val latest = remember { UpdateManager.cachedLatest(context) }

    SettingsSection(title = "Changelog", icon = Icons.Outlined.History) {
        SettingsGroup {
            if (latest == null) {
                SettingsItem(
                    icon = Icons.Outlined.Refresh,
                    title = "No release notes yet",
                    subtitle = "Open Updates and check for updates to load the changelog.",
                    onClick = onOpenUpdates
                )
            } else {
                SettingsItemCard(onClick = null) {
                    SelectionContainer {
                        ReleaseNotes(
                            version = latest.version,
                            notes = latest.notes,
                            prerelease = UpdateInfo.isPrerelease(latest.version)
                        )
                    }
                }
                if (latest.releaseUrl.isNotBlank()) {
                    SettingsItem(
                        icon = Icons.Outlined.OpenInNew,
                        title = "Open release page",
                        onClick = { openExternal(context, latest.releaseUrl) }
                    )
                }
            }
        }
    }
}