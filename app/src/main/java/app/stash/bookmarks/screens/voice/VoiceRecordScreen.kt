package app.stash.bookmarks.screens.voice

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.stash.bookmarks.domain.voice.SpeechModel
import app.stash.bookmarks.domain.voice.VoiceRecorder
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.kit.PressableSurface
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashButtonVariant
import app.stash.bookmarks.ui.kit.StashIconButton
import app.stash.bookmarks.ui.kit.StashIconButtonVariant
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.StashTextField
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.LocalTransitionClose
import app.stash.bookmarks.ui.motion.TransitionKind
import app.stash.bookmarks.ui.motion.TransitionScreen
import app.stash.bookmarks.ui.motion.rememberStashHaptics
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Records a voice note. Recording starts as soon as the mic is allowed; Save keeps it (the
 * transcript follows in the background), closing throws it away.
 */
@Composable
fun VoiceRecordScreen(route: Route.VoiceRecord, originId: String?, onDismiss: () -> Unit) {
    TransitionScreen(
        kind = TransitionKind.AXIS_Y,
        onDismiss = onDismiss,
        originId = originId,
        background = StashTheme.colors.surface,
    ) {
        RecordBody(route)
    }
}

private enum class Mic { ASKING, DENIED, ON }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RecordBody(route: Route.VoiceRecord) {
    val colors = StashTheme.colors
    val context = LocalContext.current
    val voice = LocalStash.current.domain.voiceNotes
    val close = LocalTransitionClose.current
    val haptics = rememberStashHaptics()
    val springs = rememberStashSprings()
    val scope = rememberCoroutineScope()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val recorder = remember { VoiceRecorder(voice.newRecordingFile()) }
    var mic by remember { mutableStateOf(Mic.ASKING) }
    var started by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    val elapsed by recorder.elapsedMs.collectAsState()
    val level by recorder.level.collectAsState()
    val modelState by voice.model.state.collectAsState()

    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        mic = if (ok) Mic.ON else Mic.DENIED
    }
    LaunchedEffect(Unit) {
        val has = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (has) mic = Mic.ON else ask.launch(Manifest.permission.RECORD_AUDIO)
    }
    LaunchedEffect(mic) {
        if (mic == Mic.ON && !started) {
            runCatching { recorder.start() }
                .onSuccess { started = true }
                .onFailure { showSnackbar(it.message ?: "Couldn't start recording") }
        }
    }
    // Leaving without saving throws the recording away.
    DisposableEffect(recorder) {
        onDispose { if (!saved) recorder.discard() }
    }

    // Recent levels, newest last, for the live meter.
    val history = remember { mutableStateListOf<Float>().apply { repeat(HISTORY) { add(0f) } } }
    LaunchedEffect(started) {
        while (started) {
            history.removeAt(0)
            history.add(if (paused) 0f else recorder.level.value)
            delay(60)
        }
    }

    val discard: () -> Unit = {
        haptics.cancel()
        close()
    }
    BackHandler(enabled = !saving) { discard() }

    val save: () -> Unit = save@{
        if (saving) return@save
        saving = true
        scope.launch {
            val ms = withContext(Dispatchers.IO) { recorder.stop() }
            if (ms < 700) {
                showSnackbar("Too short to keep")
                close()
                return@launch
            }
            saved = true
            withContext(Dispatchers.IO) {
                voice.save(recorder.file, ms, title, folderId = route.folderId, dirId = route.dirId)
            }
            haptics.save()
            showSnackbar(
                if (voice.model.isReady()) "Voice note saved. Transcribing…" else "Voice note saved",
            )
            close()
        }
    }

    val pulse by animateFloatAsState(
        targetValue = if (started && !paused) 1f + level * 0.45f else 1f,
        animationSpec = springs.fastSpatial,
        label = "micPulse",
    )
    val spin = rememberInfiniteTransition(label = "micSpin")
    val angle by spin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(12_000, easing = LinearEasing), RepeatMode.Restart),
        label = "micAngle",
    )
    val cookie = MaterialShapes.Cookie9Sided.toShape()
    val circle = MaterialShapes.Circle.toShape()

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.surface)
            .imePadding()
            .padding(top = statusTop + 8.dp, bottom = navBottom + 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StashIconButton(icon = IconName.Close, accessibilityLabel = "Discard recording", onClick = discard)
            StashText(
                text = "Voice note",
                variant = StashTypeVariant.TitleLargeEmphasized,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 4.dp),
            )
        }

        Spacer(Modifier.weight(1f))

        when (mic) {
            Mic.DENIED -> Column(
                Modifier.padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Ico(IconName.Mic, size = 48.dp, tint = colors.onSurfaceVariant)
                StashText(
                    text = "Stash needs the microphone to record voice notes. Audio stays on this phone.",
                    variant = StashTypeVariant.BodyLarge,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                StashButton(
                    onClick = { ask.launch(Manifest.permission.RECORD_AUDIO) },
                    label = "Allow microphone",
                    variant = StashButtonVariant.FILLED,
                )
            }
            else -> {
                StashText(
                    text = formatClock(elapsed),
                    variant = StashTypeVariant.DisplayLargeEmphasized,
                    color = if (paused) colors.onSurfaceVariant else colors.onSurface,
                    modifier = Modifier.semantics { contentDescription = "Recorded ${formatClock(elapsed)}" },
                )
                StashText(
                    text = when {
                        !started -> "Starting…"
                        paused -> "Paused"
                        else -> "Recording"
                    },
                    variant = StashTypeVariant.LabelLarge,
                    color = if (paused || !started) colors.onSurfaceVariant else colors.error,
                    modifier = Modifier.padding(top = 4.dp),
                )

                Box(
                    Modifier
                        .padding(vertical = 16.dp)
                        .size(200.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    // Voice-reactive cookie behind the button.
                    Box(
                        Modifier
                            .size(150.dp)
                            .graphicsLayer {
                                scaleX = pulse
                                scaleY = pulse
                                rotationZ = if (paused) 0f else angle
                            }
                            .clip(cookie)
                            .background(colors.primaryContainer),
                    )
                    PressableSurface(
                        corner = 48.dp,
                        pressedCorner = 36.dp,
                        onPress = {
                            paused = !paused
                            recorder.paused = paused
                        },
                        containerColor = colors.primary,
                        accessibilityLabel = if (paused) "Resume recording" else "Pause recording",
                        modifier = Modifier
                            .size(96.dp)
                            .clip(circle),
                    ) {
                        Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                            Ico(
                                if (paused) IconName.Mic else IconName.Pause,
                                size = 40.dp,
                                tint = colors.onPrimary,
                            )
                        }
                    }
                }

                Waveform(
                    peaks = history.toFloatArray(),
                    progress = 1f,
                    played = colors.primary,
                    modifier = Modifier
                        .padding(horizontal = 32.dp)
                        .fillMaxWidth()
                        .height(48.dp),
                )
            }
        }

        Spacer(Modifier.weight(1f))

        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (modelState !is SpeechModel.State.Ready) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                        .background(colors.surfaceContainer)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    ModelPrompt(modelState, onDownload = { voice.downloadModel() }, compact = true)
                }
            }
            StashTextField(
                value = title,
                onValueChange = { title = it },
                placeholder = "Title (optional)",
                icon = IconName.Edit,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                StashIconButton(
                    icon = IconName.Delete,
                    accessibilityLabel = "Discard",
                    variant = StashIconButtonVariant.TONAL,
                    size = 56.dp,
                    onClick = discard,
                )
                StashButton(
                    onClick = save,
                    label = "Save",
                    icon = IconName.Check,
                    variant = StashButtonVariant.FILLED,
                    height = 56.dp,
                    enabled = started && !saving,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private const val HISTORY = 40

