package com.jinisoft.jinimemo.nearby

/**
 * 이어받기와 중복 방지.
 *
 * 받는 쪽은 "여기까지는 확실히 받았다"는 위치([ReceivePlan.nextOffset])를 들고 있습니다.
 * 연결이 끊겼다 다시 붙으면 이 위치를 보내는 쪽에 알려 주고, 그다음 토막부터 받습니다.
 * 이미 받은 자리와 겹치는 토막은 겹친 부분만 건너뛰고 나머지만 붙입니다.
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
object Receive {

    /** 새로 받을 수 있음. */
    const val ACCEPT = 0

    /** 이미 받은 자리(전부 겹침) — 그냥 무시. */
    const val DUPLICATE = 1

    /** 중간이 비어 있음 — 받은 위치부터 다시 보내 달라고 해야 함. */
    const val GAP = 2

    /** 전체 크기를 넘어섬. */
    const val OVERRUN = 3

    /** 보낼 것이 없음(길이 0). */
    const val EMPTY = 4

    data class Plan(
        /** [ACCEPT]·[DUPLICATE]·[GAP]·[OVERRUN]·[EMPTY] */
        val code: Int,
        /** 토막 앞에서 건너뛸 바이트 수(이미 받은 부분). */
        val skip: Int,
        /** 실제로 쓸 바이트 수. */
        val length: Int,
        /** 이 토막을 반영한 뒤의 위치(무시했으면 지금 위치 그대로). */
        val nextOffset: Long,
    ) {
        val accepted: Boolean get() = code == ACCEPT
    }

    /**
     * [goodOffset] 까지 받은 상태에서 [offset] 자리의 [length] 바이트 토막이 왔을 때
     * 어떻게 할지 정합니다.
     */
    fun plan(goodOffset: Long, totalBytes: Long, offset: Long, length: Int): Plan {
        if (length <= 0) return Plan(EMPTY, 0, 0, goodOffset)
        if (offset > goodOffset) return Plan(GAP, 0, 0, goodOffset)
        if (offset < 0L) return Plan(GAP, 0, 0, goodOffset)
        val end = offset + length
        if (end <= goodOffset) return Plan(DUPLICATE, 0, 0, goodOffset)
        val skip = (goodOffset - offset).toInt().coerceIn(0, length)
        val write = length - skip
        val next = goodOffset + write
        if (next > totalBytes) return Plan(OVERRUN, skip, write, goodOffset)
        return Plan(ACCEPT, skip, write, next)
    }

    /** 진행률(0~1). 전체 크기를 모르면 0. */
    fun progress(goodOffset: Long, totalBytes: Long): Float {
        if (totalBytes <= 0L) return 0f
        return (goodOffset.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
    }
}

/**
 * 이미 받은 전송을 기억해, 같은 전송이 다시 와도 두 번 저장하지 않습니다.
 *
 * 전송 번호(transferId)는 보내는 쪽이 전송마다 새로 만듭니다. 앱을 껐다 켜도 기억하도록
 * 부르는 쪽이 저장소(SharedPreferences)에 [snapshot] 을 남겨 둡니다.
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
class TransferLedger(
    initial: Collection<String> = emptyList(),
    private val capacity: Int = 200,
) {

    private val order = ArrayDeque<String>()

    init {
        initial.forEach { remember(it) }
    }

    fun isDuplicate(transferId: String): Boolean = order.contains(transferId)

    /** 기억해 두고, 저장소에 남길 최신 목록을 돌려줍니다(오래된 것부터 버림). */
    fun remember(transferId: String): List<String> {
        if (transferId.isBlank()) return snapshot()
        order.remove(transferId)
        order.addLast(transferId)
        while (order.size > capacity) order.removeFirst()
        return snapshot()
    }

    fun snapshot(): List<String> = order.toList()
}
