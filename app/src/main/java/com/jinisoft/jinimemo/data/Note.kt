package com.jinisoft.jinimemo.data

/**
 * 메모 한 건.
 *
 * 로컬 SQLite 와 Google 드라이브(appDataFolder)에 같은 모양으로 저장됩니다.
 * - [updatedAt] 은 마지막으로 고친 시각(밀리초). 두 곳을 합칠 때 최신 쪽이 이깁니다.
 * - [deleted] 는 삭제 표시(무덤돌). 폰과 드라이브에서 같이 지우려면 행을 지우는 대신
 *   이 값을 true 로 두고 updatedAt 을 올립니다.
 * - [ink] 는 손글씨 획(JSON). [ocrText] 는 손글씨에서 뽑아낸 글자로, 목록 검색에 쓰입니다.
 * - [image] 는 첨부한 사진 한 장(작게 줄인 JPEG 의 base64), [imageText] 는 그 사진에서 뽑은 글자.
 * - [locked]/[pinHash] 는 메모 잠금. PIN 원문이 아니라 소금을 섞은 해시만 저장합니다.
 */
data class Note(
    val id: String,
    val title: String = "",
    val content: String = "",
    val ink: String = "",
    val ocrText: String = "",
    val image: String = "",
    val imageText: String = "",
    val locked: Boolean = false,
    val pinHash: String = "",
    val updatedAt: Long = 0L,
    val deleted: Boolean = false,
) {
    /** 실제로 저장할 내용이 있는지 (빈 새 메모인지) 확인할 때 씁니다. */
    val isEmpty: Boolean
        get() = title.isBlank() && content.isBlank() && ink.isBlank() && ocrText.isBlank() &&
            image.isBlank() && imageText.isBlank()

    /** 손글씨가 있는 메모인지. */
    val hasInk: Boolean get() = Ink.hasStrokes(ink)

    /** 암호가 걸린 메모인지. */
    val isLocked: Boolean get() = Pin.isLocked(locked, pinHash)
}
