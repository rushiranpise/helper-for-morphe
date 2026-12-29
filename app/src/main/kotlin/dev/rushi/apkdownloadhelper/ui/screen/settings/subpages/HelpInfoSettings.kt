package dev.rushi.apkdownloadhelper.ui.screen.settings.subpages

import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import dev.rushi.apkdownloadhelper.R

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
    val resources = LocalResources.current
    val updateAvailable = latest?.isNewerThan(BuildConfig.VERSION_NAME) == true

    fun checkNow() {
        if (installing) {
            checkMessage = resources.getString(R.string.settings_help_finish_install_first)
            return
        }
        if (checking) return
        val token = checkToken + 1
        checkToken = token
        checking = true
        checkMessage = resources.getString(R.string.checking_for_updates)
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
            installMessage = resources.getString(R.string.settings_help_wait_check)
            return
        }
        if (info.assetUrl.isBlank()) {
            installMessage = resources.getString(R.string.settings_help_no_apk_asset)
            return
        }
        installing = true
        scope.launch {
            installMessage = resources.getString(R.string.settings_help_downloading_version, info.version)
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
                    installMessage = resources.getString(R.string.settings_help_installing_shizuku)
                    val (ok, detail) = UpdateManager.installWithShizuku(context, file)
                    if (ok) {
                        installMessage = resources.getString(R.string.settings_help_update_installed)
                    } else {
                        val opened = UpdateManager.openInstaller(context, file)
                        installMessage = if (opened) {
                            resources.getString(R.string.settings_help_shizuku_failed_installer, detail)
                        } else {
                            resources.getString(R.string.settings_help_shizuku_failed_permission, detail)
                        }
                    }
                } else {
                    val opened = UpdateManager.openInstaller(context, file)
                    installMessage = if (opened) {
                        resources.getString(R.string.settings_help_installer_opened)
                    } else {
                        resources.getString(R.string.helper_install_permission_prompt)
                    }
                }
            } catch (error: Throwable) {
                installMessage = resources.getString(
                    R.string.settings_help_update_failed,
                    error.message ?: resources.getString(R.string.settings_help_unknown_error)
                )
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
            checkMessage = resources.getString(R.string.settings_help_checks_disabled)
            return@LaunchedEffect
        }
        checkNow()
    }

    if (showChangelog) {
        FullScreenPopup(title = stringResource(R.string.changelog), onDismiss = { showChangelog = false }) {
            AppChangeLog(
                fallbackInfo = latest,
                onUpdateChecked = { checked -> if (checked != null) latest = checked }
            )
        }
    }

    if (showCredits) {
        FullScreenPopup(title = stringResource(R.string.settings_help_credits), onDismiss = { showCredits = false }) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_help_credits_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                HelperButton(
                    text = stringResource(R.string.settings_help_morphe_manager),
                    onClick = { openExternal(context, URL_MORPHE_MANAGER) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    SettingsSection(title = stringResource(R.string.settings_help_project_section), icon = Icons.Outlined.Info) {
        SettingsGroup {
            SettingsItem(
                icon = Icons.Outlined.History,
                title = stringResource(R.string.changelog),
                subtitle = stringResource(R.string.settings_help_changelog_desc),
                onClick = { showChangelog = true }
            )
            SettingsItem(
                icon = Icons.Outlined.Groups,
                title = stringResource(R.string.settings_help_credits),
                subtitle = stringResource(R.string.settings_help_credits_desc),
                onClick = { showCredits = true }
            )
        }
    }

    SettingsSection(title = stringResource(R.string.settings_help_release_section), icon = Icons.Outlined.Refresh) {
        SettingsGroup {
            SettingsItem(
                icon = Icons.Outlined.PhoneAndroid,
                title = stringResource(R.string.settings_help_current_version),
                onClick = { },
                trailingContent = { SettingsValueText(stringResource(R.string.version_tag, BuildConfig.VERSION_NAME)) }
            )
            SettingsItem(
                icon = Icons.Outlined.Refresh,
                title = stringResource(if (checking) R.string.checking_for_updates else R.string.check_for_updates),
                subtitle = checkMessage ?: stringResource(R.string.settings_help_check_github_desc),
                onClick = { checkNow() },
                trailingContent = { SettingsValueText(if (checking) "" else stringResource(R.string.settings_help_check_action)) }
            )
        }
    }

    if (updateAvailable && latest != null) {
        val info = latest!!
        SearchableSetting(
            listOf(
                stringResource(R.string.settings_help_download_install),
                stringResource(R.string.settings_help_install_via_shizuku),
                stringResource(R.string.settings_help_install_update),
                stringResource(R.string.settings_help_update_available_keyword)
            )
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(AppDefaults.ItemSpacing)
            ) {
                HelperButton(
                    text = stringResource(
                        if (installing) R.string.settings_help_working else R.string.settings_help_download_install
                    ),
                    onClick = { install(false) },
                    modifier = Modifier.fillMaxWidth()
                )
                if (shizukuStatus == ShizukuHelper.READY) {
                    HelperOutlinedButton(
                        text = stringResource(R.string.settings_help_install_via_shizuku),
                        onClick = { install(true) },
                        icon = Icons.Outlined.Shield,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (info.assetUrl.isBlank()) {
                    Text(
                        text = stringResource(R.string.settings_help_no_apk),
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