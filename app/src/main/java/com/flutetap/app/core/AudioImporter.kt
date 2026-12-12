package com.flutetap.app.core

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder

/**
 * 用系统解码器把音频解成 16bit 单声道 PCM，再重采样到 22050Hz。
 * 只做“听旋律”用，所以质量要求不高。
 */
object AudioImporter {

    const val TARGET_RATE = 22050
    private const val MAX_MS = 240_000L

    data class Decoded(val samples: ShortArray, val sampleRate: Int)

    fun decode(ctx: Context, uri: Uri): Decoded {
        val extractor = MediaExtractor()
        extractor.setDataSource(ctx, uri, null)

        var trackIndex = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) {
                trackIndex = i
                format = f
                break
            }
        }
        if (trackIndex < 0 || format == null) {
            extractor.release()
            throw IllegalArgumentException("这个文件里没有音频轨")
        }
        extractor.selectTrack(trackIndex)

        val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val chunks = ArrayList<ShortArray>()
        val info = MediaCodec.BufferInfo()
        var sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
            format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        } else {
            44100
        }
        var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
            format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        } else {
            2
        }

        var inputDone = false
        var outputDone = false
        val deadline = System.currentTimeMillis() + MAX_MS

        while (!outputDone && System.currentTimeMillis() < deadline) {
            if (!inputDone) {
                val inIndex = codec.dequeueInputBuffer(10_000)
                if (inIndex >= 0) {
                    val buf = codec.getInputBuffer(inIndex)
                    if (buf == null) {
                        codec.queueInputBuffer(inIndex, 0, 0, 0, 0)
                    } else {
                        val size = extractor.readSampleData(buf, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(
                                inIndex, 0, 0, 0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
            }

            val outIndex = codec.dequeueOutputBuffer(info, 10_000)
            if (outIndex >= 0) {
                if (info.size > 0) {
                    val buf = codec.getOutputBuffer(outIndex)
                    if (buf != null) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val sb = buf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val arr = ShortArray(sb.remaining())
                        sb.get(arr)
                        if (arr.isNotEmpty()) chunks.add(arr)
                    }
                }
                codec.releaseOutputBuffer(outIndex, false)
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
            } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val f = codec.outputFormat
                if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    sampleRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                }
                if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                }
            }
        }

        try {
            codec.stop()
        } catch (e: Exception) {
            // 已经停止
        }
        codec.release()
        extractor.release()

        var total = 0
        for (c in chunks) total += c.size
        if (total < TARGET_RATE / 10) throw IllegalStateException("解码后音频太短")

        val ch = channels.coerceAtLeast(1)
        val frames = total / ch
        val mono = ShortArray(frames)
        var mi = 0
        for (c in chunks) {
            var i = 0
            while (i + ch <= c.size && mi < frames) {
                var sum = 0
                for (k in 0 until ch) sum += c[i + k].toInt()
                mono[mi] = (sum / ch).toShort()
                mi++
                i += ch
            }
        }

        val resampled = resample(mono, sampleRate, TARGET_RATE)
        return Decoded(resampled, TARGET_RATE)
    }

    private fun resample(src: ShortArray, from: Int, to: Int): ShortArray {
        if (from == to) return src
        val n = (src.size.toDouble() * to / from).toInt()
        if (n <= 0) return ShortArray(0)
        val out = ShortArray(n)
        for (i in 0 until n) {
            val pos = i.toDouble() * from / to
            val i0 = pos.toInt()
            val frac = pos - i0
            val s0 = if (i0 < src.size) src[i0].toFloat() else 0f
            val s1 = if (i0 + 1 < src.size) src[i0 + 1].toFloat() else s0
            val v = s0 + (s1 - s0) * frac.toFloat()
            out[i] = v.toInt().coerceIn(-32768, 32767).toShort()
        }
        return out
    }
}
