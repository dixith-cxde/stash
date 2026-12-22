package app.stash.bookmarks.domain.voice

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * 16-bit PCM mono WAV. Voice notes are recorded at [SAMPLE_RATE], the rate the speech model
 * wants, so the same file is played back and transcribed (~1.9 MB a minute).
 */
internal object Wav {
    const val SAMPLE_RATE = 16_000
    private const val HEADER = 44

    class Writer(val file: File) {
        private val out = BufferedOutputStream(FileOutputStream(file), 64 * 1024)
        private val buf = ByteBuffer.allocate(8192 * 2).order(ByteOrder.LITTLE_ENDIAN)
        var samples = 0L
            private set

        init {
            out.write(ByteArray(HEADER)) // patched in close()
        }

        fun write(data: ShortArray, count: Int) {
            var i = 0
            while (i < count) {
                buf.clear()
                val n = minOf(count - i, buf.capacity() / 2)
                for (j in 0 until n) buf.putShort(data[i + j])
                out.write(buf.array(), 0, n * 2)
                i += n
            }
            samples += count
        }

        fun close() {
            out.flush()
            out.close()
            val dataBytes = samples * 2
            RandomAccessFile(file, "rw").use { raf ->
                raf.seek(0)
                raf.write(header(dataBytes))
            }
        }
    }

    private fun header(dataBytes: Long): ByteArray {
        val b = ByteBuffer.allocate(HEADER).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt((36 + dataBytes).toInt()).put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(SAMPLE_RATE).putInt(SAMPLE_RATE * 2).putShort(2).putShort(16)
        b.put("data".toByteArray()).putInt(dataBytes.toInt())
        return b.array()
    }

    /**
     * [bars] loudness values (0..1, peak-normalised) across the whole file, for the waveform.
     * Streams the file, so long recordings aren't loaded at once.
     */
    fun peaks(file: File, bars: Int): FloatArray {
        val total = ((file.length() - HEADER) / 2).coerceAtLeast(0)
        val out = FloatArray(bars)
        if (total == 0L) return out
        val perBar = (total / bars).coerceAtLeast(1)
        java.io.BufferedInputStream(file.inputStream(), 64 * 1024).use { input ->
            input.skip(HEADER.toLong())
            val two = ByteArray(2)
            var bar = 0
            var inBar = 0L
            var sum = 0.0
            var i = 0L
            while (i < total && bar < bars) {
                if (input.read(two) < 2) break
                val v = ((two[1].toInt() shl 8) or (two[0].toInt() and 0xff)).toShort() / 32768.0
                sum += v * v
                inBar++
                i++
                if (inBar == perBar) {
                    out[bar++] = sqrt(sum / inBar).toFloat()
                    inBar = 0
                    sum = 0.0
                }
            }
        }
        val max = out.maxOrNull()?.takeIf { it > 0f } ?: return out
        for (k in out.indices) out[k] = (out[k] / max).coerceIn(0f, 1f)
        return out
    }

    /**
     * Boosts a quiet recording in place: peak to about -3 dBFS, at most [maxGain]x. Phone mics in
     * voice-recognition mode record low (peaks near -23 dBFS on a vivo), which hurts playback
     * and the speech model alike.
     */
    fun normalize(file: File, maxGain: Float = 20f) {
        val total = ((file.length() - HEADER) / 2).toInt()
        if (total <= 0) return
        RandomAccessFile(file, "rw").use { raf ->
            val bytes = ByteArray(total * 2)
            raf.seek(HEADER.toLong())
            raf.readFully(bytes)
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            var peak = 1
            for (i in 0 until total) peak = maxOf(peak, kotlin.math.abs(bb.getShort(i * 2).toInt()))
            val gain = minOf(0.7f * 32767f / peak, maxGain)
            if (gain <= 1.05f) return
            for (i in 0 until total) {
                val v = (bb.getShort(i * 2) * gain).toInt().coerceIn(-32768, 32767)
                bb.putShort(i * 2, v.toShort())
            }
            raf.seek(HEADER.toLong())
            raf.write(bytes)
        }
    }

    /** Reads a 16-bit mono WAV as floats in [-1, 1]. Returns the samples and their rate. */
    fun read(file: File): Pair<FloatArray, Int> {
        val bytes = file.readBytes()
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var rate = SAMPLE_RATE
        var pos = 12
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4, Charsets.US_ASCII)
            val size = bb.getInt(pos + 4)
            if (id == "fmt ") rate = bb.getInt(pos + 12)
            if (id == "data") {
                val start = pos + 8
                // A recording cut off before close() has a zero size: read to the end.
                val end = if (size <= 0 || start + size > bytes.size) bytes.size else start + size
                val n = (end - start) / 2
                val out = FloatArray(n)
                for (i in 0 until n) out[i] = bb.getShort(start + i * 2) / 32768f
                return out to rate
            }
            pos += 8 + size + (size and 1)
        }
        return FloatArray(0) to rate
    }
}
