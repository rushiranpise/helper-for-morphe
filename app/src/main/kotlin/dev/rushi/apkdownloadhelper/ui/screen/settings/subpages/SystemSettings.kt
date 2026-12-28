package dev.rushi.apkdownloadhelper.ui.screen.settings.subpages

import androidx.compose.ui.platform.LocalResources

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.storage.*
import dev.rushi.apkdownloadhelper.storage.clearAllDownloads
import dev.rushi.apkdownloadhelper.storage.clearLocation
import dev.rushi.apkdownloadhelper.ui.shared.dialog.AppConfirmDialog
import dev.rushi.apkdownloadhelper.ui.shared.dialog.SmallDialogButton
import dev.rushi.apkdownloadhelper.storage.locationSizes
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import dev.rushi.apkdownloadhelper.ui.shared.dialog.AppAlertDialog
import dev.rushi.apkdownloadhelper.ui.shared.dialog.SettingsChoice
import dev.rushi.apkdownloadhelper.ui.shared.dialog.SettingsChoiceDialog
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsGroup
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsItem
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSection
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSwitchItem
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsValueText
import dev.rushi.apkdownloadhelper.ui.util.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import dev.rushi.apkdownloadhelper.ui.screen.settings.icon
import dev.rushi.apkdownloadhelper.ui.shared.button.DialogButton

// ==========================================
// 2. DOWNLOADS TAB
// ==========================================
@Composable
internal fun SystemTabContent(
    settings: HelperSettings,
    onSettingsChange: (HelperSettings) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var locationDialog by remember { mutableStateOf(false) }
    var retentionDialog by remember { mutableStateOf(false) }
    var connectionCountDialog by remember { mutableStateOf(false) }
    val resources = LocalResources.current
    var pendingLocation by remember { mutableStateOf<DownloadLocation?>(null) }
    var storageRefreshToken by remember { mutableIntStateOf(0) }
    var storageSummary by remember { mutableStateOf(resources.getString(R.string.settings_system_storage_calculating)) }
    var showClearStorageDialog by remember { mutableStateOf(false) }
    var showAfterHandoffConfirmDialog by remember { mutableStateOf(false) }
    var storageSizes by remember { mutableStateOf(Triple(0L, 0L, 0L)) }
    var retentionSelectionGeneration by remember { mutableIntStateOf(0) }
    val latestSettings by rememberUpdatedState(settings)

    fun summaryOf(sizes: Triple<Long, Long, Long>): String =
        resources.getString(
            R.string.settings_system_storage_summary,
            sizes.first.formatBytes(),
            sizes.second.formatBytes(),
            sizes.third.formatBytes()
        )

    LaunchedEffect(storageRefreshToken) {
        val sizes = withContext(Dispatchers.IO) { context.locationSizes() }
        storageSizes = sizes
        storageSummary = summaryOf(sizes)
    }

    val locations = DownloadLocation.entries
    val connectionCounts = DownloadConnectionCount.entries

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val data = result.data ?: return@rememberLauncherForActivityResult
        val uri = data.data ?: return@rememberLauncherForActivityResult
        val flags = (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        val persisted = runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }.isSuccess
        if (!persisted) {
            Toast.makeText(context, resources.getString(R.string.settings_system_write_access_failed), Toast.LENGTH_LONG).show()
            return@rememberLauncherForActivityResult
        }
        onSettingsChange(latestSettings.copy(downloadLocation = DownloadLocation.CUSTOM, downloadCustomTreeUri = uri.toString()))
    }

    val storagePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val target = pendingLocation
        pendingLocation = null
        if (granted && target != null) onSettingsChange(latestSettings.copy(downloadLocation = target))
    }

    if (locationDialog) {
        SettingsChoiceDialog(
            title = stringResource(R.string.save_downloads),
            choices = locations.map { SettingsChoice(it.icon(), stringResource(it.titleRes), stringResource(it.descriptionRes)) },
            selectedIndex = locations.indexOf(latestSettings.downloadLocation),
            onSelect = { index ->
                locationDialog = false
                val loc = locations[index]
                if (loc == DownloadLocation.CUSTOM) {
                    folderPicker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply { addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) })
                } else if (loc == DownloadLocation.EXTERNAL && Build.VERSION.SDK_INT <= Build.VERSION_CODES.P && ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    pendingLocation = loc
                    storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                } else {
                    onSettingsChange(latestSettings.copy(downloadLocation = loc))
                }
            },
            onDismiss = { locationDialog = false }
        )
    }

    if (retentionDialog) {
        SettingsChoiceDialog(
            title = stringResource(R.string.settings_system_keep_downloads),
            choices = DownloadRetention.entries.map { retention ->
                SettingsChoice(
                    icon = when (retention) {
                        DownloadRetention.KEEP -> Icons.Outlined.SdStorage
                        DownloadRetention.AFTER_HANDOFF -> Icons.Outlined.Delete
                        DownloadRetention.HOUR_1,
                        DownloadRetention.HOUR_24,
                        DownloadRetention.DAY_7 -> Icons.Outlined.CleaningServices
                    },
                    title = stringResource(retention.titleRes),
                    description = stringResource(retention.descriptionRes)
                )
            },
            selectedIndex = DownloadRetention.entries.indexOf(settings.downloadRetention),
            onSelect = { index ->
                val chosen = DownloadRetention.entries[index]
                retentionDialog = false
                retentionSelectionGeneration++
                val selectionGeneration = retentionSelectionGeneration
                if (
                    chosen == DownloadRetention.AFTER_HANDOFF &&
                    settings.downloadRetention != DownloadRetention.AFTER_HANDOFF
                ) {
                    scope.launch {
                        // Fresh measurement now: the cached value may still be loading (a
                        // pending read is not "zero files") or may be out of date.
                        val sizes = withContext(Dispatchers.IO) {
                            runCatching { context.locationSizes() }.getOrNull()
                        }
                        // A later retention choice wins over this measurement.
                        if (selectionGeneration != retentionSelectionGeneration) return@launch
                        if (sizes != null) {
                            storageSizes = sizes
                            storageSummary = summaryOf(sizes)
                        }
                        if (sizes == null || sizes.first + sizes.second + sizes.third > 0L) {
                            // Unreadable or files exist: keep the existing "clear them?" flow.
                            showAfterHandoffConfirmDialog = true
                        } else {
                            onSettingsChange(latestSettings.copy(downloadRetention = chosen))
                        }
                    }
                } else {
                    onSettingsChange(settings.copy(downloadRetention = chosen))
                }
            },
            onDismiss = { retentionDialog = false }
        )
    }

    if (showAfterHandoffConfirmDialog) {
        val totalExistingBytes = storageSizes.first + storageSizes.second + storageSizes.third
        AppAlertDialog(
            onDismissRequest = { showAfterHandoffConfirmDialog = false },
            title = { Text(stringResource(R.string.settings_system_delete_existing_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(
                            R.string.settings_system_delete_existing_message,
                            totalExistingBytes.formatBytes()
                        )
                    )
                    Text(
                        text = storageSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                DialogButton(
                    text = stringResource(R.string.settings_system_clear_all),
                    onClick = {
                        showAfterHandoffConfirmDialog = false
                        onSettingsChange(latestSettings.copy(downloadRetention = DownloadRetention.AFTER_HANDOFF))
                        scope.launch {
                            val freed = withContext(Dispatchers.IO) { context.clearAllDownloads() }
                            storageRefreshToken++
                            Toast.makeText(
                                context,
                                if (freed > 0L) resources.getString(R.string.settings_system_cleared_amount, freed.formatBytes())
                                else resources.getString(R.string.settings_system_nothing_to_clear),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    isDestructive = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            dismissButton = {
                DialogButton(
                    text = stringResource(R.string.settings_system_continue_without_clearing),
                    onClick = {
                        showAfterHandoffConfirmDialog = false
                        onSettingsChange(latestSettings.copy(downloadRetention = DownloadRetention.AFTER_HANDOFF))
                    },
                    filled = false,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        )
    }

    if (connectionCountDialog) {
        SettingsChoiceDialog(
            title = stringResource(R.string.settings_system_connections_title),
            choices = connectionCounts.map { SettingsChoice(Icons.Outlined.Bolt, it.title(context), it.description(context)) },
            selectedIndex = connectionCounts.indexOf(settings.downloadConnections),
            onSelect = { index ->
                onSettingsChange(settings.copy(downloadConnections = connectionCounts[index]))
                connectionCountDialog = false
            },
            onDismiss = { connectionCountDialog = false }
        )
    }

    var showStorageManager by remember { mutableStateOf(false) }
    var pendingClear by remember { mutableStateOf<DownloadLocation?>(null) }

    if (showStorageManager) {
        val total = storageSizes.first + storageSizes.second + storageSizes.third
        val isDark = isSystemInDarkTheme()

        val internalColor = if (isDark) Color(0xFF3B82F6) else Color(0xFF2563EB) // Blue
        val externalColor = if (isDark) Color(0xFFA855F7) else Color(0xFF7E22CE) // Purple
        val customColor   = if (isDark) Color(0xFF10B981) else Color(0xFF059669) // Emerald

        val rows = listOf(
            Triple(DownloadLocation.INTERNAL, storageSizes.first, internalColor),
            Triple(DownloadLocation.EXTERNAL, storageSizes.second, externalColor),
            Triple(DownloadLocation.CUSTOM, storageSizes.third, customColor)
        )
        AppConfirmDialog(
            title = stringResource(R.string.storage_used),
            message = "",
            dismissText = stringResource(R.string.close),
            confirmText = stringResource(R.string.settings_system_clear_all),
            onDismiss = { showStorageManager = false },
            onConfirm = {
                showStorageManager = false
                showClearStorageDialog = true
            },
            icon = Icons.Outlined.CleaningServices,
            destructiveConfirm = true,
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        total.formatBytes(),
                        style = MaterialTheme.typography.headlineMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    // Adjust these values manually to control inner/outer corner rounding and gap
                    val innerCornerRadius = 2.dp
                    val outerCornerRadius = 12.dp
                    val segmentGap = 2.dp

                    val activeSegments = rows.filter { it.second > 0L }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(outerCornerRadius))
                            .background(
                                if (activeSegments.isEmpty()) MaterialTheme.colorScheme.surfaceVariant
                                else Color.Transparent
                            ),
                        horizontalArrangement = Arrangement.spacedBy(segmentGap)
                    ) {
                        activeSegments.forEachIndexed { index, (_, size, color) ->
                            val isFirst = index == 0
                            val isLast = index == activeSegments.lastIndex

                            val shape = RoundedCornerShape(
                                topStart = if (isFirst) outerCornerRadius else innerCornerRadius,
                                bottomStart = if (isFirst) outerCornerRadius else innerCornerRadius,
                                topEnd = if (isLast) outerCornerRadius else innerCornerRadius,
                                bottomEnd = if (isLast) outerCornerRadius else innerCornerRadius
                            )

                            Box(
                                modifier = Modifier
                                    .weight(size.toFloat())
                                    .fillMaxHeight()
                                    .clip(shape)
                                    .background(color)
                            )
                        }
                    }
                    rows.forEach { (location, size, color) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(color))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(location.titleRes), style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    size.formatBytes(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            SmallDialogButton(
                                text = stringResource(R.string.clear),
                                enabled = size > 0L,
                                onClick = { pendingClear = location }
                            )
                        }
                    }
                }
           }
        )
    }

    pendingClear?.let { location ->
        AppConfirmDialog(
            title = stringResource(R.string.settings_system_clear_location_title, stringResource(location.titleRes)),
            message = stringResource(R.string.settings_system_clear_location_message),
            dismissText = stringResource(R.string.cancel),
            confirmText = stringResource(R.string.clear),
            onDismiss = { pendingClear = null },
            onConfirm = {
                pendingClear = null
                scope.launch {
                    val freed = withContext(Dispatchers.IO) { context.clearLocation(location) }
                    storageRefreshToken++
                    Toast.makeText(
                        context,
                        if (freed > 0L) resources.getString(R.string.settings_system_cleared_amount, freed.formatBytes())
                        else resources.getString(R.string.settings_system_nothing_to_clear),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            icon = Icons.Outlined.CleaningServices,
            destructiveConfirm = true
        )
    }

    if (showClearStorageDialog) {
        AppAlertDialog(
            onDismissRequest = { showClearStorageDialog = false },
            title = { Text(stringResource(R.string.settings_system_clear_storage_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.settings_system_clear_storage_message))
                    Text(
                        text = storageSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                DialogButton(
                    text = stringResource(R.string.clear),
                    onClick = {
                        showClearStorageDialog = false
                        scope.launch {
                            val freed = withContext(Dispatchers.IO) { context.clearAllDownloads() }
                            storageRefreshToken++
                            Toast.makeText(
                                context,
                                if (freed > 0L) resources.getString(R.string.settings_system_cleared_amount, freed.formatBytes())
                                else resources.getString(R.string.settings_system_nothing_to_clear),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    isDestructive = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            dismissButton = {
                DialogButton(
                    text = stringResource(R.string.cancel),
                    onClick = { showClearStorageDialog = false },
                    filled = false,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SettingsSection(title = stringResource(R.string.settings_system_storage_section), icon = Icons.Outlined.SdStorage) {
            SettingsGroup {
                SettingsItem(
                    icon = Icons.Outlined.Schedule,
                    title = stringResource(R.string.settings_system_keep_downloads),
                    subtitle = stringResource(settings.downloadRetention.descriptionRes),
                    onClick = { retentionDialog = true },
                    trailingContent = { SettingsValueText(stringResource(settings.downloadRetention.titleRes)) }
                )
                if (settings.downloadRetention != DownloadRetention.AFTER_HANDOFF) {
                    SettingsItem(
                        icon = settings.downloadLocation.icon(),
                        title = stringResource(R.string.settings_system_save_in),
                        subtitle = stringResource(settings.downloadLocation.descriptionRes),
                        onClick = { locationDialog = true },
                        trailingContent = { SettingsValueText(downloadLocationLabel(context, settings)) }
                    )
                }
                SettingsItem(
                    icon = Icons.Outlined.CleaningServices,
                    title = stringResource(R.string.storage_used),
                    subtitle = stringResource(
                        R.string.settings_system_storage_total,
                        (storageSizes.first + storageSizes.second + storageSizes.third).formatBytes()
                    ),
                    onClick = { showStorageManager = true },
                    trailingContent = { SettingsValueText(stringResource(R.string.settings_system_manage)) }
                )
                SettingsItem(
                    icon = Icons.Outlined.Bolt,
                    title = stringResource(R.string.settings_system_connections_title),
                    subtitle = stringResource(R.string.settings_system_connections_desc),
                    onClick = { connectionCountDialog = true },
                    trailingContent = { SettingsValueText(settings.downloadConnections.title(context)) }
                )
            }
        }

        SettingsSection(title = stringResource(R.string.settings_system_behavior_section), icon = Icons.Outlined.Tune) {
            SettingsGroup {
                SettingsSwitchItem(
                    icon = Icons.Outlined.PhoneAndroid,
                    title = stringResource(R.string.settings_system_prefer_density),
                    subtitle = stringResource(R.string.settings_system_prefer_density_desc),
                    checked = settings.preferDensitySpecificVariants,
                    onToggle = { onSettingsChange(settings.copy(preferDensitySpecificVariants = !settings.preferDensitySpecificVariants)) }
                )
            }
        }
    }
}
