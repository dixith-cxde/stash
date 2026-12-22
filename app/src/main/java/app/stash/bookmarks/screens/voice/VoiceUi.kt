package app.stash.bookmarks.screens.voice

import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.data.model.BookmarkWithTags
import app.stash.bookmarks.data.model.FetchStatus
import app.stash.bookmarks.domain.voice.SpeechModel
import app.stash.bookmarks.domain.voice.Wav
import app.stash.bookmarks.screens.components.copyToClipboard
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashButtonVariant
import app.stash.bookmarks.ui.kit.StashIconButton
import app.stash.bookmarks.ui.kit.StashIconButtonVariant
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.Corners4
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/** "0:07", "4:32", "1:02:05". */
fun formatClock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/** Local path of a `file://` URI. */
internal fun localPath(uri: String?): String? = uri?.let { Uri.parse(it).path }

/** Plays one voice note. Positions update ~30 times a second while playing. */
@Stable
class VoicePlayer internal constructor(private val path: String?) {
    private var player: MediaPlayer? = null
    var playing by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set

    private fun ensure(): MediaPlayer? {
        player?.let { return it }
        val p = path ?: return null
        return runCatching {
            MediaPlayer().apply {
                setDataSource(p)
                prepare()
                setOnCompletionListener {
                    this@VoicePlayer.playing = false
                    positionMs = 0
                    seekTo(0)
                }
            }
        }.onFailure { showSnackbar("Couldn't play this recording") }.getOrNull()?.also {
            player = it
            durationMs = it.duration.toLong()
        }
    }

    fun toggle() {
        val p = ensure() ?: return
        if (p.isPlaying) {
            p.pause()
            playing = false
        } else {
            p.start()
            playing = true
        }
    }

    fun seekTo(fraction: Float) {
        val p = ensure() ?: return
        val to = (fraction.coerceIn(0f, 1f) * p.duration).toInt()
        p.seekTo(to)
        positionMs = to.toLong()
    }

    internal fun tick() {
        player?.let { if (it.isPlaying) positionMs = it.currentPosition.toLong() }
    }

    internal fun release() {
        player?.release()
        player = null
        playing = false
    }
}

@Composable
fun rememberVoicePlayer(uri: String?): VoicePlayer {
    val player = remember(uri) { VoicePlayer(localPath(uri)) }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(player, player.playing) {
        while (player.playing) {
            player.tick()
            delay(33)
        }
    }
    return player
}

/**
 * Bars for the recording's loudness, filled up to [progress]. Tap or drag to seek when
 * [onSeek] is given.
 */
@Composable
fun Waveform(
    peaks: FloatArray,
    progress: Float,
    modifier: Modifier = Modifier,
    played: Color = StashTheme.colors.primary,
    rest: Color = StashTheme.colors.outlineVariant,
    onSeek: ((Float) -> Unit)? = null,
) {
    val seek = if (onSeek != null) {
        Modifier
            .pointerInput(onSeek) { detectTapGestures { onSeek(it.x / size.width) } }
            .pointerInput(onSeek) { detectHorizontalDragGestures { change, _ -> onSeek(change.position.x / size.width) } }
    } else {
        Modifier
    }
    Canvas(modifier.then(seek)) {
        if (peaks.isEmpty()) return@Canvas
        val gap = 3.dp.toPx()
        val w = ((size.width - gap * (peaks.size - 1)) / peaks.size).coerceAtLeast(1f)
        val minH = 4.dp.toPx()
        peaks.forEachIndexed { i, v ->
            val h = (minH + (size.height - minH) * v).coerceAtMost(size.height)
            val x = i * (w + gap)
            drawRoundRect(
                color = if ((i + 0.5f) / peaks.size <= progress) played else rest,
                topLeft = Offset(x, (size.height - h) / 2),
                size = Size(w, h),
                cornerRadius = CornerRadius(w / 2, w / 2),
            )
        }
    }
}

@Composable
fun rememberPeaks(uri: String?, bars: Int = 48): FloatArray {
    val state = produceState(FloatArray(bars), uri) {
        val path = localPath(uri) ?: return@produceState
        value = withContext(Dispatchers.IO) { runCatching { Wav.peaks(File(path), bars) }.getOrDefault(FloatArray(bars)) }
    }
    return state.value
}

/**
 * Item page section for a voice note: the player (play / pause, waveform you can seek, time),
 * then the transcript, or where it stands (waiting for the model, transcribing, failed).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun VoiceSection(
    b: BookmarkWithTags,
    player: VoicePlayer,
    corners: Corners4,
    modifier: Modifier = Modifier,
) {
    val colors = StashTheme.colors
    val context = LocalContext.current
    val peaks = rememberPeaks(b.filePath)
    val duration = player.durationMs.takeIf { it > 0 } ?: ((b.durationSec ?: 0) * 1000L)
    val progress = if (duration > 0) player.positionMs.toFloat() / duration else 0f

    Column(
        modifier
            .fillMaxWidth()
            .clip(corners.toShape())
            .background(colors.surfaceContainer)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            StashIconButton(
                icon = if (player.playing) IconName.Pause else IconName.PlayArrowFill,
                accessibilityLabel = if (player.playing) "Pause" else "Play",
                variant = StashIconButtonVariant.FILLED,
                size = 56.dp,
                onClick = { player.toggle() },
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Waveform(
                    peaks = peaks,
                    progress = progress,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .semantics { contentDescription = "Recording, ${formatClock(duration)}" },
                    onSeek = { player.seekTo(it) },
                )
                StashText(
                    text = "${formatClock(player.positionMs)} / ${formatClock(duration)}",
                    variant = StashTypeVariant.LabelMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        TranscriptBlock(b, onCopy = { text ->
            copyToClipboard(context, text)
            showSnackbar("Transcript copied")
        })
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TranscriptBlock(b: BookmarkWithTags, onCopy: (String) -> Unit) {
    val colors = StashTheme.colors
    val voice = LocalStash.current.domain.voiceNotes
    val modelState by voice.model.state.collectAsState()
    val transcript = b.content.orEmpty()

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Ico(IconName.Notes, size = 20.dp, tint = colors.primary)
        StashText(
            text = "Transcript",
            variant = StashTypeVariant.TitleSmallEmphasized,
            color = colors.primary,
            modifier = Modifier.weight(1f),
        )
        if (b.fetchStatus == FetchStatus.DONE || b.fetchStatus == FetchStatus.FAILED) {
            StashIconButton(
                icon = IconName.Refresh,
                accessibilityLabel = "Transcribe again",
                size = 40.dp,
                onClick = { voice.retranscribe(b.id) },
            )
        }
        if (b.fetchStatus == FetchStatus.DONE && transcript.isNotEmpty()) {
            StashIconButton(
                icon = IconName.ContentCopy,
                accessibilityLabel = "Copy transcript",
                size = 40.dp,
                onClick = { onCopy(transcript) },
            )
        }
    }

    when {
        b.fetchStatus == FetchStatus.DONE -> SelectionContainer {
            StashText(
                text = transcript.ifEmpty { "No speech found in this recording." },
                variant = StashTypeVariant.BodyLarge,
                color = if (transcript.isEmpty()) colors.onSurfaceVariant else colors.onSurface,
            )
        }
        b.fetchStatus == FetchStatus.FAILED -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StashText(
                text = "Couldn't transcribe this recording.",
                variant = StashTypeVariant.BodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (voice.model.isReady()) {
                StashButton(onClick = { voice.retranscribe(b.id) }, label = "Try again", variant = StashButtonVariant.TONAL)
            }
        }
        modelState is SpeechModel.State.Ready || b.fetchStatus == FetchStatus.PENDING -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LoadingIndicator(Modifier.size(36.dp))
            StashText(text = "Transcribing on this phone…", variant = StashTypeVariant.BodyMedium, color = colors.onSurfaceVariant)
        }
        else -> ModelPrompt(modelState, onDownload = { voice.downloadModel() })
    }
}

/**
 * Asks once for the speech model, shows the download, or why it failed. Everything after the
 * download happens on the phone.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ModelPrompt(
    state: SpeechModel.State,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val colors = StashTheme.colors
    if (compact && state !is SpeechModel.State.Downloading) {
        // One row: what it is, and the button.
        Row(
            modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StashText(
                text = if (state is SpeechModel.State.Failed) {
                    "The model download didn't finish."
                } else {
                    "Transcripts need a one-time ${SpeechModel.SIZE_LABEL} download. Then it's all on this phone."
                },
                variant = StashTypeVariant.BodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            StashButton(
                onClick = onDownload,
                label = if (state is SpeechModel.State.Failed) "Retry" else "Get",
                icon = IconName.Download,
                variant = StashButtonVariant.TONAL,
            )
        }
        return
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (state) {
            is SpeechModel.State.Downloading -> {
                StashText(
                    text = "Downloading the speech model… ${(state.progress * 100).toInt()}%",
                    variant = StashTypeVariant.BodyMedium,
                    color = colors.onSurfaceVariant,
                )
                LinearWavyProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
            }
            else -> {
                StashText(
                    text = if (state is SpeechModel.State.Failed) {
                        "The download didn't finish: ${state.message}"
                    } else {
                        "Get transcripts by downloading the speech model once (${SpeechModel.SIZE_LABEL}). " +
                            "After that, everything stays on this phone."
                    },
                    variant = StashTypeVariant.BodyMedium,
                    color = colors.onSurfaceVariant,
                )
                StashButton(
                    onClick = onDownload,
                    label = if (state is SpeechModel.State.Failed) "Try again" else "Download model",
                    icon = IconName.Download,
                    variant = StashButtonVariant.TONAL,
                )
            }
        }
    }
}
