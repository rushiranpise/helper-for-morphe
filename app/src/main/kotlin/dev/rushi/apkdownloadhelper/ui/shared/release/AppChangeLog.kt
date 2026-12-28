package dev.rushi.apkdownloadhelper.ui.shared.release

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import dev.rushi.apkdownloadhelper.R
import androidx.compose.ui.unit.dp
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsItem
import dev.rushi.apkdownloadhelper.updater.UpdateInfo
import dev.rushi.apkdownloadhelper.updater.UpdateManager
import kotlinx.coroutines.launch

// ==========================================
// APP CHANGELOG (shared)
// Latest cached release notes. When nothing is cached yet, the empty state
// runs a manual update check so notes can load even with automatic checks off.
// Drop it into any settings page or bottom sheet: AppChangeLog(fallbackInfo = ...)
// ==========================================
@Composable
internal fun AppChangeLog(
    fallbackInfo: UpdateInfo? = null,
    onUpdateChecked: (UpdateInfo?) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var latest by remember(fallbackInfo) {
        mutableStateOf(UpdateManager.cachedLatest(context) ?: fallbackInfo)
    }
    var checking by remember { mutableStateOf(false) }
    var checkMessage by remember { mutableStateOf<String?>(null) }

    val info = latest
    if (info == null) {
        EmptyChangelogState(
            checking = checking,
            message = checkMessage,
            onCheckForUpdates = {
                if (!checking) {
                    checking = true
                    checkMessage = null
                    scope.launch {
                        val result = UpdateManager.checkForUpdates(context, manual = true)
                        val checked = result.info ?: UpdateManager.cachedLatest(context)
                        latest = checked
                        checkMessage = if (checked == null) result.message else null
                        checking = false
                        onUpdateChecked(checked)
                    }
                }
            }
        )
        return
    }

    SelectionContainer {
        ReleaseNotes(
            version = info.version,
            notes = info.notes,
            prerelease = UpdateInfo.isPrerelease(info.version)
        )
    }
}

@Composable
private fun VersionBadgeHeader(version: String, prerelease: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(
                    if (prerelease) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.NewReleases,
                contentDescription = null,
                tint = if (prerelease) {
                    MaterialTheme.colorScheme.onTertiaryContainer
                } else {
                    MaterialTheme.colorScheme.onPrimaryContainer
                },
                modifier = Modifier.size(20.dp)
            )
        }

        Column {
            Text(
                text = stringResource(R.string.app_changelog_version, version),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(if (prerelease) R.string.pre_release_build else R.string.stable_release),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EmptyChangelogState(
    checking: Boolean,
    message: String?,
    onCheckForUpdates: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Refresh,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        }
        Text(
            text = stringResource(R.string.changelog_empty_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = message ?: stringResource(R.string.changelog_load_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        SettingsItem(
            icon = Icons.Outlined.Refresh,
            title = stringResource(if (checking) R.string.checking_for_updates else R.string.check_for_updates),
            onClick = onCheckForUpdates
        )
    }
}