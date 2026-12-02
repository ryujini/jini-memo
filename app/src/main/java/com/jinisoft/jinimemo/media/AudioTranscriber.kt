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
import com.jinisoft.jinimemo.net.NetworkGate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
 * 1. `MediaExtractor`+`MediaCodec` 으로 m4a(AAC)를 PCM 16비트 모노 16kHz 로 풉니다.
 * 2. 안드로이드 13(API 33) 이상: `RecognizerIntent.EXTRA_AUDIO_SOURCE` 파이프로
 *    `SpeechRecognizer` 에 그 PCM 을 넣어 받아씁니다(마이크를 열지 않습니다).
 * 3. 안드로이드 12 이하: 소리를 넣는 API 가 없어 실패를 돌려주고, 화면(ViewModel)이
 *    제미나이 키가 있으면 녹음 파일을 그쪽으로 보내 받아씁니다.
 *
 * v1.1.8 부터는 **녹음을 7초 안팎 조각으로 나눠 조각마다 인식**합니다([SttChunking]).
 * 예전에는 긴 녹음을 한 번에 밀어 넣어 10초를 넘으면 Google 음성 서비스가
 * `ERROR_NETWORK`("인터넷 연결 안 됨")로 끝났습니다. 조각으로 나누면 길이와 상관없이
 * 끝까지 받아쓸 수 있고, 조각 하나가 실패해도 나머지 글자는 살립니다.
 *
 * '외부 인터넷 연결 허용'이 꺼져 있으면 인식(클라우드 음성 서비스)을 부르지 않고 안내만 돌려줍니다.
 */
object AudioTranscriber {

    data class Result(val text: String?, val error: String?)

    const val TARGET_RATE = 16_000

    /** 조각 하나를 기다려 주는 시간(ms). 조각이 짧아 20초면 넉넉합니다. */
    private const val CHUNK_TIMEOUT_MS = 20_000L

    /** 조각 사이에 잠깐 쉬어 인식기를 새로 만드는 시간을 줍니다. */
    private const val BETWEEN_CHUNKS_MS = 120L

    /** 이 폰에서 파일 받아쓰기를 할 수 있는지(안드로이드 13 이상 + 음성 인식 서비스). */
    fun canTranscribe(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            SpeechRecognizer.isRecognitionAvailable(context)

    /**
     * 녹음 파일을 글로 바꿉니다.
     *
     * @param onProgress 조각을 몇 개 중 몇 개 끝냈는지(화면에 "3/5" 처럼 보여 줍니다).
     */
    suspend fun transcribe(
        context: Context,
        file: File,
        locale: Locale = Locale.getDefault(),
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Result {
        if (NetworkGate.isBlocked) {
            return Result(null, NetworkGate.blockedMessage("음성 받아쓰기"))
        }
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
        if (pcm.isEmpty()) return Result(null, "녹음에 소리가 없어 받아쓰지 못했습니다.")

        val chunks = withContext(Dispatchers.Default) { SttChunking.split(pcm, TARGET_RATE) }
        val pieces = mutableListOf<String>()
        var lastError: String? = null
        var networkError = false

        onProgress(0, chunks.size)
        for ((index, chunk) in chunks.withIndex()) {
            if (NetworkGate.isBlocked) {
                lastError = NetworkGate.blockedMessage("음성 받아쓰기")
                break
            }
            val result = recognizeChunk(context, chunk, locale)
            val text = result.text?.trim().orEmpty()
            if (text.isNotEmpty()) {
                pieces += text
            } else {
                val error = result.error
                if (error != null) {
                    lastError = error
                    if (error.contains("인터넷")) networkError = true
                    // 인터넷 문제로 끊긴 조각은 한 번 더 해 봅니다.
                    if (networkError && !NetworkGate.isBlocked) {
                        delay(BETWEEN_CHUNKS_MS * 3)
                        val retry = recognizeChunk(context, chunk, locale)
                        val retryText = retry.text?.trim().orEmpty()
                        if (retryText.isNotEmpty()) {
                            pieces += retryText
                            lastError = null
                            networkError = false
                        } else {
                            lastError = retry.error ?: lastError
                            networkError = retry.error?.contains("인터넷") == true
                        }
                    }
                }
            }
            onProgress(index + 1, chunks.size)
            if (index < chunks.lastIndex) delay(BETWEEN_CHUNKS_MS)
            // 인터넷이 완전히 막힌 것이면 나머지 조각도 같으므로 그만둡니다.
            if (networkError && pieces.isEmpty() && chunks.size > 1) break
        }

        val joined = pieces.joinToString(" ").replace(Regex("\\s+"), " ").trim()
        if (joined.isNotEmpty()) {
            // 글자는 살렸습니다. 조각 일부가 빠졌으면 그 사실만 조용히 안내합니다.
            return Result(joined, null)
        }
        return Result(null, lastError ?: "녹음에서 말을 찾지 못했습니다.")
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

    // -- PCM 조각 → 받아쓰기 -------------------------------------------------

    /**
     * 조각 하나를 `SpeechRecognizer` 에 넣고 결과를 기다립니다.
     * 이 호출마다 인식기를 새로 만들어, 앞 조각의 상태가 다음 조각에 영향을 주지 않게 합니다.
     */
    private suspend fun recognizeChunk(context: Context, pcm: ByteArray, locale: Locale): Result {
        if (pcm.isEmpty()) return Result(null, null)
        val deferred = CompletableDeferred<String?>()
        var lastPartial: String? = null

        val pipe = runCatching { ParcelFileDescriptor.createPipe() }.getOrNull()
            ?: return Result(null, "받아쓰기를 준비하지 못했습니다.")

        val main = Handler(Looper.getMainLooper())
        var recognizerRef: SpeechRecognizer? = null
        var errorMessage: String? = null
        val appContext = context.applicationContext

        main.post {
            try {
                val created = SpeechRecognizer.createSpeechRecognizer(appContext)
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
                                "인터넷 연결이 불안정해 받아쓰지 못했습니다."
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

        val text = withTimeoutOrNull(CHUNK_TIMEOUT_MS) { deferred.await() } ?: lastPartial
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
