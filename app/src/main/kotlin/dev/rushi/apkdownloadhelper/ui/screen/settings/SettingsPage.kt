package dev.rushi.apkdownloadhelper.ui.screen.settings

import androidx.compose.ui.res.stringResource
import dev.rushi.apkdownloadhelper.R

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.rushi.apkdownloadhelper.storage.HelperSettings
import dev.rushi.apkdownloadhelper.ui.screen.settings.sections.AboutSection
import dev.rushi.apkdownloadhelper.ui.screen.settings.sections.DownloadingSection
import dev.rushi.apkdownloadhelper.ui.screen.settings.sections.GeneralSection
import dev.rushi.apkdownloadhelper.ui.screen.settings.sections.HistoryLogsSection
import dev.rushi.apkdownloadhelper.ui.screen.settings.sections.SecurityNetworkSection
import dev.rushi.apkdownloadhelper.ui.screen.settings.sections.SourceSection
import dev.rushi.apkdownloadhelper.ui.screen.settings.sections.UpdateSection
import dev.rushi.apkdownloadhelper.ui.shared.button.BottomCloseBar
import dev.rushi.apkdownloadhelper.ui.shared.card.InfoCard
import dev.rushi.apkdownloadhelper.ui.shared.input.FloatingSearchHeader
import dev.rushi.apkdownloadhelper.ui.shared.scroll.verticalScrollFade
import dev.rushi.apkdownloadhelper.ui.shared.settings.LocalSettingsSearch
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSearch
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsSection
import dev.rushi.apkdownloadhelper.ui.theme.AppColors
import dev.rushi.apkdownloadhelper.ui.theme.AppDefaults
import dev.rushi.apkdownloadhelper.ui.theme.glassFill
import dev.rushi.apkdownloadhelper.ui.theme.hazeSourceIfEnabled

@Composable
internal fun SettingsPage(
    versionName: String,
    settings: HelperSettings,
    onSettingsChange: (HelperSettings) -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenCategory: (SettingsCategory) -> Unit,
    refreshToken: Int = 0
) {
    var query by remember { mutableStateOf("") }
    var searchExpanded by remember { mutableStateOf(false) }

    val settingsSearch = remember { SettingsSearch { query } }
    val scrollState = rememberScrollState()
    var headerHeightDp by remember { mutableStateOf(0.dp) }
    val headerHaze = remember { HazeState() }

    val isScrolled by remember(scrollState) {
        derivedStateOf { scrollState.value > 0 }
    }
    val searchActive = settingsSearch.isActive

    Box(modifier = Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalSettingsSearch provides settingsSearch) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSourceIfEnabled(headerHaze)
                    .verticalScrollFade(scrollState)
                    .verticalScroll(scrollState)
                    .padding(
                        top = headerHeightDp + 10.dp,
                        start = AppDefaults.ContentPadding,
                        end = AppDefaults.ContentPadding,
                        bottom = 160.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Each section owns its own cards, dialogs, logic and search matches.
                SourceSection(settings, onSettingsChange, onOpenCategory, searchActive)
                GeneralSection(settings, onSettingsChange, onOpenCategory, searchActive)
                DownloadingSection(settings, onSettingsChange, onOpenCategory, searchActive)
                SecurityNetworkSection(settings, onSettingsChange, onOpenCategory, searchActive)
                UpdateSection(settings, onSettingsChange, onOpenUpdates)
                HistoryLogsSection(settings, onSettingsChange, onOpenCategory, searchActive)
                AboutSection(
                    settings = settings,
                    refreshToken = refreshToken,
                    onOpenCategory = onOpenCategory,
                    searchActive = searchActive
                )

                AnimatedVisibility(
                    visible = searchActive && settingsSearch.shown == 0,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    InfoCard(stringResource(R.string.settings_empty_search, query))
                }
            }
        }

        FloatingSearchHeader(
            isScrolled = isScrolled,
            hazeState = headerHaze,
            searchExpanded = searchExpanded,
            onSearchExpandedChange = { searchExpanded = it },
            query = query,
            onQueryChange = { query = it },
            searchPlaceholder = stringResource(R.string.settings_search_placeholder),
            onHeaderHeightChanged = { headerHeightDp = it },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Text(
                text = stringResource(R.string.settings),
                style = MaterialTheme.typography.headlineMedium.copy(
                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                ),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** While searching, a section shows its subpage's matching items under the category title. */
@Composable
internal fun SubpageMatchSection(
    category: SettingsCategory,
    onOpenCategory: (SettingsCategory) -> Unit,
    content: @Composable () -> Unit
) {
    SettingsSection(
        title = stringResource(category.titleRes),
        icon = category.icon,
        onTitleClick = { onOpenCategory(category) }
    ) {
        content()
    }
}

@Composable
internal fun SettingsPageDetail(
    title: String,
    onBack: () -> Unit,
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit
) {
    BackHandler { onBack() }

    val density = LocalDensity.current
    val scheme = MaterialTheme.colorScheme
    val pageHaze = remember { HazeState() }
    var headerHeightDp by remember { mutableStateOf(0.dp) }
    var footerHeightDp by remember { mutableStateOf(0.dp) }

    val isScrolled by remember(scrollState) {
        derivedStateOf { scrollState.value > 0 }
    }
    val headerShape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
    ) {
        // 1. Scrollable Settings Subpage Content (haze source for top header & bottom Close pill)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .hazeSourceIfEnabled(pageHaze)
                .verticalScroll(scrollState)
                .padding(
                    top = headerHeightDp + 12.dp,
                    start = AppDefaults.ContentPadding,
                    end = AppDefaults.ContentPadding,
                    bottom = footerHeightDp + 24.dp
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content
        )

        // 2. Top Frosted Blur Header matching AppBrowserScreen (no top back button)
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { size ->
                    headerHeightDp = with(density) { size.height.toDp() }
                }
                .then(
                    if (isScrolled) {
                        Modifier.glassFill(
                            glass = AppColors.glassContainerColor(),
                            shape = headerShape,
                            hazeState = pageHaze
                        )
                    } else {
                        Modifier
                    }
                )
                .statusBarsPadding()
                .padding(
                    horizontal = AppDefaults.ContentPadding,
                    vertical = 12.dp
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 3 Scrim + Close pill
        BottomCloseBar(
            onClose = onBack,
            hazeState = pageHaze,
            showBackground = true,
            onHeightChanged = { footerHeightDp = it },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}