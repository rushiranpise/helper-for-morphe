package dev.rushi.apkdownloadhelper.ui.screen.settings.sections

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Security
import androidx.compose.runtime.Composable
import dev.rushi.apkdownloadhelper.storage.HelperSettings
import dev.rushi.apkdownloadhelper.ui.screen.settings.SettingsCategory
import dev.rushi.apkdownloadhelper.ui.screen.settings.SubpageMatchSection
import dev.rushi.apkdownloadhelper.ui.screen.settings.subpages.AdvancedTabContent
import dev.rushi.apkdownloadhelper.ui.screen.settings.subpages.VirusTotalTabContent
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsGroup
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsItem
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSection

// ==========================================
// SECURITY & NETWORK SECTION (main settings page)
// Subpages: NetworkSettings.kt, VirusTotalSettings.kt
// ==========================================
@Composable
internal fun SecurityNetworkSection(
    settings: HelperSettings,
    onSettingsChange: (HelperSettings) -> Unit,
    onOpenCategory: (SettingsCategory) -> Unit,
    searchActive: Boolean
) {
    if (!searchActive) {
        SettingsSection(title = "Security & network", icon = Icons.Outlined.Security) {
            SettingsGroup {
                listOf(
                    SettingsCategory.NETWORK,
                    SettingsCategory.VIRUSTOTAL
                ).forEach { categoryItem ->
                    SettingsItem(
                        onClick = { onOpenCategory(categoryItem) },
                        icon = categoryItem.icon,
                        title = categoryItem.title,
                        subtitle = categoryItem.subtitle
                    )
                }
            }
        }
    } else {
        SubpageMatchSection(SettingsCategory.NETWORK, onOpenCategory) {
            AdvancedTabContent(settings = settings, onSettingsChange = onSettingsChange)
        }
        SubpageMatchSection(SettingsCategory.VIRUSTOTAL, onOpenCategory) {
            VirusTotalTabContent(settings = settings, onSettingsChange = onSettingsChange)
        }
    }
}