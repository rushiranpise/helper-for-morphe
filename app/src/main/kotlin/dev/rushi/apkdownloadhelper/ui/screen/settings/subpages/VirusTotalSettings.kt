package dev.rushi.apkdownloadhelper.ui.screen.settings.subpages

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.storage.HelperSettings
import dev.rushi.apkdownloadhelper.storage.VirusTotalScanMode
import dev.rushi.apkdownloadhelper.ui.shared.dialog.AppDialogDefaults
import dev.rushi.apkdownloadhelper.ui.shared.dialog.SettingsChoice
import dev.rushi.apkdownloadhelper.ui.shared.dialog.SettingsChoiceDialog
import dev.rushi.apkdownloadhelper.ui.shared.settings.SearchableSetting
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsGroup
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsItem
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSection
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSwitchItem
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsValueText
import dev.rushi.apkdownloadhelper.ui.shared.settings.VirusTotalApiKeyDialog
import dev.rushi.apkdownloadhelper.ui.shared.settings.VirusTotalQuotaCard

@Composable
internal fun VirusTotalTabContent(
    settings: HelperSettings,
    onSettingsChange: (HelperSettings) -> Unit
) {
    var scanModeDialog by remember { mutableStateOf(false) }
    var apiKeyDialog by remember { mutableStateOf(false) }
    val scanModes = VirusTotalScanMode.entries

    if (scanModeDialog) {
        SettingsChoiceDialog(
            title = stringResource(R.string.settings_vt_scan_mode),
            choices = scanModes.map { mode ->
                SettingsChoice(
                    icon = when (mode) {
                        VirusTotalScanMode.NEVER -> Icons.Outlined.Block
                        VirusTotalScanMode.ASK -> Icons.Outlined.HelpOutline
                        VirusTotalScanMode.ALWAYS -> Icons.Outlined.CheckCircle
                    },
                    title = stringResource(mode.titleRes),
                    description = stringResource(mode.descriptionRes)
                )
            },
            selectedIndex = scanModes.indexOf(settings.virusTotalScanMode),
            onSelect = { index ->
                onSettingsChange(settings.copy(virusTotalScanMode = scanModes[index]))
                scanModeDialog = false
            },
            onDismiss = { scanModeDialog = false }
        )
    }

    if (apiKeyDialog) {
        VirusTotalApiKeyDialog(
            initialApiKey = settings.virusTotalApiKey,
            onSave = { newKey ->
                onSettingsChange(settings.copy(virusTotalApiKey = newKey))
                apiKeyDialog = false
            },
            onDismiss = { apiKeyDialog = false }
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SettingsSection(title = stringResource(R.string.settings_vt_configurations_section), icon = Icons.Outlined.Shield) {
            SettingsGroup {
                SettingsSwitchItem(
                    icon = Icons.Outlined.Shield,
                    title = stringResource(R.string.virustotal_toggle),
                    subtitle = stringResource(R.string.virustotal_toggle_desc),
                    checked = settings.virusTotalEnabled,
                    onToggle = { onSettingsChange(settings.copy(virusTotalEnabled = !settings.virusTotalEnabled)) }
                )

                AnimatedVisibility(
                    visible = settings.virusTotalEnabled,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    val hasApiKey = settings.virusTotalApiKey.isNotBlank()
                    Column {
                        SettingsItem(
                            icon = Icons.Outlined.Key,
                            title = stringResource(R.string.api_key),
                            subtitle = if (hasApiKey) {
                                "${settings.virusTotalApiKey.take(4)} • • • • • • • •"
                            } else {
                                stringResource(R.string.settings_vt_api_key_prompt)
                            },
                            onClick = { apiKeyDialog = true },
                            trailingContent = {
                                ApiKeyStatusCircle(configured = hasApiKey)
                            }
                        )
                        SettingsItem(
                            icon = when (settings.virusTotalScanMode) {
                                VirusTotalScanMode.NEVER -> Icons.Outlined.Block
                                VirusTotalScanMode.ASK -> Icons.Outlined.HelpOutline
                                VirusTotalScanMode.ALWAYS -> Icons.Outlined.CheckCircle
                            },
                            title = stringResource(R.string.settings_vt_scan_mode),
                            subtitle = stringResource(settings.virusTotalScanMode.descriptionRes),
                            onClick = { scanModeDialog = true },
                            trailingContent = { SettingsValueText(stringResource(settings.virusTotalScanMode.titleRes)) }
                        )
                        AnimatedVisibility(
                            visible = settings.virusTotalScanMode != VirusTotalScanMode.NEVER,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            SettingsSwitchItem(
                                icon = Icons.Outlined.Verified,
                                title = stringResource(R.string.settings_vt_auto_proceed),
                                subtitle = stringResource(R.string.settings_vt_auto_proceed_desc),
                                checked = settings.virusTotalAutoProceed,
                                onToggle = {
                                    onSettingsChange(
                                        settings.copy(virusTotalAutoProceed = !settings.virusTotalAutoProceed)
                                    )
                                }
                            )
                        }
                        AnimatedVisibility(
                            visible = hasApiKey,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            SearchableSetting(
                                listOf(
                                    stringResource(R.string.virustotal_quota_search),
                                    stringResource(R.string.virustotal_quota),
                                    stringResource(R.string.virustotal)
                                )
                            ) {
                                VirusTotalQuotaCard(apiKey = settings.virusTotalApiKey)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ApiKeyStatusCircle(configured: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(AppDialogDefaults.SelectCircleSize)
            .clip(CircleShape)
            .background(
                if (configured) Color(0xFF22C55E)
                else scheme.surfaceVariant.copy(alpha = 0.65f)
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (configured) Icons.Outlined.Check else Icons.Outlined.Remove,
            contentDescription = stringResource(
                if (configured) R.string.settings_vt_api_key_configured
                else R.string.settings_vt_api_key_not_set
            ),
            tint = if (configured) Color.White else scheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.size(AppDialogDefaults.SelectCheckSize)
        )
    }
}