package dev.rushi.apkdownloadhelper.ui.shared.dialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.rushi.apkdownloadhelper.ui.shared.button.BottomCloseBar
import dev.rushi.apkdownloadhelper.ui.theme.AppDefaults
import dev.rushi.apkdownloadhelper.ui.theme.hazeSourceIfEnabled

/** Full-screen popup: centered title, scrolling content, pinned Close bar at the bottom. */
@Composable
internal fun FullScreenPopup(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    var footerHeight by remember { mutableStateOf(AppDialogDefaults.BottomBarHeight) }
    val haze = remember { HazeState() }
    val scroll = rememberScrollState()

    val closeBar: @Composable BoxScope.() -> Unit = {
        BottomCloseBar(
            onClose = onDismiss,
            hazeState = haze,
            showBackground = true,
            onHeightChanged = { footerHeight = it },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    DialogWindow(onDismissRequest = onDismiss, bottomBar = closeBar) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .hazeSourceIfEnabled(haze)
                .verticalScroll(scroll)
                .padding(horizontal = AppDefaults.ContentPadding)
                .padding(top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.fillMaxWidth()
            )
            content()
            // Lets the last card scroll clear of the Close bar
            Spacer(Modifier.height(footerHeight + 16.dp))
        }
    }
}