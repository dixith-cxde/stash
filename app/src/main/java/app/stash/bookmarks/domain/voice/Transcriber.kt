package app.stash.bookmarks.domain.voice

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineMoonshineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

/**
 * Offline speech-to-text with sherpa-onnx + Moonshine. The recognizer loads lazily on the first
 * transcription and stays loaded. Moonshine works on short clips, so long audio is cut into
 * segments of up to [MAX_SEGMENT_SEC] at the quietest point near each cut.
 */
class Transcriber(private val model: SpeechModel) {
    private val lock = Mutex()
    private var recognizer: OfflineRecognizer? = null

    suspend fun transcribe(samples: FloatArray, sampleRate: Int): String = lock.withLock {
        withContext(Dispatchers.Default) {
            val r = recognizer ?: create().also { recognizer = it }
            boost(samples)
            segments(samples, sampleRate).mapNotNull { (from, to) ->
                val stream = r.createStream()
                try {
                    stream.acceptWaveform(samples.copyOfRange(from, to), sampleRate)
                    r.decode(stream)
                    r.getResult(stream).text.trim().takeIf { it.isNotEmpty() }
                } finally {
                    stream.release()
                }
            }.joinToString(" ").replace(SPACES, " ").trim()
        }
    }

    fun release() {
        recognizer?.release()
        recognizer = null
    }

    private fun create(): OfflineRecognizer {
        check(model.isReady()) { "The speech model isn't downloaded." }
        val config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = Wav.SAMPLE_RATE, featureDim = 80),
            modelConfig = OfflineModelConfig(
                moonshine = OfflineMoonshineModelConfig(
                    encoder = model.encoder.absolutePath,
                    mergedDecoder = model.decoder.absolutePath,
                ),
                tokens = model.tokens.absolutePath,
                numThreads = 2,
                debug = false,
                provider = "cpu",
            ),
            decodingMethod = "greedy_search",
        )
        // Files on disk, not assets: no AssetManager.
        return OfflineRecognizer(null, config)
    }

    companion object {
        private const val MAX_SEGMENT_SEC = 20
        private const val MIN_SEGMENT_SEC = 12
        private val SPACES = Regex("\\s+")

        /** [from, to) ranges no longer than MAX_SEGMENT_SEC, cut at the quietest 50 ms window. */
        internal fun segments(samples: FloatArray, rate: Int): List<Pair<Int, Int>> {
            val out = mutableListOf<Pair<Int, Int>>()
            val max = MAX_SEGMENT_SEC * rate
            val min = MIN_SEGMENT_SEC * rate
            val win = rate / 20
            var start = 0
            while (samples.size - start > max) {
                var best = start + max
                var bestEnergy = Double.MAX_VALUE
                var p = start + min
                while (p + win <= start + max) {
                    var e = 0.0
                    for (i in p until p + win) e += samples[i] * samples[i]
                    if (e < bestEnergy) {
                        bestEnergy = e
                        best = p + win / 2
                    }
                    p += win
                }
                out += start to best
                start = best
            }
            if (samples.size - start > rate / 4) out += start to samples.size
            return out
        }

        /** Peak-normalises [x] in place to about -3 dBFS, at most 20x. */
        internal fun boost(x: FloatArray) {
            var peak = 1e-4f
            for (v in x) peak = maxOf(peak, kotlin.math.abs(v))
            val gain = minOf(0.7f / peak, 20f)
            if (gain > 1.05f) for (i in x.indices) x[i] = (x[i] * gain).coerceIn(-1f, 1f)
        }

        /** Root-mean-square level of a block, 0..1, for the recording meter. */
        internal fun level(data: ShortArray, count: Int): Float {
            if (count <= 0) return 0f
            var sum = 0.0
            for (i in 0 until count) {
                val v = data[i] / 32768.0
                sum += v * v
            }
            return sqrt(sum / count).toFloat()
        }
    }
}
