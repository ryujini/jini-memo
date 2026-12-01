package com.jinisoft.jinimemo.media

import android.content.Context
import android.media.MediaRecorder
import com.jinisoft.jinimemo.data.BlockItem
import java.io.File

/**
 * 본문 자리에서 바로 녹음하는 음성 메모(`filesDir/media/a_*.m4a`).
 *
 * `MediaRecorder` 는 한 번에 하나만 돌릴 수 있어서, 시작할 때 이전 녹음이 남아 있으면
 * 먼저 정리합니다. 안드로이드 클래스에 기대므로 화면 없이 단위 테스트하지 않고,
 * 실제 녹음·재생은 폰에서 확인합니다.
 */
class VoiceRecorder(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startedAt = 0L

    val isRecording: Boolean get() = recorder != null

    /** 녹음을 시작합니다. 마이크를 열지 못하면 null. */
    @Suppress("DEPRECATION")
    fun start(): File? {
        cancel()
        val target = BlockStore.newAudioFile(context)
        val created = MediaRecorder()
        return try {
            created.setAudioSource(MediaRecorder.AudioSource.MIC)
            created.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            created.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            created.setAudioEncodingBitRate(96_000)
            created.setAudioSamplingRate(44_100)
            created.setOutputFile(target.absolutePath)
            created.prepare()
            created.start()
            recorder = created
            file = target
            startedAt = System.currentTimeMillis()
            target
        } catch (e: Exception) {
            runCatching { created.release() }
            target.delete()
            null
        }
    }

    /** 녹음을 끝내고 (파일, 길이)를 돌려줍니다. 너무 짧거나 실패하면 null. */
    fun stop(): Pair<File, Long>? {
        val current = recorder ?: return null
        val target = file
        val duration = System.currentTimeMillis() - startedAt
        recorder = null
        file = null
        return try {
            current.stop()
            current.release()
            if (target != null && target.isFile && target.length() > 0L) {
                target to duration
            } else {
                target?.delete()
                null
            }
        } catch (e: Exception) {
            runCatching { current.release() }
            target?.delete()
            null
        }
    }

    /** 녹음을 버립니다. */
    fun cancel() {
        val current = recorder ?: return
        recorder = null
        runCatching { current.stop() }
        runCatching { current.release() }
        file?.delete()
        file = null
    }

    /** 녹음한 파일을 본문에 넣을 음성 메모로. */
    fun itemOf(file: File, durationMs: Long): BlockItem = BlockStore.audioItem(file, durationMs)
}
