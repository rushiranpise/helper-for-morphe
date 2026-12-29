package dev.rushi.apkdownloadhelper.ui.shared.dialog

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.rushi.apkdownloadhelper.R

@Composable
internal fun FastModeToggleDialog(
    enable: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    AppConfirmDialog(
        icon = Icons.Outlined.Bolt,
        iconContainerColor = if (enable) scheme.primaryContainer else scheme.surfaceVariant.copy(alpha = 0.65f),
        iconTint = if (enable) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
        title = stringResource(if (enable) R.string.fast_mode_toggle_enable_title else R.string.fast_mode_toggle_disable_title),
        message = stringResource(if (enable) R.string.fast_mode_toggle_enable_message else R.string.fast_mode_toggle_disable_message),
        dismissText = stringResource(R.string.cancel),
        confirmText = stringResource(if (enable) R.string.fast_mode_toggle_enable_confirm else R.string.fast_mode_toggle_disable_confirm),
        onDismiss = onDismiss,
        onConfirm = onConfirm
    )
}