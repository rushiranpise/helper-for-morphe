package dev.rushi.apkdownloadhelper.ui.screen.settings.subpages

import androidx.compose.ui.res.stringResource
import dev.rushi.apkdownloadhelper.R

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rushi.apkdownloadhelper.storage.*
import dev.rushi.apkdownloadhelper.ui.shared.appcard.AppListCard
import dev.rushi.apkdownloadhelper.ui.shared.icon.ThemedIcon
import dev.rushi.apkdownloadhelper.ui.shared.settings.SearchableSetting
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsGroup
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsItemCard
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSection
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSwitchItem
import dev.rushi.apkdownloadhelper.ui.theme.AppDefaults
import dev.rushi.apkdownloadhelper.ui.theme.LocalMonochromeTheme
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import dev.rushi.apkdownloadhelper.updater.ArchiveApp
import dev.rushi.apkdownloadhelper.updater.MorpheArchive

// ==========================================
// 1B. MORE CUSTOMIZATION TAB
// ==========================================
@Composable
internal fun CustomizationTabContent(
    settings: HelperSettings,
    onSettingsChange: (HelperSettings) -> Unit
) {
    val monochrome = LocalMonochromeTheme.current
    val useGradient = settings.useGradientCardColors && !monochrome
    val scheme = MaterialTheme.colorScheme

    var liveYoutubeApp by remember {
        mutableStateOf<ArchiveApp?>(null)
    }
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        liveYoutubeApp = withContext(Dispatchers.IO) {
            runCatching {
                MorpheArchive
                    .loadCachedIndex(context)
            }.getOrNull()
        }?.apps?.firstOrNull { it.packageName == "com.google.android.youtube" }
    }

    val previewApp = liveYoutubeApp ?: ArchiveApp(
        packageName = "com.google.android.youtube",
        name = "YouTube",
        iconColor = "#FF0033",
        iconUrl = "https://play-lh.googleusercontent.com/QNmuZQc9I6Zbe3mWnSr0hycnENqGFCI5p3yE29Hkxtf22T0IWS6zTrpxULLyyjWpB7ONAXDsDQXnXcVWokl3eg"
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SettingsSection(title = stringResource(R.string.settings_custom_find_apps_section), icon = Icons.Outlined.ViewList) {
            SettingsGroup {
                SettingsSwitchItem(
                    icon = Icons.Outlined.Explore,
                    title = stringResource(R.string.settings_custom_hide_find_apps),
                    subtitle = stringResource(R.string.settings_custom_hide_find_apps_desc),
                    checked = settings.hideFindAppsTab,
                    onToggle = {
                        onSettingsChange(settings.copy(hideFindAppsTab = !settings.hideFindAppsTab))
                    }
                )

                // Animates the sub-options out of existence when the tab is hidden
                AnimatedVisibility(
                    visible = !settings.hideFindAppsTab,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column {
                        SettingsSwitchItem(
                            icon = Icons.Outlined.HowToVote,
                            title = stringResource(R.string.settings_custom_hide_requests),
                            subtitle = stringResource(R.string.settings_custom_hide_requests_desc),
                            checked = settings.hideRequestsButton,
                            onToggle = {
                                onSettingsChange(settings.copy(hideRequestsButton = !settings.hideRequestsButton))
                            }
                        )
                        SettingsSwitchItem(
                            icon = Icons.Outlined.Dns,
                            title = stringResource(R.string.settings_custom_hide_stats),
                            subtitle = stringResource(R.string.settings_custom_hide_stats_desc),
                            checked = settings.hideFindAppsStats,
                            onToggle = {
                                onSettingsChange(settings.copy(hideFindAppsStats = !settings.hideFindAppsStats))
                            }
                        )
                        SettingsSwitchItem(
                            icon = Icons.Outlined.Warning,
                            title = stringResource(R.string.settings_custom_hide_disclaimer),
                            subtitle = stringResource(R.string.settings_custom_hide_disclaimer_desc),
                            checked = settings.hideCommunityNotice,
                            onToggle = {
                                onSettingsChange(settings.copy(hideCommunityNotice = !settings.hideCommunityNotice))
                            }
                        )
                    }
                }
            }
        }

        SettingsSection(title = stringResource(R.string.settings_custom_others_section), icon = Icons.Outlined.Settings) {
            SettingsGroup {
                SettingsSwitchItem(
                    icon = Icons.Outlined.Notifications,
                    title = stringResource(R.string.settings_custom_hide_tracking),
                    subtitle = stringResource(R.string.settings_custom_hide_tracking_desc),
                    checked = settings.hideTracking,
                    onToggle = {
                        onSettingsChange(settings.copy(hideTracking = !settings.hideTracking))
                    }
                )

                SettingsSwitchItem(
                    icon = Icons.Outlined.Refresh,
                    title = stringResource(R.string.settings_custom_repatch),
                    subtitle = stringResource(R.string.settings_custom_repatch_desc),
                    checked = settings.repatchOnBuildChange,
                    onToggle = {
                        onSettingsChange(settings.copy(repatchOnBuildChange = !settings.repatchOnBuildChange))
                    }
                )

                // Toggle + Live YouTube Preview inside the SAME card container
                val gradientTitle = stringResource(R.string.settings_custom_gradient_cards)
                val gradientDesc = stringResource(R.string.settings_custom_gradient_cards_desc)
                SearchableSetting(listOf(gradientTitle, gradientDesc)) {
                    SettingsItemCard(
                        onClick = {
                            onSettingsChange(settings.copy(useGradientCardColors = !settings.useGradientCardColors))
                        }
                    ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ThemedIcon(
                                icon = Icons.Outlined.AutoAwesome,
                                size = AppDefaults.IconSize,
                                tint = scheme.primary
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = gradientTitle,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    color = scheme.onSurface
                                )
                                Text(
                                    text = gradientDesc,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.useGradientCardColors,
                                onCheckedChange = {
                                    onSettingsChange(settings.copy(useGradientCardColors = it))
                                },
                                thumbContent = {
                                    Icon(
                                        imageVector = if (settings.useGradientCardColors) Icons.Outlined.Check else Icons.Outlined.Close,
                                        contentDescription = null,
                                        modifier = Modifier.size(SwitchDefaults.IconSize)
                                    )
                                }
                            )
                        }

                        // Framed on the app's real background color so the theme card color stands out clearly
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(26.dp))
                                .background(scheme.background)
                                .padding(10.dp)
                        ) {
                            AppListCard(
                                app = previewApp,
                                installed = false,
                                favourite = false,
                                shape = RoundedCornerShape(22.dp),
                                useGradient = settings.useGradientCardColors,
                                onToggleFavourite = {},
                                onClick = {
                                    onSettingsChange(settings.copy(useGradientCardColors = !settings.useGradientCardColors))
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    }
                }
            }
        }
    }
}
