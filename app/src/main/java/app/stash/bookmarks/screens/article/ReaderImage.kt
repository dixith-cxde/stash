package app.stash.bookmarks.screens.article

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.stash.bookmarks.domain.reader.displayRatio
import app.stash.bookmarks.domain.reader.isTinyImage
import app.stash.bookmarks.ui.kit.PressableSurface
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.ZoomableImage
import app.stash.bookmarks.ui.motion.LayoutMotion
import app.stash.bookmarks.ui.motion.PressMorphKind
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Load state of a reader image (RemoteImage has no error callback, so the reader loads its own). */
private sealed interface Loaded {
    data object Pending : Loaded
    data object Failed : Loaded
    class Done(val bitmap: Bitmap) : Loaded
}

/**
 * An article image at full width and its own aspect ratio (measured on load, never stretched),
 * with a tonal placeholder while it loads, an optional caption, and tap to view it larger.
 * Tiny images (icons, emoji) and failed loads collapse to nothing.
 * Port of `src/features/reader/ReaderImage.tsx`.
 *
 * @param uri absolute URL (see `readerImageUrl`).
 * @param caption shown under the image: the figure caption, else the image title or alt text.
 * @param width / height: the size when known up front (skips the 16:9 placeholder jump).
 * @param top space above the image.
 */
@Composable
fun ReaderImage(
    uri: String,
    modifier: Modifier = Modifier,
    alt: String? = null,
    caption: String? = null,
    width: Int? = null,
    height: Int? = null,
    corner: Dp = 24.dp,
    top: Dp = 20.dp,
) {
    val colors = StashTheme.colors
    val springs = rememberStashSprings()
    val context = LocalContext.current
    val loaded by produceState<Loaded>(Loaded.Pending, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                Glide.with(context.applicationContext)
                    .asBitmap()
                    .load(uri)
                    // Never upscale: the natural size tells tiny images (icons, emoji) apart.
                    .downsample(DownsampleStrategy.AT_MOST)
                    .submit(1440, 1440)
                    .get()
            }.fold(onSuccess = { Loaded.Done(it) }, onFailure = { Loaded.Failed })
        }
    }
    var open by remember { mutableStateOf(false) }

    val bmp = (loaded as? Loaded.Done)?.bitmap
    if (loaded == Loaded.Failed) return
    if (bmp != null && isTinyImage(bmp.width, bmp.height)) return

    val w = bmp?.width ?: width ?: 0
    val h = bmp?.height ?: height ?: 0
    val (ratio, clamped) = displayRatio(w, h)
    val label = caption?.ifEmpty { null } ?: alt?.ifEmpty { null }
    val fade by animateFloatAsState(if (bmp != null) 1f else 0f, springs.defaultEffects, label = "reader-image-fade")
    val image = remember(bmp) { bmp?.asImageBitmap() }

    Column(modifier.padding(top = top)) {
        PressableSurface(
            kind = PressMorphKind.CARD,
            corner = corner,
            containerColor = colors.surfaceContainerHigh,
            onPress = { open = true },
            accessibilityLabel = if (label != null) "Image: $label. View larger" else "Image. View larger",
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio.toFloat()),
        ) {
            if (image == null) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .alpha(0.6f),
                    contentAlignment = Alignment.Center,
                ) {
                    Ico(IconName.Image, size = 32.dp, tint = colors.onSurfaceVariant)
                }
            } else {
                // The box already has the image's ratio, so crop does not cut anything; clamped
                // (very tall or wide) images letterbox instead.
                Image(
                    bitmap = image,
                    contentDescription = null,
                    contentScale = if (clamped) ContentScale.Fit else ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = fade },
                )
            }
        }
        if (!caption.isNullOrEmpty()) {
            StashText(
                text = caption,
                variant = StashTypeVariant.BodySmall,
                color = colors.onSurfaceVariant,
                style = TextStyle(fontStyle = FontStyle.Italic),
                modifier = Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp),
            )
        }
    }
    if (open) {
        ImageViewer(
            uri = uri,
            alt = label,
            ratio = if (bmp != null && bmp.height > 0) bmp.width.toFloat() / bmp.height else ratio.toFloat(),
            onClose = { open = false },
        )
    }
}

/** Full-screen view of one image on a scrim: pinch or double tap to zoom; tap or press back to close. */
@Composable
private fun ImageViewer(uri: String, alt: String?, ratio: Float, onClose: () -> Unit) {
    val colors = StashTheme.colors
    val dark = StashTheme.isDark
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    val close = { visible.targetState = false }
    LaunchedEffect(visible.isIdle, visible.currentState) {
        if (visible.isIdle && !visible.currentState && !visible.targetState) onClose()
    }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        AnimatedVisibility(visibleState = visible, enter = LayoutMotion.enterFade, exit = LayoutMotion.exitFade) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(colors.scrim)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(vertical = 16.dp),
            ) {
                ZoomableImage(
                    uri = uri,
                    ratio = ratio,
                    onTap = close,
                    accessibilityLabel = if (alt != null) "$alt. Tap to close" else "Image. Tap to close",
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
                if (alt != null) {
                    StashText(
                        text = alt,
                        variant = StashTypeVariant.BodyMedium,
                        color = if (dark) colors.onSurface else colors.inverseOnSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp, start = 24.dp, end = 24.dp),
                    )
                }
            }
        }
    }
}
