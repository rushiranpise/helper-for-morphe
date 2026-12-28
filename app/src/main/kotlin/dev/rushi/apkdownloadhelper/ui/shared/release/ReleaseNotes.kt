package dev.rushi.apkdownloadhelper.ui.shared.release

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.ui.theme.AppDefaults

/**
 * Release notes as the manager lays them out: a node on a thin rail, the release version, then
 * each group of changes in its own card with a matching icon. Markdown headings, bullets, bold
 * text, inline code and links are understood rather than shown as punctuation.
 */
@Composable
internal fun ReleaseNotes(
    version: String,
    notes: String,
    prerelease: Boolean
) {
    val defaultGroupTitle = stringResource(R.string.release_notes_changes_default)
    val groups = remember(notes, defaultGroupTitle) { parseReleaseNotes(notes, defaultGroupTitle) }
    val colors = MaterialTheme.colorScheme
    val railColor = colors.outlineVariant.copy(alpha = 0.55f)
    val nodeColor = colors.primary

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(AppDefaults.ContentPadding)
    ) {
        Box(
            modifier = Modifier
                .width(28.dp)
                .fillMaxHeight()
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val x = 11.dp.toPx()
                drawLine(
                    color = railColor,
                    start = Offset(x, 4.dp.toPx()),
                    end = Offset(x, size.height),
                    strokeWidth = 2.dp.toPx()
                )
                drawCircle(
                    color = nodeColor.copy(alpha = 0.18f),
                    radius = 10.dp.toPx(),
                    center = Offset(x, 16.dp.toPx())
                )
                drawCircle(
                    color = nodeColor,
                    radius = 5.dp.toPx(),
                    center = Offset(x, 16.dp.toPx())
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 15.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.version_tag, version),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val badgeColor = if (prerelease) {
                    colors.tertiaryContainer
                } else {
                    colors.primaryContainer
                }
                val badgeContent = if (prerelease) {
                    colors.onTertiaryContainer
                } else {
                    colors.onPrimaryContainer
                }
                Surface(
                    shape = AppDefaults.PillShape,
                    color = badgeColor,
                    contentColor = badgeContent
                ) {
                    Text(
                        text = stringResource(if (prerelease) R.string.pre_release_badge else R.string.stable_badge),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Text(
                text = stringResource(R.string.release_notes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (groups.isEmpty()) {
                Text(
                    text = stringResource(R.string.release_notes_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                groups.forEach { group ->
                    ReleaseNoteGroup(group)
                }
            }
        }
    }
}

@Composable
private fun ReleaseNoteGroup(group: NoteGroup) {
    val colors = MaterialTheme.colorScheme
    val icon = group.title.changelogIcon()

    // Header sits on its own slightly brighter block; the entry list below
    // uses a distinct, slightly darker block — no outer border on the card at
    // all, and no divider between the header and the first entry. Only the
    // entries themselves are separated from one another by a thin partition.
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceColorAtElevation(1.dp)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surfaceColorAtElevation(4.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier.size(28.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = colors.primary.copy(alpha = 0.14f),
                    contentColor = colors.primary
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Text(
                    text = group.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
            }

            group.entries.forEachIndexed { index, entry ->
                if (index > 0) {
                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.3f))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 7.dp)
                            .size(5.dp)
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(color = colors.primary.copy(alpha = 0.75f))
                        }
                    }
                    Text(
                        text = inlineNote(entry),
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                        color = colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** Builds one note's bold, inline-code and link spans, leaving the rest as written. */
@Composable
private fun inlineNote(text: String): AnnotatedString {
    val colors = MaterialTheme.colorScheme
    return remember(text, colors.primary, colors.surfaceVariant) {
        buildAnnotatedString {
            var index = 0
            while (index < text.length) {
                when {
                    text.startsWith("**", index) -> {
                        val end = text.indexOf("**", index + 2)
                        if (end < 0) {
                            append(text.substring(index))
                            index = text.length
                        } else {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                                append(text.substring(index + 2, end))
                            }
                            index = end + 2
                        }
                    }

                    text[index] == '`' -> {
                        val end = text.indexOf('`', index + 1)
                        if (end < 0) {
                            append(text[index])
                            index++
                        } else {
                            withStyle(
                                SpanStyle(
                                    fontFamily = FontFamily.Monospace,
                                    background = colors.surfaceVariant,
                                    fontSize = 13.sp
                                )
                            ) {
                                append(" ${text.substring(index + 1, end)} ")
                            }
                            index = end + 1
                        }
                    }

                    text.startsWith("[", index) -> {
                        val close = text.indexOf(']', index + 1)
                        val openUrl = if (close >= 0) text.indexOf('(', close + 1) else -1
                        val end = if (openUrl >= 0) text.indexOf(')', openUrl + 1) else -1
                        if (close < 0 || openUrl != close + 1 || end < 0) {
                            append(text[index])
                            index++
                        } else {
                            val url = text.substring(openUrl + 1, end)
                            withLink(
                                LinkAnnotation.Url(
                                    url = url,
                                    styles = TextLinkStyles(
                                        style = SpanStyle(
                                            color = colors.primary,
                                            textDecoration = TextDecoration.Underline
                                        )
                                    )
                                )
                            ) {
                                append(text.substring(index + 1, close))
                            }
                            index = end + 1
                        }
                    }

                    else -> {
                        append(text[index])
                        index++
                    }
                }
            }
        }
    }
}
