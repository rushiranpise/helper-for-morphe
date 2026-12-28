package dev.rushi.apkdownloadhelper.ui.screen.settings.subpages

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.storage.HelperSettings
import dev.rushi.apkdownloadhelper.storage.ThemeMode
import dev.rushi.apkdownloadhelper.storage.ThemeStyle
import dev.rushi.apkdownloadhelper.ui.shared.color.AccentPresets
import dev.rushi.apkdownloadhelper.ui.shared.color.AccentSwatchGrid
import dev.rushi.apkdownloadhelper.ui.shared.dialog.AccentPickerDialog
import dev.rushi.apkdownloadhelper.ui.shared.selection.ThemeSelectorCard
import dev.rushi.apkdownloadhelper.ui.shared.settings.SearchableSetting
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsGroup
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsItemCard
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSection
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSwitchItem
import dev.rushi.apkdownloadhelper.ui.theme.AppDefaults
import dev.rushi.apkdownloadhelper.ui.theme.toAccentColorOrNull
import dev.rushi.apkdownloadhelper.ui.theme.toHexString

// ==========================================
// 1. APPEARANCE TAB
// ==========================================
@Composable
internal fun AppearanceTabContent(
    settings: HelperSettings,
    onSettingsChange: (HelperSettings) -> Unit
) {
    var showAccentPicker by rememberSaveable { mutableStateOf(false) }
    val supportsDynamicColor = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val accent = settings.customAccentColor.toAccentColorOrNull()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {

        SettingsSection(title = stringResource(R.string.settings_appearance_theme_section), icon = Icons.Outlined.Palette) {
            SearchableSetting(
                listOf(
                    stringResource(R.string.settings_appearance_theme_section),
                    stringResource(R.string.settings_theme_mode),
                    stringResource(R.string.colour_style),
                    stringResource(R.string.settings_theme_system_title),
                    stringResource(R.string.settings_theme_light_title),
                    stringResource(R.string.settings_theme_dark_title),
                    stringResource(R.string.settings_theme_style_morphe_title),
                    stringResource(R.string.settings_theme_style_material_you_title),
                    stringResource(R.string.settings_theme_style_monochrome_title)
                )
            ) {
                ThemeSelectorCard(
                    themeMode = settings.themeMode,
                    onThemeModeSelected = { onSettingsChange(settings.copy(themeMode = it)) },
                    themeStyle = settings.themeStyle,
                    supportsDynamicColor = supportsDynamicColor,
                    onThemeStyleSelected = { onSettingsChange(settings.copy(themeStyle = it)) }
                )
            }

            SettingsGroup {
                if (settings.themeStyle == ThemeStyle.MORPHE) {
                    SearchableSetting(listOf(stringResource(R.string.accent_colour))) {
                        SettingsItemCard(onClick = null) {
                            Column(
                                modifier = Modifier.padding(AppDefaults.ContentPadding),
                                verticalArrangement = Arrangement.spacedBy(AppDefaults.ContentPaddingSmall)
                            ) {
                                Text(
                                    text = stringResource(R.string.accent_colour),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                AccentSwatchGrid(
                                    colors = AccentPresets,
                                    selected = accent,
                                    onSelect = { color ->
                                        onSettingsChange(settings.copy(customAccentColor = color.toHexString()))
                                    },
                                    onClear = { onSettingsChange(settings.copy(customAccentColor = "")) },
                                    onCustomClick = { showAccentPicker = true }
                                )
                            }
                        }
                    }
                }

                if (settings.themeMode != ThemeMode.LIGHT) {
                    SettingsSwitchItem(
                        icon = Icons.Outlined.Contrast,
                        title = stringResource(R.string.pure_black),
                        subtitle = stringResource(R.string.settings_appearance_pure_black_desc),
                        checked = settings.pureBlackTheme,
                        onToggle = { onSettingsChange(settings.copy(pureBlackTheme = !settings.pureBlackTheme)) }
                    )
                }
            }
        }

        // BACKGROUND SECTION
        SettingsSection(title = stringResource(R.string.settings_appearance_background_section), icon = Icons.Outlined.Wallpaper) {
            SettingsGroup {
                SettingsSwitchItem(
                    icon = Icons.Outlined.Wallpaper,
                    title = stringResource(R.string.settings_appearance_animated_bg),
                    subtitle = stringResource(R.string.settings_appearance_animated_bg_desc),
                    checked = settings.animatedBackground,
                    onToggle = {
                        onSettingsChange(settings.copy(animatedBackground = !settings.animatedBackground))
                    }
                )

                SettingsSwitchItem(
                    icon = Icons.Outlined.BlurOn,
                    title = stringResource(R.string.settings_appearance_blur),
                    subtitle = stringResource(R.string.settings_appearance_blur_desc),
                    checked = settings.blurEffects,
                    onToggle = {
                        onSettingsChange(settings.copy(blurEffects = !settings.blurEffects))
                    }
                )
            }
        }

    }

    if (showAccentPicker) {
        AccentPickerDialog(
            currentColorHex = settings.customAccentColor,
            onColorSelected = { color ->
                onSettingsChange(settings.copy(customAccentColor = color.toHexString()))
                showAccentPicker = false
            },
            onDismiss = { showAccentPicker = false }
        )
    }
}