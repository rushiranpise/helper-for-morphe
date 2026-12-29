package dev.rushi.apkdownloadhelper.ui.shared.dialog

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import dev.rushi.apkdownloadhelper.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import dev.rushi.apkdownloadhelper.download.PACKAGE_PATTERN
import dev.rushi.apkdownloadhelper.ui.shared.button.DialogButton
import dev.rushi.apkdownloadhelper.ui.shared.progress.WavyLinearProgressBar
import dev.rushi.apkdownloadhelper.ui.shared.release.AppChangeLog
import dev.rushi.apkdownloadhelper.ui.theme.AppDefaults
import dev.rushi.apkdownloadhelper.ui.util.formatBytes
import dev.rushi.apkdownloadhelper.updater.ShizukuHelper
import dev.rushi.apkdownloadhelper.updater.UpdateInfo

@Composable
internal fun ShizukuPackageDialog(
    initial: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var value by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_update_shizuku_pkg_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AppDefaults.ItemSpacing)) {
                Text(
                    text = stringResource(R.string.settings_update_shizuku_pkg_dialog_desc),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = value,
                    onValueChange = {
                        value = it
                        error = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = error != null,
                    placeholder = { Text(ShizukuHelper.DEFAULT_PACKAGE) }
                )
                error?.let { message ->
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        stackButtons = true,
        confirmButton = {
            val invalidMsg = stringResource(R.string.settings_update_shizuku_pkg_invalid, ShizukuHelper.DEFAULT_PACKAGE)
            DialogButton(
                text = stringResource(R.string.save),
                onClick = {
                    val trimmed = value.trim()
                    if (trimmed.isNotEmpty() && !PACKAGE_PATTERN.matches(trimmed)) {
                        error = invalidMsg
                    } else {
                        onSave(trimmed)
                    }
                },
                buttonColor = AppDialogDefaults.confirmButtonContainer(),
                modifier = Modifier.fillMaxWidth()
            )
        },
        dismissButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DialogButton(
                    text = stringResource(R.string.settings_update_shizuku_pkg_use_default),
                    onClick = { onSave("") },
                    filled = false,
                    modifier = Modifier.fillMaxWidth()
                )
                DialogButton(
                    text = stringResource(R.string.cancel),
                    onClick = onDismiss,
                    filled = false,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UpdatePromptDialog(
    info: UpdateInfo,
    currentVersion: String,
    isDownloading: Boolean = false,
    isReadyToInstall: Boolean = false,
    downloadProgress: Float = 0f,
    onUpdate: () -> Unit,
    onChangelog: () -> Unit,
    onSkip: () -> Unit,
    onCancelStart: () -> Unit = {},
    onCancel: () -> Unit
) {
    // confirmValueChange still blocks user-driven swipe/back from snapping to
    // Hidden directly — our own exit never goes through Hidden at all, so this
    // stays locked permanently and nothing can shortcut the animation below.
    // Opens fully expanded, and the content scrolls when the window is too short
    // for it (for example a phone in landscape), so Cancel always stays reachable.
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { target ->
            target != androidx.compose.material3.SheetValue.Hidden
        }
    )
    val coroutineScope = rememberCoroutineScope()

    // ---- Exit-slide control (premium feel) ----
    val exitSlideDurationMs = 320          // how long the slide-down + fade takes
    val exitSlideEasing = FastOutSlowInEasing
    // --------------------------------------------

    // Owns its own translation + fade instead of relying on sheetState.hide(),
    // whose internal pacing can be near-instant depending on anchor distance.
    val exitOffsetFraction = remember { androidx.compose.animation.core.Animatable(0f) }
    var isExiting by remember { mutableStateOf(false) }
    var sheetHeightPx by remember { mutableStateOf(0) }

    val animatedCancel: () -> Unit = {
        if (!isExiting) {
            isExiting = true
            onCancelStart()
            coroutineScope.launch {
                exitOffsetFraction.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = exitSlideDurationMs, easing = exitSlideEasing)
                )
                onCancel()
            }
        }
    }

    // ================= ANIMATION CONTROL PANEL =================
    // Everything about the Update-button -> progress-bar transition lives here.
    val fullButtonHeight = 50.dp          // Update button height when idle
    val shrunkBarHeight = 5.dp            // button's final height once fully shrunk

    val shrinkDurationMs = 380            // how long the height shrink takes
    val shrinkEasing = FastOutSlowInEasing

    val labelFadeOutDurationMs = 120      // "Update" text fade-out speed on tap
    val labelFadeEasing = FastOutSlowInEasing

    val trackColorDurationMs = 200        // button color shift (idle color -> track color)
    val trackColorEasing = FastOutSlowInEasing

    // Threshold (in dp above shrunkBarHeight) at which the flat track fades out and
    // the wave fades in. Smaller = handoff happens later/closer to fully shrunk.
    val fadeHandoffThreshold = 0.dp

    val progressBarFadeDurationMs = 380   // wave's own progress value (fill %) animation speed
    val progressBarFadeEasing = FastOutSlowInEasing

    // How long to wait, after the button has fully faded out and the wave is
    // fully visible, before the wave's own motion (ripple/active animation) kicks in.
    // Adjust this single value to tune the pause between "wave appeared" and "wave moves.".
    val waveMotionStartDelayMs = 250L
    // =============================================================

    // Tap Update -> button shrinks vertically while the wave fades in at the same time,
    // so the shrink and the wave's arrival read as one continuous transformation instead
    // of "button disappears, then bar appears."
    var progressActive by remember { mutableStateOf(false) }

    var dotCount by remember { mutableStateOf(0) }
    LaunchedEffect(isDownloading) {
        progressActive = isDownloading
        if (isDownloading) {
            dotCount = 0
            while (true) {
                delay(400L)
                dotCount = (dotCount + 1) % 4
            }
        } else {
            dotCount = 0
        }
    }

    val shrinkStarted = isDownloading
    val shrinkProgress by animateFloatAsState(
        targetValue = if (shrinkStarted) 1f else 0f,
        animationSpec = tween(durationMillis = shrinkDurationMs, easing = shrinkEasing),
        label = "update_shrink_progress"
    )
    val pillHeight = androidx.compose.ui.unit.lerp(fullButtonHeight, shrunkBarHeight, shrinkProgress)

    // Plan:
    // 1. Button shrinks from fullButtonHeight toward shrunkBarHeight.
    // 2. Once height reaches shrunkBarHeight + fadeHandoffThreshold while still shrinking,
    //    the track/button starts fading out and the wave starts fading in.
    // 3. Once the button is fully hidden (trackAlpha reaches 0), the wave's own
    //    motion (active = true) starts.
    val fadeStartHeight = shrunkBarHeight + fadeHandoffThreshold
    val fadeProgress = if (pillHeight > fadeStartHeight) {
        0f
    } else {
        1f
    }
    val trackAlpha = 1f - fadeProgress
    val waveAlpha = fadeProgress
    var waveMotionReady by remember { mutableStateOf(false) }
    val waveFullyVisible = shrinkStarted && trackAlpha <= 0.01f

    LaunchedEffect(waveFullyVisible) {
        if (waveFullyVisible) {
            delay(waveMotionStartDelayMs)
            waveMotionReady = true
        } else {
            waveMotionReady = false
        }
    }

    val waveMotionActive = waveFullyVisible && waveMotionReady
    val trackColor by animateColorAsState(
        targetValue = if (shrinkStarted) {
            MaterialTheme.colorScheme.surfaceContainerHighest
        } else {
            AppDialogDefaults.confirmButtonContainer()
        },
        animationSpec = tween(durationMillis = trackColorDurationMs, easing = trackColorEasing),
        label = "update_pill_track_color"
    )
    val labelAlpha by animateFloatAsState(
        targetValue = if (shrinkStarted) 0f else 1f,
        animationSpec = tween(durationMillis = labelFadeOutDurationMs, easing = labelFadeEasing),
        label = "update_label_alpha"
    )
    val animatedProgress by animateFloatAsState(
        targetValue = if (progressActive) downloadProgress.coerceIn(0f, 1f) else 0f,
        animationSpec = tween(durationMillis = progressBarFadeDurationMs, easing = progressBarFadeEasing),
        label = "bold_linear_progress"
    )
    val percent = if (progressActive) (animatedProgress * 100).toInt() else 0

    // Animate weights smoothly so Changelog shrinks from the left while Cancel
    // expands across the row without squeezing or jumping.
    val hideChangelog = isDownloading || isReadyToInstall
    val changelogWeight by animateFloatAsState(
        targetValue = if (hideChangelog) 0.0001f else 0.5f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "changelog_weight"
    )
    val cancelWeight by animateFloatAsState(
        targetValue = if (hideChangelog) 1f else 0.5f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "cancel_weight"
    )

    // Smoothly shrink current-version pill & arrow while expanding new-version pill
    val versionPillSpring = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )
    val oldVersionWeight by animateFloatAsState(
        targetValue = if (isDownloading) 0.0001f else 1f,
        animationSpec = versionPillSpring,
        label = "old_version_weight"
    )
    val arrowWeight by animateFloatAsState(
        targetValue = if (isDownloading) 0.0001f else 0.42f,
        animationSpec = versionPillSpring,
        label = "arrow_pill_weight"
    )
    val newVersionWeight by animateFloatAsState(
        targetValue = if (isDownloading) 1f else 1f,
        animationSpec = versionPillSpring,
        label = "new_version_weight"
    )
    val oldPartsAlpha by animateFloatAsState(
        targetValue = if (isDownloading) 0f else 1f,
        animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
        label = "old_parts_alpha"
    )
    val versionPillHeight = 72.dp
    val newVersionStartCorner by animateDpAsState(
        targetValue = if (isDownloading) (fullButtonHeight / 2) else 6.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "new_version_start_corner"
    )

    // Staggered entrance + subtle chevron nudge
    var entered by remember { mutableStateOf(false) }
    val chevronNudge = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        entered = true
        delay(280L)
        repeat(2) {
            chevronNudge.animateTo(4f, tween(320, easing = FastOutSlowInEasing))
            chevronNudge.animateTo(0f, tween(320, easing = FastOutSlowInEasing))
            delay(180L)
        }
    }
    val oldPillScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.92f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "old_pill_scale"
    )
    val chevronScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.85f,
        animationSpec = tween(durationMillis = 260, delayMillis = 50, easing = FastOutSlowInEasing),
        label = "chevron_scale"
    )
    val newPillScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.92f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "new_pill_scale"
    )

    ModalBottomSheet(
        onDismissRequest = animatedCancel,
        sheetState = sheetState,
        properties = ModalBottomSheetProperties(
            shouldDismissOnBackPress = false,
            shouldDismissOnClickOutside = false
        ),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        dragHandle = null
    ) {
        // ---- Adjust these to control spacing ----
        val headerToPillGap = 20.dp      // gap between header text and pill top edge
        val pillToButtonsGap = 20.dp     // gap between pill bottom edge (full height) and button row
        // -------------------------------------------

        val canTapUpdate = !isDownloading
        val fillColor = MaterialTheme.colorScheme.primary
        val pillInteractionSource = remember { MutableInteractionSource() }
        val pillShape = dev.rushi.apkdownloadhelper.ui.theme.rememberMorphePillShape(pillInteractionSource, enabled = canTapUpdate)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { size -> sheetHeightPx = size.height }
                .graphicsLayer {
                    translationY = exitOffsetFraction.value * sheetHeightPx
                    alpha = 1f - (exitOffsetFraction.value * 0.4f)
                }
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(
                    start = AppDefaults.ContentPadding,
                    end = AppDefaults.ContentPadding,
                    top = 28.dp,
                    bottom = 16.dp
                )
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val headerText = stringResource(
                    if (isReadyToInstall) R.string.settings_update_dialog_ready_to_install
                    else R.string.settings_update_dialog_new_update
                )
                Crossfade(
                    targetState = headerText,
                    animationSpec = tween(durationMillis = 220),
                    label = "update_header_crossfade"
                ) { title ->
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                }

                val outerRadius = fullButtonHeight / 2
                val innerRadius = 6.dp
                val colors = MaterialTheme.colorScheme
                val totalBytes = info.assetSize
                val downloadedBytes = if (totalBytes > 0L) {
                    (totalBytes * animatedProgress).toLong().coerceIn(0L, totalBytes)
                } else {
                    0L
                }
                val newVersionSubtitle = if (isDownloading && totalBytes > 0L) {
                    "${downloadedBytes.formatBytes()} / ${totalBytes.formatBytes()}"
                } else if (isDownloading) {
                    stringResource(R.string.percent_value, percent)
                } else {
                    stringResource(R.string.settings_update_dialog_new_badge)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(if (isDownloading) 0.dp else 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left pill: currently installed version (staggered pop-in, shrinks out on download)
                    if (oldVersionWeight > 0.01f) {
                        Surface(
                            modifier = Modifier
                                .weight(oldVersionWeight)
                                .height(versionPillHeight)
                                .scale(oldPillScale)
                                .alpha(oldPartsAlpha),
                            shape = RoundedCornerShape(
                                topStart = outerRadius,
                                bottomStart = outerRadius,
                                topEnd = innerRadius,
                                bottomEnd = innerRadius
                            ),
                            color = colors.surfaceVariant.copy(alpha = 0.55f),
                            contentColor = colors.onSurface
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = stringResource(R.string.version_tag, currentVersion),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                                Text(
                                    text = stringResource(R.string.settings_update_dialog_currently_installed),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    // Middle pill: bold chevron with gentle nudge
                    if (arrowWeight > 0.01f) {
                        Surface(
                            modifier = Modifier
                                .weight(arrowWeight)
                                .height(versionPillHeight)
                                .scale(chevronScale)
                                .alpha(oldPartsAlpha),
                            shape = RoundedCornerShape(innerRadius),
                            color = colors.surfaceVariant.copy(alpha = 0.55f),
                            contentColor = colors.onSurface
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = stringResource(R.string.settings_update_dialog_to_desc),
                                    modifier = Modifier
                                        .size(26.dp)
                                        .offset(x = chevronNudge.value.dp)
                                )
                            }
                        }
                    }

                    // Right pill: new version (expands & becomes the live progress bar on download)
                    Surface(
                        modifier = Modifier
                            .weight(newVersionWeight)
                            .height(versionPillHeight)
                            .scale(newPillScale),
                        shape = RoundedCornerShape(
                            topStart = newVersionStartCorner,
                            bottomStart = newVersionStartCorner,
                            topEnd = outerRadius,
                            bottomEnd = outerRadius
                        ),
                        color = if (isDownloading) {
                            colors.surfaceContainerHighest
                        } else {
                            colors.primaryContainer
                        },
                        contentColor = if (isDownloading) {
                            colors.onSurface
                        } else {
                            colors.onPrimaryContainer
                        }
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            // Sweeping progress fill inside the expanded pill
                            if (isDownloading) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(animatedProgress.coerceIn(0f, 1f))
                                        .background(colors.primaryContainer)
                                )
                            }

                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (isReadyToInstall) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Text(
                                        text = stringResource(R.string.version_tag, info.version),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                                Text(
                                    text = if (isDownloading) {
                                        stringResource(R.string.settings_update_dialog_progress, newVersionSubtitle, percent)
                                    } else {
                                        newVersionSubtitle
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isDownloading) {
                                        colors.onSurface.copy(alpha = 0.85f)
                                    } else {
                                        colors.onPrimaryContainer.copy(alpha = 0.78f)
                                    },
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(headerToPillGap))

            val primaryButtonAlpha by animateFloatAsState(
                targetValue = if (isDownloading) 0.45f else 1f,
                animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                label = "primary_button_alpha"
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(fullButtonHeight)
                    .alpha(primaryButtonAlpha)
                    .clip(pillShape)
                    .background(AppDialogDefaults.confirmButtonContainer())
                    .clickable(
                        enabled = canTapUpdate,
                        interactionSource = pillInteractionSource,
                        indication = null,
                        onClick = onUpdate
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isDownloading) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(
                                if (percent < 100) R.string.settings_update_dialog_downloading
                                else R.string.settings_update_dialog_preparing_install
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        for (i in 1..3) {
                            Text(
                                text = ".",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.alpha(if (dotCount >= i) 1f else 0f)
                            )
                        }
                    }
                } else {
                    Text(
                        text = stringResource(
                            if (isReadyToInstall) R.string.settings_update_dialog_install
                            else R.string.settings_details_update_action
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(pillToButtonsGap))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (hideChangelog) 0.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (changelogWeight > 0.01f) {
                    Box(modifier = Modifier.weight(changelogWeight)) {
                        DialogButton(
                            text = stringResource(R.string.changelog),
                            onClick = onChangelog,
                            filled = false,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Box(modifier = Modifier.weight(cancelWeight)) {
                    DialogButton(
                        text = stringResource(R.string.cancel),
                        onClick = animatedCancel,
                        filled = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (!hideChangelog) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextButton(onClick = onSkip) {
                        Text(
                            text = stringResource(R.string.settings_update_dialog_skip_version),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChangelogBottomSheet(
    fallbackInfo: UpdateInfo? = null,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val coroutineScope = rememberCoroutineScope()

    val animatedDismiss: () -> Unit = {
        coroutineScope.launch {
            sheetState.hide()
        }.invokeOnCompletion {
            onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = animatedDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = null
    ) {
        // Reserve real space for the nav bar inside the scroll content itself,
        // instead of a flat bottom padding that leaves a gap the nav bar then
        // sits on top of. The sheet's own surface still paints behind the nav
        // bar as normal; only the scrollable content respects the inset.
        val navBarInset = WindowInsets.navigationBars
            .asPaddingValues()
            .calculateBottomPadding()

        Column(modifier = Modifier.fillMaxWidth()) {
            // ---- Custom header: drag handle + title + close action ----
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(32.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = AppDefaults.ContentPadding,
                        end = 4.dp,
                        top = 14.dp,
                        bottom = 4.dp
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.settings_update_dialog_whats_new),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                androidx.compose.material3.IconButton(onClick = animatedDismiss) {
                    androidx.compose.material3.Icon(
                        imageVector = androidx.compose.material.icons.Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.close),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            androidx.compose.material3.HorizontalDivider(
                modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            )

            // ---- Scrollable changelog body ----
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = AppDefaults.ContentPadding,
                        end = AppDefaults.ContentPadding,
                        top = 4.dp,
                        bottom = 24.dp + navBarInset
                    )
            ) {
                AppChangeLog(fallbackInfo = fallbackInfo)
            }
        }
    }
}