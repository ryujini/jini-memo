package com.jinisoft.jinimemo.media

import android.media.AudioAttributes
import android.media.MediaPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** 지금 앱에서 다루고 있는 음성 메모 하나와, 재생 중인지(일시정지 포함). */
data class AudioPlayback(val id: String, val playing: Boolean)

/**
 * 본문에 넣은 음성 메모 하나를 앱 안에서 재생합니다.
 *
 * - 같은 첨부를 다시 누르면 **일시정지**, 한 번 더 누르면 **멈춘 자리에서 이어서 재생**합니다.
 * - 다른 첨부를 누르면 앞의 것은 멈추고 새로 재생합니다.
 * - 화면(본문 카드)은 [state] 를 지켜보다가 재생/일시정지 단추를 바꿉니다.
 */
object AudioPlayer {

    private val _state = MutableStateFlow<AudioPlayback?>(null)
    val state: StateFlow<AudioPlayback?> = _state.asStateFlow()

    private var player: MediaPlayer? = null

    /** 같은 첨부면 재생/일시정지, 다른 첨부면 그 자리에서 새로 재생합니다. 실패하면 false. */
    fun toggle(id: String, file: File): Boolean {
        val current = player
        if (_state.value?.id == id && current != null) {
            return try {
                if (current.isPlaying) {
                    current.pause()
                    _state.value = AudioPlayback(id, playing = false)
                } else {
                    current.start()
                    _state.value = AudioPlayback(id, playing = true)
                }
                true
            } catch (e: Exception) {
                stop()
                false
            }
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
            _state.value = AudioPlayback(id, playing = true)
            true
        } catch (e: Exception) {
            runCatching { created.release() }
            player = null
            _state.value = null
            false
        }
    }

    /** 이 첨부를 다루고 있는지(재생 중이거나 일시정지). */
    fun isActive(id: String): Boolean = _state.value?.id == id

    /** 이 첨부가 지금 소리를 내고 있는지. */
    fun isPlaying(id: String): Boolean =
        _state.value?.let { it.id == id && it.playing } == true

    fun stop() {
        val current = player
        player = null
        _state.value = null
        if (current != null) {
            runCatching { if (current.isPlaying) current.stop() }
            runCatching { current.release() }
        }
    }
}
