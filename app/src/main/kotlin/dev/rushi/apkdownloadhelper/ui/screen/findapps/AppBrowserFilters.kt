package dev.rushi.apkdownloadhelper.ui.screen.findapps

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.SortByAlpha
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.ui.graphics.vector.ImageVector
import dev.rushi.apkdownloadhelper.R

internal enum class AppListTab(
    @param:StringRes val labelRes: Int,
    val icon: ImageVector,
    @param:StringRes val contentDescriptionRes: Int
) {
    All(R.string.find_apps_tab_all, Icons.Outlined.ViewList, R.string.find_apps_tab_all),
    Favourites(R.string.find_apps_tab_favourites, Icons.Outlined.FavoriteBorder, R.string.find_apps_tab_favourites),
    Tracked(R.string.find_apps_tab_tracked, Icons.Outlined.Notifications, R.string.find_apps_tab_tracked),
    Installed(R.string.find_apps_tab_installed, Icons.Outlined.CheckCircle, R.string.find_apps_tab_installed),
    NotInstalled(R.string.find_apps_tab_not_installed, Icons.Outlined.Block, R.string.find_apps_tab_not_installed)
}

internal enum class AppSort(
    @param:StringRes val labelRes: Int,
    val icon: ImageVector,
    val rotation: Float = 0f
) {
    AZ(R.string.find_apps_sort_az, Icons.Outlined.SortByAlpha),
    ZA(R.string.find_apps_sort_za, Icons.Outlined.SortByAlpha, 180f),
    Sources(R.string.find_apps_sort_sources, Icons.Outlined.Extension),
    Newest(R.string.find_apps_sort_newest, Icons.Outlined.History),
    Updates(R.string.find_apps_sort_updates, Icons.Outlined.Notifications),
    NewPatches(R.string.find_apps_sort_new_patches, Icons.Outlined.Extension)
}
