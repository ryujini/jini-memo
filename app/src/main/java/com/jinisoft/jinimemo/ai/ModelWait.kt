package com.jinisoft.jinimemo.ai

import kotlinx.coroutines.withTimeoutOrNull

/**
 * ML Kit 처럼 '응답이 올 때까지 기다리는' 일에 시간 제한을 겁니다 (v1.1.4, 요구사항 1).
 *
 * 손글씨 인식 모델을 내려받을 때 기기·Google Play 서비스가 응답을 주지 않으면 `await()` 가
 * 영영 돌아오지 않아, 화면에 "손글씨 인식 모델을 처음 한 번 내려받는 중입니다…" 가 무한히
 * 남았습니다. [withTimeoutOrNull] 로 기다리다 지나면 null 을 돌려주어, 부른 쪽이 '실패'로
 * 다루고 진행 표시를 지울 수 있게 합니다.
 *
 * - 시간이 지나면 null (예외를 던지지 않음)
 * - 그 밖의 예외는 그대로 올라갑니다(부른 쪽에서 처리)
 * - 코루틴 취소는 그대로 취소로 남습니다
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
suspend fun <T> awaitWithin(millis: Long, block: suspend () -> T): T? =
    withTimeoutOrNull(millis) { block() }

/** 손글씨 인식 모델의 상태 확인·내려받기를 기다려 주는 시간(ms). */
const val HANDWRITING_MODEL_TIMEOUT_MS = 25_000L

/** 손글씨 모델로 글자를 읽는 데 기다려 주는 시간(ms). 폰 안 계산이라 넉넉히 잡아도 짧습니다. */
const val HANDWRITING_RECOGNIZE_TIMEOUT_MS = 20_000L

/** 모델이 제한 시간 안에 응답하지 않았을 때의 안내. */
const val MODEL_TIMEOUT_MESSAGE =
    "손글씨 인식 모델이 응답하지 않습니다(25초). 인터넷 연결과 Google Play 서비스를 확인한 뒤 다시 시도해 주세요."

/** 모델을 내려받지 못했을 때의 안내. */
const val MODEL_DOWNLOAD_FAILED_MESSAGE =
    "손글씨 인식 모델을 내려받지 못했습니다. 인터넷 연결과 Google Play 서비스를 확인한 뒤 다시 시도해 주세요."

/** 글자를 읽는 데 너무 오래 걸렸을 때의 안내. */
const val RECOGNIZE_TIMEOUT_MESSAGE =
    "손글씨를 읽는 데 시간이 너무 오래 걸렸습니다. 잠시 뒤 다시 시도해 주세요."
