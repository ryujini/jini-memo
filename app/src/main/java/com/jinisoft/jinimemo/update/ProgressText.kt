package com.jinisoft.jinimemo.update

/**
 * 다운로드 진행률 글과 막대 값. 전체 크기를 모르면 percent 는 null 입니다.
 *
 * 새 버전 APK 를 미리 받는 [UpdateService] 가 알림바·화면에 같은 글을 쓰려고 씁니다.
 * (v1.1.8 에서 온디바이스 모델 다운로드가 없어져, 이 파일에는 진행률 글 만드는 부분만 남겼습니다.)
 */
data class ProgressText(val label: String, val percent: Float?)

/**
 * 다운로드 진행률 글을 만듭니다(화면·알림바가 같은 글을 씁니다).
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
object DownloadProgress {

    /** 예: `내려받는 중 42% (3MB / 8MB)` */
    fun of(verb: String, done: Long, total: Long): ProgressText {
        if (total <= 0L) return ProgressText("$verb ${size(done)}", null)
        val percent = (done.toFloat() / total).coerceIn(0f, 1f)
        val shown = (done * 100 / total).coerceIn(0, 100)
        return ProgressText("$verb $shown% (${size(done)} / ${size(total)})", percent)
    }

    /** 바이트를 `1MB`·`1.6GB` 처럼 읽기 좋게(1MB = 1,000,000바이트). */
    fun size(bytes: Long): String = when {
        bytes <= 0L -> ""
        bytes >= 1_000_000_000L -> "%.1fGB".format(bytes / 1_000_000_000.0)
        bytes >= 1_000_000L -> "%dMB".format(bytes / 1_000_000L)
        bytes >= 1_000L -> "%dKB".format(bytes / 1_000L)
        else -> "${bytes}B"
    }
}
