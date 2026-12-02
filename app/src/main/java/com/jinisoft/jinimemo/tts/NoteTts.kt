package com.jinisoft.jinimemo.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.jinisoft.jinimemo.net.NetworkGate
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

/**
 * 메모 읽어 주기.
 *
 * 1) 먼저 **Microsoft Edge 신경망 음성**(ko-KR-SunHiNeural)으로 읽습니다. 사람이 읽는 것에 가까운
 *    목소리이고 API 키가 필요 없습니다. [EdgeTts] 가 MP3 를 받아 오면 MediaPlayer 로 재생합니다.
 * 2) 네트워크가 없거나 8초 안에 오디오를 받지 못하면 **기기 TTS** 로 조용히 넘어갑니다.
 *
 * 멈춤은 재생 중인 MediaPlayer, 진행 중인 WebSocket, 기기 TTS 를 한꺼번에 끄고 임시 MP3 를 지웁니다.
 */
class NoteTts(
    context: Context,
    private val onState: (speaking: Boolean, voice: String?, error: String?) -> Unit,
) {

    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val edge by lazy { EdgeTts(appContext) }

    private var engine: TextToSpeech? = null
    private var engineReady = false
    private var queued: String? = null

    private var player: MediaPlayer? = null
    private var audioFile: File? = null

    private var session = 0

    var speaking: Boolean = false
        private set

    /** 지금 읽어 주는 목소리 이름(화면 표시용). */
    var voiceLabel: String = ""
        private set

    /** 마지막 실패 이유. */
    var lastError: String? = null
        private set

    fun init() {
        if (engine != null) return
        engine = TextToSpeech(appContext) { status ->
            val tts = engine
            if (status != TextToSpeech.SUCCESS || tts == null) {
                lastError = "이 기기의 읽어 주기(TTS)를 시작하지 못했습니다."
                return@TextToSpeech
            }
            val result = try {
                tts.setLanguage(Locale.KOREAN)
            } catch (t: Throwable) {
                TextToSpeech.LANG_NOT_SUPPORTED
            }
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                lastError = "한국어 음성이 설치되어 있지 않습니다. 폰 설정 > 언어 및 입력 > 텍스트 음성 변환에서 한국어를 내려받아 주세요."
                return@TextToSpeech
            }
            try {
                tts.setSpeechRate(1.02f)
                tts.setPitch(1.0f)
            } catch (t: Throwable) {
            }
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit

                override fun onDone(utteranceId: String?) {
                    if (utteranceId == END_MARKER) {
                        main.post {
                            if (speaking) {
                                speaking = false
                                onState(false, voiceLabel, null)
                            }
                        }
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    main.post {
                        speaking = false
                        onState(false, voiceLabel, "읽어 주기를 마치지 못했습니다.")
                    }
                }
            })
            engineReady = true
            queued?.let { pending ->
                queued = null
                speakWithEngine(pending, ++session)
            }
        }
    }

    /** [text] 를 읽습니다. 이미 읽고 있으면 멈추고 새로 시작합니다. */
    fun speak(text: String) {
        val body = text.trim().take(MAX_CHARS)
        if (body.isEmpty()) {
            onState(false, null, "읽을 내용이 없습니다.")
            return
        }
        stopInternal()
        val token = ++session
        speaking = true
        voiceLabel = ""
        lastError = null
        onState(true, "음성 준비 중…", null)

        worker.execute {
            // '외부 인터넷 연결 허용'이 꺼져 있으면 신경망 음성(Edge)을 부르지 않고 바로 기기 TTS 로.
            val file = if (NetworkGate.isAllowed) {
                try {
                    edge.synthesize(body, EDGE_TIMEOUT_MS)
                } catch (t: Throwable) {
                    null
                }
            } else {
                null
            }
            main.post {
                if (token != session) {
                    file?.delete()
                    return@post
                }
                if (file != null) {
                    if (startPlayer(file, token)) return@post
                    file.delete()
                }
                // 신경망 음성을 못 받으면 기기 TTS 로.
                if (engineReady) {
                    speakWithEngine(body, token)
                } else {
                    queued = body
                    speaking = false
                    onState(false, null, "읽어 주기를 준비하는 중입니다. 잠시 뒤 다시 눌러 주세요.")
                }
            }
        }
    }

    fun stop() {
        if (!speaking && player == null) return
        stopInternal()
        speaking = false
        onState(false, voiceLabel, null)
    }

    fun release() {
        stopInternal()
        speaking = false
        try {
            engine?.shutdown()
        } catch (t: Throwable) {
        }
        engine = null
        engineReady = false
        edge.cleanupTemp()
        worker.shutdownNow()
    }

    private fun startPlayer(file: File, token: Int): Boolean = try {
        val media = MediaPlayer()
        media.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        media.setDataSource(file.absolutePath)
        media.setOnCompletionListener {
            main.post {
                if (token == session) {
                    speaking = false
                    voiceLabel = EdgeTts.VOICE_LABEL
                    onState(false, voiceLabel, null)
                }
                releasePlayer()
            }
        }
        media.setOnErrorListener { _, _, _ ->
            main.post {
                if (token == session) {
                    speaking = false
                    onState(false, voiceLabel, "음성을 재생하지 못했습니다.")
                }
                releasePlayer()
            }
            true
        }
        media.prepare()
        media.start()
        player = media
        audioFile = file
        voiceLabel = EdgeTts.VOICE_LABEL
        onState(true, voiceLabel, null)
        true
    } catch (t: Throwable) {
        releasePlayer()
        false
    }

    private fun speakWithEngine(text: String, token: Int) {
        val tts = engine ?: return
        if (token != session) return
        voiceLabel = "기기 음성"
        val chunks = chunk(text)
        chunks.forEachIndexed { index, chunk ->
            val id = if (index == chunks.lastIndex) END_MARKER else "jm_${token}_$index"
            tts.speak(chunk, if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, id)
        }
        speaking = true
        onState(true, voiceLabel, null)
    }

    private fun stopInternal() {
        try {
            engine?.stop()
        } catch (t: Throwable) {
        }
        try {
            edge.cancel()
        } catch (t: Throwable) {
        }
        releasePlayer()
    }

    private fun releasePlayer() {
        try {
            player?.stop()
        } catch (t: Throwable) {
        }
        try {
            player?.release()
        } catch (t: Throwable) {
        }
        player = null
        audioFile?.delete()
        audioFile = null
    }

    private fun chunk(text: String): List<String> {
        if (text.length <= CHUNK) return listOf(text)
        val out = mutableListOf<String>()
        var start = 0
        while (start < text.length) {
            var end = minOf(start + CHUNK, text.length)
            if (end < text.length) {
                val cut = text.lastIndexOfAny(charArrayOf('.', '!', '?', '\n'), end - 1)
                if (cut > start + CHUNK / 3) end = cut + 1
            }
            out += text.substring(start, end)
            start = end
        }
        return out
    }

    private companion object {
        const val EDGE_TIMEOUT_MS = 8000L
        const val MAX_CHARS = 4000
        const val CHUNK = 700
        const val END_MARKER = "jm_end"
    }
}
