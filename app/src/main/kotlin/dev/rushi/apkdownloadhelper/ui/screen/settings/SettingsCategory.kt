package dev.rushi.apkdownloadhelper.ui.screen.settings

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.ui.graphics.vector.ImageVector
import dev.rushi.apkdownloadhelper.R

internal enum class SettingsCategory(
    @param:StringRes val titleRes: Int,
    @param:StringRes val subtitleRes: Int,
    val icon: ImageVector,
    val searchable: Boolean = true
) {
    SOURCES(R.string.settings_cat_sources_title, R.string.settings_cat_sources_desc, Icons.Outlined.Dns),
    MANUAL_LOCKED_SOURCES(R.string.manual_locked_sources, R.string.manual_locked_sources_subtitle, Icons.Outlined.Lock),
    APPEARANCE(R.string.settings_cat_appearance_title, R.string.settings_cat_appearance_desc, Icons.Outlined.Palette),
    CUSTOMIZATION(R.string.settings_cat_customization_title, R.string.settings_cat_customization_desc, Icons.Outlined.Tune),
    DOWNLOADS(R.string.settings_cat_downloads_title, R.string.settings_cat_downloads_desc, Icons.Outlined.SdStorage),
    NETWORK(R.string.settings_cat_network_title, R.string.settings_cat_network_desc, Icons.Outlined.NetworkCheck),
    VIRUSTOTAL(R.string.virustotal, R.string.settings_cat_virustotal_desc, Icons.Outlined.Shield),
    HISTORY(R.string.download_history, R.string.settings_cat_history_desc, Icons.Outlined.History, searchable = false),
    REQUEST_LOGS(R.string.request_logs, R.string.settings_cat_request_logs_desc, Icons.AutoMirrored.Outlined.ViewList, searchable = false),
    HELPER_DETAILS(R.string.app_name, R.string.settings_cat_helper_details_desc, Icons.Outlined.Verified, searchable = false),
    HELP_INFO(R.string.settings_cat_help_info_title, R.string.settings_cat_help_info_desc, Icons.Outlined.Info)
}

