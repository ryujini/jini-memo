package com.jinisoft.jinimemo.nearby

import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 근거리 전송(v1.2.0)에서 두 폰이 주고받는 약속.
 *
 * 한 덩어리(프레임)의 모양은 늘 같습니다.
 *
 *   0        5   6        10                 끝
 *   +--------+---+--------+------------------+
 *   | "JNMY1"|종류|길이(4)|     내용(길이)    |
 *   +--------+---+--------+------------------+
 *
 * 첫머리 `JNMY1` 이 없는 바이트는 지니메모가 보낸 것이 아니므로 그 자리에서 버립니다.
 * 이 확인만으로 다른 앱·임의 기기가 우리 수신 대기로 들어오는 것을 막습니다(핸드셰이크).
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
object NearbyFrame {
    /** 첫 인사: 보낼 메모의 크기·지문·이름. */
    const val HELLO = 1

    /** 받는 쪽 응답: 지금까지 받은 위치(이어받기)와 상태. */
    const val ACK = 2

    /** 본문 한 토막: 위치(8) + 암호화한 바이트. */
    const val DATA = 3

    /** 다 보냄: 전체 크기와 SHA-256. */
    const val DONE = 4

    /** 문제가 생김. */
    const val ERROR = 5

    /** Wi-Fi Direct 로 넘어가자는 제안(그룹 이름·암호·방장 주소·포트). */
    const val WIFI_OFFER = 6

    /** Wi-Fi Direct 연결에 들어왔다는 알림. */
    const val WIFI_READY = 7
}

/** ACK 의 상태 값. */
object AckStatus {
    /** 더 받을 것이 남아 있음. */
    const val MORE = 0

    /** 다 받고 확인까지 끝남. */
    const val COMPLETE = 1

    /** 받을 수 없음(이미 받은 전송·지문 불일치 등). */
    const val FAILED = 2
}

/** 보내는 쪽이 처음 보내는 인사. */
data class NearbyHello(
    val transferId: String,
    val totalBytes: Long,
    val sha256: String,
    val envelopeBytes: Int,
    val noteTitle: String,
    val senderName: String,
    val fileCount: Int,
    val createdAt: Long,
) {
    fun toJson(): String = JSONObject().apply {
        put("t", transferId)
        put("n", totalBytes)
        put("h", sha256)
        put("e", envelopeBytes)
        put("ti", noteTitle)
        put("s", senderName)
        put("f", fileCount)
        put("c", createdAt)
    }.toString()

    companion object {
        fun fromJson(text: String): NearbyHello? = try {
            val json = JSONObject(text)
            val id = json.optString("t")
            val total = json.optLong("n", -1L)
            val sha = json.optString("h")
            if (id.isBlank() || total <= 0L || sha.length != 64) {
                null
            } else {
                NearbyHello(
                    transferId = id,
                    totalBytes = total,
                    sha256 = sha,
                    envelopeBytes = json.optInt("e", 0),
                    noteTitle = json.optString("ti"),
                    senderName = json.optString("s"),
                    fileCount = json.optInt("f", 0),
                    createdAt = json.optLong("c", 0L),
                )
            }
        } catch (e: Exception) {
            null
        }
    }
}

/** 받는 쪽이 알려 주는 진행 상태. */
data class NearbyAck(val status: Int, val offset: Long, val message: String = "")

/** 다 받았다는 확인. */
data class NearbyDone(val totalBytes: Long, val sha256: String)

/** Wi-Fi Direct 로 이어서 받으라는 제안. */
data class WifiOffer(
    val transferId: String,
    val ssid: String,
    val passphrase: String,
    val groupOwner: String,
    val port: Int,
    val totalBytes: Long,
    val sha256: String,
    val envelopeBytes: Int,
    val noteTitle: String,
) {
    fun toJson(): String = JSONObject().apply {
        put("t", transferId)
        put("ssid", ssid)
        put("pw", passphrase)
        put("go", groupOwner)
        put("p", port)
        put("n", totalBytes)
        put("h", sha256)
        put("e", envelopeBytes)
        put("ti", noteTitle)
    }.toString()

    companion object {
        fun fromJson(text: String): WifiOffer? = try {
            val json = JSONObject(text)
            val id = json.optString("t")
            val port = json.optInt("p", 0)
            val total = json.optLong("n", -1L)
            val sha = json.optString("h")
            if (id.isBlank() || port <= 0 || total <= 0L || sha.length != 64) {
                null
            } else {
                WifiOffer(
                    transferId = id,
                    ssid = json.optString("ssid"),
                    passphrase = json.optString("pw"),
                    groupOwner = json.optString("go"),
                    port = port,
                    totalBytes = total,
                    sha256 = sha,
                    envelopeBytes = json.optInt("e", 0),
                    noteTitle = json.optString("ti"),
                )
            }
        } catch (e: Exception) {
            null
        }
    }
}

/**
 * 프레임을 만들고 읽습니다.
 *
 * 크기가 큰 프레임은 [MAX_PAYLOAD] 를 넘지 않게 보내는 쪽에서 나눠 보냅니다
 * (BLE 한 번에 쓸 수 있는 양이 MTU 로 정해지기 때문).
 */
object NearbyProtocol {

    /** 지니메모 근거리 전송의 첫머리(다른 기기의 바이트를 걸러 내는 표식). */
    val MAGIC = byteArrayOf(0x4A, 0x4E, 0x4D, 0x59, 0x31) // "JNMY1"

    /** 약속한 형식의 판. 바뀌면 서로 받지 않습니다. */
    const val VERSION = 1

    /** 첫머리(5) + 종류(1) + 길이(4). */
    const val HEADER_BYTES = 10

    /** 한 프레임의 내용 최대 크기(BLE 한 번 쓰기·소켓 한 번 읽기에 맞춘 값). */
    const val MAX_PAYLOAD = 256 * 1024

    /** 첫 인사 JSON 의 최대 크기. */
    const val MAX_HELLO_BYTES = 4 * 1024

    data class Frame(val kind: Int, val payload: ByteArray)

    fun frame(kind: Int, payload: ByteArray): ByteArray {
        val body = if (payload.size > MAX_PAYLOAD) payload.copyOf(MAX_PAYLOAD) else payload
        val out = ByteArray(HEADER_BYTES + body.size)
        System.arraycopy(MAGIC, 0, out, 0, MAGIC.size)
        out[5] = kind.toByte()
        putInt(out, 6, body.size)
        System.arraycopy(body, 0, out, HEADER_BYTES, body.size)
        return out
    }

    /** 첫머리가 다르거나 길이가 맞지 않으면 null(남의 기기·깨진 바이트). */
    fun parse(bytes: ByteArray): Frame? {
        if (bytes.size < HEADER_BYTES) return null
        for (i in MAGIC.indices) {
            if (bytes[i] != MAGIC[i]) return null
        }
        val kind = bytes[5].toInt() and 0xFF
        if (kind !in NearbyFrame.HELLO..NearbyFrame.WIFI_READY) return null
        val length = getInt(bytes, 6)
        if (length < 0 || length > bytes.size - HEADER_BYTES) return null
        return Frame(kind, bytes.copyOfRange(HEADER_BYTES, HEADER_BYTES + length))
    }

    /** 첫머리만 보고 우리 약속인지 확인합니다(인사가 아직 다 오지 않았을 때). */
    fun looksLikeOurs(bytes: ByteArray): Boolean {
        if (bytes.size < MAGIC.size) return false
        for (i in MAGIC.indices) {
            if (bytes[i] != MAGIC[i]) return false
        }
        return true
    }

    // -- 프레임 만들기 ----------------------------------------------------

    fun hello(hello: NearbyHello): ByteArray =
        frame(NearbyFrame.HELLO, hello.toJson().toByteArray(Charsets.UTF_8))

    fun decodeHello(frame: Frame): NearbyHello? {
        if (frame.kind != NearbyFrame.HELLO) return null
        if (frame.payload.size > MAX_HELLO_BYTES) return null
        return NearbyHello.fromJson(String(frame.payload, Charsets.UTF_8))
    }

    fun data(offset: Long, plain: ByteArray, cipher: SessionCipher): ByteArray {
        val sealed = cipher.seal(offset, plain)
        val payload = ByteArray(8 + sealed.size)
        putLong(payload, 0, offset)
        System.arraycopy(sealed, 0, payload, 8, sealed.size)
        return frame(NearbyFrame.DATA, payload)
    }

    /** 위치와 (아직 풀지 않은) 암호문. 푸는 것은 받는 쪽 몫입니다. */
    fun decodeData(frame: Frame): Pair<Long, ByteArray>? {
        if (frame.kind != NearbyFrame.DATA) return null
        if (frame.payload.size <= 8) return null
        val offset = getLong(frame.payload, 0)
        if (offset < 0L) return null
        return offset to frame.payload.copyOfRange(8, frame.payload.size)
    }

    fun ack(ack: NearbyAck): ByteArray {
        val text = ack.message.toByteArray(Charsets.UTF_8)
        val payload = ByteArray(9 + text.size)
        payload[0] = ack.status.toByte()
        putLong(payload, 1, ack.offset)
        System.arraycopy(text, 0, payload, 9, text.size)
        return frame(NearbyFrame.ACK, payload)
    }

    fun decodeAck(frame: Frame): NearbyAck? {
        if (frame.kind != NearbyFrame.ACK) return null
        if (frame.payload.size < 9) return null
        val status = frame.payload[0].toInt()
        val offset = getLong(frame.payload, 1)
        val message = if (frame.payload.size > 9) {
            String(frame.payload, 9, frame.payload.size - 9, Charsets.UTF_8)
        } else {
            ""
        }
        return NearbyAck(status, offset, message)
    }

    fun done(done: NearbyDone): ByteArray {
        val payload = ByteArray(8 + 64)
        putLong(payload, 0, done.totalBytes)
        val sha = done.sha256.toByteArray(Charsets.US_ASCII)
        System.arraycopy(sha, 0, payload, 8, minOf(64, sha.size))
        return frame(NearbyFrame.DONE, payload)
    }

    fun decodeDone(frame: Frame): NearbyDone? {
        if (frame.kind != NearbyFrame.DONE) return null
        if (frame.payload.size < 72) return null
        val total = getLong(frame.payload, 0)
        val sha = String(frame.payload, 8, 64, Charsets.US_ASCII).trim { it <= ' ' || it == '\u0000' }
        if (total <= 0L || sha.length != 64) return null
        return NearbyDone(total, sha)
    }

    fun error(message: String): ByteArray =
        frame(NearbyFrame.ERROR, message.toByteArray(Charsets.UTF_8))

    fun decodeError(frame: Frame): String? {
        if (frame.kind != NearbyFrame.ERROR) return null
        return String(frame.payload, Charsets.UTF_8)
    }

    fun wifiOffer(offer: WifiOffer, cipher: SessionCipher): ByteArray =
        frame(NearbyFrame.WIFI_OFFER, cipher.seal(-2L, offer.toJson().toByteArray(Charsets.UTF_8)))

    fun decodeWifiOffer(frame: Frame, cipher: SessionCipher): WifiOffer? {
        if (frame.kind != NearbyFrame.WIFI_OFFER) return null
        val plain = cipher.open(-2L, frame.payload) ?: return null
        return WifiOffer.fromJson(String(plain, Charsets.UTF_8))
    }
    fun wifiReady(transferId: String): ByteArray =
        frame(NearbyFrame.WIFI_READY, transferId.toByteArray(Charsets.UTF_8))

    // -- 바이트 순서(큰 쪽이 앞) ------------------------------------------

    fun putInt(target: ByteArray, at: Int, value: Int) {
        target[at] = (value ushr 24).toByte()
        target[at + 1] = (value ushr 16).toByte()
        target[at + 2] = (value ushr 8).toByte()
        target[at + 3] = value.toByte()
    }

    fun getInt(source: ByteArray, at: Int): Int =
        ((source[at].toInt() and 0xFF) shl 24) or
            ((source[at + 1].toInt() and 0xFF) shl 16) or
            ((source[at + 2].toInt() and 0xFF) shl 8) or
            (source[at + 3].toInt() and 0xFF)

    fun putLong(target: ByteArray, at: Int, value: Long) {
        var shift = 56
        for (i in 0 until 8) {
            target[at + i] = (value ushr shift).toByte()
            shift -= 8
        }
    }

    fun getLong(source: ByteArray, at: Int): Long {
        var value = 0L
        for (i in 0 until 8) {
            value = (value shl 8) or (source[at + i].toLong() and 0xFF)
        }
        return value
    }

    /** 소켓에서 프레임을 주고받을 때 앞에 붙이는 길이(4바이트). */
    fun lengthPrefix(size: Int): ByteArray = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(size).array()
}
