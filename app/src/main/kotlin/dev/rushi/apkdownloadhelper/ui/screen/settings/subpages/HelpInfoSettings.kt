package dev.rushi.apkdownloadhelper.ui.screen.settings.subpages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.rushi.apkdownloadhelper.HelperButton
import dev.rushi.apkdownloadhelper.ui.shared.dialog.FullScreenPopup
import dev.rushi.apkdownloadhelper.ui.shared.release.AppChangeLog
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsGroup
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsItem
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSection
import dev.rushi.apkdownloadhelper.ui.util.openExternal

private const val URL_MORPHE_MANAGER = "https://github.com/MorpheApp/morphe-manager"

// ==========================================
// HELP & INFO (settings subpage)
// Two cards: Changelog and Credits, each opens a full-screen popup.
// ==========================================
@Composable
internal fun HelpInfoTabContent(
    onOpenUpdates: () -> Unit
) {
    val context = LocalContext.current
    var showChangelog by remember { mutableStateOf(false) }
    var showCredits by remember { mutableStateOf(false) }

    if (showChangelog) {
        FullScreenPopup(title = "Changelog", onDismiss = { showChangelog = false }) {
            AppChangeLog(onOpenUpdates = {
                showChangelog = false
                onOpenUpdates()
            })
        }
    }

    if (showCredits) {
        FullScreenPopup(title = "Credits", onDismiss = { showCredits = false }) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Morphe Helper is built from prior work of Morphe Manager.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                HelperButton(
                    text = "Morphe Manager",
                    onClick = { openExternal(context, URL_MORPHE_MANAGER) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    SettingsSection(title = "Project", icon = Icons.Outlined.Info) {
        SettingsGroup {
            SettingsItem(
                icon = Icons.Outlined.History,
                title = "Changelog",
                subtitle = "What's new in each release",
                onClick = { showChangelog = true }
            )
            SettingsItem(
                icon = Icons.Outlined.Groups,
                title = "Credits",
                subtitle = "The project behind this app",
                onClick = { showCredits = true }
            )
        }
    }
}