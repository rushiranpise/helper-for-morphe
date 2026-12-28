package dev.rushi.apkdownloadhelper.ui.screen.settings.sections

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.storage.HelperSettings
import dev.rushi.apkdownloadhelper.ui.screen.settings.subpages.CustomizationTabContent
import dev.rushi.apkdownloadhelper.ui.screen.settings.SettingsCategory
import dev.rushi.apkdownloadhelper.ui.screen.settings.SubpageMatchSection
import dev.rushi.apkdownloadhelper.ui.screen.settings.subpages.AppearanceTabContent
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsGroup
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsItem
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSection

// ==========================================
// GENERAL SECTION (main settings page)
// Subpages: AppearanceSettings.kt, CustomizationSettings.kt
// ==========================================
@Composable
internal fun GeneralSection(
    settings: HelperSettings,
    onSettingsChange: (HelperSettings) -> Unit,
    onOpenCategory: (SettingsCategory) -> Unit,
    searchActive: Boolean
) {
    if (!searchActive) {
        SettingsSection(title = stringResource(R.string.settings_general_section), icon = Icons.Outlined.Tune) {
            SettingsGroup {
                listOf(
                    SettingsCategory.APPEARANCE,
                    SettingsCategory.CUSTOMIZATION
                ).forEach { categoryItem ->
                    SettingsItem(
                        onClick = { onOpenCategory(categoryItem) },
                        icon = categoryItem.icon,
                        title = stringResource(categoryItem.titleRes),
                        subtitle = stringResource(categoryItem.subtitleRes)
                    )
                }
            }
        }
    } else {
        SubpageMatchSection(SettingsCategory.APPEARANCE, onOpenCategory) {
            AppearanceTabContent(settings = settings, onSettingsChange = onSettingsChange)
        }
        SubpageMatchSection(SettingsCategory.CUSTOMIZATION, onOpenCategory) {
            CustomizationTabContent(settings = settings, onSettingsChange = onSettingsChange)
        }
    }
}