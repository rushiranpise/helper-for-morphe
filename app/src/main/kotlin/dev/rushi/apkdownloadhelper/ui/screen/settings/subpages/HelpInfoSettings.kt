package dev.rushi.apkdownloadhelper.ui.screen.settings.subpages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.rushi.apkdownloadhelper.BuildConfig
import dev.rushi.apkdownloadhelper.HelperButton
import dev.rushi.apkdownloadhelper.HelperOutlinedButton
import dev.rushi.apkdownloadhelper.storage.HelperSettings
import dev.rushi.apkdownloadhelper.ui.shared.dialog.FullScreenPopup
import dev.rushi.apkdownloadhelper.ui.shared.release.AppChangeLog
import dev.rushi.apkdownloadhelper.ui.shared.settings.SearchableSetting
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsGroup
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsItem
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSection
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsValueText
import dev.rushi.apkdownloadhelper.ui.theme.AppDefaults
import dev.rushi.apkdownloadhelper.ui.util.openExternal
import dev.rushi.apkdownloadhelper.updater.ShizukuHelper
import dev.rushi.apkdownloadhelper.updater.UpdateManager
import kotlinx.coroutines.launch

private const val URL_MORPHE_MANAGER = "https://github.com/MorpheApp/morphe-manager"

// ==========================================
// HELP & INFO (settings subpage)
// Two cards: Changelog and Credits, each opens a full-screen popup.
// ==========================================
@Composable
internal fun HelpInfoTabContent(
    settings: HelperSettings,
    refreshToken: Int
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showChangelog by remember { mutableStateOf(false) }
    var showCredits by remember { mutableStateOf(false) }
    // Keyed to the channel: a cached beta must not survive a switch to Stable.
    var latest by remember(settings.updateChannel) { mutableStateOf(UpdateManager.cachedLatest(context)) }
    var checking by remember { mutableStateOf(false) }
    var checkToken by remember { mutableIntStateOf(0) }
    var checkMessage by remember(settings.updateChannel) { mutableStateOf<String?>(null) }
    var installing by remember { mutableStateOf(false) }
    var installMessage by remember(settings.updateChannel) { mutableStateOf<String?>(null) }

    val shizukuStatus = remember(refreshToken, settings.shizukuPackage) {
        ShizukuHelper.status(context)
    }
    val updateAvailable = latest?.isNewerThan(BuildConfig.VERSION_NAME) == true

    fun checkNow() {
        if (installing) {
            checkMessage = "Finish the current install first."
            return
        }
        if (checking) return
        val token = checkToken + 1
        checkToken = token
        checking = true
        checkMessage = "Checking for updates…"
        scope.launch {
            val result = UpdateManager.checkForUpdates(
                context = context,
                manual = true,
                settings = settings
            )
            if (token != checkToken) return@launch
            latest = result.info ?: latest
            checkMessage = result.message
            checking = false
        }
    }

    fun install(useShizuku: Boolean) {
        val info = latest ?: return
        if (installing) return
        if (checking) {
            installMessage = "Wait for the update check to finish."
            return
        }
        if (info.assetUrl.isBlank()) {
            installMessage = "This release has no APK asset."
            return
        }
        installing = true
        scope.launch {
            installMessage = "Downloading v${info.version}…"
            try {
                val file = UpdateManager.download(context, info)
                val verification = UpdateManager.verifyDownloadedApk(context, file, info)
                if (verification != null) {
                    file.delete()
                    installMessage = verification
                } else if (
                    useShizuku &&
                    ShizukuHelper.status(context) == ShizukuHelper.READY
                ) {
                    installMessage = "Installing with Shizuku…"
                    val (ok, detail) = UpdateManager.installWithShizuku(context, file)
                    if (ok) {
                        installMessage = "Update installed. Reopen the helper."
                    } else {
                        val opened = UpdateManager.openInstaller(context, file)
                        installMessage = if (opened) {
                            "Shizuku failed: $detail. Opening the Android installer…"
                        } else {
                            "Shizuku failed: $detail. Allow installs from this app, then tap Install again."
                        }
                    }
                } else {
                    val opened = UpdateManager.openInstaller(context, file)
                    installMessage = if (opened) {
                        "Android installer opened. Follow the prompt."
                    } else {
                        "Allow installs from this app, then tap Install again."
                    }
                }
            } catch (error: Throwable) {
                installMessage = "Update failed: ${error.message ?: "unknown error"}"
            } finally {
                installing = false
            }
        }
    }

    LaunchedEffect(settings.updateChannel) {
        // Drop any result still in flight from the previous channel.
        checkToken += 1
        checking = false
        latest = UpdateManager.cachedLatest(context)
        checkMessage = null
        installMessage = null
        if (latest != null) return@LaunchedEffect
        if (!settings.checkUpdates) {
            checkMessage = "Update checks are disabled."
            return@LaunchedEffect
        }
        checkNow()
    }

    if (showChangelog) {
        FullScreenPopup(title = "Changelog", onDismiss = { showChangelog = false }) {
            AppChangeLog(
                fallbackInfo = latest,
                onUpdateChecked = { checked -> if (checked != null) latest = checked }
            )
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

    SettingsSection(title = "Release", icon = Icons.Outlined.Refresh) {
        SettingsGroup {
            SettingsItem(
                icon = Icons.Outlined.PhoneAndroid,
                title = "Current version",
                onClick = { },
                trailingContent = { SettingsValueText("v${BuildConfig.VERSION_NAME}") }
            )
            SettingsItem(
                icon = Icons.Outlined.Refresh,
                title = if (checking) "Checking for updates…" else "Check for updates",
                subtitle = checkMessage ?: "Look for a newer release on GitHub.",
                onClick = { checkNow() },
                trailingContent = { SettingsValueText(if (checking) "" else "Check") }
            )
        }
    }

    if (updateAvailable && latest != null) {
        val info = latest!!
        SearchableSetting(
            listOf("Download and install", "Install via Shizuku", "Install update", "Update available")
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(AppDefaults.ItemSpacing)
            ) {
                HelperButton(
                    text = if (installing) "Working…" else "Download and install",
                    onClick = { install(false) },
                    modifier = Modifier.fillMaxWidth()
                )
                if (shizukuStatus == ShizukuHelper.READY) {
                    HelperOutlinedButton(
                        text = "Install via Shizuku",
                        onClick = { install(true) },
                        icon = Icons.Outlined.Shield,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (info.assetUrl.isBlank()) {
                    Text(
                        text = "This release has no APK attached.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                installMessage?.let { message ->
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}