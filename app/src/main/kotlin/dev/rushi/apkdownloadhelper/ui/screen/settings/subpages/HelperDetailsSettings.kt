package dev.rushi.apkdownloadhelper.ui.screen.settings.subpages

import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import dev.rushi.apkdownloadhelper.BuildConfig
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.ui.shared.card.SurfaceCard
import dev.rushi.apkdownloadhelper.ui.shared.chip.StatusBadge
import dev.rushi.apkdownloadhelper.ui.shared.contributors.ContributorsDialog
import dev.rushi.apkdownloadhelper.ui.shared.layout.AppDivider
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSection
import dev.rushi.apkdownloadhelper.ui.theme.AppDefaults
import dev.rushi.apkdownloadhelper.ui.theme.SemanticTone
import dev.rushi.apkdownloadhelper.ui.util.openExternal
import dev.rushi.apkdownloadhelper.updater.UpdateInfo
import dev.rushi.apkdownloadhelper.updater.UpdateManager

// ==========================================
// MORPHE HELPER DETAILS (settings subpage, opened from About)
// Logo, name, version + update status, official links.
// ==========================================

// Swap this if your logo lives in a different resource.
private const val HELPER_LOGO_RES = R.mipmap.ic_launcher

private const val URL_DONATE = "https://buymeacoffee.com/rushiranpise"
private const val URL_WEBSITE = "https://rushiforai.github.io/morphe-archive/"
private const val URL_GITHUB = "https://github.com/rushiranpise/helper-for-morphe"
private const val URL_CONTRIBUTORS =
    "https://github.com/rushiranpise/helper-for-morphe/graphs/contributors"

@Composable
internal fun HelperDetailsTabContent(onOpenUpdates: () -> Unit) {
    val context = LocalContext.current
    val latest = remember { UpdateManager.cachedLatest(context) }
    val updateAvailable = latest?.isNewerThan(BuildConfig.VERSION_NAME) == true
    val isPrerelease = remember { UpdateInfo.isPrerelease(BuildConfig.VERSION_NAME) }
    var showContributors by remember { mutableStateOf(false) }

    if (showContributors) {
        ContributorsDialog(onDismiss = { showContributors = false })
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Logo + name
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HelperLogo()
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.helper_morphe_wordmark),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.helper),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Version card
        SurfaceCard(cornerRadius = AppDefaults.CompactCornerRadius) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(AppDefaults.ContentPadding),
                verticalArrangement = Arrangement.spacedBy(AppDefaults.ItemSpacing)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.version),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    if (isPrerelease) {
                        StatusBadge(text = stringResource(R.string.settings_details_pre_release), tone = SemanticTone.Warning)
                    }
                }
                Text(
                    text = BuildConfig.VERSION_NAME,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (updateAvailable && latest != null) {
                    AppDivider(fullWidth = true)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AppDefaults.ItemSpacing),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.settings_details_update_available, latest.version),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        StatusBadge(
                            text = stringResource(R.string.settings_details_update_action),
                            tone = SemanticTone.Primary,
                            onClick = onOpenUpdates
                        )
                    }
                }
            }
        }

        // Official links
        SettingsSection(title = stringResource(R.string.settings_details_official_links), icon = Icons.Outlined.Link) {
            Column(verticalArrangement = Arrangement.spacedBy(AppDefaults.ItemSpacing)) {
                LinkButton(
                    icon = Icons.Outlined.FavoriteBorder,
                    label = stringResource(R.string.settings_details_donate),
                    onClick = { openExternal(context, URL_DONATE) },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(AppDefaults.ItemSpacing)) {
                    LinkButton(
                        icon = Icons.Outlined.Language,
                        label = stringResource(R.string.settings_details_website),
                        onClick = { openExternal(context, URL_WEBSITE) },
                        modifier = Modifier.weight(1f)
                    )
                    LinkButton(
                        icon = Icons.Outlined.Code,
                        label = stringResource(R.string.settings_details_github),
                        onClick = { openExternal(context, URL_GITHUB) },
                        modifier = Modifier.weight(1f)
                    )
                }
                LinkButton(
                    icon = Icons.Outlined.Groups,
                    label = stringResource(R.string.contributors),
                    onClick = { showContributors = true },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun HelperLogo() {
    val context = LocalContext.current
    // Rendered through a bitmap so adaptive launcher icons work too.
    val logo = remember {
        ContextCompat.getDrawable(context, HELPER_LOGO_RES)
            ?.toBitmap(256, 256)
            ?.asImageBitmap()
    }
    Box(
        modifier = Modifier
            .size(72.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        contentAlignment = Alignment.Center
    ) {
        logo?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                modifier = Modifier
                    .size(60.dp)
                    .clip(RoundedCornerShape(14.dp))
            )
        }
    }
}

@Composable
private fun LinkButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SurfaceCard(
        onClick = onClick,
        cornerRadius = AppDefaults.CompactCornerRadius,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = AppDefaults.ContentPadding,
                    vertical = 14.dp
                ),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}