package dev.rushi.apkdownloadhelper.ui.screen.settings.subpages

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddLink
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.storage.HelperSettings
import dev.rushi.apkdownloadhelper.storage.LockedSourceEntry
import dev.rushi.apkdownloadhelper.storage.ManualSourceEntry
import dev.rushi.apkdownloadhelper.storage.PinnedSourcesStore
import dev.rushi.apkdownloadhelper.storage.orderedSources
import dev.rushi.apkdownloadhelper.ui.shared.appcard.FindAppIcon
import dev.rushi.apkdownloadhelper.ui.shared.appcard.findAppCardColors
import dev.rushi.apkdownloadhelper.ui.shared.appcard.rememberResolvedAppName
import dev.rushi.apkdownloadhelper.ui.shared.button.BottomCloseBar
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.alpha
import dev.rushi.apkdownloadhelper.ui.shared.button.DialogButton
import dev.rushi.apkdownloadhelper.ui.shared.button.GlassHeaderButton
import dev.rushi.apkdownloadhelper.ui.shared.card.InfoCard
import dev.rushi.apkdownloadhelper.ui.shared.dialog.AppAlertDialog
import dev.rushi.apkdownloadhelper.ui.shared.dialog.AppDialogDefaults
import dev.rushi.apkdownloadhelper.ui.shared.dialog.SelectCircle
import dev.rushi.apkdownloadhelper.ui.shared.selection.IconOptionCard
import dev.rushi.apkdownloadhelper.ui.shared.selection.OptionGroup
import dev.rushi.apkdownloadhelper.ui.model.DownloadSource
import dev.rushi.apkdownloadhelper.ui.shared.settings.REORDER_HOLD_DURATION_MS
import dev.rushi.apkdownloadhelper.ui.shared.settings.ReorderableSettingsGroup
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsGroup
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsItem
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsItemCard
import dev.rushi.apkdownloadhelper.ui.shared.source.SourceAvatar
import dev.rushi.apkdownloadhelper.ui.shared.settings.SettingsValueText
import dev.rushi.apkdownloadhelper.ui.theme.AppColors
import dev.rushi.apkdownloadhelper.ui.theme.AppDefaults
import dev.rushi.apkdownloadhelper.ui.theme.LocalMonochromeTheme
import dev.rushi.apkdownloadhelper.ui.theme.glassFill
import dev.rushi.apkdownloadhelper.ui.theme.hazeSourceIfEnabled
import dev.rushi.apkdownloadhelper.ui.theme.pressScale
import dev.rushi.apkdownloadhelper.updater.ArchiveApp
import dev.rushi.apkdownloadhelper.updater.MorpheArchive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MANUAL_KEY_PREFIX = "manual:"
private const val LOCKED_KEY_PREFIX = "locked:"

private enum class PinnedSourcesTab {
    MANUAL,
    LOCKED
}

@Composable
internal fun ManualLockedSourcesScreen(
    settings: HelperSettings,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val changeToken = PinnedSourcesStore.changeToken

    val manualEntries = remember(changeToken) { PinnedSourcesStore.manualEntries(context) }
    val lockedEntries = remember(changeToken) { PinnedSourcesStore.lockedEntries(context) }
    val enabledSources = remember(settings.sourceOrder, settings.disabledSources) {
        settings.orderedSources.filter { it !in settings.disabledSources }
    }
    val enabledSourceCount = enabledSources.size.coerceAtLeast(1)
    var archiveAppsByPkg by remember { mutableStateOf<Map<String, ArchiveApp>>(emptyMap()) }
    LaunchedEffect(context) {
        archiveAppsByPkg = withContext(Dispatchers.IO) {
            runCatching {
                MorpheArchive.loadCachedIndex(context)?.apps?.associateBy { it.packageName.lowercase() }
            }.getOrNull().orEmpty()
        }
    }

    var activeTab by rememberSaveable { mutableStateOf(PinnedSourcesTab.MANUAL) }
    var selectedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    val selectionMode = selectedKeys.isNotEmpty()
    var showDeleteConfirm by remember { mutableStateOf(false) }

    var showManualDialog by remember { mutableStateOf(false) }
    var editingManual by remember { mutableStateOf<ManualSourceEntry?>(null) }
    var editingLocked by remember { mutableStateOf<LockedSourceEntry?>(null) }

    val visibleKeys = remember(activeTab, manualEntries, lockedEntries) {
        when (activeTab) {
            PinnedSourcesTab.MANUAL -> manualEntries.map { "$MANUAL_KEY_PREFIX${it.id}" }.toSet()
            PinnedSourcesTab.LOCKED -> lockedEntries.map { "$LOCKED_KEY_PREFIX${it.id}" }.toSet()
        }
    }

    BackHandler {
        if (selectionMode) {
            selectedKeys = emptySet()
        } else {
            onBack()
        }
    }

    fun toggleSelection(key: String) {
        selectedKeys = if (key in selectedKeys) selectedKeys - key else selectedKeys + key
    }

    if (showDeleteConfirm) {
        AppAlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = {
                Text(
                    text = stringResource(R.string.delete_pinned_confirm_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(stringResource(R.string.delete_pinned_confirm_message, selectedKeys.size))
            },
            confirmButton = {
                DialogButton(
                    text = stringResource(R.string.delete),
                    onClick = {
                        val manualIds = selectedKeys
                            .filter { it.startsWith(MANUAL_KEY_PREFIX) }
                            .map { it.removePrefix(MANUAL_KEY_PREFIX) }
                            .toSet()
                        val lockedIds = selectedKeys
                            .filter { it.startsWith(LOCKED_KEY_PREFIX) }
                            .map { it.removePrefix(LOCKED_KEY_PREFIX) }
                            .toSet()
                        PinnedSourcesStore.deleteManualEntries(context, manualIds)
                        PinnedSourcesStore.deleteLockedEntries(context, lockedIds)
                        selectedKeys = emptySet()
                        showDeleteConfirm = false
                    },
                    isDestructive = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            dismissButton = {
                DialogButton(
                    text = stringResource(R.string.cancel),
                    onClick = { showDeleteConfirm = false },
                    filled = false,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        )
    }

    if (showManualDialog) {
        ManualSourceEditorDialog(
            initial = editingManual,
            manualEntries = manualEntries,
            lockedEntries = lockedEntries,
            enabledSourceNames = enabledSources.map { it.label },
            onDismiss = {
                showManualDialog = false
                editingManual = null
            },
            onSave = { entry ->
                PinnedSourcesStore.saveManualEntry(context, entry)
                showManualDialog = false
                editingManual = null
            }
        )
    }

    editingLocked?.let { locked ->
        LockedSourcePositionDialog(
            entry = locked,
            manualEntries = manualEntries,
            enabledSourceNames = enabledSources.map { it.label },
            onDismiss = { editingLocked = null },
            onSave = { updated ->
                PinnedSourcesStore.saveLockedEntry(context, updated)
                editingLocked = null
            }
        )
    }

    val scrollState = rememberScrollState()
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (activeTab) {
                PinnedSourcesTab.MANUAL -> {
                    SettingsGroup {
                        SettingsItem(
                            icon = Icons.Outlined.AddLink,
                            title = stringResource(R.string.add_manual_source),
                            subtitle = stringResource(R.string.direct_download_link_hint),
                            onClick = {
                                if (!selectionMode) {
                                    editingManual = null
                                    showManualDialog = true
                                }
                            },
                            modifier = Modifier.alpha(if (selectionMode) 0.45f else 1f)
                        )
                    }
                    if (manualEntries.isEmpty()) {
                        InfoCard(stringResource(R.string.empty_manual_sources))
                    } else {
                        val uniqueManualNames = remember(manualEntries) {
                            PinnedSourcesStore.uniqueDisplayNames(manualEntries)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            manualEntries.forEachIndexed { index, entry ->
                                val key = "$MANUAL_KEY_PREFIX${entry.id}"
                                val shape = groupedCardShape(index, manualEntries.size)
                                val displayOverride = uniqueManualNames[entry.id] ?: entry.appName
                                val resolvedName = rememberResolvedAppName(entry.packageName, displayOverride)
                                val manualsCountForPkg = manualEntries.count {
                                    it.packageName.trim().equals(entry.packageName.trim(), ignoreCase = true)
                                }
                                val lastSlotForPkg = (enabledSourceCount + manualsCountForPkg - 1).coerceAtLeast(0)
                                val placeLabel = placeLabel(entry.positionIndex, lastSlotForPkg)
                                PinnedSourceAppCard(
                                    packageName = entry.packageName,
                                    archiveApp = archiveAppsByPkg[entry.packageName.trim().lowercase()],
                                    title = resolvedName,
                                    subtitle = entry.packageName,
                                    bottomText = placeLabel,
                                    enabled = entry.enabled,
                                    selected = key in selectedKeys,
                                    selectionMode = selectionMode,
                                    useGradient = settings.useGradientCardColors,
                                    shape = shape,
                                    onToggleEnabled = { checked ->
                                        PinnedSourcesStore.setManualEnabled(context, entry.id, checked)
                                    },
                                    onClick = {
                                        if (selectionMode) {
                                            toggleSelection(key)
                                        } else {
                                            editingManual = entry
                                            showManualDialog = true
                                        }
                                    },
                                    onLongClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        toggleSelection(key)
                                    }
                                )
                            }
                        }
                    }
                }

                PinnedSourcesTab.LOCKED -> {
                    if (lockedEntries.isEmpty()) {
                        InfoCard(stringResource(R.string.empty_locked_sources))
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            lockedEntries.forEachIndexed { index, entry ->
                                val key = "$LOCKED_KEY_PREFIX${entry.id}"
                                val shape = groupedCardShape(index, lockedEntries.size)
                                val resolvedName = rememberResolvedAppName(entry.packageName, entry.appName)
                                val resolvedSourceLabel = entry.resolveDownloadSource()?.label ?: entry.sourceName
                                val manualsCountForPkg = manualEntries.count {
                                    it.packageName.trim().equals(entry.packageName.trim(), ignoreCase = true)
                                }
                                val lastSlotForPkg = (enabledSourceCount + manualsCountForPkg - 1).coerceAtLeast(0)
                                val placeLabel = placeLabel(entry.positionIndex, lastSlotForPkg)
                                PinnedSourceAppCard(
                                    packageName = entry.packageName,
                                    archiveApp = archiveAppsByPkg[entry.packageName.trim().lowercase()],
                                    title = resolvedName,
                                    subtitle = entry.packageName,
                                    bottomText = "$resolvedSourceLabel · $placeLabel",
                                    enabled = true,
                                    showToggle = false,
                                    selected = key in selectedKeys,
                                    selectionMode = selectionMode,
                                    useGradient = settings.useGradientCardColors,
                                    shape = shape,
                                    onToggleEnabled = {},
                                    onClick = {
                                        if (selectionMode) {
                                            toggleSelection(key)
                                        } else {
                                            editingLocked = entry
                                        }
                                    },
                                    onLongClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        toggleSelection(key)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Pinned Frosted Header: Title / Selection Actions + 2 Pinned Tabs
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { size ->
                    headerHeightDp = with(density) { size.height.toDp() }
                }
                .then(
                    if (isScrolled || selectionMode) {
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
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AnimatedContent(
                    targetState = selectionMode,
                    transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
                    label = "pinned_header_selection"
                ) { isSelecting ->
                    if (isSelecting) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GlassHeaderButton(
                                icon = Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.clear_selection),
                                onClick = { selectedKeys = emptySet() }
                            )
                            Text(
                                text = stringResource(R.string.selected_count, selectedKeys.size),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (visibleKeys.size > 1) {
                                GlassHeaderButton(
                                    icon = Icons.Outlined.SelectAll,
                                    contentDescription = stringResource(R.string.select_all),
                                    active = visibleKeys.isNotEmpty() && visibleKeys.all { it in selectedKeys },
                                    onClick = {
                                        selectedKeys = if (visibleKeys.all { it in selectedKeys }) {
                                            emptySet()
                                        } else {
                                            visibleKeys
                                        }
                                    }
                                )
                            }
                            GlassHeaderButton(
                                icon = Icons.Outlined.DeleteOutline,
                                contentDescription = stringResource(R.string.delete_selected),
                                onClick = { showDeleteConfirm = true }
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.manual_locked_sources),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Pinned 2-tab bar for Manual and Locked sources
                OptionGroup(items = PinnedSourcesTab.entries) { tab, shape, interactionSource, itemModifier ->
                    val label = when (tab) {
                        PinnedSourcesTab.MANUAL -> stringResource(R.string.manual_sources_section)
                        PinnedSourcesTab.LOCKED -> stringResource(R.string.locked_sources_section)
                    }
                    val icon = when (tab) {
                        PinnedSourcesTab.MANUAL -> Icons.Outlined.Link
                        PinnedSourcesTab.LOCKED -> Icons.Outlined.Lock
                    }
                    IconOptionCard(
                        selected = activeTab == tab,
                        onClick = {
                            if (!selectionMode && activeTab != tab) {
                                activeTab = tab
                                selectedKeys = emptySet()
                            }
                        },
                        icon = icon,
                        label = label,
                        enabled = !selectionMode,
                        modifier = itemModifier.alpha(if (selectionMode) 0.45f else 1f),
                        shape = shape,
                        interactionSource = interactionSource
                    )
                }
            }
        }

        BottomCloseBar(
            onClose = onBack,
            hazeState = pageHaze,
            showBackground = true,
            onHeightChanged = { footerHeightDp = it },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PinnedSourceAppCard(
    packageName: String,
    archiveApp: ArchiveApp?,
    title: String,
    subtitle: String,
    bottomText: String,
    enabled: Boolean,
    selected: Boolean,
    selectionMode: Boolean,
    useGradient: Boolean,
    shape: RoundedCornerShape,
    onToggleEnabled: (Boolean) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    showToggle: Boolean = true
) {
    val context = LocalContext.current
    val monochrome = LocalMonochromeTheme.current
    val effectiveGradient = useGradient && !monochrome
    val app = remember(archiveApp, packageName, title) {
        archiveApp?.copy(name = title) ?: ArchiveApp(packageName = packageName, name = title)
    }
    val installed = remember(packageName) {
        runCatching { context.packageManager.getPackageInfo(packageName, 0) != null }.getOrDefault(false)
    }
    val palette = remember(app.iconColor, app.packageName) { app.findAppCardColors() }
    val scheme = MaterialTheme.colorScheme
    val baseTitleColor = if (!effectiveGradient) scheme.onSurface else palette.title
    val baseSubtitleColor = if (!effectiveGradient) scheme.onSurfaceVariant else palette.subtitle
    val alpha = if (enabled) 1f else 0.55f
    val titleColor = baseTitleColor.copy(alpha = alpha)
    val subtitleColor = baseSubtitleColor.copy(alpha = alpha)
    val interactionSource = remember { MutableInteractionSource() }

    val titleStyle = MaterialTheme.typography.titleMedium.copy(
        fontWeight = FontWeight.SemiBold,
        shadow = if (!effectiveGradient) null else Shadow(Color.Black.copy(alpha = 0.4f), Offset(0f, 2f), 4f)
    )
    val subtitleStyle = MaterialTheme.typography.bodySmall.copy(
        shadow = if (!effectiveGradient) null else Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 1f), 2f)
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 84.dp)
            .clip(shape)
            .then(
                if (selected) Modifier.border(2.dp, scheme.primary, shape) else Modifier
            )
            .drawWithCache {
                val topLeft = CornerRadius(shape.topStart.toPx(size, this))
                val topRight = CornerRadius(shape.topEnd.toPx(size, this))
                val bottomLeft = CornerRadius(shape.bottomStart.toPx(size, this))
                val bottomRight = CornerRadius(shape.bottomEnd.toPx(size, this))
                val outline = androidx.compose.ui.graphics.Outline.Rounded(
                    androidx.compose.ui.geometry.RoundRect(
                        left = 0f,
                        top = 0f,
                        right = size.width,
                        bottom = size.height,
                        topLeftCornerRadius = topLeft,
                        topRightCornerRadius = topRight,
                        bottomRightCornerRadius = bottomRight,
                        bottomLeftCornerRadius = bottomLeft
                    )
                )
                val brush = if (!effectiveGradient) {
                    SolidColor(scheme.surfaceColorAtElevation(2.dp))
                } else {
                    Brush.linearGradient(
                        colors = palette.gradient,
                        start = Offset.Zero,
                        end = Offset(size.width * 0.9f, size.height)
                    )
                }
                onDrawBehind {
                    drawOutline(outline = outline, brush = brush)
                    if (effectiveGradient) {
                        drawOutline(outline = outline, color = Color.Black.copy(alpha = 0.16f))
                    }
                    if (!enabled) {
                        drawOutline(
                            outline = outline,
                            color = scheme.background.copy(alpha = if (effectiveGradient) 0.52f else 0.35f)
                        )
                    }
                    if (selected) {
                        drawOutline(outline = outline, color = scheme.primary.copy(alpha = 0.18f))
                    }
                }
            }
            .pressScale(interactionSource)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.alpha(alpha)) {
                FindAppIcon(
                    app = app,
                    gradient = palette.gradient,
                    installed = installed
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    color = titleColor,
                    style = titleStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = subtitleColor,
                    style = subtitleStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = bottomText,
                    color = subtitleColor,
                    style = subtitleStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (selectionMode) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(
                            if (selected) Color(0xFF22C55E)
                            else if (!effectiveGradient) scheme.surfaceVariant.copy(alpha = 0.65f)
                            else Color.White.copy(alpha = 0.22f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (selected) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = stringResource(R.string.selected),
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else if (showToggle) {
                Switch(
                    checked = enabled,
                    onCheckedChange = onToggleEnabled
                )
            }
        }
    }
}

@Composable
private fun ManualSourceEditorDialog(
    initial: ManualSourceEntry?,
    manualEntries: List<ManualSourceEntry>,
    lockedEntries: List<LockedSourceEntry>,
    enabledSourceNames: List<String>,
    onDismiss: () -> Unit,
    onSave: (ManualSourceEntry) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scheme = MaterialTheme.colorScheme
    var appName by remember(initial) { mutableStateOf(initial?.appName.orEmpty()) }
    var packageName by remember(initial) { mutableStateOf(initial?.packageName.orEmpty()) }
    var downloadUrl by remember(initial) { mutableStateOf(initial?.downloadUrl.orEmpty()) }

    val trimmedPkg = packageName.trim()
    val trimmedUrl = downloadUrl.trim()

    val allManualsForPkg = remember(manualEntries, trimmedPkg) {
        if (trimmedPkg.isEmpty()) emptyList()
        else manualEntries.filter {
            it.packageName.equals(trimmedPkg, ignoreCase = true)
        }.sortedBy { it.positionIndex }
    }
    val otherManualsForPkg = remember(allManualsForPkg, initial?.id) {
        allManualsForPkg.filter { it.id != initial?.id }
    }
    val lockedForPkg = remember(lockedEntries, trimmedPkg) {
        if (trimmedPkg.isEmpty()) null
        else lockedEntries.firstOrNull { it.packageName.equals(trimmedPkg, ignoreCase = true) }
    }

    val totalSlots = (enabledSourceNames.size + otherManualsForPkg.size).coerceAtLeast(1)
    val occupiedPositions = remember(otherManualsForPkg, lockedForPkg) {
        buildSet {
            otherManualsForPkg.forEach { add(it.positionIndex) }
            lockedForPkg?.let { add(it.positionIndex) }
        }
    }
    val firstFreePosition = remember(occupiedPositions, totalSlots) {
        (0..totalSlots).firstOrNull { it !in occupiedPositions } ?: 0
    }
    var positionIndex by remember(initial, firstFreePosition) {
        mutableIntStateOf(
            initial?.positionIndex?.coerceIn(0, totalSlots)
                ?: firstFreePosition.coerceIn(0, totalSlots)
        )
    }
    var pendingSyncedOrder by remember(initial, trimmedPkg) { mutableStateOf<List<OrderPreviewItem>?>(null) }
    var placeExpanded by remember { mutableStateOf(false) }

    val resolvedPlayName = rememberResolvedAppName(trimmedPkg, appName)
    val isDuplicateUrl = remember(trimmedUrl, manualEntries, initial?.id) {
        trimmedUrl.isNotEmpty() &&
            PinnedSourcesStore.hasDuplicateManualUrl(context, trimmedUrl, excludeId = initial?.id)
    }
    val isValidUrl = remember(trimmedUrl) {
        PinnedSourcesStore.isValidManualUrl(trimmedUrl)
    }
    val canSave = trimmedPkg.isNotEmpty() && isValidUrl && !isDuplicateUrl

    val leftInputStyle = LocalTextStyle.current.copy(textAlign = TextAlign.Start)

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(
                    if (initial == null) R.string.add_manual_source else R.string.edit_manual_source
                ),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            PinnedSourceEditorFields(
                appName = appName,
                onAppNameChange = { appName = it },
                appNamePlaceholder = if (trimmedPkg.isNotEmpty() && resolvedPlayName != trimmedPkg) resolvedPlayName else null,
                packageName = packageName,
                onPackageNameChange = { packageName = it },
                packageEditable = true,
                downloadUrl = downloadUrl,
                onDownloadUrlChange = { downloadUrl = it },
                isDuplicateUrl = isDuplicateUrl,
                lockedSource = null,
                lockedSourceLabel = null,
                positionText = placeLabel(positionIndex, totalSlots),
                onOpenPositionPicker = {
                    focusManager.clearFocus(force = true)
                    placeExpanded = true
                },
                leftInputStyle = leftInputStyle
            )
        },
        confirmButton = {
            DialogButton(
                text = stringResource(R.string.save),
                enabled = canSave,
                buttonColor = if (canSave) AppDialogDefaults.confirmButtonContainer() else AppDialogDefaults.defaultButtonContainer(),
                buttonContentColor = scheme.onSurface,
                onClick = {
                    focusManager.clearFocus(force = true)
                    val finalAppName = appName.trim().ifEmpty {
                        if (resolvedPlayName != trimmedPkg) resolvedPlayName else ""
                    }
                    val entry = (initial ?: ManualSourceEntry(packageName = trimmedPkg, downloadUrl = trimmedUrl)).copy(
                        appName = finalAppName,
                        packageName = trimmedPkg,
                        downloadUrl = trimmedUrl,
                        positionIndex = positionIndex
                    )
                    onSave(entry)
                    pendingSyncedOrder?.let { order ->
                        val manualPositions = mutableMapOf<String, Int>()
                        var lockedPos: Pair<String, Int>? = null
                        order.forEachIndexed { idx, item ->
                            val mId = item.manualId ?: if (item.isCurrent) entry.id else null
                            if (mId != null) manualPositions[mId] = idx
                            val lId = item.lockedId
                            if (lId != null) lockedPos = lId to idx
                        }
                        PinnedSourcesStore.savePackagePinnedPositions(
                            context = context,
                            packageName = trimmedPkg,
                            manualPositions = manualPositions,
                            lockedPosition = lockedPos
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        },
        dismissButton = {
            DialogButton(
                text = stringResource(R.string.cancel),
                onClick = {
                    focusManager.clearFocus(force = true)
                    onDismiss()
                },
                filled = false,
                modifier = Modifier.fillMaxWidth()
            )
        }
    )

    if (placeExpanded) {
        val currentTitle = appName.trim().ifEmpty {
            if (resolvedPlayName != trimmedPkg && trimmedPkg.isNotEmpty()) resolvedPlayName
            else trimmedPkg.ifEmpty { stringResource(R.string.manual_source_label) }
        }
        val effectiveManualsForPkg = if (initial != null) {
            allManualsForPkg.map { m ->
                if (m.id == initial.id) m.copy(appName = currentTitle) else m
            }
        } else {
            allManualsForPkg
        }
        val combinedItems = pendingSyncedOrder ?: buildCombinedOrderItems(
            allManualsForPkg = effectiveManualsForPkg,
            lockedForPkg = lockedForPkg,
            enabledSourceNames = enabledSourceNames,
            currentManualId = initial?.id,
            currentLockedId = null,
            newManualPlaceholder = if (effectiveManualsForPkg.none { it.id == initial?.id }) {
                OrderPreviewItem(
                    id = "__current_edit__",
                    label = currentTitle,
                    isCurrent = true,
                    isManual = true,
                    enabled = initial?.enabled ?: true
                ) to positionIndex
            } else null
        )
        PlaceOrderReorderDialog(
            title = stringResource(R.string.place_in_source_order),
            initialItems = combinedItems,
            totalSlots = (combinedItems.size - 1).coerceAtLeast(1),
            onOrderChanged = { updated ->
                pendingSyncedOrder = updated
                val idx = updated.indexOfFirst { it.isCurrent }
                if (idx >= 0) positionIndex = idx
            },
            onDismiss = { placeExpanded = false }
        )
    }
}

@Composable
private fun LockedSourcePositionDialog(
    entry: LockedSourceEntry,
    manualEntries: List<ManualSourceEntry>,
    enabledSourceNames: List<String>,
    onDismiss: () -> Unit,
    onSave: (LockedSourceEntry) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scheme = MaterialTheme.colorScheme
    val manualsForPkg = remember(manualEntries, entry.packageName) {
        manualEntries.filter {
            it.packageName.equals(entry.packageName, ignoreCase = true)
        }.sortedBy { it.positionIndex }
    }
    val totalSlots = (enabledSourceNames.size + manualsForPkg.size).coerceAtLeast(1)
    var positionIndex by remember(entry, totalSlots) {
        mutableIntStateOf(entry.positionIndex.coerceIn(0, totalSlots))
    }
    var pendingSyncedOrder by remember(entry) { mutableStateOf<List<OrderPreviewItem>?>(null) }
    var placeExpanded by remember { mutableStateOf(false) }
    var appName by remember(entry) { mutableStateOf(entry.appName) }
    val source = entry.resolveDownloadSource()
    val sourceLabel = source?.label ?: entry.sourceName
    val resolvedName = rememberResolvedAppName(entry.packageName, entry.appName)
    val leftInputStyle = LocalTextStyle.current.copy(textAlign = TextAlign.Start)

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.edit_locked_source),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            PinnedSourceEditorFields(
                appName = appName,
                onAppNameChange = { appName = it },
                appNamePlaceholder = if (resolvedName != entry.packageName) resolvedName else null,
                packageName = entry.packageName,
                onPackageNameChange = {},
                packageEditable = false,
                downloadUrl = null,
                onDownloadUrlChange = {},
                isDuplicateUrl = false,
                lockedSource = source,
                lockedSourceLabel = sourceLabel,
                positionText = placeLabel(positionIndex, totalSlots),
                onOpenPositionPicker = {
                    focusManager.clearFocus(force = true)
                    placeExpanded = true
                },
                leftInputStyle = leftInputStyle
            )
        },
        confirmButton = {
            DialogButton(
                text = stringResource(R.string.save),
                buttonColor = AppDialogDefaults.confirmButtonContainer(),
                buttonContentColor = scheme.onSurface,
                onClick = {
                    focusManager.clearFocus(force = true)
                    val finalAppName = appName.trim().ifEmpty {
                        if (resolvedName != entry.packageName) resolvedName else ""
                    }
                    onSave(entry.copy(appName = finalAppName, positionIndex = positionIndex))
                    pendingSyncedOrder?.let { order ->
                        val manualPositions = mutableMapOf<String, Int>()
                        var lockedPos: Pair<String, Int>? = null
                        order.forEachIndexed { idx, item ->
                            val mId = item.manualId
                            if (mId != null) manualPositions[mId] = idx
                            val lId = item.lockedId
                            if (lId != null) lockedPos = lId to idx
                        }
                        PinnedSourcesStore.savePackagePinnedPositions(
                            context = context,
                            packageName = entry.packageName,
                            manualPositions = manualPositions,
                            lockedPosition = lockedPos
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        },
        dismissButton = {
            DialogButton(
                text = stringResource(R.string.cancel),
                onClick = {
                    focusManager.clearFocus(force = true)
                    onDismiss()
                },
                filled = false,
                modifier = Modifier.fillMaxWidth()
            )
        }
    )

    if (placeExpanded) {
        val combinedItems = pendingSyncedOrder ?: buildCombinedOrderItems(
            allManualsForPkg = manualsForPkg,
            lockedForPkg = entry,
            enabledSourceNames = enabledSourceNames,
            currentManualId = null,
            currentLockedId = entry.id,
            newManualPlaceholder = null
        )
        PlaceOrderReorderDialog(
            title = stringResource(R.string.place_in_source_order),
            initialItems = combinedItems,
            totalSlots = (combinedItems.size - 1).coerceAtLeast(1),
            onOrderChanged = { updated ->
                pendingSyncedOrder = updated
                val idx = updated.indexOfFirst { it.isCurrent }
                if (idx >= 0) positionIndex = idx
            },
            onDismiss = { placeExpanded = false }
        )
    }
}

private data class OrderPreviewItem(
    val id: String,
    val label: String,
    val isCurrent: Boolean = false,
    val isManual: Boolean = false,
    val isLocked: Boolean = false,
    val enabled: Boolean = true,
    val manualId: String? = null,
    val lockedId: String? = null,
    val providerSource: DownloadSource? = null
)

@Composable
private fun PlaceOrderReorderDialog(
    title: String,
    initialItems: List<OrderPreviewItem>,
    totalSlots: Int,
    onOrderChanged: (List<OrderPreviewItem>) -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var footerHeightDp by remember { mutableStateOf(AppDialogDefaults.BottomBarHeight) }
    val listScroll = rememberScrollState()
    val headerHaze = remember { HazeState() }
    var localItems by remember(initialItems) {
        mutableStateOf(initialItems)
    }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = AppDialogDefaults.ChoiceListMaxHeight)
                    .hazeSourceIfEnabled(headerHaze)
                    .verticalScroll(listScroll),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.hold_and_drag_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
                ReorderableSettingsGroup(
                    items = localItems,
                    keyOf = { it.id },
                    parentScrollState = listScroll,
                    holdDurationMs = REORDER_HOLD_DURATION_MS,
                    onMove = { fromIndex, toIndex ->
                        val updated = localItems.toMutableList().apply {
                            val item = removeAt(fromIndex)
                            add(toIndex, item)
                        }.toList()
                        localItems = updated
                        onOrderChanged(updated)
                    }
                ) { index, item, isDragging, anyDragging, dragHandleModifier ->
                    val posText = placeLabel(index, totalSlots)
                    val baseSubtitle = when {
                        item.isCurrent -> posText
                        item.isLocked -> stringResource(R.string.locked_label)
                        item.isManual -> stringResource(R.string.manual_source_label)
                        else -> null
                    }
                    val disabledLabel = stringResource(R.string.disabled)
                    val subtitleText = when {
                        item.enabled -> baseSubtitle
                        baseSubtitle != null -> "$baseSubtitle · $disabledLabel"
                        else -> disabledLabel
                    }
                    val rowAlpha = if (item.enabled) 1f else 0.45f
                    val cardColor = if (item.enabled) {
                        scheme.surfaceColorAtElevation(2.dp)
                    } else {
                        scheme.surfaceColorAtElevation(1.dp).copy(alpha = 0.45f)
                    }
                    SettingsItemCard(
                        onClick = {},
                        color = cardColor
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(AppDefaults.ContentPadding),
                            horizontalArrangement = Arrangement.spacedBy(AppDefaults.ItemSpacing),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .alpha(rowAlpha),
                                horizontalArrangement = Arrangement.spacedBy(AppDefaults.ItemSpacing),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val src = item.providerSource
                                when {
                                    src != null -> SourceAvatar(source = src, size = AppDefaults.IconSize)
                                    item.isManual -> Icon(
                                        imageVector = Icons.Outlined.Link,
                                        contentDescription = null,
                                        tint = if (item.isCurrent) scheme.primary else scheme.onSurfaceVariant,
                                        modifier = Modifier.size(AppDefaults.IconSize)
                                    )
                                    item.isLocked -> Icon(
                                        imageVector = Icons.Outlined.Lock,
                                        contentDescription = null,
                                        tint = if (item.isCurrent) scheme.primary else scheme.onSurfaceVariant,
                                        modifier = Modifier.size(AppDefaults.IconSize)
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = item.label,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = scheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (subtitleText != null) {
                                        Text(
                                            text = subtitleText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = scheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (item.isCurrent) {
                                Icon(
                                    imageVector = Icons.Outlined.DragHandle,
                                    contentDescription = stringResource(R.string.hold_and_drag_to_reorder, item.label),
                                    tint = if (isDragging || !anyDragging) scheme.primary else scheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .then(dragHandleModifier)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(footerHeightDp))
            }
        },
        stackButtons = true,
        confirmButton = {},
        bottomBar = {
            BottomCloseBar(
                onClose = onDismiss,
                hazeState = headerHaze,
                showBackground = true,
                onHeightChanged = { footerHeightDp = it },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    )
}

@Composable
private fun PinnedSourceEditorFields(
    appName: String,
    onAppNameChange: (String) -> Unit,
    appNamePlaceholder: String?,
    packageName: String,
    onPackageNameChange: (String) -> Unit,
    packageEditable: Boolean,
    downloadUrl: String?,
    onDownloadUrlChange: (String) -> Unit,
    isDuplicateUrl: Boolean,
    lockedSource: DownloadSource?,
    lockedSourceLabel: String?,
    positionText: String,
    onOpenPositionPicker: () -> Unit,
    leftInputStyle: androidx.compose.ui.text.TextStyle
) {
    val scheme = MaterialTheme.colorScheme
    CompositionLocalProvider(LocalTextStyle provides leftInputStyle) {
        val inputShape = RoundedCornerShape(16.dp)
        val inputColors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = scheme.surfaceColorAtElevation(2.dp),
            unfocusedContainerColor = scheme.surfaceColorAtElevation(2.dp),
            disabledContainerColor = scheme.surfaceColorAtElevation(1.dp).copy(alpha = 0.6f),
            disabledTextColor = scheme.onSurface.copy(alpha = 0.45f),
            disabledBorderColor = scheme.outlineVariant.copy(alpha = 0.45f),
            disabledLabelColor = scheme.onSurfaceVariant.copy(alpha = 0.5f),
            errorContainerColor = scheme.surfaceColorAtElevation(2.dp),
            focusedBorderColor = scheme.primary,
            unfocusedBorderColor = scheme.outlineVariant
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = appName,
                onValueChange = onAppNameChange,
                label = { Text(stringResource(R.string.app_name_optional)) },
                placeholder = appNamePlaceholder?.let { { Text(it) } },
                textStyle = leftInputStyle,
                shape = inputShape,
                colors = inputColors,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = packageName,
                onValueChange = onPackageNameChange,
                enabled = packageEditable,
                label = { Text(stringResource(R.string.package_name_required)) },
                placeholder = { Text("com.example.app") },
                textStyle = leftInputStyle,
                shape = inputShape,
                colors = inputColors,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (downloadUrl != null) {
                OutlinedTextField(
                    value = downloadUrl,
                    onValueChange = onDownloadUrlChange,
                    label = { Text(stringResource(R.string.direct_download_link)) },
                    placeholder = { Text("https://...") },
                    isError = isDuplicateUrl,
                    supportingText = if (isDuplicateUrl) {
                        { Text(stringResource(R.string.duplicate_manual_link_error)) }
                    } else null,
                    textStyle = leftInputStyle,
                    shape = inputShape,
                    colors = inputColors,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (lockedSourceLabel != null) {
                SettingsGroup {
                    SettingsItem(
                        modifier = Modifier.alpha(0.5f),
                        leadingContent = {
                            if (lockedSource != null) {
                                SourceAvatar(source = lockedSource, size = AppDefaults.IconSize)
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Lock,
                                    contentDescription = null,
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(AppDefaults.IconSize)
                                )
                            }
                        },
                        title = lockedSourceLabel,
                        subtitle = null,
                        onClick = {},
                        trailingContent = {}
                    )
                }
            }
            SettingsGroup {
                SettingsItem(
                    icon = Icons.Outlined.SwapVert,
                    title = stringResource(R.string.place_in_source_order),
                    onClick = onOpenPositionPicker,
                    trailingContent = {
                        SettingsValueText(positionText)
                    }
                )
            }
        }
    }
}

private fun buildCombinedOrderItems(
    allManualsForPkg: List<ManualSourceEntry>,
    lockedForPkg: LockedSourceEntry?,
    enabledSourceNames: List<String>,
    currentManualId: String?,
    currentLockedId: String?,
    newManualPlaceholder: Pair<OrderPreviewItem, Int>?
): List<OrderPreviewItem> {
    val lockedLabel = lockedForPkg?.resolveDownloadSource()?.label
    val remaining = if (lockedLabel != null) {
        enabledSourceNames.filterNot { it == lockedLabel }
    } else {
        enabledSourceNames
    }
    val list = remaining.map { name ->
        OrderPreviewItem(
            id = "provider:$name",
            label = name,
            providerSource = DownloadSource.entries.firstOrNull { it.label == name }
        )
    }.toMutableList()
    val pinned = buildList {
        if (lockedForPkg != null && lockedLabel != null && lockedLabel in enabledSourceNames) {
            add(
                lockedForPkg.positionIndex to OrderPreviewItem(
                    id = "locked:${lockedForPkg.id}",
                    label = lockedLabel,
                    isCurrent = currentLockedId != null && lockedForPkg.id == currentLockedId,
                    isLocked = true,
                    lockedId = lockedForPkg.id,
                    providerSource = lockedForPkg.resolveDownloadSource()
                )
            )
        }
        val uniqueNames = PinnedSourcesStore.uniqueDisplayNames(allManualsForPkg)
        allManualsForPkg.forEach { m ->
            val name = uniqueNames[m.id] ?: m.appName.ifBlank { m.packageName }
            add(
                m.positionIndex to OrderPreviewItem(
                    id = "manual:${m.id}",
                    label = name,
                    isCurrent = currentManualId != null && m.id == currentManualId,
                    isManual = true,
                    enabled = m.enabled,
                    manualId = m.id
                )
            )
        }
        if (newManualPlaceholder != null) {
            val ph = newManualPlaceholder.first
            val takenLabels = uniqueNames.values.mapTo(mutableSetOf()) { it.lowercase() }
            val base = ph.label.trim().ifBlank { allManualsForPkg.firstOrNull()?.packageName.orEmpty() }
            var dedupedLabel = base
            if (dedupedLabel.lowercase() in takenLabels) {
                var suffix = 1
                while ("$base ($suffix)".lowercase() in takenLabels) {
                    suffix++
                }
                dedupedLabel = "$base ($suffix)"
            }
            add(newManualPlaceholder.second to ph.copy(label = dedupedLabel))
        }
    }.sortedBy { it.first }
    for ((_, pair) in pinned.withIndex()) {
        val idx = pair.first.coerceIn(0, list.size)
        list.add(idx, pair.second)
    }
    return list
}

@Composable
private fun placeLabel(positionIndex: Int, totalSlots: Int): String = when {
    positionIndex <= 0 -> stringResource(R.string.place_first)
    positionIndex >= totalSlots -> stringResource(R.string.place_last, totalSlots + 1)
    else -> stringResource(R.string.place_nth, positionIndex + 1)
}

private fun groupedCardShape(index: Int, totalCount: Int): RoundedCornerShape {
    val outer = 22.dp
    val inner = 10.dp
    val isFirst = index == 0
    val isLast = index == totalCount - 1
    return RoundedCornerShape(
        topStart = if (isFirst) outer else inner,
        topEnd = if (isFirst) outer else inner,
        bottomStart = if (isLast) outer else inner,
        bottomEnd = if (isLast) outer else inner
    )
}
