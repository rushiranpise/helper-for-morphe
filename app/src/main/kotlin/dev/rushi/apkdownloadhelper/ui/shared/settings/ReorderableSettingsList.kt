package dev.rushi.apkdownloadhelper.ui.shared.settings

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/**
 * Touch-and-hold duration (in milliseconds) before drag-to-reorder starts.
 * Shared by both "Providers & priority" and "Place in source order".
 */
internal const val REORDER_HOLD_DURATION_MS: Long = 180L

internal suspend fun PointerInputScope.detectDragAfterHold(
    holdDurationMs: Long,
    onDragStart: () -> Unit,
    onDrag: (change: PointerInputChange, dragAmount: Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        // Returns non-null if pointer lifted/cancelled before holdDurationMs elapsed.
        val upBeforeTimeout = withTimeoutOrNull(holdDurationMs) {
            waitForUpOrCancellation()
        }
        if (upBeforeTimeout != null) return@awaitEachGesture

        onDragStart()
        val completed = drag(down.id) { change ->
            onDrag(change, change.positionChange())
        }
        if (completed) {
            onDragEnd()
        } else {
            onDragCancel()
        }
    }
}

/**
 * Shared reorderable SettingsGroup used by both "Providers & priority"
 * and "Place in source order".
 */
@Composable
internal fun <T : Any> ReorderableSettingsGroup(
    items: List<T>,
    keyOf: (T) -> Any,
    onMove: (fromIndex: Int, toIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
    parentScrollState: ScrollState? = null,
    holdDurationMs: Long = REORDER_HOLD_DURATION_MS,
    footerContent: (@Composable () -> Unit)? = null,
    itemContent: @Composable (
        index: Int,
        item: T,
        isDragging: Boolean,
        anyDragging: Boolean,
        dragHandleModifier: Modifier
    ) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val latestItems by rememberUpdatedState(items)
    val latestOnMove by rememberUpdatedState(onMove)

    var draggingKey by remember { mutableStateOf<Any?>(null) }
    var settlingKey by remember { mutableStateOf<Any?>(null) }
    val settleOffsetY = remember { Animatable(0f) }
    var startIndex by remember { mutableIntStateOf(-1) }
    var targetIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var fingerRootY by remember { mutableFloatStateOf(0f) }
    val rowHeights = remember { mutableStateMapOf<Any, Int>() }

    fun updateTargetIndex() {
        val current = latestItems
        if (startIndex !in current.indices || current.isEmpty()) return
        var accumulated = 0f
        var newTarget = startIndex

        if (dragOffsetY > 0f) {
            for (i in (startIndex + 1)..current.lastIndex) {
                val h = (rowHeights[keyOf(current[i])] ?: 180).toFloat()
                if (dragOffsetY > accumulated + h * 0.5f) {
                    accumulated += h
                    newTarget = i
                } else break
            }
        } else if (dragOffsetY < 0f) {
            for (i in (startIndex - 1) downTo 0) {
                val h = (rowHeights[keyOf(current[i])] ?: 180).toFloat()
                if (-dragOffsetY > accumulated + h * 0.5f) {
                    accumulated += h
                    newTarget = i
                } else break
            }
        }

        if (newTarget != targetIndex) {
            targetIndex = newTarget
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    // Auto-scroll loop when dragging near top/bottom edges
    LaunchedEffect(draggingKey, parentScrollState) {
        val activeKey = draggingKey ?: return@LaunchedEffect
        val scroll = parentScrollState ?: return@LaunchedEffect
        val screenHeight = view.height.toFloat().coerceAtLeast(1f)
        val topThreshold = screenHeight * 0.22f
        val bottomThreshold = screenHeight * 0.82f

        while (draggingKey == activeKey) {
            delay(16.milliseconds)
            val y = fingerRootY
            val delta = when {
                y < topThreshold && scroll.canScrollBackward -> {
                    val ratio = ((topThreshold - y) / topThreshold).coerceIn(0.25f, 1.2f)
                    -20f * ratio
                }
                y > bottomThreshold && scroll.canScrollForward -> {
                    val ratio = ((y - bottomThreshold) / (screenHeight - bottomThreshold)).coerceIn(0.25f, 1.2f)
                    20f * ratio
                }
                else -> 0f
            }

            if (delta != 0f && startIndex in latestItems.indices) {
                val consumed = scroll.scrollBy(delta)
                if (consumed != 0f) {
                    val current = latestItems
                    val maxUp = -current.take(startIndex).sumOf { rowHeights[keyOf(it)] ?: 180 }.toFloat()
                    val maxDown = current.drop(startIndex + 1).sumOf { rowHeights[keyOf(it)] ?: 180 }.toFloat()
                    dragOffsetY = (dragOffsetY + consumed).coerceIn(maxUp, maxDown)
                    updateTargetIndex()
                }
            }
        }
    }

    SettingsGroup(modifier = modifier) {
        val draggedHeight = if (startIndex in items.indices) {
            (rowHeights[keyOf(items[startIndex])] ?: 180).toFloat()
        } else 0f

        items.forEachIndexed { index, item ->
            val itemKey = keyOf(item)
            key(itemKey) {
                val isDragging = draggingKey == itemKey
                val isSettling = settlingKey == itemKey
                val isAnyDragging = draggingKey != null
                val targetShiftY = when {
                    !isAnyDragging || isDragging || startIndex !in items.indices || targetIndex !in items.indices -> 0f
                    startIndex < targetIndex && index in (startIndex + 1)..targetIndex -> -draggedHeight
                    startIndex > targetIndex && index in targetIndex until startIndex -> draggedHeight
                    else -> 0f
                }
                val animatedShiftY by animateFloatAsState(
                    targetValue = targetShiftY,
                    animationSpec = if (isAnyDragging) {
                        tween(durationMillis = 260, easing = FastOutSlowInEasing)
                    } else {
                        snap()
                    },
                    label = "neighbor_shift"
                )
                val scale by animateFloatAsState(
                    targetValue = if (isDragging) 1.03f else 1f,
                    animationSpec = if (isDragging || isSettling) {
                        tween(durationMillis = 260, easing = FastOutSlowInEasing)
                    } else {
                        snap()
                    },
                    label = "drag_scale"
                )
                val elevation by animateDpAsState(
                    targetValue = if (isDragging) 10.dp else 0.dp,
                    animationSpec = if (isDragging || isSettling) {
                        tween(durationMillis = 260, easing = FastOutSlowInEasing)
                    } else {
                        snap()
                    },
                    label = "drag_elevation"
                )
                val rowFill = if (isDragging || isSettling) {
                    MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp)
                } else {
                    Color.Transparent
                }

                var handleRootY by remember { mutableFloatStateOf(0f) }
                val handleModifier = Modifier
                    .onGloballyPositioned { coords ->
                        handleRootY = coords.positionInRoot().y + coords.size.height / 2f
                    }
                    .pointerInput(itemKey, holdDurationMs) {
                        detectDragAfterHold(
                            holdDurationMs = holdDurationMs,
                            onDragStart = {
                                val idx = latestItems.indexOfFirst { keyOf(it) == itemKey }
                                if (idx != -1) {
                                    settlingKey = null
                                    draggingKey = itemKey
                                    startIndex = idx
                                    targetIndex = idx
                                    dragOffsetY = 0f
                                    fingerRootY = handleRootY
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val current = latestItems
                                if (startIndex in current.indices) {
                                    fingerRootY += dragAmount.y
                                    val maxUp = -current.take(startIndex).sumOf { rowHeights[keyOf(it)] ?: 180 }.toFloat()
                                    val maxDown = current.drop(startIndex + 1).sumOf { rowHeights[keyOf(it)] ?: 180 }.toFloat()
                                    dragOffsetY = (dragOffsetY + dragAmount.y).coerceIn(maxUp, maxDown)
                                    updateTargetIndex()
                                }
                            },
                            onDragEnd = {
                                val current = latestItems
                                val from = startIndex
                                val to = targetIndex
                                val droppedOffset = dragOffsetY
                                val deltaToTarget = if (from in current.indices && to in current.indices) {
                                    when {
                                        to > from -> current.subList(from + 1, to + 1).sumOf { rowHeights[keyOf(it)] ?: 180 }.toFloat()
                                        to < from -> -current.subList(to, from).sumOf { rowHeights[keyOf(it)] ?: 180 }.toFloat()
                                        else -> 0f
                                    }
                                } else {
                                    0f
                                }
                                val remainingOffset = droppedOffset - deltaToTarget

                                if (from in current.indices && to in current.indices && from != to) {
                                    latestOnMove(from, to)
                                }
                                draggingKey = null
                                startIndex = -1
                                targetIndex = -1
                                dragOffsetY = 0f

                                settlingKey = itemKey
                                scope.launch {
                                    settleOffsetY.snapTo(remainingOffset)
                                    settleOffsetY.animateTo(
                                        targetValue = 0f,
                                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                                    )
                                    if (settlingKey == itemKey) {
                                        settlingKey = null
                                    }
                                }
                            },
                            onDragCancel = {
                                val droppedOffset = dragOffsetY
                                draggingKey = null
                                startIndex = -1
                                targetIndex = -1
                                dragOffsetY = 0f
                                settlingKey = itemKey
                                scope.launch {
                                    settleOffsetY.snapTo(droppedOffset)
                                    settleOffsetY.animateTo(
                                        targetValue = 0f,
                                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                                    )
                                    if (settlingKey == itemKey) {
                                        settlingKey = null
                                    }
                                }
                            }
                        )
                    }

                Box(
                    modifier = Modifier
                        .zIndex(if (isDragging) 10f else if (isSettling) 5f else 0f)
                        .onSizeChanged { rowHeights[itemKey] = it.height }
                        .graphicsLayer {
                            translationY = when {
                                isDragging -> dragOffsetY
                                isSettling -> settleOffsetY.value
                                !isAnyDragging -> 0f
                                else -> animatedShiftY
                            }
                            scaleX = if (isDragging || isSettling) scale else 1f
                            scaleY = if (isDragging || isSettling) scale else 1f
                            shadowElevation = if (isDragging || isSettling) elevation.toPx() else 0f
                            shape = RoundedCornerShape(16.dp)
                            clip = isDragging || isSettling
                        }
                        .background(
                            color = rowFill,
                            shape = RoundedCornerShape(16.dp)
                        )
                ) {
                    itemContent(index, item, isDragging, isAnyDragging, handleModifier)
                }
            }
        }
        footerContent?.invoke()
    }
}
