package dev.rushi.apkdownloadhelper.ui.screen.settings.subpages

import androidx.annotation.StringRes

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.rushi.apkdownloadhelper.HelperButton
import dev.rushi.apkdownloadhelper.HelperOutlinedButton
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.download.VirusTotalScanner
import dev.rushi.apkdownloadhelper.fileNameMimeType
import dev.rushi.apkdownloadhelper.formatHistoryTimestamp
import dev.rushi.apkdownloadhelper.isHistoryUriUsable
import dev.rushi.apkdownloadhelper.storage.AppLog
import dev.rushi.apkdownloadhelper.storage.DownloadHistoryEntry
import dev.rushi.apkdownloadhelper.storage.DownloadHistoryStore
import dev.rushi.apkdownloadhelper.storage.LogLevel
import dev.rushi.apkdownloadhelper.ui.shared.button.DialogButton
import dev.rushi.apkdownloadhelper.ui.shared.card.InfoCard
import dev.rushi.apkdownloadhelper.ui.shared.card.SurfaceCard
import dev.rushi.apkdownloadhelper.ui.shared.chip.AppFilterChip
import dev.rushi.apkdownloadhelper.ui.shared.chip.StatusBadge
import dev.rushi.apkdownloadhelper.ui.shared.dialog.AppDialog
import dev.rushi.apkdownloadhelper.ui.shared.dialog.AppDialogDefaults
import dev.rushi.apkdownloadhelper.ui.shared.download.ScanResultCard
import dev.rushi.apkdownloadhelper.ui.shared.download.scanResultDetail
import dev.rushi.apkdownloadhelper.ui.shared.icon.ForwardChevronIcon
import dev.rushi.apkdownloadhelper.ui.shared.icon.ThemedIcon
import dev.rushi.apkdownloadhelper.ui.theme.AppDefaults
import dev.rushi.apkdownloadhelper.ui.theme.SemanticTone
import java.util.Locale

// ==========================================
// DOWNLOAD HISTORY (settings subpage)
// UI + open/share/clear logic live here.
// ==========================================
private enum class HistoryFilter(@param:StringRes val labelRes: Int) {
    All(R.string.settings_history_filter_all),
    Scanned(R.string.settings_history_filter_scanned),
    Flagged(R.string.settings_history_filter_flagged)
}

@Composable
internal fun HistoryTabContent() {
    val context = LocalContext.current
    val historyRevision = DownloadHistoryStore.revision
    val entries = remember(historyRevision) { DownloadHistoryStore.entries(context) }
    var filter by rememberSaveable { mutableStateOf(HistoryFilter.All) }

    val filtered = entries.filter { entry ->
        when (filter) {
            HistoryFilter.All -> true
            HistoryFilter.Scanned -> entry.scanVerdict != null
            HistoryFilter.Flagged -> entry.scanVerdict?.malicious == true
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AppDefaults.ItemSpacing)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppDefaults.ItemSpacing),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.download_history),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            HelperOutlinedButton(
                text = stringResource(R.string.clear),
                onClick = { DownloadHistoryStore.clear(context.applicationContext) },
                modifier = Modifier.width(AppDefaults.CompactButtonWidth)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HistoryFilter.entries.forEach { f ->
                val count = when (f) {
                    HistoryFilter.All -> entries.size
                    HistoryFilter.Scanned -> entries.count { it.scanVerdict != null }
                    HistoryFilter.Flagged -> entries.count { it.scanVerdict?.malicious == true }
                }
                AppFilterChip(
                    selected = f == filter,
                    onClick = { filter = f },
                    label = stringResource(R.string.settings_history_filter_chip, stringResource(f.labelRes), count),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (entries.isEmpty()) {
            InfoCard(stringResource(R.string.settings_history_empty))
        } else if (filtered.isEmpty()) {
            InfoCard(
                stringResource(
                    when (filter) {
                        HistoryFilter.All -> R.string.settings_history_empty_all
                        HistoryFilter.Scanned -> R.string.settings_history_empty_scanned
                        HistoryFilter.Flagged -> R.string.settings_history_empty_flagged
                    }
                )
            )
        } else {
            filtered.forEach { entry ->
                val usable = remember(entry.uri) { context.isHistoryUriUsable(entry.uri) }
                HistoryEntryCard(
                    entry = entry,
                    usable = usable,
                    onOpen = { openHistoryEntry(context, entry) },
                    onShare = { shareHistoryEntry(context, entry) }
                )
            }
        }
    }
}

private fun shareHistoryEntry(context: Context, entry: DownloadHistoryEntry) {
    val uri = Uri.parse(entry.uri)
    val share = Intent(Intent.ACTION_SEND).apply {
        type = fileNameMimeType(entry.fileName)
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newUri(context.contentResolver, entry.fileName, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(
            Intent.createChooser(share, context.getString(R.string.helper_share_file, entry.fileName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.onFailure {
        AppLog.record(LogLevel.Warning, context.getString(R.string.settings_history_could_not_share, entry.fileName))
    }
}

private fun openHistoryEntry(context: Context, entry: DownloadHistoryEntry) {
    val uri = Uri.parse(entry.uri)
    val open = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, fileNameMimeType(entry.fileName))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching {
        context.startActivity(open)
    }.onFailure {
        AppLog.record(LogLevel.Warning, context.getString(R.string.settings_history_could_not_open, entry.fileName))
    }
}

@Composable
private fun HistoryEntryCard(
    entry: DownloadHistoryEntry,
    usable: Boolean,
    onOpen: () -> Unit,
    onShare: () -> Unit
) {
    var showScanResult by remember { mutableStateOf(false) }
    SurfaceCard(cornerRadius = AppDefaults.CompactCornerRadius) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppDefaults.ContentPadding),
            verticalArrangement = Arrangement.spacedBy(AppDefaults.ItemSpacing)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppDefaults.ItemSpacing),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = entry.appName,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = entry.packageName,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = formatHistoryTimestamp(entry.timestamp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Text(
                text = buildString {
                    entry.versionName?.let { append(it).append(" · ") }
                    append(entry.sourceName)
                    append(" · ")
                    append(entry.fileName)
                    if (!entry.fileKind.equals("web", ignoreCase = true)) {
                        append(" · ")
                        append(entry.fileKind.uppercase(Locale.US))
                    }
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            entry.obbContents?.let { obb ->
                Text(
                    text = stringResource(R.string.settings_history_obb_notice, obb.summary, entry.packageName),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            entry.scanVerdict?.let { verdict ->
                val verdictTone = when {
                    verdict.malicious -> SemanticTone.Error
                    verdict.failed -> SemanticTone.Warning
                    else -> SemanticTone.Success
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (verdict.result != null) {
                                Modifier.clickable { showScanResult = true }
                            } else {
                                Modifier
                            }
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppDefaults.ContentPaddingSmall)
                ) {
                    ThemedIcon(
                        icon = when {
                            verdict.malicious -> Icons.Outlined.Warning
                            verdict.failed -> Icons.Outlined.HelpOutline
                            else -> Icons.Outlined.CheckCircle
                        },
                        size = 16.dp,
                        tint = verdictTone.accent
                    )
                    Text(
                        text = verdict.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (verdict.malicious) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    verdict.result?.let { result ->
                        StatusBadge(
                            text = stringResource(
                                if (result.cached) R.string.scan_cached_report else R.string.scan_fresh_scan
                            ),
                            tone = if (result.cached) SemanticTone.Primary else SemanticTone.Neutral
                        )
                        ForwardChevronIcon(size = 16.dp)
                    }
                }
            }
            if (usable) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AppDefaults.ItemSpacing)
                ) {
                    HelperButton(
                        text = stringResource(R.string.share),
                        onClick = onShare,
                        icon = Icons.Outlined.Share,
                        modifier = Modifier.weight(1f)
                    )
                    HelperOutlinedButton(
                        text = stringResource(R.string.version_open),
                        onClick = onOpen,
                        icon = Icons.Outlined.FolderOpen,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.file_no_longer_available_temporary_hand),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }

    val savedResult = entry.scanVerdict?.result
    if (showScanResult && savedResult != null) {
        val context = LocalContext.current
        AppDialog(
            title = stringResource(R.string.scan_result),
            onDismiss = { showScanResult = false },
            actions = {
                DialogButton(
                    text = stringResource(R.string.close),
                    onClick = { showScanResult = false },
                    buttonColor = AppDialogDefaults.confirmButtonContainer(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                ScanResultCard(
                    scanResult = savedResult,
                    detail = scanResultDetail(context, savedResult),
                    isMalicious = savedResult is VirusTotalScanner.ScanResult.Malicious,
                    onProceed = {},
                    onCancel = {},
                    readOnly = true
                )
            }
        }
    }
}