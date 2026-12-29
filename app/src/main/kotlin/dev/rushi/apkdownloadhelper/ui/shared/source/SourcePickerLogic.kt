package dev.rushi.apkdownloadhelper.ui.shared.source

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.ui.graphics.vector.ImageVector
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.ui.model.CandidateOption
import dev.rushi.apkdownloadhelper.ui.model.DownloadCandidate
import dev.rushi.apkdownloadhelper.ui.model.DownloadSource
import dev.rushi.apkdownloadhelper.ui.model.HelperRequest
import dev.rushi.apkdownloadhelper.ui.model.ResolveState
import dev.rushi.apkdownloadhelper.ui.model.SourceCandidateGroup
import dev.rushi.apkdownloadhelper.ui.model.VersionHistoryState

internal data class PrimaryAction(
    @param:StringRes val labelRes: Int,
    val icon: ImageVector,
    val enabled: Boolean = true,
    val loading: Boolean = false,
    val run: () -> Unit
)

internal fun subTabsFor(group: SourceCandidateGroup, request: HelperRequest): List<SourceSubTab> =
    if (group.isManualDirectGroup) {
        listOf(SourceSubTab.Manual)
    } else {
        buildList {
            if (group.manual.isNotEmpty()) add(SourceSubTab.Manual)
            if (request.hasKnownVersionRequest && group.source.supportsRecommended) {
                add(SourceSubTab.Recommended)
            }
            add(SourceSubTab.Latest)
            if (group.source.supportsHistory) {
                add(SourceSubTab.History)
            }
        }
    }

internal fun defaultSubTab(group: SourceCandidateGroup, request: HelperRequest): SourceSubTab =
    subTabsFor(group, request).firstOrNull() ?: SourceSubTab.Latest

internal fun buildPrimaryAction(
    group: SourceCandidateGroup,
    tab: SourceSubTab,
    onResolve: (DownloadSource, CandidateOption) -> Unit,
    onDownload: (DownloadCandidate) -> Unit,
    onVersionHistory: (DownloadSource) -> Unit,
    openLink: (DownloadCandidate) -> Unit
): PrimaryAction = when (tab) {
    SourceSubTab.Manual -> {
        val first = group.manual.firstOrNull()
        if (first?.isManualDirectLink == true) {
            PrimaryAction(
                labelRes = R.string.download_action,
                icon = Icons.Outlined.Download,
                enabled = true,
                run = { onDownload(first) }
            )
        } else {
            PrimaryAction(
                labelRes = if (first == null) R.string.source_manual_none else R.string.source_manual_open_site,
                icon = Icons.Outlined.OpenInBrowser,
                enabled = first != null,
                run = { first?.let(openLink) }
            )
        }
    }

    SourceSubTab.Recommended,
    SourceSubTab.Latest -> {
        val isLatest = tab == SourceSubTab.Latest
        val state = if (isLatest) group.latest else group.recommended
        val option = if (isLatest) CandidateOption.LATEST else CandidateOption.REQUESTED
        val resolveLabelRes = if (isLatest) R.string.source_latest_find else R.string.source_requested_find
        when (state) {
            ResolveState.Loading -> PrimaryAction(
                labelRes = if (isLatest) R.string.source_latest_checking else R.string.source_requested_checking,
                icon = Icons.Outlined.Search,
                enabled = false,
                loading = true,
                run = {}
            )
            is ResolveState.Done -> PrimaryAction(
                labelRes = if (isLatest) R.string.source_latest_reload else R.string.source_requested_reload,
                icon = Icons.Outlined.Refresh,
                run = { onResolve(group.source, option) }
            )
            else -> PrimaryAction(
                labelRes = resolveLabelRes,
                icon = Icons.Outlined.Search,
                run = { onResolve(group.source, option) }
            )
        }
    }

    SourceSubTab.History -> when (group.history) {
        VersionHistoryState.Idle -> PrimaryAction(
            labelRes = R.string.source_history_find,
            icon = Icons.Outlined.History,
            run = { onVersionHistory(group.source) }
        )
        VersionHistoryState.Loading -> PrimaryAction(
            labelRes = R.string.source_history_checking,
            icon = Icons.Outlined.History,
            enabled = false,
            loading = true,
            run = {}
        )
        else -> PrimaryAction(
            labelRes = R.string.source_history_reload,
            icon = Icons.Outlined.Refresh,
            run = { onVersionHistory(group.source) }
        )
    }
}

internal enum class SourceSubTab(
    @param:StringRes val labelRes: Int,
    val icon: ImageVector
) {
    Manual(R.string.source_tab_manual, Icons.Outlined.Tune),
    Recommended(R.string.source_tab_recommended, Icons.Outlined.CheckCircle),
    Latest(R.string.source_tab_latest, Icons.Outlined.Star),
    History(R.string.source_tab_history, Icons.Outlined.History)
}

/** Sources that can resolve the exact requested version from their own data. */
internal val DownloadSource.supportsRecommended: Boolean
    get() = when (this) {
        DownloadSource.AURORA,
        DownloadSource.PLAY -> false
        else -> true
    }

/** Sources that expose a version history list. */
internal val DownloadSource.supportsHistory: Boolean
    get() = when (this) {
        // APKCube has an old-versions page but no history list. Aurora/Play never
        // offer originals.
        DownloadSource.APK_CUBE,
        DownloadSource.AURORA,
        DownloadSource.PLAY -> false
        else -> true
    }
