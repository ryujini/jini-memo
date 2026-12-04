package com.jinisoft.jinimemo.nearby

import android.content.Context
import android.os.Build
import java.util.UUID

/** 근거리 전송에서 쓰는 고정 값들. */
object NearbyIds {

    /**
     * 지니메모 근거리 전송 전용 서비스 UUID.
     * 다른 앱·다른 기기는 이 UUID 를 광고하지도 찾지도 않습니다.
     */
    val SERVICE: UUID = UUID.fromString("7f1a5c10-3b2e-4f7a-9c51-6a1d0c720001")

    /** 인사·ACK·완료 같은 작은 주고받기(쓰기 + 알림). */
    val CONTROL: UUID = UUID.fromString("7f1a5c10-3b2e-4f7a-9c51-6a1d0c720002")

    /** 본문 토막(쓰기). */
    val DATA: UUID = UUID.fromString("7f1a5c10-3b2e-4f7a-9c51-6a1d0c720003")

    /** 알림 설정을 켜는 표준 설명자. */
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    const val SERVICE_NAME = "지니메모 근거리 전송"

    /** 수신 대기 알림(조용한 상단 표시). */
    const val NOTIFICATION_CHANNEL = "jinimemo_nearby"
    const val NOTIFICATION_ID_RECEIVING = 4210
    const val NOTIFICATION_ID_ARRIVED = 4211

    /** Wi-Fi Direct 로 이어받을 때 쓰는 임시 폴더. */
    const val TEMP_DIR = "nearby"

    /** 앱이 보내는 신호(수신한 메모를 화면에서 열기). */
    const val ACTION_OPEN_NEARBY_NOTE = "com.jinisoft.jinimemo.action.NEARBY_NOTE"
    const val ACTION_START_RECEIVE = "com.jinisoft.jinimemo.action.START_NEARBY_RECEIVE"
    const val ACTION_STOP_RECEIVE = "com.jinisoft.jinimemo.action.STOP_NEARBY_RECEIVE"
    const val EXTRA_NOTE_ID = "com.jinisoft.jinimemo.extra.NEARBY_NOTE_ID"

    /** 블루투스 이름·광고 이름에 붙는 꼬리(사람이 알아보기 쉽게). */
    fun deviceLabel(context: Context): String {
        val model = Build.MODEL.orEmpty().ifBlank { "Android" }
        return "지니메모·$model"
    }

    /** 화면에 보여 줄 내 폰 이름. */
    fun senderName(context: Context): String {
        val model = Build.MODEL.orEmpty().ifBlank { "폰" }
        return model
    }
}
