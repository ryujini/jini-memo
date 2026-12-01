package com.jinisoft.jinimemo.data

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * 잠긴 메모의 암호(PIN).
 *
 * PIN 자체는 저장하지 않고, 무작위 소금(salt)을 섞어 여러 번 해시한 값만 저장합니다.
 * 드라이브로 동기화되는 건 해시뿐이라, 파일을 열어 봐도 PIN 을 알 수 없습니다.
 * 안드로이드 클래스에 기대지 않아 단위 테스트로 확인합니다.
 */
object Pin {

    const val MIN_LENGTH = 4
    const val MAX_LENGTH = 8

    /** 4~8자리 숫자인지. */
    fun isValid(pin: String): Boolean =
        pin.length in MIN_LENGTH..MAX_LENGTH && pin.all { it.isDigit() }

    /** 새 PIN 을 저장할 문자열(`소금:해시`)로 만듭니다. */
    fun create(pin: String, random: SecureRandom = SecureRandom()): String {
        val salt = ByteArray(16).also { random.nextBytes(it) }
        return salt.toHex() + ":" + hash(pin, salt).toHex()
    }

    /** 입력한 PIN 이 저장된 값과 맞는지. */
    fun verify(pin: String, stored: String): Boolean {
        if (pin.isEmpty() || stored.isBlank()) return false
        val parts = stored.split(":")
        if (parts.size != 2) return false
        val salt = parts[0].hexToBytes() ?: return false
        val expected = parts[1]
        return hash(pin, salt).toHex().equals(expected, ignoreCase = true)
    }

    /** 잠금이 걸린 메모인지(암호 해시가 있는지). */
    fun isLocked(locked: Boolean, stored: String): Boolean = locked && stored.isNotBlank()

    private fun hash(pin: String, salt: ByteArray): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt)
        var value = digest.digest(pin.toByteArray(Charsets.UTF_8))
        // 한 번 더 돌려 저장된 값을 그대로 쓰기 어렵게 합니다.
        repeat(600) {
            digest.reset()
            digest.update(salt)
            value = digest.digest(value)
        }
        return value
    }

    private fun ByteArray.toHex(): String {
        val sb = StringBuilder(size * 2)
        for (byte in this) {
            val value = byte.toInt() and 0xFF
            sb.append(HEX[value ushr 4]).append(HEX[value and 0x0F])
        }
        return sb.toString()
    }

    private fun String.hexToBytes(): ByteArray? {
        if (length % 2 != 0) return null
        return try {
            ByteArray(length / 2) { index ->
                substring(index * 2, index * 2 + 2).toInt(16).toByte()
            }
        } catch (e: NumberFormatException) {
            null
        }
    }

    private const val HEX = "0123456789abcdef"
}
