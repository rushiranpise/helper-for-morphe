package dev.rushi.apkdownloadhelper.ui.screen.settings.sections

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.storage.FastModePolicy
import dev.rushi.apkdownloadhelper.storage.HelperSettings
import dev.rushi.apkdownloadhelper.ui.screen.settings.SettingsCategory
import dev.rushi.apkdownloadhelper.ui.screen.settings.SubpageMatchSection
import dev.rushi.apkdownloadhelper.ui.screen.settings.subpages.SystemTabContent
import dev.rushi.apkdownloadhelper.ui.shared.dialog.SettingsChoice
import dev.rushi.apkdownloadhelper.ui.shared.dialog.SettingsChoiceDialog
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsGroup
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsItem
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSection
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSwitchItem
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsValueText

// ==========================================
// DOWNLOADING SECTION (main settings page)
// Fast mode switch + "select version" row + policy dialog logic.
// Subpage: SystemSettings.kt
// ==========================================
@Composable
internal fun DownloadingSection(
    settings: HelperSettings,
    onSettingsChange: (HelperSettings) -> Unit,
    onOpenCategory: (SettingsCategory) -> Unit,
    searchActive: Boolean
) {
    var fastModePolicyDialog by remember { mutableStateOf(false) }
    val fastPolicies = FastModePolicy.entries

    if (fastModePolicyDialog) {
        SettingsChoiceDialog(
            title = stringResource(R.string.select_version_to_fetch),
            choices = fastPolicies.map { policy ->
                SettingsChoice(Icons.Outlined.Tune, stringResource(policy.titleRes), stringResource(policy.descriptionRes))
            },
            selectedIndex = fastPolicies.indexOf(settings.fastModePolicy),
            onSelect = { index ->
                onSettingsChange(settings.copy(fastModePolicy = fastPolicies[index]))
                fastModePolicyDialog = false
            },
            onDismiss = { fastModePolicyDialog = false }
        )
    }

    if (!searchActive) {
        SettingsSection(title = stringResource(R.string.settings_cat_downloads_title), icon = Icons.Outlined.SdStorage) {
            SettingsGroup {
                SettingsSwitchItem(
                    icon = Icons.Outlined.Bolt,
                    title = stringResource(R.string.enable_fast_mode),
                    subtitle = stringResource(R.string.enable_fast_mode_subtitle),
                    checked = settings.fastMode,
                    onToggle = { onSettingsChange(settings.copy(fastMode = !settings.fastMode)) }
                )
                AnimatedVisibility(
                    visible = settings.fastMode,
                    enter = expandVertically(
                        animationSpec = tween(220, easing = LinearOutSlowInEasing),
                        expandFrom = Alignment.Top
                    ) + slideInVertically(
                        animationSpec = tween(220, easing = LinearOutSlowInEasing),
                        initialOffsetY = { -it / 3 }
                    ) + fadeIn(tween(180)),
                    exit = shrinkVertically(
                        animationSpec = tween(180, easing = FastOutLinearInEasing),
                        shrinkTowards = Alignment.Top
                    ) + slideOutVertically(
                        animationSpec = tween(180, easing = FastOutLinearInEasing),
                        targetOffsetY = { -it / 3 }
                    ) + fadeOut(tween(140))
                ) {
                    SettingsItem(
                        icon = Icons.Outlined.Tune,
                        title = stringResource(R.string.select_version_to_fetch),
                        onClick = { fastModePolicyDialog = true },
                        trailingContent = { SettingsValueText(stringResource(settings.fastModePolicy.titleRes)) }
                    )
                }
                SettingsItem(
                    onClick = { onOpenCategory(SettingsCategory.DOWNLOADS) },
                    icon = SettingsCategory.DOWNLOADS.icon,
                    title = stringResource(SettingsCategory.DOWNLOADS.titleRes),
                    subtitle = stringResource(SettingsCategory.DOWNLOADS.subtitleRes)
                )
            }
        }
    } else {
        // Search mode: Fast mode items stay searchable, then the subpage matches.
        SettingsSection(
            title = stringResource(R.string.settings_cat_downloads_title),
            icon = Icons.Outlined.SdStorage,
            onTitleClick = { onOpenCategory(SettingsCategory.DOWNLOADS) }
        ) {
            SettingsGroup {
                SettingsSwitchItem(
                    icon = Icons.Outlined.Bolt,
                    title = stringResource(R.string.enable_fast_mode),
                    subtitle = stringResource(R.string.enable_fast_mode_subtitle),
                    checked = settings.fastMode,
                    onToggle = { onSettingsChange(settings.copy(fastMode = !settings.fastMode)) }
                )
                if (settings.fastMode) {
                    SettingsItem(
                        icon = Icons.Outlined.Tune,
                        title = stringResource(R.string.settings_downloading_which_version),
                        onClick = { fastModePolicyDialog = true },
                        trailingContent = { SettingsValueText(stringResource(settings.fastModePolicy.titleRes)) }
                    )
                }
            }
        }
        SubpageMatchSection(SettingsCategory.DOWNLOADS, onOpenCategory) {
            SystemTabContent(settings = settings, onSettingsChange = onSettingsChange)
        }
    }
}