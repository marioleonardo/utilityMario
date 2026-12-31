package io.github.marioleonardo.utilitymario

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteBuffer
import java.nio.ByteOrder

const val SAMPLE_RATE = 16_000

/** Legge un file audio e lo passa a [sink] a pezzi, mono a 16 kHz. */
fun decodeAudio(context: Context, uri: Uri, sink: (FloatArray) -> Unit) {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        extractor.setDataSource(context, uri, null)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/")
        } ?: error("Nessuna traccia audio")
        extractor.selectTrack(track)
        val format = extractor.getTrackFormat(track)
        codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(format, null, null, 0)
        codec.start()
        drain(extractor, codec, format, sink)
    } finally {
        codec?.release()
        extractor.release()
    }
}

private fun drain(extractor: MediaExtractor, codec: MediaCodec, input: MediaFormat, sink: (FloatArray) -> Unit) {
    var resampler = resamplerFor(input, sink)
    val info = MediaCodec.BufferInfo()
    var inputDone = false
    while (true) {
        if (!inputDone) {
            val i = codec.dequeueInputBuffer(10_000)
            if (i >= 0) {
                val size = extractor.readSampleData(codec.getInputBuffer(i)!!, 0)
                if (size < 0) {
                    codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    inputDone = true
                } else {
                    codec.queueInputBuffer(i, 0, size, extractor.sampleTime, 0)
                    extractor.advance()
                }
            }
        }
        val o = codec.dequeueOutputBuffer(info, 10_000)
        if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            resampler = resamplerFor(codec.outputFormat, sink)
        } else if (o >= 0) {
            val buffer = codec.getOutputBuffer(o)!!
            buffer.position(info.offset).limit(info.offset + info.size)
            resampler.push(buffer)
            codec.releaseOutputBuffer(o, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return resampler.finish()
        }
    }
}

private fun resamplerFor(format: MediaFormat, sink: (FloatArray) -> Unit): Resampler {
    val encoding = format.getInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
    check(encoding == AudioFormat.ENCODING_PCM_16BIT) { "Formato PCM non gestito: $encoding" }
    return Resampler(
        format.getInteger(MediaFormat.KEY_SAMPLE_RATE),
        format.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
        sink,
    )
}

private fun Resampler.push(buffer: ByteBuffer) {
    val pcm = buffer.order(ByteOrder.nativeOrder()).asShortBuffer()
    push(ShortArray(pcm.remaining()).also(pcm::get))
}
