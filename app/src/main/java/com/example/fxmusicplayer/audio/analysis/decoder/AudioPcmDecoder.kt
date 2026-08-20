package com.example.fxmusicplayer.audio.analysis.decoder

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import java.util.concurrent.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class AudioStreamInfo(
    val sampleRate: Int,
    val channels: Int,
    val durationUs: Long,
    val bitrate: Int,
    val mimeType: String,
)

sealed class AudioAnalysisFailure(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class UnsupportedCodec(mime: String) : AudioAnalysisFailure("Codec não suportado: $mime")
    class FileUnavailable(cause: Throwable) : AudioAnalysisFailure("Arquivo indisponível", cause)
    class DecodeFailure(cause: Throwable) : AudioAnalysisFailure("Falha ao decodificar áudio", cause)
}

class AudioPcmDecoder(context: Context) {
    private val appContext = context.applicationContext

    suspend fun decode(
        uri: Uri,
        onFormat: (AudioStreamInfo) -> Unit,
        onPcm: (FloatArray) -> Unit,
        onProgress: (Float) -> Unit = {},
    ): AudioStreamInfo = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            runCatching { extractor.setDataSource(appContext, uri, null) }
                .getOrElse { throw AudioAnalysisFailure.FileUnavailable(it) }
            val trackIndex = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw AudioAnalysisFailure.UnsupportedCodec("sem faixa de áudio")
            val inputFormat = extractor.getTrackFormat(trackIndex)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            val durationUs = inputFormat.longOrDefault(MediaFormat.KEY_DURATION, 0L)
            val bitrate = inputFormat.intOrDefault(MediaFormat.KEY_BIT_RATE, 0)
            extractor.selectTrack(trackIndex)
            codec = runCatching { MediaCodec.createDecoderByType(mime) }
                .getOrElse { throw AudioAnalysisFailure.UnsupportedCodec(mime) }
            codec.configure(inputFormat, null, null, 0)
            codec.start()

            var inputEnded = false
            var outputEnded = false
            var outputInfo: AudioStreamInfo? = AudioStreamInfo(
                sampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                channels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
                durationUs = durationUs,
                bitrate = bitrate,
                mimeType = mime,
            ).also(onFormat)
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
            val bufferInfo = MediaCodec.BufferInfo()
            while (!outputEnded) {
                coroutineContext.ensureActive()
                if (!inputEnded) {
                    val inputIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val inputBuffer = codec.getInputBuffer(inputIndex)
                            ?: throw IllegalStateException("Decoder returned no input buffer")
                        val size = extractor.readSampleData(inputBuffer, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(
                                inputIndex,
                                0,
                                0,
                                0L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputEnded = true
                        } else {
                            codec.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                when (val outputIndex = codec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val format = codec.outputFormat
                        pcmEncoding = format.intOrDefault(
                            MediaFormat.KEY_PCM_ENCODING,
                            AudioFormat.ENCODING_PCM_16BIT,
                        )
                        outputInfo = AudioStreamInfo(
                            sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                            channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
                            durationUs = durationUs,
                            bitrate = bitrate,
                            mimeType = mime,
                        ).also(onFormat)
                    }
                    MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    else -> if (outputIndex >= 0) {
                        if (bufferInfo.size > 0) {
                            val outputBuffer = codec.getOutputBuffer(outputIndex)
                                ?: throw IllegalStateException("Decoder returned no output buffer")
                            outputBuffer.position(bufferInfo.offset)
                            outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
                            onPcm(outputBuffer.toFloatSamples(pcmEncoding))
                            if (durationUs > 0) {
                                onProgress(
                                    (bufferInfo.presentationTimeUs.toFloat() / durationUs.toFloat())
                                        .coerceIn(0f, 1f),
                                )
                            }
                        }
                        outputEnded = bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        codec.releaseOutputBuffer(outputIndex, false)
                    }
                }
            }
            onProgress(1f)
            outputInfo ?: AudioStreamInfo(
                sampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                channels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
                durationUs = durationUs,
                bitrate = bitrate,
                mimeType = mime,
            ).also(onFormat)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: AudioAnalysisFailure) {
            throw error
        } catch (error: Throwable) {
            throw AudioAnalysisFailure.DecodeFailure(error)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun ByteBuffer.toFloatSamples(encoding: Int): FloatArray {
        order(ByteOrder.nativeOrder())
        return when (encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> {
                val values = FloatArray(remaining() / Float.SIZE_BYTES)
                asFloatBuffer().get(values)
                values
            }
            AudioFormat.ENCODING_PCM_8BIT -> FloatArray(remaining()) {
                ((get().toInt() and 0xff) - 128) / 128f
            }
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                val values = FloatArray(remaining() / 3)
                for (index in values.indices) {
                    val b0 = get().toInt() and 0xff
                    val b1 = get().toInt() and 0xff
                    val b2 = get().toInt()
                    val signed = b0 or (b1 shl 8) or (b2 shl 16)
                    values[index] = signed / 8_388_608f
                }
                values
            }
            AudioFormat.ENCODING_PCM_32BIT -> {
                val values = FloatArray(remaining() / Int.SIZE_BYTES)
                for (index in values.indices) values[index] = getInt() / 2_147_483_648f
                values
            }
            else -> {
                val values = FloatArray(remaining() / Short.SIZE_BYTES)
                for (index in values.indices) values[index] = getShort() / 32_768f
                values
            }
        }
    }

    private fun MediaFormat.intOrDefault(key: String, default: Int): Int =
        if (containsKey(key)) getInteger(key) else default

    private fun MediaFormat.longOrDefault(key: String, default: Long): Long =
        if (containsKey(key)) getLong(key) else default

    private companion object {
        const val TIMEOUT_US = 10_000L
    }
}
