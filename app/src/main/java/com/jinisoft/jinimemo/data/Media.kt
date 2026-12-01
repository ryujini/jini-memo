package com.jinisoft.jinimemo.data

import org.json.JSONArray
import org.json.JSONObject

/** 메모에 붙인 것의 종류. */
enum class MediaType { PHOTO, VIDEO }

/**
 * 메모에 붙인 사진 한 장 또는 동영상 하나.
 *
 * - 사진은 드라이브 JSON 에 같이 실을 수 있게 작게 줄인 JPEG(base64)를 [base64] 에 담습니다.
 * - 동영상은 앱 안 `filesDir/media/` 에 복사해 두고 파일 이름만 [file] 에 적습니다.
 *   [base64] 에는 목록·위젯에 보여 줄 썸네일(작은 JPEG)이 들어갑니다.
 * - [durationMs] 는 동영상 길이(재생 시간 배지).
 */
data class MediaItem(
    val type: MediaType,
    val base64: String = "",
    val file: String = "",
    val durationMs: Long = 0L,
) {
    val isPhoto: Boolean get() = type == MediaType.PHOTO
    val isVideo: Boolean get() = type == MediaType.VIDEO

    /** 첫 사진 자리만 표시하고 실제 사진 데이터는 [Note.image] 칸에 두는 경우. */
    val isPlaceholderPhoto: Boolean get() = isPhoto && base64.isBlank()
}

/**
 * 메모의 첨부(사진 여러 장 + 동영상)를 JSON 으로 저장하고 다시 읽습니다.
 *
 * v1.1.2 까지는 사진 한 장만 `Note.image` 에 담았습니다. 그 형식과 100% 호환되도록,
 * 첫 사진은 지금도 `Note.image` 칸에 그대로 두고 나머지 첨부만 [Note.media] 에 적습니다.
 * 화면에서 순서가 그대로 유지되도록 첫 사진 자리는 빈 사진(`{"t":"p"}`)으로 표시해 둡니다.
 *
 *   {"v":1,"m":[{"t":"p"},{"t":"v","f":"v_x.mp4","d":7000,"b":"<썸네일>"}]}
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
object Media {

    const val VERSION = 1

    /** 메모 하나에 붙일 수 있는 최대 개수(사진+동영상). */
    const val MAX_ITEMS = 10

    fun encode(items: List<MediaItem>): String {
        if (items.isEmpty()) return ""
        val array = JSONArray()
        for (item in items) {
            array.put(
                JSONObject().apply {
                    put("t", if (item.isPhoto) "p" else "v")
                    if (item.base64.isNotBlank()) put("b", item.base64)
                    if (item.file.isNotBlank()) put("f", item.file)
                    if (item.durationMs > 0L) put("d", item.durationMs)
                }
            )
        }
        return JSONObject().apply {
            put("v", VERSION)
            put("m", array)
        }.toString()
    }

    /** 읽을 수 없으면 빈 목록(예전 메모·깨진 내용 포함). */
    fun decode(text: String): List<MediaItem> {
        if (text.isBlank()) return emptyList()
        return try {
            val root = JSONObject(text)
            val array = root.optJSONArray("m") ?: JSONArray()
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val type = when (item.optString("t")) {
                        "p" -> MediaType.PHOTO
                        "v" -> MediaType.VIDEO
                        else -> continue
                    }
                    val file = item.optString("f")
                    // 동영상은 파일 이름이 없으면 재생할 수 없으므로 건너뜁니다.
                    if (type == MediaType.VIDEO && file.isBlank()) continue
                    add(
                        MediaItem(
                            type = type,
                            base64 = item.optString("b"),
                            file = file,
                            durationMs = item.optLong("d"),
                        )
                    )
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * 저장된 두 칸([Note.image] · [Note.media])을 화면에 보여 줄 첨부 목록 하나로 합칩니다.
     * 예전 메모(사진 한 장)도 목록 하나짜리로 나옵니다.
     */
    fun forNote(image: String, media: String): List<MediaItem> {
        val decoded = decode(media).toMutableList()
        val placeholder = decoded.indexOfFirst { it.isPlaceholderPhoto }
        if (placeholder >= 0) {
            if (image.isBlank()) {
                decoded.removeAt(placeholder)
            } else {
                decoded[placeholder] = MediaItem(MediaType.PHOTO, base64 = image)
            }
        } else if (image.isNotBlank()) {
            // 예전 형식: 사진 한 장이 image 칸에만 있습니다.
            decoded.add(0, MediaItem(MediaType.PHOTO, base64 = image))
        }
        return decoded
    }

    /**
     * 화면의 첨부 목록을 저장할 두 칸으로 나눕니다.
     * 첫 사진(base64)은 [Note.image] 로, 나머지는 [Note.media] 로 갑니다.
     */
    fun fieldsOf(items: List<MediaItem>): Pair<String, String> {
        val list = items.filter { it.isPhoto || it.file.isNotBlank() }
        if (list.isEmpty()) return "" to ""
        val firstPhoto = list.indexOfFirst { it.isPhoto && it.base64.isNotBlank() }
        if (firstPhoto < 0) return "" to encode(list)
        val image = list[firstPhoto].base64
        val rest = list.mapIndexed { index, item ->
            if (index == firstPhoto) MediaItem(MediaType.PHOTO) else item
        }
        return image to encode(rest)
    }

    /** 동영상 길이를 `1:05` 처럼 보여 줍니다. 모르면 빈 글자. */
    fun durationLabel(durationMs: Long): String {
        if (durationMs <= 0L) return ""
        val total = durationMs / 1000
        val minutes = total / 60
        val seconds = total % 60
        return "$minutes:" + seconds.toString().padStart(2, '0')
    }
}
