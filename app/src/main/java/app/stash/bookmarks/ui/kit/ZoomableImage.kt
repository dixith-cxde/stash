package app.stash.bookmarks.ui.kit

import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.BitmapTransitionOptions
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import kotlin.math.min

/**
 * Full-bleed fitted image with pinch zoom (`maxScale = 6f`), pan + fling, and double-tap zoom.
 * Uses Glide 5 to decode images asynchronously and measures intrinsic aspect ratio when [ratio]
 * is null.
 */
@Composable
fun ZoomableImage(
    uri: Any?,
    modifier: Modifier = Modifier,
    ratio: Float? = null,
    onTap: (() -> Unit)? = null,
    accessibilityLabel: String? = null,
) {
    val context = LocalContext.current
    var loadedBitmap by remember(uri) { mutableStateOf<ImageBitmap?>(null) }
    var measuredRatio by remember(uri) { mutableStateOf<Float?>(null) }

    DisposableEffect(context, uri) {
        val requestManager = Glide.with(context)
        val target = object : CustomTarget<Bitmap>() {
            override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                loadedBitmap = resource.asImageBitmap()
                if (ratio == null && resource.width > 0 && resource.height > 0) {
                    measuredRatio = resource.width.toFloat() / resource.height.toFloat()
                }
            }

            override fun onLoadCleared(placeholder: Drawable?) {
                loadedBitmap = null
            }
        }
        requestManager
            .asBitmap()
            .load(uri)
            .transition(BitmapTransitionOptions.withCrossFade(150))
            .into(target)

        onDispose {
            requestManager.clear(target)
        }
    }

    val effectiveRatio = (ratio ?: measuredRatio ?: 1f).coerceAtLeast(0.01f)
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .semantics {
                role = Role.Image
                if (accessibilityLabel != null) {
                    contentDescription = accessibilityLabel
                }
            },
    ) {
        val boxW = with(density) { maxWidth.toPx() }
        val boxH = with(density) { maxHeight.toPx() }
        val contentW = if (boxW > 0f && boxH > 0f) min(boxW, boxH * effectiveRatio) else 0f
        val contentH = if (contentW > 0f) contentW / effectiveRatio else 0f

        val zoom = rememberZoomPanState(
            viewportWidthPx = boxW,
            viewportHeightPx = boxH,
            contentWidthPx = contentW,
            contentHeightPx = contentH,
            maxScale = 6f,
            onTap = onTap,
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(zoom.gestureModifier),
        ) {
            Box(
                modifier = Modifier
                    .size(
                        width = with(density) { contentW.toDp() },
                        height = with(density) { contentH.toDp() },
                    )
                    .then(zoom.contentModifier),
            ) {
                loadedBitmap?.let { bitmap ->
                    Image(
                        bitmap = bitmap,
                        contentDescription = accessibilityLabel,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}
