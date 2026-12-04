package com.jinisoft.jinimemo.nearby

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 지금 누가 무엇을 하고 있는지. */
enum class NearbyRole { NONE, SENDER, RECEIVER }

/** 전송 단계. */
enum class NearbyPhase {
    IDLE,
    /** 주변에서 상대 폰을 찾는 중. */
    SEARCHING,
    /** 찾았고 잇는 중. */
    CONNECTING,
    /** 보내거나 받는 중. */
    TRANSFERRING,
    DONE,
    FAILED,
}

/**
 * 화면 가장자리 불빛(Edge Lighting)과 안내 문구가 함께 보는 상태.
 *
 * 보내는 쪽·받는 쪽·화면 어디서든 같은 값을 보도록 앱 안에 하나만 둡니다.
 */
data class NearbyUi(
    val phase: NearbyPhase = NearbyPhase.IDLE,
    val role: NearbyRole = NearbyRole.NONE,
    /** 0~1 */
    val progress: Float = 0f,
    /** 보내는 메모 제목 등 한 줄 설명. */
    val title: String = "",
    val message: String = "",
    val transport: Transport? = null,
    /** 받은 메모 ID(완료 뒤 바로 열 때). */
    val noteId: String? = null,
    /** 단계가 바뀔 때마다 올라가는 번호(애니메이션을 처음부터 다시 그릴 때). */
    val seq: Long = 0L,
) {
    val active: Boolean
        get() = phase == NearbyPhase.SEARCHING || phase == NearbyPhase.CONNECTING ||
            phase == NearbyPhase.TRANSFERRING

    val finished: Boolean get() = phase == NearbyPhase.DONE || phase == NearbyPhase.FAILED
}

/**
 * 근거리 전송의 상태 저장소. 서비스(받는 쪽)와 화면(보내는 쪽)이 같은 값을 봅니다.
 */
object NearbyEngine {

    private val _state = MutableStateFlow(NearbyUi())
    val state: StateFlow<NearbyUi> = _state.asStateFlow()

    @Synchronized
    fun begin(role: NearbyRole, title: String, message: String = "") {
        _state.value = NearbyUi(
            phase = NearbyPhase.SEARCHING,
            role = role,
            title = title,
            message = message,
            seq = _state.value.seq + 1,
        )
    }

    @Synchronized
    fun phase(phase: NearbyPhase, message: String = "", transport: Transport? = null) {
        val current = _state.value
        _state.value = current.copy(
            phase = phase,
            message = message.ifBlank { current.message },
            transport = transport ?: current.transport,
            seq = if (phase == current.phase) current.seq else current.seq + 1,
        )
    }

    @Synchronized
    fun progress(progress: Float, message: String = "") {
        val current = _state.value
        _state.value = current.copy(
            phase = NearbyPhase.TRANSFERRING,
            progress = progress.coerceIn(0f, 1f),
            message = message.ifBlank { current.message },
        )
    }

    /** 받는 쪽에서 진행 상황을 알릴 때. */
    @Synchronized
    fun updateReceiver(progress: Float, message: String = "") {
        val current = _state.value
        val phase = if (progress >= 1f) NearbyPhase.DONE else NearbyPhase.TRANSFERRING
        _state.value = current.copy(
            role = if (current.role == NearbyRole.SENDER) current.role else NearbyRole.RECEIVER,
            phase = phase,
            progress = progress.coerceIn(0f, 1f),
            message = message.ifBlank { current.message },
            seq = if (phase == current.phase) current.seq else current.seq + 1,
        )
    }

    @Synchronized
    fun complete(message: String, noteId: String? = null) {
        val current = _state.value
        _state.value = current.copy(
            phase = NearbyPhase.DONE,
            progress = 1f,
            message = message,
            noteId = noteId,
            seq = current.seq + 1,
        )
    }

    @Synchronized
    fun fail(message: String) {
        val current = _state.value
        _state.value = current.copy(
            phase = NearbyPhase.FAILED,
            message = message,
            seq = current.seq + 1,
        )
    }

    @Synchronized
    fun reset() {
        _state.value = NearbyUi(seq = _state.value.seq + 1)
    }
}
