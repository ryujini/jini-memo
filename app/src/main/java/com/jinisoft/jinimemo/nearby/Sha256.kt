package com.jinisoft.jinimemo.nearby

import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/**
 * SHA-256 지문. 받은 것이 보낸 것과 같은지 마지막에 확인합니다.
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
object Sha256 {

    /** 바이트 전체의 지문(64자리 16진수 소문자). */
    fun of(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return hex(digest.digest(bytes))
    }

    /** 파일을 조금씩 읽으며 지문을 만듭니다(큰 동영상도 메모리에 올리지 않음). */
    fun ofFile(file: File): String {
        if (!file.isFile) return ""
        return file.inputStream().use { stream -> ofStream(stream) }
    }

    fun ofStream(stream: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = stream.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
        return hex(digest.digest())
    }

    /** 앞부분 몇 바이트만의 지문(이어받은 파일이 같은 전송인지 빠르게 볼 때). */
    fun ofHead(file: File, length: Int): String {
        if (!file.isFile || length <= 0) return ""
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(length.coerceAtMost(64 * 1024))
            var left = length
            while (left > 0) {
                val read = stream.read(buffer, 0, minOf(buffer.size, left))
                if (read <= 0) break
                digest.update(buffer, 0, read)
                left -= read
            }
        }
        return hex(digest.digest())
    }

    fun hex(bytes: ByteArray): String {
        val out = StringBuilder(bytes.size * 2)
        for (byte in bytes) {
            val value = byte.toInt() and 0xFF
            out.append(HEX[value ushr 4]).append(HEX[value and 0x0F])
        }
        return out.toString()
    }

    private const val HEX = "0123456789abcdef"
}
