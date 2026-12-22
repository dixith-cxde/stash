package app.stash.bookmarks.ui.kit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.theme.StashLayout
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class StashSnackAction(
    val label: String,
    val onClick: () -> Unit,
)

data class StashSnackMessage(
    val id: Long,
    override val message: String,
    val action: StashSnackAction? = null,
) : SnackbarVisuals {
    override val actionLabel: String? get() = action?.label
    override val withDismissAction: Boolean get() = false
    override val duration: SnackbarDuration
        get() = if (action != null) SnackbarDuration.Indefinite else SnackbarDuration.Short
}

/**
 * Global snackbar controller matching RN's queue-of-one semantics: posting a new message replaces
 * the active one. Snackbars with an action (Undo) stay visible for 7s; plain messages stay 4s.
 */
object StashSnackbarController {
    private var nextId = 1L
    private val _current = MutableStateFlow<StashSnackMessage?>(null)
    val current: StateFlow<StashSnackMessage?> = _current.asStateFlow()

    fun show(message: String, action: StashSnackAction? = null) {
        _current.value = StashSnackMessage(id = nextId++, message = message, action = action)
    }

    fun hide() {
        _current.value = null
    }
}

fun showSnackbar(message: String, action: StashSnackAction? = null) {
    StashSnackbarController.show(message, action)
}

/**
 * Mount once at the root above the floating nav bar. Wraps native `SnackbarHost` styled to match
 * Stash (`inverseSurface` pill, 16.dp corners, 52.dp min height, `inversePrimary` action).
 */
@Composable
fun StashSnackbarHost(
    modifier: Modifier = Modifier,
) {
    val colors = StashTheme.colors
    val current by StashSnackbarController.current.collectAsState()
    val hostState = remember { SnackbarHostState() }

    LaunchedEffect(current?.id) {
        val msg = current ?: run {
            hostState.currentSnackbarData?.dismiss()
            return@LaunchedEffect
        }
        hostState.currentSnackbarData?.dismiss()
        val timeoutJob = launch {
            delay(if (msg.action != null) 7_000L else 4_000L)
            hostState.currentSnackbarData?.dismiss()
            StashSnackbarController.hide()
        }
        val result = hostState.showSnackbar(msg)
        timeoutJob.cancel()
        if (result == SnackbarResult.ActionPerformed) {
            msg.action?.onClick?.invoke()
        }
        if (StashSnackbarController.current.value?.id == msg.id) {
            StashSnackbarController.hide()
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(
                start = StashLayout.gutter,
                end = StashLayout.gutter,
                bottom = StashLayout.navBarBottom + StashLayout.navBarHeight + 12.dp,
            ),
    ) {
        SnackbarHost(hostState = hostState) { data ->
            val visuals = data.visuals as? StashSnackMessage
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp),
                shape = RoundedCornerShape(16.dp),
                color = colors.inverseSurface,
                contentColor = colors.inverseOnSurface,
                shadowElevation = 3.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StashText(
                        text = data.visuals.message,
                        variant = StashTypeVariant.BodyMedium,
                        color = colors.inverseOnSurface,
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 12.dp),
                    )
                    val actionLabel = data.visuals.actionLabel
                    if (actionLabel != null) {
                        PressableSurface(
                            corner = 20.dp,
                            onPress = {
                                visuals?.action?.onClick?.invoke()
                                data.performAction()
                            },
                            modifier = Modifier
                                .height(40.dp)
                                .padding(horizontal = 4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .height(40.dp)
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                StashText(
                                    text = actionLabel,
                                    variant = StashTypeVariant.LabelLargeEmphasized,
                                    color = colors.inversePrimary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
