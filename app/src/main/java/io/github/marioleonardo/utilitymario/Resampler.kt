package io.github.marioleonardo.utilitymario

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Da PCM a 16 bit a mono 16 kHz, con filtro passa-basso contro l'aliasing. */
class Resampler(private val rate: Int, private val channels: Int) {
    private var mono = FloatArray(rate * 10)
    private var size = 0

    fun push(pcm: ShortArray) {
        val frames = pcm.size / channels
        if (size + frames > mono.size) mono = mono.copyOf(maxOf(mono.size * 2, size + frames))
        for (f in 0 until frames) {
            var sum = 0
            for (c in 0 until channels) sum += pcm[f * channels + c]
            mono[size++] = sum / (channels * 32768f)
        }
    }

    fun finish(): FloatArray {
        if (rate == SAMPLE_RATE) return mono.copyOf(size)
        val g = gcd(rate, SAMPLE_RATE)
        val up = SAMPLE_RATE / g
        val down = rate / g
        val cutoff = min(1.0, SAMPLE_RATE.toDouble() / rate) * 0.95
        val half = (16 / cutoff).toInt()
        val kernels = Array(up) { phase -> kernel(phase.toDouble() / up, cutoff, half) }
        return FloatArray((size.toLong() * up / down).toInt()) { i ->
            val pos = i.toLong() * down
            val start = (pos / up).toInt() - half + 1
            val kernel = kernels[(pos % up).toInt()]
            var sum = 0f
            for (k in kernel.indices) {
                val j = start + k
                if (j in 0 until size) sum += mono[j] * kernel[k]
            }
            sum
        }
    }

    private fun kernel(offset: Double, cutoff: Double, half: Int): FloatArray {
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
