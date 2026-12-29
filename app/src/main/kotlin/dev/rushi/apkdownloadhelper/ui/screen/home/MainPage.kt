package dev.rushi.apkdownloadhelper.ui.screen.home

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import dev.rushi.apkdownloadhelper.R

internal enum class MainPage(
    @param:StringRes val labelRes: Int,
    val icon: ImageVector
) {
    FIND_APPS(R.string.nav_find_apps, Icons.Outlined.Explore),
    HOME(R.string.nav_helper, Icons.Outlined.Download),
    SETTINGS(R.string.nav_settings, Icons.Outlined.Settings)
}
