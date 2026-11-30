package dev.rushi.apkdownloadhelper.ui.shared.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf

@Stable
internal class SettingsSearch(private val query: () -> String) {
    private val matchedRows = mutableStateMapOf<Any, Boolean>()

    val isActive: Boolean get() = query().isNotBlank()

    /** Composed settings rows that match the current query, each counted once. */
    val shown: Int get() = matchedRows.values.count { it }

    fun matches(texts: List<String?>): Boolean {
        val q = query().trim()
        return q.isEmpty() || texts.any { it != null && it.contains(q, ignoreCase = true) }
    }

    /** Called from an effect, never during composition. */
    fun registerRow(key: Any, matched: Boolean) {
        if (query().isNotBlank()) {
            matchedRows[key] = matched
        } else {
            matchedRows.remove(key)
        }
    }

    fun unregisterRow(key: Any) {
        matchedRows.remove(key)
    }
}

@Stable
internal class SectionMatchCounter {
    private val matchedRows = mutableStateMapOf<Any, Boolean>()

    /** Rows matching the current query below this section, including nested sections. */
    val count: Int get() = matchedRows.values.count { it }

    fun registerRow(key: Any, matched: Boolean) {
        matchedRows[key] = matched
    }

    fun unregisterRow(key: Any) {
        matchedRows.remove(key)
    }
}

internal val LocalSettingsSearch = staticCompositionLocalOf<SettingsSearch?> { null }

/** Every enclosing section, so a nested match also counts toward each parent. */
internal val LocalSectionMatchCounters =
    compositionLocalOf<List<SectionMatchCounter>> { emptyList() }

@Composable
internal fun SearchableSetting(
    texts: List<String?>,
    content: @Composable () -> Unit
) {
    val search = LocalSettingsSearch.current
    val matched = search?.matches(texts) ?: true
    if (search == null) {
        content()
        return
    }

    val rowKey = remember { Any() }
    val counters = LocalSectionMatchCounters.current
    // Register in an effect so visibility/header counts never mutate during composition.
    DisposableEffect(search, rowKey, matched, counters) {
        search.registerRow(rowKey, matched)
        counters.forEach { it.registerRow(rowKey, matched) }
        onDispose {
            search.unregisterRow(rowKey)
            counters.forEach { it.unregisterRow(rowKey) }
        }
    }
    AnimatedVisibility(
        visible = matched,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        content()
    }
}
