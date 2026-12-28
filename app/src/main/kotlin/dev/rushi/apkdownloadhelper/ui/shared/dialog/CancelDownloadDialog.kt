package dev.rushi.apkdownloadhelper.ui.shared.dialog

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.rushi.apkdownloadhelper.R

/**
 * @param confirmDestructive true for "Stop" (red icon + red text); false for a plain "Cancel"
 * (default icon colour, normal text).
 */
@Composable
internal fun CancelDownloadDialog(
    title: String = stringResource(R.string.cancel_download_title),
    message: String = stringResource(R.string.cancel_download_message),
    confirmLabel: String = stringResource(R.string.cancel_download_stop),
    confirmDestructive: Boolean = true,
    onKeepDownloading: () -> Unit,
    onConfirmStop: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    AppConfirmDialog(
        icon = Icons.Outlined.Close,
        iconContainerColor = if (confirmDestructive) scheme.errorContainer else AppDialogDefaults.defaultIconContainer(),
        iconTint = if (confirmDestructive) scheme.onErrorContainer else AppDialogDefaults.defaultIconTint(),
        title = title,
        message = message,
        dismissText = stringResource(R.string.cancel_download_keep),
        confirmText = confirmLabel,
        destructiveConfirm = confirmDestructive,
        onDismiss = onKeepDownloading,
        onConfirm = onConfirmStop
    )
}