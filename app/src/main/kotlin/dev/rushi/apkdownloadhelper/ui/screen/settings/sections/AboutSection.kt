package dev.rushi.apkdownloadhelper.ui.screen.settings.sections

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.Composable
import dev.rushi.apkdownloadhelper.ui.screen.settings.SettingsCategory
import dev.rushi.apkdownloadhelper.ui.screen.settings.SubpageMatchSection
import dev.rushi.apkdownloadhelper.ui.screen.settings.subpages.HelpInfoTabContent
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsGroup
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsItem
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSection

// ==========================================
// ABOUT SECTION (main settings page)
// Row: Help & info -> subpage HelpInfoSettings.kt -> Changelog subpage
// ==========================================
@Composable
internal fun AboutSection(
    onOpenUpdates: () -> Unit,
    onOpenCategory: (SettingsCategory) -> Unit,
    searchActive: Boolean
) {
    if (!searchActive) {
        SettingsSection(title = "About", icon = Icons.Outlined.Info) {
            SettingsGroup {
                listOf(
                    SettingsCategory.HELPER_DETAILS,
                    SettingsCategory.HELP_INFO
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
        SubpageMatchSection(SettingsCategory.HELP_INFO, onOpenCategory) {
            HelpInfoTabContent(onOpenUpdates = onOpenUpdates)
        }
    }
}