package dev.rushi.apkdownloadhelper.ui.screen.settings.subpages

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.rushi.apkdownloadhelper.storage.HelperSettings
import dev.rushi.apkdownloadhelper.storage.UpdateChannel
import dev.rushi.apkdownloadhelper.storage.UpdateMode
import dev.rushi.apkdownloadhelper.ui.screen.settings.SettingsPageDetail
import dev.rushi.apkdownloadhelper.ui.shared.dialog.SettingsChoice
import dev.rushi.apkdownloadhelper.ui.shared.dialog.SettingsChoiceDialog
import dev.rushi.apkdownloadhelper.ui.shared.dialog.ShizukuPackageDialog
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsGroup
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsItem
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSection
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSwitchItem
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsValueText
import dev.rushi.apkdownloadhelper.ui.util.handleShizukuAction
import dev.rushi.apkdownloadhelper.updater.ShizukuHelper
import dev.rushi.apkdownloadhelper.updater.UpdateManager

@Composable
internal fun UpdateScreen(
    settings: HelperSettings,
    onSettingsChange: (HelperSettings) -> Unit,
    refreshToken: Int,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var modeDialog by remember { mutableStateOf(false) }
    var channelDialog by remember { mutableStateOf(false) }
    var packageDialog by remember { mutableStateOf(false) }

    val shizukuStatus = remember(refreshToken, settings.shizukuPackage) {
        ShizukuHelper.status(context)
    }
    val batteryUnrestricted = remember(refreshToken) {
        UpdateManager.isBatteryUnrestricted(context)
    }

    // Same page shell as every other settings subpage (frosted header + bottom Close pill)
    SettingsPageDetail(
        title = "Updates",
        onBack = onBack
    ) {
        SettingsSection(title = "Update settings", icon = Icons.Outlined.Settings) {
            SettingsGroup {
                SettingsSwitchItem(
                    icon = Icons.Outlined.HelpOutline,
                    title = "In-app update popup",
                    subtitle = "Show a dialog on launch when a newer release is available.",
                    checked = settings.updatePopup,
                    onToggle = { onSettingsChange(settings.copy(updatePopup = !settings.updatePopup)) }
                )
                SettingsItem(
                    icon = Icons.Outlined.TrendingUp,
                    title = "Update channel",
                    subtitle = settings.updateChannel.description,
                    onClick = { channelDialog = true },
                    trailingContent = { SettingsValueText(settings.updateChannel.title) }
                )
                SettingsItem(
                    icon = Icons.Outlined.Download,
                    title = "Update mode",
                    subtitle = settings.updateMode.description,
                    onClick = { modeDialog = true },
                    trailingContent = { SettingsValueText(settings.updateMode.title) }
                )
            }
        }

        SettingsSection(title = "Shizuku", icon = Icons.Outlined.Shield) {
            SettingsGroup {
                SettingsItem(
                    icon = Icons.Outlined.Shield,
                    title = "Shizuku",
                    subtitle = "Silent installs need Shizuku running and this app approved.",
                    onClick = { handleShizukuAction(context, shizukuStatus) },
                    trailingContent = {
                        SettingsValueText(
                            ShizukuHelper.statusLabel(
                                context,
                                shizukuStatus
                            )
                        )
                    }
                )
                SettingsItem(
                    icon = Icons.Outlined.PhoneAndroid,
                    title = "Shizuku app package",
                    subtitle = "Only needed for a Shizuku fork with a different package name.",
                    onClick = { packageDialog = true },
                    trailingContent = { SettingsValueText(settings.shizukuPackage.ifBlank { "Default" }) }
                )
            }
        }

        SettingsSection(title = "Background", icon = Icons.Outlined.Settings) {
            SettingsGroup {
                SettingsItem(
                    icon = Icons.Outlined.Settings,
                    title = "Battery optimization",
                    subtitle = "Keep update checks reliable when Android restricts background work.",
                    onClick = { UpdateManager.requestBatteryExemption(context) },
                    trailingContent = { SettingsValueText(if (batteryUnrestricted) "Unrestricted" else "Optimized") }
                )
            }
        }
    }

    if (channelDialog) {
        val channels = UpdateChannel.entries
        SettingsChoiceDialog(
            title = "Update channel",
            choices = channels.map { channel ->
                SettingsChoice(
                    icon = if (channel == UpdateChannel.BETA) Icons.Outlined.TrendingUp else Icons.Outlined.CheckCircle,
                    title = channel.title,
                    description = channel.description
                )
            },
            selectedIndex = channels.indexOf(settings.updateChannel),
            onSelect = { index ->
                val channel = channels[index]
                channelDialog = false
                if (channel != settings.updateChannel) {
                    // Drop the old channel's cached release and notification; Info
                    // checks the new channel when it opens.
                    UpdateManager.resetForChannelSwitch(context)
                    onSettingsChange(settings.copy(updateChannel = channel))
                }
            },
            onDismiss = { channelDialog = false }
        )
    }

    if (modeDialog) {
        val modes = UpdateMode.entries
        SettingsChoiceDialog(
            title = "Update mode",
            choices = modes.map { mode ->
                SettingsChoice(
                    icon = when (mode) {
                        UpdateMode.NOTIFY -> Icons.Outlined.HelpOutline
                        UpdateMode.SHIZUKU -> Icons.Outlined.Shield
                    },
                    title = mode.title,
                    description = mode.description
                )
            },
            selectedIndex = modes.indexOf(settings.updateMode),
            onSelect = { index ->
                onSettingsChange(settings.copy(updateMode = modes[index]))
                modeDialog = false
            },
            onDismiss = { modeDialog = false }
        )
    }

    if (packageDialog) {
        ShizukuPackageDialog(
            initial = settings.shizukuPackage,
            onSave = { value ->
                onSettingsChange(settings.copy(shizukuPackage = value))
                packageDialog = false
            },
            onDismiss = { packageDialog = false }
        )
    }
}
