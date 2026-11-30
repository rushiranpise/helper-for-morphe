package dev.rushi.apkdownloadhelper.ui.shared.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.*

@Stable
internal class SettingsSearch(private val query: () -> String) {
    val isActive: Boolean get() = query().isNotBlank()
    var shown by mutableIntStateOf(0)
        private set

    fun resetCount() {
        shown = 0
    }

    @Composable
    fun matches(texts: List<String?>): Boolean {
        val q = query().trim()
        val matched = q.isEmpty() || texts.any { it != null && it.contains(q, ignoreCase = true) }
        if (q.isNotEmpty() && matched) {
            shown++
            LocalSectionMatchCounter.current?.increment()
        }
        return matched
    }
}

internal class SectionMatchCounter {
    var count by mutableIntStateOf(0)
        private set

    fun reset() {
        count = 0
    }

    fun increment() {
        count++
    }
}

internal val LocalSettingsSearch = staticCompositionLocalOf<SettingsSearch?> { null }
internal val LocalSectionMatchCounter = compositionLocalOf<SectionMatchCounter?> { null }

@Composable
internal fun SearchableSetting(
    texts: List<String?>,
    content: @Composable () -> Unit
) {
    val search = LocalSettingsSearch.current
    val matches = search?.matches(texts) ?: true
    if (search == null) {
        content()
    } else {
        AnimatedVisibility(
            visible = matches,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            content()
        }
    }
}