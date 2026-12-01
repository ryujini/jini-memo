package com.jinisoft.jinimemo.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * 진행 표시([NotesUiState.busyLabel])를 켜고, 무슨 일이 있어도 끄고 나옵니다 (v1.1.4, 요구사항 1).
 *
 * 손글씨 모델을 기다리는 일이 시간 초과·예외·취소로 끝나도 `finally` 에서 반드시 지우므로,
 * "읽는 중…" 같은 안내가 화면에 계속 남아 돌지 않습니다.
 *
 * 안드로이드 클래스에 기대지 않아 단위 테스트로 확인합니다.
 */
suspend fun <T> MutableStateFlow<NotesUiState>.withBusy(label: String?, block: suspend () -> T): T {
    if (label != null) update { it.copy(busyLabel = label) }
    try {
        return block()
    } finally {
        update { it.copy(busyLabel = null) }
    }
}
