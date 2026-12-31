package io.github.marioleonardo.utilitymario

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Da PCM a 16 bit a mono 16 kHz, a pezzi, con filtro passa-basso contro l'aliasing. */
class Resampler(rate: Int, private val channels: Int, private val sink: (FloatArray) -> Unit) {
    private val g = gcd(rate, SAMPLE_RATE)
    private val up = SAMPLE_RATE / g
    private val down = rate / g
    private val cutoff = min(1.0, SAMPLE_RATE.toDouble() / rate) * 0.95
    private val half = (16 / cutoff).toInt()
    private val kernels = Array(up) { phase -> kernel(phase.toDouble() / up) }

    // Il primo campione del buffer è `half - 1` prima dell'inizio dell'audio.
    private var buffer = FloatArray(rate)
    private var size = half - 1
    private var dropped = 0L
    private var produced = 0L

    fun push(pcm: ShortArray) {
        val frames = pcm.size / channels
        reserve(frames)
        for (f in 0 until frames) {
            var sum = 0
            for (c in 0 until channels) sum += pcm[f * channels + c]
            buffer[size++] = sum / (channels * 32768f)
        }
        drain()
    }

    fun finish() {
        reserve(half)
        buffer.fill(0f, size, size + half)
        size += half
        drain()
    }

    private fun reserve(extra: Int) {
        if (size + extra > buffer.size) buffer = buffer.copyOf(maxOf(buffer.size * 2, size + extra))
    }

    private fun start(output: Long) = (output * down / up - dropped).toInt()

    private fun drain() {
        var end = produced
        while (start(end) + half * 2 <= size) end++
        if (end == produced) return
        val from = produced
        sink(FloatArray((end - from).toInt()) { i ->
            val output = from + i
            val kernel = kernels[(output * down % up).toInt()]
            val start = start(output)
            var sum = 0f
            for (k in kernel.indices) sum += buffer[start + k] * kernel[k]
            sum
        })
        produced = end
        val used = min(start(end), size)
        buffer.copyInto(buffer, 0, used, size)
        size -= used
        dropped += used
    }

    private fun kernel(offset: Double): FloatArray {
        val taps = DoubleArray(half * 2) {
            val x = it - half + 1 - offset
            val sinc = if (x == 0.0) cutoff else sin(PI * x * cutoff) / (PI * x)
            sinc * (0.5 + 0.5 * cos(PI * x / half))
        }
        val gain = taps.sum()
        return FloatArray(taps.size) { (taps[it] / gain).toFloat() }
    }

    private tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
}
