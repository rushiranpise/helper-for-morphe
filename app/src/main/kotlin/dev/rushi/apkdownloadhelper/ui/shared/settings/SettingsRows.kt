package dev.rushi.apkdownloadhelper.ui.shared.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.ui.shared.icon.ForwardChevronIcon
import dev.rushi.apkdownloadhelper.ui.shared.icon.ThemedIcon
import dev.rushi.apkdownloadhelper.ui.theme.AppDefaults

@Composable
internal fun SettingsSection(
    title: String,
    icon: ImageVector? = null,
    parent: String? = null,
    onTitleClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val search = LocalSettingsSearch.current
    val parentCounters = LocalSectionMatchCounters.current
    val counter = remember { SectionMatchCounter() }
    val counters = remember(parentCounters, counter) { parentCounters + counter }

    CompositionLocalProvider(LocalSectionMatchCounters provides counters) {
        val isSearching = search?.isActive == true
        val showHeader = !isSearching || counter.count > 0

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(if (showHeader) 8.dp else 0.dp)
        ) {
            if (showHeader) {
                SectionHeaderRow(
                    text = title,
                    icon = icon,
                    parent = parent,
                    onClick = onTitleClick
                )
            }
            content()
        }
    }
}

@Composable
private fun SectionHeaderRow(
    text: String,
    icon: ImageVector?,
    parent: String?,
    onClick: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onClick)
                } else Modifier
            )
            // Aligned with card's 16.dp horizontal padding and 12.dp icon-text spacing (Morphe SettingComponents.kt)
            .padding(
                start = AppDefaults.ContentPadding,
                end = AppDefaults.ContentPadding,
                top = 8.dp
            )
            .semantics { heading() },
        horizontalArrangement = Arrangement.spacedBy(AppDefaults.ItemSpacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier.size(AppDefaults.IconSize),
                contentAlignment = Alignment.Center
            ) {
                ThemedIcon(
                    icon = icon,
                    size = 20.dp,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        Row(
            modifier = Modifier.weight(1f, fill = false),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (parent != null) {
                SectionHeaderText(parent, color)
                ForwardChevronIcon(size = 16.dp, tint = color)
            }
            SectionHeaderText(text, color)
        }
        if (onClick != null) {
            ForwardChevronIcon(size = 20.dp, tint = color)
        }
    }
}

@Composable
private fun SectionHeaderText(text: String, color: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
internal fun SettingsSwitchItem(
    title: String,
    checked: Boolean,
    onToggle: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    subtitle: String? = null
) {
    SettingsItem(
        onClick = { if (enabled) onToggle() },
        title = title,
        modifier = modifier.alpha(if (enabled) 1f else 0.35f),
        icon = icon,
        leadingContent = leadingContent,
        subtitle = subtitle,
        trailingContent = {
            val stateDesc = stringResource(if (checked) R.string.enabled else R.string.disabled)
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                modifier = Modifier.semantics { stateDescription = stateDesc },
                thumbContent = {
                    Icon(
                        if (checked) Icons.Outlined.Check else Icons.Outlined.Close,
                        null,
                        Modifier.size(SwitchDefaults.IconSize)
                    )
                }
            )
        }
    )
}
