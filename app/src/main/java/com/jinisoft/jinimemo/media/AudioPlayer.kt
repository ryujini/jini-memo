package com.jinisoft.jinimemo.media

import android.media.AudioAttributes
import android.media.MediaPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * 본문에 넣은 음성 메모 하나를 앱 안에서 재생합니다.
 *
 * 화면(본문 카드)은 [playingId] 를 지켜보다가 그 첨부의 재생/멈춤 단추를 바꿉니다.
 * 한 번에 하나만 재생하고, 다른 것을 누르면 앞의 것은 멈춥니다.
 */
object AudioPlayer {

    private val _playingId = MutableStateFlow<String?>(null)
    val playingId: StateFlow<String?> = _playingId.asStateFlow()

    private var player: MediaPlayer? = null

    /** 같은 첨부를 다시 누르면 멈추고, 다른 첨부면 그 자리에서 재생합니다. */
    fun toggle(id: String, file: File): Boolean {
        if (_playingId.value == id) {
            stop()
            return true
        }
        stop()
        val created = MediaPlayer()
        return try {
            created.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            created.setDataSource(file.absolutePath)
            created.setOnCompletionListener { stop() }
            created.setOnErrorListener { _, _, _ ->
                stop()
                true
            }
            created.prepare()
            created.start()
            player = created
            _playingId.value = id
            true
        } catch (e: Exception) {
            runCatching { created.release() }
            player = null
            _playingId.value = null
            false
        }
    }

    /** 지금 재생 중인 첨부가 [id] 인지. */
    fun isPlaying(id: String): Boolean = _playingId.value == id

    fun stop() {
        val current = player
        player = null
        _playingId.value = null
        if (current != null) {
            runCatching { if (current.isPlaying) current.stop() }
            runCatching { current.release() }
        }
    }
}
