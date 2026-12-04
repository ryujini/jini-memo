package com.jinisoft.jinimemo.nearby

/**
 * 블루투스 한 번 쓰기에 담을 수 있는 본문 크기를 셉니다.
 *
 * 한 번에 쓸 수 있는 양은 연결할 때 맞춘 MTU 에서 3바이트를 뺀 값입니다.
 * 그 안에 우리 프레임의 첫머리(10) + 위치(8) + GCM 인증표(16)가 함께 들어가야 하므로
 * 본문은 `(MTU - 3) - 34` 바이트까지입니다.
 *
 * MTU 를 키우지 못한 폰(기본 23)에서는 프레임 자체가 들어가지 않으므로
 * 억지로 보내지 않고 Wi-Fi Direct 로 넘어갑니다.
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
object BleChunk {

    /** 프레임 첫머리(10) + 위치(8) + GCM 인증표(16). */
    const val FRAME_OVERHEAD = 34

    /** 한 번 쓰기의 최대 값 크기(MTU - 3). */
    fun capacity(mtu: Int): Int = mtu - 3

    /** 이 MTU 로 프레임을 실어 보낼 수 있는지. */
    fun usable(mtu: Int): Boolean = capacity(mtu) >= FRAME_OVERHEAD + MIN_BODY

    /**
     * 한 토막의 본문 크기. 보낼 수 없으면 0.
     */
    fun chunkSize(mtu: Int): Int {
        if (!usable(mtu)) return 0
        return (capacity(mtu) - FRAME_OVERHEAD).coerceAtLeast(MIN_BODY)
    }

    /** 잘게 나눠도 최소 이만큼은 담아야 너무 느려지지 않습니다. */
    const val MIN_BODY = 16
}
