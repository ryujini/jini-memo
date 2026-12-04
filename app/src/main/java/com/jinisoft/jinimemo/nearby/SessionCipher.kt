package com.jinisoft.jinimemo.nearby

import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 전송 한 건만을 위한 세션 암호(AES-256-GCM).
 *
 * 지니메모끼리만 열 수 있게, 앱에 들어 있는 비밀값과 전송 번호(transferId)로 열쇠를 만듭니다.
 * - 같은 전송의 같은 위치(offset)는 늘 같은 nonce 를 쓰고, 그 위치의 내용은 늘 같으므로
 *   이어받기로 같은 토막을 다시 보내도 안전합니다.
 * - 토막마다 GCM 인증표(16바이트)가 붙어, 중간에서 바뀐 바이트는 풀리지 않습니다.
 * - 전체 지문(SHA-256)은 마지막에 한 번 더 확인합니다.
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
class SessionCipher(val transferId: String) {

    private val key: SecretKeySpec = SecretKeySpec(
        MessageDigest.getInstance("SHA-256").digest(
            ("$SECRET|$transferId|${NearbyProtocol.VERSION}").toByteArray(Charsets.UTF_8)
        ),
        "AES",
    )

    /** [plain] 을 [offset] 자리의 토막으로 잠급니다. */
    fun seal(offset: Long, plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonceOf(offset)))
        cipher.updateAAD(aadOf(offset))
        return cipher.doFinal(plain)
    }

    /** 잠긴 토막을 풉니다. 열쇠가 다르거나 바이트가 바뀌었으면 null. */
    fun open(offset: Long, sealed: ByteArray): ByteArray? = try {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonceOf(offset)))
        cipher.updateAAD(aadOf(offset))
        cipher.doFinal(sealed)
    } catch (e: Exception) {
        null
    }

    /** 위치마다 다른 nonce(12바이트). 음수 위치는 인사·제안 전용 자리입니다. */
    private fun nonceOf(offset: Long): ByteArray {
        val nonce = ByteArray(12)
        NearbyProtocol.putLong(nonce, 0, offset)
        return nonce
    }

    private fun aadOf(offset: Long): ByteArray =
        "jnmy1|$offset".toByteArray(Charsets.US_ASCII)

    private companion object {
        /** 앱에 들어 있는 비밀값(공개 저장소에 열쇠 원문을 두지 않기 위한 값). */
        const val SECRET = "jinimemo-nearby-v120-7f1a5c10"

        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
    }
}
