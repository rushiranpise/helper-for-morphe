package dev.rushi.apkdownloadhelper.ui.shared.contributors

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.ui.shared.appcard.AsyncAvatar
import dev.rushi.apkdownloadhelper.ui.shared.card.InfoCard
import dev.rushi.apkdownloadhelper.ui.shared.dialog.FullScreenPopup
import dev.rushi.apkdownloadhelper.ui.shared.icon.ThemedIcon
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsGroup
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsItem
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsValueText
import dev.rushi.apkdownloadhelper.ui.util.openExternal

private const val REPO_SLUG = "rushiranpise/helper-for-morphe"
private const val MAINTAINER_LOGIN = "rushiranpise"

/** Contributors with their GitHub profile pictures, shown over the current screen. */
@Composable
internal fun ContributorsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var people by remember { mutableStateOf(ContributorsRepository.cached) }
    var loading by remember { mutableStateOf(people == null) }
    var reloadKey by remember { mutableStateOf(0) }

    LaunchedEffect(reloadKey) {
        ContributorsRepository.cached?.let {
            people = it
            loading = false
            return@LaunchedEffect
        }
        loading = true
        people = ContributorsRepository.fetch(REPO_SLUG)
        loading = false
    }

    val maintainer = Contributor(MAINTAINER_LOGIN, null).let { fallback ->
        people?.firstOrNull { it.login.equals(MAINTAINER_LOGIN, true) } ?: fallback
    }
    val others = people.orEmpty().filterNot { it.login.equals(MAINTAINER_LOGIN, true) }

    FullScreenPopup(title = stringResource(R.string.contributors), onDismiss = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SettingsGroup { ContributorRow(maintainer, 80.dp) { openExternal(context, it) } }

            when {
                loading -> InfoCard(stringResource(R.string.contributors_loading))
                people == null -> {
                    InfoCard(stringResource(R.string.contributors_load_failed))
                    SettingsGroup {
                        SettingsItem(
                            icon = Icons.Outlined.Refresh,
                            title = stringResource(R.string.retry),
                            onClick = { reloadKey++ },
                            trailingContent = null
                        )
                    }
                }
                others.isNotEmpty() -> SettingsGroup {
                    others.forEach { ContributorRow(it, 64.dp) { url -> openExternal(context, url) } }
                }
            }

            SettingsGroup {
                SettingsItem(
                    icon = Icons.Outlined.OpenInNew,
                    title = stringResource(R.string.contributors_view_on_github),
                    onClick = { openExternal(context, "https://github.com/$REPO_SLUG/graphs/contributors") }
                )
            }
        }
    }
}

@Composable
private fun ContributorRow(
    person: Contributor,
    avatarSize: androidx.compose.ui.unit.Dp,
    onOpen: (String) -> Unit
) {
    SettingsItem(
        onClick = { onOpen(person.profileUrl) },
        title = person.login,
        subtitle = stringResource(R.string.contributors_github_handle, person.login),
        leadingContent = {
            AsyncAvatar(
                url = person.avatarUrl,
                fallbackText = person.login.first().uppercaseChar().toString(),
                size = avatarSize,
                cornerRadius = avatarSize / 2 // circle
            )
        },
        trailingContent = {
            person.contributions?.let {
                SettingsValueText(pluralStringResource(R.plurals.common_commit_count, it, it))
            } ?: ThemedIcon(icon = Icons.Outlined.OpenInNew)
        }
    )
}