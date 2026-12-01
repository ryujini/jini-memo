package com.jinisoft.jinimemo.data

/**
 * 메모 한 건.
 *
 * 로컬 SQLite 와 Google 드라이브(appDataFolder)에 같은 모양으로 저장됩니다.
 * - [updatedAt] 은 마지막으로 고친 시각(밀리초). 두 곳을 합칠 때 최신 쪽이 이깁니다.
 * - [deleted] 는 삭제 표시(무덤돌). 폰과 드라이브에서 같이 지우려면 행을 지우는 대신
 *   이 값을 true 로 두고 updatedAt 을 올립니다.
 * - [ink] 는 손글씨 획(JSON). [ocrText] 는 손글씨에서 뽑아낸 글자로, 목록 검색에 쓰입니다.
 * - [image] 는 첨부한 첫 사진(작게 줄인 JPEG 의 base64), [imageText] 는 그 사진에서 뽑은 글자.
 *   v1.1.3 부터 사진 여러 장과 동영상을 붙일 수 있어, 첫 사진만 여기에 두고 나머지는
 *   [media] 에 적습니다(예전 버전과 그대로 호환).
 * - [blocks] 는 v1.1.6 부터 본문 안 원하는 자리에 넣은 음성 메모·사진·동영상·첨부파일(JSON).
 *   본문 글자 위치와 함께 저장해 다른 폰·드라이브에서도 같은 자리에 돌아옵니다.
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
    val media: String = "",
    val blocks: String = "",
    val locked: Boolean = false,
    val pinHash: String = "",
    val updatedAt: Long = 0L,
    val deleted: Boolean = false,
) {
    /** 실제로 저장할 내용이 있는지 (빈 새 메모인지) 확인할 때 씁니다. */
    val isEmpty: Boolean
        get() = title.isBlank() && content.isBlank() && ink.isBlank() && ocrText.isBlank() &&
            image.isBlank() && imageText.isBlank() && media.isBlank() && blocks.isBlank()

    /** 손글씨가 있는 메모인지. */
    val hasInk: Boolean get() = Ink.hasStrokes(ink)

    /** 사진이나 동영상을 붙인 메모인지. */
    val hasMedia: Boolean get() = image.isNotBlank() || media.isNotBlank()

    /** 동영상을 붙인 메모인지. */
    val hasVideo: Boolean get() = Media.decode(media).any { it.isVideo }

    /** 본문 안에 음성 메모·사진·동영상·첨부파일을 넣은 메모인지. */
    val hasBlocks: Boolean get() = blocks.isNotBlank()

    /** 암호가 걸린 메모인지. */
    val isLocked: Boolean get() = Pin.isLocked(locked, pinHash)
}
