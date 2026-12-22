package app.stash.bookmarks.ui.kit

import androidx.compose.runtime.LaunchedEffect
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import app.stash.bookmarks.ui.motion.rememberStashSprings
import com.bumptech.glide.Glide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Decoded images by "source@size", shared by every list so scrolling back is instant. */
private object ImageMemory {
    val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }
}

/**
 * Loads [source] (http(s) url, content:// or file:// uri, or an absolute path) with Glide off the
 * main thread, downsampled to [maxPx], and shows it (port of `expo-image` usage). Fades in on the
 * effects spring the first time; cached images show at once. Draws nothing while loading or on
 * error, so callers put a tonal placeholder behind it.
 */
@Composable
fun RemoteImage(
    source: String?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
    maxPx: Int = 1080,
    colorFilter: ColorFilter? = null,
    onLoaded: ((width: Int, height: Int) -> Unit)? = null,
) {
    val context = LocalContext.current
    val key = source?.let { "$it@$maxPx" }
    val cached = remember(key) { key?.let { ImageMemory.cache.get(it) } }
    val bitmap by produceState<ImageBitmap?>(cached?.asImageBitmap(), key) {
        if (key == null || value != null) return@produceState
        val bmp = withContext(Dispatchers.IO) {
            runCatching {
                Glide.with(context.applicationContext).asBitmap().load(source).submit(maxPx, maxPx).get()
            }.getOrNull()
        }
        if (bmp != null) {
            ImageMemory.cache.put(key, bmp)
            value = bmp.asImageBitmap()
        }
    }
    val springs = rememberStashSprings()
    val alpha by animateFloatAsState(
        targetValue = if (bitmap != null) 1f else 0f,
        animationSpec = if (cached != null) springs.fastEffects else springs.defaultEffects,
        label = "imageFade",
    )
    val b = bitmap
    if (b != null) {
        // Report the size once per bitmap, as an effect rather than a remembered Unit.
        LaunchedEffect(b) { onLoaded?.invoke(b.width, b.height) }
        Image(
            bitmap = b,
            contentDescription = contentDescription,
            contentScale = contentScale,
            colorFilter = colorFilter,
            modifier = modifier.graphicsLayer { this.alpha = alpha },
        )
    } else {
        Box(modifier)
    }
}
