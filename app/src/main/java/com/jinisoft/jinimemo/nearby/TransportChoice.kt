package com.jinisoft.jinimemo.nearby

/** 보내는 길. */
enum class Transport(val label: String) {
    /** 블루투스 저전력(GATT). 시스템 연결 창 없이 바로 보냅니다. */
    BLE("블루투스"),

    /** Wi-Fi Direct 로 두 폰을 직접 잇고 소켓으로 보냅니다. */
    WIFI_DIRECT("Wi-Fi Direct"),
}

/**
 * 이 메모를 어느 길로 보낼지 정합니다.
 *
 * - 사진·손글씨·첨부 파일이 붙은 큰 메모는 Wi-Fi Direct.
 * - 글과 작은 JSON 만 있는 가벼운 메모는 BLE(연결 수락 창 없이 자동).
 * - BLE 로 보내다 실패했으면 Wi-Fi Direct 로 다시 시도.
 * - Wi-Fi Direct 를 쓸 수 없는 폰이면 큰 메모도 BLE 로(느리지만 보냅니다).
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
object TransportChoice {

    /** BLE 로 보낼 수 있는 최대 크기. 이보다 크면 Wi-Fi Direct 로 넘어갑니다. */
    const val BLE_LIMIT_BYTES = 16L * 1024L

    /**
     * @param payloadBytes 보낼 전체 바이트(메모 JSON + 첨부 파일)
     * @param hasFiles 첨부 파일(동영상·음성·문서) 바이트가 들어 있는지
     * @param bleFailed 방금 BLE 로 보내다 실패했는지
     * @param wifiDirectSupported 이 폰이 Wi-Fi Direct 를 쓸 수 있는지
     */
    fun choose(
        payloadBytes: Long,
        hasFiles: Boolean,
        bleFailed: Boolean,
        wifiDirectSupported: Boolean,
    ): Transport = when {
        !wifiDirectSupported -> Transport.BLE
        bleFailed -> Transport.WIFI_DIRECT
        hasFiles -> Transport.WIFI_DIRECT
        payloadBytes > BLE_LIMIT_BYTES -> Transport.WIFI_DIRECT
        else -> Transport.BLE
    }
}
