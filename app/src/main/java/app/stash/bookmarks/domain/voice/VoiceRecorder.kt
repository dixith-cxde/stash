package app.stash.bookmarks.domain.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * Records the microphone to a 16 kHz mono WAV on its own thread. [level] (0..1) feeds the meter,
 * [elapsedMs] the timer. Pausing keeps the file open and skips the samples.
 */
class VoiceRecorder(val file: File) {
    private val _level = MutableStateFlow(0f)
    val level: StateFlow<Float> = _level
    private val _elapsedMs = MutableStateFlow(0L)
    val elapsedMs: StateFlow<Long> = _elapsedMs

    @Volatile private var running = false
    @Volatile var paused = false
    private var thread: Thread? = null
    private var record: AudioRecord? = null
    private var writer: Wav.Writer? = null

    /** Caller checks RECORD_AUDIO first. Throws if the mic can't be opened. */
    @SuppressLint("MissingPermission")
    fun start() {
        val minBuf = AudioRecord.getMinBufferSize(Wav.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val size = maxOf(minBuf, Wav.SAMPLE_RATE / 5 * 2)
        val rec = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            Wav.SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            size,
        )
        check(rec.state == AudioRecord.STATE_INITIALIZED) { "The microphone is busy." }
        val w = Wav.Writer(file)
        record = rec
        writer = w
        running = true
        rec.startRecording()
        thread = Thread({
            val buf = ShortArray(Wav.SAMPLE_RATE / 20) // 50 ms blocks
            while (running) {
                val n = rec.read(buf, 0, buf.size)
                if (n <= 0) continue
                if (paused) {
                    _level.value = 0f
                    continue
                }
                w.write(buf, n)
                // -55 dB .. -5 dB mapped to 0..1, so normal speech fills the meter.
                val rms = Transcriber.level(buf, n).coerceAtLeast(1e-5f)
                val db = 20f * kotlin.math.log10(rms)
                _level.value = ((db + 55f) / 50f).coerceIn(0f, 1f)
                _elapsedMs.value = w.samples * 1000 / Wav.SAMPLE_RATE
            }
        }, "stash-voice-recorder").apply { start() }
    }

    /** Stops and finishes the file. Returns its length in ms. */
    fun stop(): Long {
        running = false
        thread?.join(2000)
        thread = null
        record?.let {
            runCatching { it.stop() }
            it.release()
        }
        record = null
        val w = writer ?: return 0
        writer = null
        w.close()
        return w.samples * 1000 / Wav.SAMPLE_RATE
    }

    /** Stops and throws the recording away. */
    fun discard() {
        stop()
        file.delete()
    }
}
