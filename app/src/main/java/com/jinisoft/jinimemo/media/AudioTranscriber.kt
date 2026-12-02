package com.jinisoft.jinimemo.media

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale

/**
 * 녹음이 끝난 음성 메모(m4a)를 시스템 기본 언어로 받아씁니다(STT).
 *
 * 녹음은 `MediaRecorder` 가 마이크를 잡고 하고, 다 끝난 파일을 여기서 글자로 바꿉니다.
 * 그래서 녹음과 인식이 마이크를 서로 뺏는 문제가 없습니다.
 *
 * 1. `MediaExtractor`+`MediaCodec` 으로 m4a(AAC)를 PCM 16비트 모노로 풉니다.
 * 2. 안드로이드 13(API 33) 이상: `RecognizerIntent.EXTRA_AUDIO_SOURCE` 파이프로
 *    `SpeechRecognizer` 에 그 PCM 을 넣어 받아씁니다(마이크를 열지 않습니다).
 * 3. 안드로이드 12 이하: 소리를 넣는 API 가 없어 실패를 돌려주고, 화면(ViewModel)이
 *    제미나이 키가 있으면 녹음 파일을 그쪽으로 보내 받아씁니다.
 *
 * 받아쓰기는 결과가 `onResults` 가 아니라 `onPartialResults` 로만 올 때도 있어 둘 다 받습니다.
 */
object AudioTranscriber {

    data class Result(val text: String?, val error: String?)

    private const val TARGET_RATE = 16_000
    private const val TIMEOUT_MS = 25_000L

    /** 이 폰에서 파일 받아쓰기를 할 수 있는지(안드로이드 13 이상 + 음성 인식 서비스). */
    fun canTranscribe(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            SpeechRecognizer.isRecognitionAvailable(context)

    suspend fun transcribe(context: Context, file: File, locale: Locale = Locale.getDefault()): Result {
        if (!canTranscribe(context)) {
            return Result(
                null,
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    "안드로이드 12 이하에서는 녹음 파일을 글로 바꿀 수 없습니다. 녹음은 본문에 넣었습니다."
                } else {
                    "이 폰에 음성 인식 서비스가 없어 받아쓰지 못했습니다. 녹음은 본문에 넣었습니다."
                },
            )
        }
        if (!file.isFile) return Result(null, "녹음 파일을 찾지 못했습니다.")
        val pcm = withContext(Dispatchers.IO) { decodeToPcm(file) }
            ?: return Result(null, "녹음 파일을 읽지 못했습니다. 녹음은 본문에 넣었습니다.")
        val bytes = pcm
        return recognize(context, bytes, locale)
    }

    // -- m4a → PCM --------------------------------------------------------

    /** m4a 의 소리를 16kHz 모노 PCM16 으로 풉니다. */
    fun decodeToPcm(file: File, targetRate: Int = TARGET_RATE): ByteArray? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(file.absolutePath)
            val track = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)
                    ?.startsWith("audio/") == true
            } ?: return null
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)

            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            val samples = ShortList(sampleRate * 10)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var guard = 0
            while (!outputDone && guard++ < 2_000_000) {
                if (!inputDone) {
                    val inputIndex = decoder.dequeueInputBuffer(10_000)
                    if (inputIndex >= 0) {
                        val buffer = decoder.getInputBuffer(inputIndex)
                        if (buffer != null) {
                            val size = extractor.readSampleData(buffer, 0)
                            if (size < 0) {
                                decoder.queueInputBuffer(inputIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }
                val outputIndex = decoder.dequeueOutputBuffer(info, 10_000)
                if (outputIndex >= 0) {
                    val buffer = decoder.getOutputBuffer(outputIndex)
                    if (buffer != null && info.size > 0) {
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        val shortBuffer = buffer.order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val shorts = ShortArray(shortBuffer.remaining())
                        shortBuffer.get(shorts)
                        appendMono(samples, shorts, channels)
                        // 아주 긴 녹음은 10분까지만 풀어 메모리를 지킵니다.
                        if (samples.size > sampleRate * 600) outputDone = true
                    }
                    decoder.releaseOutputBuffer(outputIndex, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                }
            }
            resample(samples, sampleRate, targetRate)
        } catch (e: Exception) {
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    /** 박싱 없이 short 를 쌓는 배열(긴 녹음에서 메모리를 아끼려고 직접 만든 목록). */
    private class ShortList(initial: Int) {
        var data = ShortArray(initial.coerceAtLeast(16))
            private set
        var size = 0
            private set

        fun add(value: Short) {
            if (size == data.size) data = data.copyOf(data.size * 2)
            data[size++] = value
        }
    }

    private fun appendMono(target: ShortList, interleaved: ShortArray, channels: Int) {
        if (channels <= 1) {
            for (sample in interleaved) target.add(sample)
            return
        }
        var index = 0
        while (index + channels <= interleaved.size) {
            var sum = 0
            for (channel in 0 until channels) sum += interleaved[index + channel]
            target.add((sum / channels).toShort())
            index += channels
        }
    }

    /** 선형 보간으로 [targetRate] 로 줄여 PCM16 바이트로 만듭니다(음성 인식은 16k 모노를 가장 잘 받습니다). */
    private fun resample(samples: ShortList, sourceRate: Int, targetRate: Int): ByteArray {
        val total = samples.size
        if (total == 0) return ByteArray(0)
        val ratio = sourceRate.toDouble() / targetRate
        val length = if (sourceRate == targetRate) total else (total / ratio).toInt().coerceAtLeast(1)
        val bytes = ByteArray(length * 2)
        val data = samples.data
        for (index in 0 until length) {
            val value = if (sourceRate == targetRate) {
                data[index].toInt()
            } else {
                val position = index * ratio
                val low = position.toInt().coerceIn(0, total - 1)
                val high = (low + 1).coerceAtMost(total - 1)
                val fraction = position - low
                (data[low] * (1 - fraction) + data[high] * fraction).toInt()
            }.coerceIn(-32768, 32767)
            bytes[index * 2] = (value and 0xFF).toByte()
            bytes[index * 2 + 1] = ((value shr 8) and 0xFF).toByte()
        }
        return bytes
    }

    // -- PCM → 받아쓰기 ----------------------------------------------------

    private suspend fun recognize(context: Context, pcm: ByteArray, locale: Locale): Result {
        if (pcm.isEmpty()) return Result(null, "녹음에 소리가 없어 받아쓰지 못했습니다.")
        val deferred = CompletableDeferred<String?>()
        var lastPartial: String? = null

        val pipe = runCatching { ParcelFileDescriptor.createPipe() }.getOrNull()
            ?: return Result(null, "받아쓰기를 준비하지 못했습니다.")

        val main = Handler(Looper.getMainLooper())
        var recognizerRef: SpeechRecognizer? = null
        var errorMessage: String? = null

        main.post {
            try {
                val created = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
                recognizerRef = created
                created.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}

                    override fun onError(error: Int) {
                        errorMessage = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "말을 알아듣지 못했습니다."
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "녹음에서 말소리를 찾지 못했습니다."
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                "인터넷이 없어 받아쓰지 못했습니다."
                            else -> "받아쓰지 못했습니다(오류 $error)."
                        }
                        if (!deferred.isCompleted) deferred.complete(lastPartial)
                    }

                    override fun onResults(results: Bundle?) {
                        val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()?.trim()
                        if (!deferred.isCompleted) {
                            deferred.complete(text?.takeIf { it.isNotBlank() } ?: lastPartial)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()?.trim()
                        if (!text.isNullOrBlank()) lastPartial = text
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag())
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, locale.toLanguageTag())
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pipe[0])
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, TARGET_RATE)
                }
                created.startListening(intent)
            } catch (e: Exception) {
                errorMessage = "받아쓰기를 시작하지 못했습니다: ${e.message ?: e.javaClass.simpleName}"
                if (!deferred.isCompleted) deferred.complete(null)
            }
        }

        // 소리를 파이프로 흘려보냅니다(인식기가 다 읽고 스스로 끝냅니다).
        // 인식기가 일찍 끝나면 파이프가 막힐 수 있어 따로 흘려보내고 기다리지 않습니다.
        Thread({
            runCatching {
                ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use { stream ->
                    stream.write(pcm)
                    stream.flush()
                }
            }
        }, "jinimemo-stt-feed").apply { isDaemon = true }.start()

        val text = withTimeoutOrNull(TIMEOUT_MS) { deferred.await() } ?: lastPartial
        main.post {
            recognizerRef?.let { created ->
                runCatching { created.stopListening() }
                runCatching { created.destroy() }
            }
        }
        runCatching { pipe[0].close() }

        return if (!text.isNullOrBlank()) {
            Result(text, null)
        } else {
            Result(null, errorMessage ?: "녹음에서 말을 찾지 못했습니다.")
        }
    }
}
