package com.jinisoft.jinimemo.nearby

import org.junit.Assert.assertEquals
import org.junit.Test

/** 가벼운 메모는 블루투스, 큰 메모·실패는 Wi-Fi Direct 로 가는지 확인합니다. */
class TransportChoiceTest {

    @Test
    fun `글만 있는 작은 메모는 블루투스로 간다`() {
        val transport = TransportChoice.choose(
            payloadBytes = 3_000L,
            hasFiles = false,
            bleFailed = false,
            wifiDirectSupported = true,
        )
        assertEquals(Transport.BLE, transport)
    }

    @Test
    fun `첨부 파일이 있으면 크기와 상관없이 Wi-Fi Direct 로 간다`() {
        val transport = TransportChoice.choose(
            payloadBytes = 200_000L,
            hasFiles = true,
            bleFailed = false,
            wifiDirectSupported = true,
        )
        assertEquals(Transport.WIFI_DIRECT, transport)
    }

    @Test
    fun `파일은 없어도 기준 크기를 넘으면 Wi-Fi Direct 로 간다`() {
        val transport = TransportChoice.choose(
            payloadBytes = TransportChoice.BLE_LIMIT_BYTES + 1,
            hasFiles = false,
            bleFailed = false,
            wifiDirectSupported = true,
        )
        assertEquals(Transport.WIFI_DIRECT, transport)
    }

    @Test
    fun `블루투스로 보내다 실패하면 Wi-Fi Direct 로 다시 시도한다`() {
        val transport = TransportChoice.choose(
            payloadBytes = 1_000L,
            hasFiles = false,
            bleFailed = true,
            wifiDirectSupported = true,
        )
        assertEquals(Transport.WIFI_DIRECT, transport)
    }

    @Test
    fun `Wi-Fi Direct 를 못 쓰는 폰이면 큰 메모도 블루투스로 보낸다`() {
        val transport = TransportChoice.choose(
            payloadBytes = 5_000_000L,
            hasFiles = true,
            bleFailed = true,
            wifiDirectSupported = false,
        )
        assertEquals(Transport.BLE, transport)
    }

    @Test
    fun `기준 크기 바로 아래는 블루투스다`() {
        val transport = TransportChoice.choose(
            payloadBytes = TransportChoice.BLE_LIMIT_BYTES,
            hasFiles = false,
            bleFailed = false,
            wifiDirectSupported = true,
        )
        assertEquals(Transport.BLE, transport)
    }
}
