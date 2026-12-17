package dev.rushi.apkdownloadhelper.ui.screen.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.ui.graphics.vector.ImageVector

internal enum class SettingsCategory(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val searchable: Boolean = true
) {
    SOURCES("Providers & priority", "Enable, disable and reorder providers", Icons.Outlined.Dns),
    APPEARANCE("Appearance", "Theme, colors, and app icon", Icons.Outlined.Palette),
    CUSTOMIZATION("More customization", "Find Apps layout, cards & preview", Icons.Outlined.Tune),
    DOWNLOADS("Downloading", "Save location, storage & connections", Icons.Outlined.SdStorage),
    NETWORK("Network", "Network policy, AdGuard DNS & resolver", Icons.Outlined.NetworkCheck),
    VIRUSTOTAL("VirusTotal", "Scan downloaded files before hand-off", Icons.Outlined.Shield),
    HISTORY("Download history", "Previously handed-off files and scan verdicts", Icons.Outlined.History, searchable = false),
    REQUEST_LOGS("Request logs", "Session diagnostics and request trace", Icons.AutoMirrored.Outlined.ViewList, searchable = false),
    HELPER_DETAILS("Morphe Helper", "Version, update status & official links", Icons.Outlined.Verified, searchable = false),
    HELP_INFO("Info", "Changelog, credits, version & update check", Icons.Outlined.Info)
}

