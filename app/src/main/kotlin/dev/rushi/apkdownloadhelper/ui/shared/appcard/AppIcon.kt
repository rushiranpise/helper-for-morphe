package dev.rushi.apkdownloadhelper.ui.shared.appcard

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawOutline
import android.graphics.Matrix
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import dev.rushi.apkdownloadhelper.ui.theme.AppDefaults
import dev.rushi.apkdownloadhelper.ui.theme.LocalMonochromeTheme
import dev.rushi.apkdownloadhelper.ui.theme.MonochromeThemeDefaults
import dev.rushi.apkdownloadhelper.ui.theme.SemanticTone
import dev.rushi.apkdownloadhelper.updater.ArchiveApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
private fun FindAppIconPlaceholder(
    gradient: List<Color>,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp)
) {
    val scheme = MaterialTheme.colorScheme
    val monochrome = LocalMonochromeTheme.current
    val base = if (monochrome) scheme.surfaceContainerHighest else gradient.getOrElse(0) { scheme.primary }
    val mid = if (monochrome) scheme.surfaceContainerHighest else gradient.getOrElse(1) { base }
    val end = if (monochrome) scheme.surfaceContainerHigh else gradient.lastOrNull() ?: base
    val highlight = if (monochrome) scheme.onSurface.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.50f)
    val borderHighlight = if (monochrome) scheme.outline.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.55f)

    Box(
        modifier = modifier.drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val glass = Brush.linearGradient(
                colors = listOf(
                    highlight,
                    base.copy(alpha = 0.22f),
                    end.copy(alpha = 0.20f)
                ),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height)
            )
            val border = Brush.linearGradient(
                colors = listOf(
                    borderHighlight,
                    mid.copy(alpha = 0.30f),
                    borderHighlight
                ),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height)
            )
            onDrawBehind {
                drawOutline(outline = outline, brush = glass)
                drawOutline(
                    outline = outline,
                    brush = border,
                    style = Stroke(1.dp.toPx())
                )
            }
        }
    )
}

@Composable
internal fun rememberDeviceIconShape(fallbackCornerRadius: Dp = 16.dp): Shape =
    remember(fallbackCornerRadius) {
        runCatching {
            val maskPath = AdaptiveIconDrawable(null, null).iconMask
            val bounds = android.graphics.RectF()
            maskPath.computeBounds(bounds, true)
            if (bounds.width() > 0f && bounds.height() > 0f) {
                object : Shape {
                    override fun createOutline(
                        size: Size,
                        layoutDirection: LayoutDirection,
                        density: Density
                    ): Outline {
                        val matrix = Matrix().apply {
                            setTranslate(-bounds.left, -bounds.top)
                            postScale(size.width / bounds.width(), size.height / bounds.height())
                        }
                        val scaled = android.graphics.Path(maskPath).apply { transform(matrix) }
                        return Outline.Generic(scaled.asComposePath())
                    }
                }
            } else {
                RoundedCornerShape(fallbackCornerRadius)
            }
        }.getOrDefault(RoundedCornerShape(fallbackCornerRadius))
    }

@Composable
internal fun FindAppIcon(
    app: ArchiveApp,
    gradient: List<Color>,
    installed: Boolean,
    size: Dp = 56.dp,
    cornerRadius: Dp = 16.dp
) {
    val iconShape = rememberDeviceIconShape(cornerRadius)
    val initial = app.name.firstOrNull()?.uppercaseChar() ?: '?'
    if (installed) {
        val icon = rememberInstalledAppIcon(app.packageName)
        if (icon != null) {
            Image(
                bitmap = icon,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(size)
                    .clip(iconShape)
            )
        } else {
            AsyncAvatar(
                url = null,
                fallbackText = initial.toString(),
                size = size,
                cornerRadius = cornerRadius,
                useDeviceIconShape = true
            )
        }
        return
    }
    val archiveIconUrl = app.iconUrl?.takeIf { it.isNotBlank() }
    AsyncAvatar(
        url = archiveIconUrl ?: publicMetadataIconUrl(app.packageName),
        fallbackText = initial.toString(),
        size = size,
        cornerRadius = cornerRadius,
        fallbackGradient = gradient.takeIf { archiveIconUrl == null },
        useDeviceIconShape = true
    )
}

@Composable
internal fun AsyncAvatar(
    url: String?,
    fallbackText: String,
    size: Dp = 20.dp,
    cornerRadius: Dp = 6.dp,
    fallbackGradient: List<Color>? = null,
    useDeviceIconShape: Boolean = false
) {
    val iconShape: Shape = if (useDeviceIconShape) {
        rememberDeviceIconShape(cornerRadius)
    } else {
        RoundedCornerShape(cornerRadius)
    }
    val context = LocalContext.current
    var bitmap by remember(url) { mutableStateOf(url?.let(archiveIconCache::get)) }
    LaunchedEffect(url) {
        val iconUrl = url
        if (iconUrl == null) {
            bitmap = null
            return@LaunchedEffect
        }
        archiveIconCache.get(iconUrl)?.let {
            bitmap = it
            return@LaunchedEffect
        }
        val cached = loadArchiveIconFromDisk(context, iconUrl)
        if (cached != null) {
            bitmap = cached.bitmap
            if (!cached.isStale) return@LaunchedEffect
        }
        delay(120)
        loadArchiveIcon(context, iconUrl, forceNetwork = true)?.let {
            bitmap = it
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap!!,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(iconShape)
        )
    } else if (fallbackGradient != null) {
        FindAppIconPlaceholder(
            gradient = fallbackGradient,
            shape = iconShape,
            modifier = Modifier.size(size)
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(iconShape)
                .background(SemanticTone.Primary.container),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = fallbackText,
                color = SemanticTone.Primary.content,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
internal fun AppAvatar(packageName: String, initial: Char) {
    val context = LocalContext.current
    // Fetch the installed app's real icon; when the app isn't installed ask the
    // Play metadata service for its store icon; the Android default app icon is
    // the fallback for packages without a listing, and the letter tile the last.
    var iconBitmap by remember(packageName) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(packageName) {
        iconBitmap = withContext(Dispatchers.IO) {
            val installed = runCatching {
                context.packageManager.getApplicationIcon(packageName)
            }.getOrNull()?.let { drawable ->
                runCatching {
                    drawable.toBitmap(width = 176, height = 176).asImageBitmap()
                }.getOrNull()
            }
            if (installed != null) return@withContext installed

            loadArchiveIcon(context, publicMetadataIconUrl(packageName)) ?: runCatching {
                context.packageManager.getDefaultActivityIcon()
                    .toBitmap(width = 176, height = 176)
                    .asImageBitmap()
            }.getOrNull()
        }
    }

    val iconShape = rememberDeviceIconShape(AppDefaults.CompactCornerRadius)
    if (iconBitmap != null) {
        Image(
            bitmap = iconBitmap!!,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(44.dp)
                .clip(iconShape)
        )
    } else {
        val colors = listOf(
            Color(0xFF1A73E8),
            Color(0xFF4C8DFF),
            Color(0xFFFBBC04),
            Color(0xFFEA4335),
            Color(0xFF4285F4),
            Color(0xFFF25C1B)
        )
        val color = colors[initial.code % colors.size]
        // Monochrome mode drops the per-app hue and takes the neutral accent, so
        // a list of these tiles does not read as the only colour left on screen.
        val tile = MonochromeThemeDefaults.accentColor(color)
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(iconShape)
                .background(tile.copy(alpha = 0.85f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initial.toString(),
                color = MonochromeThemeDefaults.iconTint(Color.White),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
