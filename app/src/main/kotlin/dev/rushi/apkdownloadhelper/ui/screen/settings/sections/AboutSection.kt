package dev.rushi.apkdownloadhelper.ui.screen.settings.sections

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.storage.HelperSettings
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
    settings: HelperSettings,
    refreshToken: Int = 0,
    onOpenCategory: (SettingsCategory) -> Unit,
    searchActive: Boolean
) {
    if (!searchActive) {
        SettingsSection(title = stringResource(R.string.settings_about_section), icon = Icons.Outlined.Info) {
            SettingsGroup {
                listOf(
                    SettingsCategory.HELPER_DETAILS,
                    SettingsCategory.HELP_INFO
                ).forEach { categoryItem ->
                    SettingsItem(
                        onClick = { onOpenCategory(categoryItem) },
                        icon = categoryItem.icon,
                        title = stringResource(categoryItem.titleRes),
                        subtitle = stringResource(
                            if (categoryItem == SettingsCategory.HELP_INFO) {
                                R.string.settings_cat_help_info_desc
                            } else {
                                categoryItem.subtitleRes
                            }
                        )
                    )
                }
            }
        }
    } else {
        SubpageMatchSection(SettingsCategory.HELP_INFO, onOpenCategory) {
            HelpInfoTabContent(
                settings = settings,
                refreshToken = refreshToken
            )
        }
    }
}