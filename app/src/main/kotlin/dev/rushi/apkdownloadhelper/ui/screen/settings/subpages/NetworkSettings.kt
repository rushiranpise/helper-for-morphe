package dev.rushi.apkdownloadhelper.ui.screen.settings.subpages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.storage.HelperSettings
import dev.rushi.apkdownloadhelper.storage.NetworkPolicy
import dev.rushi.apkdownloadhelper.ui.screen.settings.icon
import dev.rushi.apkdownloadhelper.ui.shared.dialog.SettingsChoice
import dev.rushi.apkdownloadhelper.ui.shared.dialog.SettingsChoiceDialog
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsGroup
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsItem
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSection
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSwitchItem
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsValueText

// ==========================================
// 3. NETWORK TAB
// ==========================================
@Composable
internal fun AdvancedTabContent(
    settings: HelperSettings,
    onSettingsChange: (HelperSettings) -> Unit
) {
    var policyDialog by remember { mutableStateOf(false) }
    val policies = NetworkPolicy.entries

    if (policyDialog) {
        SettingsChoiceDialog(
            title = stringResource(R.string.connection),
            choices = policies.map { SettingsChoice(it.icon(), it.title, it.description) },
            selectedIndex = policies.indexOf(settings.networkPolicy),
            onSelect = { index ->
                onSettingsChange(settings.copy(networkPolicy = policies[index]))
                policyDialog = false
            },
            onDismiss = { policyDialog = false }
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SettingsSection(title = "Network routing", icon = Icons.Outlined.NetworkCheck) {
            SettingsGroup {
                SettingsItem(
                    icon = settings.networkPolicy.icon(),
                    title = stringResource(R.string.network_policy),
                    subtitle = settings.networkPolicy.description,
                    onClick = { policyDialog = true },
                    trailingContent = { SettingsValueText(settings.networkPolicy.title) }
                )
                SettingsSwitchItem(
                    icon = Icons.Outlined.Dns,
                    title = stringResource(R.string.adguard_dns),
                    subtitle = "Blocks ads and trackers on download pages.",
                    checked = settings.adGuardDns,
                    onToggle = { onSettingsChange(settings.copy(adGuardDns = !settings.adGuardDns)) }
                )
                SettingsSwitchItem(
                    icon = Icons.Outlined.Explore,
                    title = "Use Morphe's resolver",
                    subtitle = "Ask Morphe where its own download dialog would go.",
                    checked = settings.useMorpheResolver,
                    onToggle = { onSettingsChange(settings.copy(useMorpheResolver = !settings.useMorpheResolver)) }
                )
            }
        }
    }
}