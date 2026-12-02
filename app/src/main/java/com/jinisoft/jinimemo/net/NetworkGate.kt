package com.jinisoft.jinimemo.net

/**
 * '외부 인터넷 연결 허용' 설정(설정 › 인터넷).
 *
 * 기본값은 **허용(ON)** 입니다. 사용자가 끄면(OFF) 앱이 밖으로 나가는 모든 요청 —
 * 제미나이 API, Google 드라이브 동기화·로그인, 자동 업데이트 확인, 온라인 음성 인식(STT),
 * 온라인 읽어 주기(Edge TTS), 손글씨 인식 모델 내려받기 — 을 하지 않고, 폰 안에서 되는 일
 * (메모 쓰기·열기·편집·저장, 기본 요약, 기기 TTS, 폰 캘린더)만 합니다.
 *
 * 값은 [com.jinisoft.jinimemo.settings.SettingsStore] 가 읽고 저장할 때마다 여기에 옮겨 둡니다.
 * 화면·서비스가 같은 앱 프로세스 안에서 도므로, 이 객체 하나로 지금 상태를 함께 봅니다.
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
object NetworkGate {

    /** 꺼져 있을 때 화면에 보여 줄 안내. */
    const val BLOCKED_MESSAGE =
        "외부 인터넷 연결이 꺼져 있습니다. 설정 › 인터넷에서 '외부 인터넷 연결 허용'을 켜면 " +
            "제미나이·드라이브 동기화·업데이트 확인을 다시 쓸 수 있습니다."

    /** 꺼져 있을 때, 그 기능이 폰 안에서 안 되는 일이면 덧붙이는 안내. */
    fun blockedMessage(feature: String): String =
        "외부 인터넷 연결이 꺼져 있어 $feature 을(를) 할 수 없습니다. " +
            "설정 › 인터넷에서 '외부 인터넷 연결 허용'을 켜 주세요."

    @Volatile
    private var allowed: Boolean = true

    /** 지금 외부 인터넷 연결을 허용했는지. */
    val isAllowed: Boolean get() = allowed

    /** 외부 인터넷 연결이 막혀 있는지. */
    val isBlocked: Boolean get() = !allowed

    /** 설정 값이 바뀔 때마다 옮겨 둡니다. */
    fun set(allow: Boolean) {
        allowed = allow
    }

    /** 테스트가 끝난 뒤 기본값(허용)으로 되돌립니다. */
    fun reset() {
        allowed = true
    }
}
