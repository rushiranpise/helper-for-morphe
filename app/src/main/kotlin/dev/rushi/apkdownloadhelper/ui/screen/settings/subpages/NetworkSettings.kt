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
            choices = policies.map { SettingsChoice(it.icon(), stringResource(it.titleRes), stringResource(it.descriptionRes)) },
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
        SettingsSection(title = stringResource(R.string.settings_network_routing_section), icon = Icons.Outlined.NetworkCheck) {
            SettingsGroup {
                SettingsItem(
                    icon = settings.networkPolicy.icon(),
                    title = stringResource(R.string.network_policy),
                    subtitle = stringResource(settings.networkPolicy.descriptionRes),
                    onClick = { policyDialog = true },
                    trailingContent = { SettingsValueText(stringResource(settings.networkPolicy.titleRes)) }
                )
                SettingsSwitchItem(
                    icon = Icons.Outlined.Dns,
                    title = stringResource(R.string.adguard_dns),
                    subtitle = stringResource(R.string.settings_network_adguard_desc),
                    checked = settings.adGuardDns,
                    onToggle = { onSettingsChange(settings.copy(adGuardDns = !settings.adGuardDns)) }
                )
                SettingsSwitchItem(
                    icon = Icons.Outlined.Explore,
                    title = stringResource(R.string.settings_network_morphe_resolver),
                    subtitle = stringResource(R.string.settings_network_morphe_resolver_desc),
                    checked = settings.useMorpheResolver,
                    onToggle = { onSettingsChange(settings.copy(useMorpheResolver = !settings.useMorpheResolver)) }
                )
            }
        }
    }
}