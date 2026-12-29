package dev.rushi.apkdownloadhelper.ui.shared.input

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import dev.rushi.apkdownloadhelper.R
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.rushi.apkdownloadhelper.ui.screen.home.LocalPagerPageSelected
import dev.rushi.apkdownloadhelper.ui.shared.button.GlassHeaderButton
import dev.rushi.apkdownloadhelper.ui.theme.AppColors
import dev.rushi.apkdownloadhelper.ui.theme.AppDefaults
import dev.rushi.apkdownloadhelper.ui.theme.glassFill

/**
 * Universal floating header with glass blur on scroll and animated expandable search bar,
 * matching AppBrowserScreen's exact transition.
 */
@Composable
internal fun FloatingSearchHeader(
    isScrolled: Boolean,
    hazeState: HazeState,
    searchExpanded: Boolean,
    onSearchExpandedChange: (Boolean) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    searchPlaceholder: String,
    onHeaderHeightChanged: (Dp) -> Unit,
    modifier: Modifier = Modifier,
    searchEnabled: Boolean = true,
    searchContentDescription: String = searchPlaceholder,
    extraActions: @Composable RowScope.() -> Unit = {},
    titleContent: @Composable RowScope.() -> Unit
) {
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val searchFocusRequester = remember { FocusRequester() }
    val pageSelected = LocalPagerPageSelected.current

    LaunchedEffect(searchExpanded) {
        if (searchExpanded) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    BackHandler(enabled = searchExpanded && pageSelected) {
        onQueryChange("")
        onSearchExpandedChange(false)
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }

    val headerShape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { size ->
                onHeaderHeightChanged(with(density) { size.height.toDp() })
            }
            .then(
                if (isScrolled) {
                    Modifier.glassFill(
                        glass = AppColors.glassContainerColor(),
                        shape = headerShape,
                        hazeState = hazeState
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
        AnimatedContent(
            targetState = searchExpanded,
            transitionSpec = {
                val exitDuration = 100
                val enterDuration = 200
                (fadeIn(tween(enterDuration, delayMillis = exitDuration, easing = LinearOutSlowInEasing)) +
                        expandHorizontally(tween(enterDuration, delayMillis = exitDuration, easing = LinearOutSlowInEasing)))
                    .togetherWith(
                        fadeOut(tween(exitDuration, easing = FastOutLinearInEasing)) +
                                shrinkHorizontally(tween(exitDuration, easing = FastOutLinearInEasing))
                    )
            },
            label = "header_search_transition",
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) { isSearchActive ->
            if (isSearchActive) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SearchField(
                        query = query,
                        onQueryChange = onQueryChange,
                        placeholder = searchPlaceholder,
                        focusRequester = searchFocusRequester,
                        modifier = Modifier.weight(1f)
                    )

                    GlassHeaderButton(
                        icon = Icons.Outlined.SearchOff,
                        contentDescription = stringResource(R.string.close_search),
                        active = true,
                        onClick = {
                            onQueryChange("")
                            onSearchExpandedChange(false)
                            focusManager.clearFocus(force = true)
                            keyboardController?.hide()
                        }
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    titleContent()

                    extraActions()

                    if (searchEnabled) {
                        GlassHeaderButton(
                            icon = Icons.Outlined.Search,
                            contentDescription = searchContentDescription,
                            onClick = { onSearchExpandedChange(true) }
                        )
                    }
                }
            }
        }
    }
}