package io.github.marioleonardo.utilitymario

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ResamplerTest {
    private fun rms(hz: Int, rate: Int, channels: Int = 1): Double {
        val pcm = ShortArray(rate * channels) { (sin(2 * PI * hz * (it / channels) / rate) * 16384).toInt().toShort() }
        val out = mutableListOf<Float>()
        val resampler = Resampler(rate, channels) { out += it.toList() }
        pcm.toList().chunked(960 * channels).forEach { resampler.push(it.toShortArray()) }
        resampler.finish()
        assertTrue(abs(out.size - SAMPLE_RATE) <= 1)
        val middle = out.slice(1000 until 15_000)
        return sqrt(middle.sumOf { it.toDouble() * it } / middle.size)
    }

    @Test fun keepsVoice() {
        for (rate in listOf(16_000, 24_000, 44_100, 48_000)) assertEquals(0.3536, rms(1000, rate), 0.005)
        assertEquals(0.3536, rms(1000, 48_000, channels = 2), 0.005)
    }

    @Test fun removesAliasing() = assertTrue(rms(10_000, 48_000) < 0.002)
}
