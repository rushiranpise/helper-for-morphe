package dev.rushi.apkdownloadhelper.ui.screen.settings.sections

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.storage.HelperSettings
import dev.rushi.apkdownloadhelper.storage.orderedSources
import dev.rushi.apkdownloadhelper.ui.screen.settings.SettingsCategory
import dev.rushi.apkdownloadhelper.ui.screen.settings.subpages.SourcesSettingsScreen
import dev.rushi.apkdownloadhelper.ui.screen.settings.SubpageMatchSection
import dev.rushi.apkdownloadhelper.ui.shared.dialog.SettingsChoice
import dev.rushi.apkdownloadhelper.ui.shared.dialog.SettingsChoiceDialog
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsGroup
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsItem
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSection
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsValueText

// ==========================================
// SOURCE SECTION (main settings page)
// Default source card + dialog logic. Subpage: SourcesSettings.kt
// ==========================================
@Composable
internal fun SourceSection(
    settings: HelperSettings,
    onSettingsChange: (HelperSettings) -> Unit,
    onOpenCategory: (SettingsCategory) -> Unit,
    searchActive: Boolean
) {
    var sourceDialog by remember { mutableStateOf(false) }
    val orderedSources = remember(settings.sourceOrder) { settings.orderedSources }

    if (sourceDialog) {
        val choices = buildList {
            add(
                SettingsChoice(
                    Icons.Outlined.AutoAwesome,
                    "Automatic",
                    "Use the first enabled source in the custom order"
                )
            )
            addAll(
                orderedSources.map {
                    SettingsChoice(
                        icon = null,
                        title = it.label,
                        description = "Prefer this source when it has the file",
                        source = it
                    )
                }
            )
        }
        SettingsChoiceDialog(
            title = stringResource(R.string.default_source),
            choices = choices,
            selectedIndex = settings.preferredSource
                ?.let { source -> orderedSources.indexOf(source) + 1 }
                ?.takeIf { it > 0 }
                ?: 0,
            onSelect = { index ->
                onSettingsChange(
                    settings.copy(
                        preferredSource = if (index == 0) null else orderedSources[index - 1]
                    )
                )
                sourceDialog = false
            },
            onDismiss = { sourceDialog = false }
        )
    }

    // Default source stays searchable; the subpage row hides during active search.
    SettingsSection(title = "Source", icon = Icons.Outlined.Dns) {
        SettingsGroup {
            SettingsItem(
                icon = Icons.Outlined.Star,
                title = stringResource(R.string.default_source),
                subtitle = "Used first when a request is resolved",
                onClick = { sourceDialog = true },
                trailingContent = {
                    SettingsValueText(settings.preferredSource?.label ?: "Automatic")
                }
            )
            if (!searchActive) {
                SettingsItem(
                    onClick = { onOpenCategory(SettingsCategory.SOURCES) },
                    icon = SettingsCategory.SOURCES.icon,
                    title = SettingsCategory.SOURCES.title,
                    subtitle = SettingsCategory.SOURCES.subtitle
                )
            }
        }
    }

    if (searchActive) {
        SubpageMatchSection(SettingsCategory.SOURCES, onOpenCategory) {
            SourcesSettingsScreen(settings = settings, onSettingsChange = onSettingsChange)
        }
    }
}