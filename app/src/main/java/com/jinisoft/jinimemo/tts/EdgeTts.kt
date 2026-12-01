package com.jinisoft.jinimemo.tts

import android.content.Context
import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Microsoft Edge 신경망 음성(Read Aloud)으로 한국어를 읽습니다. 지니메모 v1.1.0 의 TTS.
 *
 * 기기 TTS 는 기기·엔진마다 목소리가 달라 한국어가 기계적으로 들립니다. 이 클래스는 Edge 의
 * 읽어 주기 서비스가 쓰는 것과 같은 신경망 음성(ko-KR-SunHiNeural)에 직접 붙어 MP3 를 받아
 * 재생합니다. 서버·API 키는 필요 없고, 실패하면 부르는 쪽(TtsReader)이 기기 TTS 로 넘어갑니다.
 *
 * 1. `Sec-MS-GEC` 토큰 (지금 서비스가 요구하는 v2 형식):
 *    유닉스 시각 + 11644473600 을 5분 단위로 내림한 뒤 1e7 을 곱한 값(윈도우 파일타임) 뒤에
 *    신뢰 클라이언트 토큰을 붙인 문자열을, 서비스가 쓰는 변형 SHA-256 과 CS64 로 섞어
 *    `<16hex>-<64hex>` 로 만듭니다. 값이 5분마다 바뀌므로 매 요청마다 새로 계산합니다.
 *    (단순 SHA-256 을 쓰던 v1 토큰은 2026-11 기준 403 으로 거부됩니다.)
 * 2. WebSocket(`wss://speech.platform.bing.com/.../edge/v1`)에 speech.config 와 SSML 을 보내고,
 *    `Path:audio` 이진 프레임의 오디오만 모아 캐시 폴더의 `.mp3` 로 저장합니다.
 * 3. 부르는 쪽이 그 파일을 MediaPlayer 로 재생하고, 끝나면 지웁니다.
 */
class EdgeTts(private val context: Context) {

    companion object {
        private const val TAG = "EdgeTts"
        private const val TRUSTED_CLIENT_TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4"
        private const val CHROMIUM_FULL_VERSION = "143.0.3650.75"
        private const val SEC_MS_GEC_VERSION = "2-" + CHROMIUM_FULL_VERSION
        private const val VOICE = "ko-KR-SunHiNeural"
        private const val OUTPUT_FORMAT = "audio-24khz-48kbitrate-mono-mp3"
        private const val WIN_EPOCH = 11644473600.0

        /** 음성 이름. 화면·디버그 표시용. */
        const val VOICE_LABEL = "Microsoft Edge 신경망 음성 (SunHi)"

        private const val DEFAULT_TIMEOUT_MS = 8000L
    }

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .writeTimeout(6, TimeUnit.SECONDS)
            .pingInterval(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    @Volatile
    private var socket: WebSocket? = null

    @Volatile
    private var cancelled = false

    /** 진행 중인 요청을 취소합니다. 다음 [synthesize] 는 cancelled 를 다시 풉니다. */
    fun cancel() {
        cancelled = true
        val ws = socket
        socket = null
        try {
            ws?.cancel()
        } catch (t: Throwable) {
        }
    }

    /**
     * [text] 를 MP3 로 받아 파일로 돌려줍니다. 네트워크·서버 문제, 8초 초과, 취소 중
     * 어느 하나라도 있으면 null 을 돌려주고 부르는 쪽이 기기 TTS 로 넘어갑니다.
     * 이 함수는 블로킹이므로 작업 스레드에서 부르세요.
     */
    fun synthesize(text: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): File? {
        if (text.isBlank()) return null
        cancelled = false

        val out = File(context.cacheDir, "jm_edge_" + System.nanoTime() + ".mp3")
        val deadline = System.currentTimeMillis() + timeoutMs
        var attempt = 0
        while (attempt < 2) {
            attempt++
            val audio = attemptOnce(text, deadline)
            if (audio != null && audio.size > 1024) {
                try {
                    FileOutputStream(out).use { it.write(audio) }
                    return out
                } catch (t: Throwable) {
                    break
                }
            }
            if (cancelled || System.currentTimeMillis() >= deadline) break
        }
        out.delete()
        return null
    }

    /** 한 번의 WebSocket 요청. `turn.end` 를 받고 끝났으면 모은 오디오, 아니면 null. */
    private fun attemptOnce(text: String, deadline: Long): ByteArray? {
        val events = LinkedBlockingQueue<Any>()
        val request = Request.Builder()
            .url(buildUrl(secMsGec(System.currentTimeMillis())))
            .header("User-Agent", userAgent())
            .header("Origin", "chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold")
            .header("Pragma", "no-cache")
            .header("Cache-Control", "no-cache")
            .header("Accept-Language", "ko-KR,ko;q=0.9,en;q=0.8")
            .build()

        val ws = client.newWebSocket(request, Listener(events, text))
        socket = ws
        val audio = ByteArrayOutputStream()
        var finished = false
        try {
            while (true) {
                if (cancelled) break
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0) break
                val item = try {
                    events.poll(remaining, TimeUnit.MILLISECONDS)
                } catch (t: InterruptedException) {
                    break
                } ?: break
                when (item) {
                    is String -> {
                        if (item == "END") {
                            finished = true
                            break
                        }
                        if (item == "FAIL") break
                    }
                    is ByteArray -> audio.write(item)
                }
            }
        } finally {
            try {
                ws.close(1000, null)
            } catch (t: Throwable) {
            }
            if (socket === ws) socket = null
        }
        if (cancelled || !finished) return null
        val payload = audio.toByteArray()
        return if (payload.size > 0) payload else null
    }

    /** 남아 있는 임시 음성 파일을 지웁니다(앱 종료·취소). */
    fun cleanupTemp() {
        try {
            context.cacheDir.listFiles()?.forEach { file ->
                if (file.name.startsWith("jm_edge_") && file.name.endsWith(".mp3")) file.delete()
            }
        } catch (t: Throwable) {
        }
    }

    private inner class Listener(
        private val events: LinkedBlockingQueue<Any>,
        private val text: String
    ) : WebSocketListener() {

        override fun onOpen(webSocket: WebSocket, response: Response) {
            super.onOpen(webSocket, response)
            try {
                val stamp = rfc1123()
                webSocket.send(
                    "X-Timestamp:" + stamp + "\r\n" +
                        "Content-Type:application/json; charset=utf-8\r\n" +
                        "Path:speech.config\r\n\r\n" +
                        "{\"context\":{\"synthesis\":{\"audio\":{\"metadataoptions\":{" +
                        "\"sentenceBoundaryEnabled\":\"false\",\"wordBoundaryEnabled\":\"false\"}," +
                        "\"outputFormat\":\"" + OUTPUT_FORMAT + "\"}}}}"
                )
                webSocket.send(
                    "X-RequestId:" + UUID.randomUUID().toString().replace("-", "") + "\r\n" +
                        "Content-Type:application/ssml+xml\r\n" +
                        "X-Timestamp:" + stamp + "Z\r\n" +
                        "Path:ssml\r\n\r\n" + ssml(text)
                )
            } catch (t: Throwable) {
                events.put("FAIL")
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            super.onMessage(webSocket, text)
            if (text.contains("Path:turn.end")) events.put("END")
        }

        override fun onMessage(webSocket: WebSocket, bytes: okio.ByteString) {
            super.onMessage(webSocket, bytes)
            val data = bytes.toByteArray()
            if (data.size < 2) return
            val headerLength = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
            if (data.size < 2 + headerLength) return
            val header = try {
                String(data, 2, headerLength, Charsets.UTF_8)
            } catch (t: Throwable) {
                ""
            }
            if (!header.contains("Path:audio")) return
            val start = 2 + headerLength
            if (start >= data.size) return
            events.put(data.copyOfRange(start, data.size))
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            super.onFailure(webSocket, t, response)
            Log.w(TAG, "websocket failure: " + t.message + " (" + (response?.code ?: 0) + ")")
            try {
                events.put("FAIL")
            } catch (e: Throwable) {
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            super.onClosing(webSocket, code, reason)
            try {
                webSocket.close(1000, null)
            } catch (t: Throwable) {
            }
        }
    }

    private fun buildUrl(gec: String): String {
        return "wss://speech.platform.bing.com/consumer/speech/synthesize/readaloud/edge/v1" +
            "?TrustedClientToken=" + TRUSTED_CLIENT_TOKEN +
            "&Sec-MS-GEC=" + gec +
            "&Sec-MS-GEC-Version=" + SEC_MS_GEC_VERSION +
            "&ConnectionId=" + UUID.randomUUID().toString().replace("-", "")
    }

    private fun userAgent(): String {
        val major = CHROMIUM_FULL_VERSION.substringBefore('.')
        return "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/" + major + ".0.0.0 Safari/537.36 Edg/" + major + ".0.0.0"
    }

    private fun ssml(text: String): String {
        val escaped = text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
        return "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='ko-KR'>" +
            "<voice name='" + VOICE + "'>" +
            "<prosody pitch='+0Hz' rate='+4%' volume='+0%'>" + escaped + "</prosody>" +
            "</voice></speak>"
    }

    private fun rfc1123(): String {
        val format = java.text.SimpleDateFormat(
            "EEE MMM dd yyyy HH:mm:ss 'GMT+0000 (Coordinated Universal Time)'",
            Locale.US
        )
        format.timeZone = java.util.TimeZone.getTimeZone("UTC")
        return format.format(java.util.Date())
    }

    // ------------------------------------------------------------ Sec-MS-GEC (v2)

    /**
     * 지금 서비스가 받는 v2 토큰을 만듭니다. `<CS64 16자리>-<SHA 64자리>`.
     * 값은 5분마다 바뀌고, 기기 시계가 5분 이상 어긋나면 서버가 거부합니다.
     */
    private fun secMsGec(nowMs: Long): String {
        var ticks = nowMs / 1000.0 + WIN_EPOCH
        ticks -= ticks % 300.0
        ticks *= 10_000_000.0
        val stamp = String.format(Locale.US, "%.0f", ticks) + TRUSTED_CLIENT_TOKEN
        val data = stamp.toByteArray(Charsets.US_ASCII)
        val digest = shaDigest(data)
        val cs64 = cs64Digest(data, digest)
        return hex(cs64) + "-" + hex(digest)
    }

    private fun hex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(HEX_DIGITS[v ushr 4]).append(HEX_DIGITS[v and 0x0F])
        }
        return sb.toString()
    }

    private fun rol16(v: Int): Int = (v shl 16) or (v ushr 16)

    private fun rotr(v: Int, n: Int): Int = (v ushr n) or (v shl (32 - n))

    private fun sigma0(v: Int): Int =
        (v ushr 7) xor (v shl 25) xor (v ushr 18) xor (v shl 14) xor (v ushr 3)

    private fun sigma1(v: Int): Int =
        (v ushr 17) xor (v shl 15) xor (v ushr 19) xor (v shl 13) xor (v ushr 10)

    private fun rounds(state: IntArray, words: IntArray, first: Int): IntArray {
        var a = state[0]
        var b = state[1]
        var c = state[2]
        var d = state[3]
        var e = state[4]
        var f = state[5]
        var g = state[6]
        var h = state[7]
        var i = first
        while (i < 64) {
            val constant = if (first == 14 && i == 14) SHA256_ADJUSTMENT else ROUND_CONSTANTS[i]
            val t1 = h + (rotr(e, 6) xor rotr(e, 11) xor rotr(e, 25)) +
                (g xor (e and (f xor g))) + constant + words[i]
            val t2 = (rotr(a, 2) xor rotr(a, 13) xor rotr(a, 22)) +
                ((a and b) or (c and (a or b)))
            h = g
            g = f
            f = e
            e = d + t1
            d = c
            c = b
            b = a
            a = t1 + t2
            i++
        }
        return intArrayOf(a, b, c, d, e, f, g, h)
    }

    private fun expand(words: IntArray, start: Int) {
        var i = start
        while (i < 64) {
            words[i] = sigma1(words[i - 2]) + words[i - 7] + sigma0(words[i - 15]) + words[i - 16]
            i++
        }
    }

    /** 데이터 앞 7바이트로 시작 상태를 만듭니다 (서비스가 쓰는 변형 SHA-256 의 첫 블록). */
    private fun shaInit(data: ByteArray): IntArray {
        val words = IntArray(64)
        words[14] = ((data[0].toInt() and 0xFF) shl 16) or
            ((data[1].toInt() and 0xFF) shl 8) or (data[2].toInt() and 0xFF)
        words[15] = ((data[3].toInt() and 0xFF) shl 24) or
            ((data[4].toInt() and 0xFF) shl 16) or
            ((data[5].toInt() and 0xFF) shl 8) or (data[6].toInt() and 0xFF)
        var i = 16
        while (i <= 29) {
            var value = SCHEDULE_CONSTANTS[i - 16]
            if (i - 2 >= 14) {
                value += if (i == 16) sigma1(words[i - 2]) xor SIGMA1_ADJUSTMENT else sigma1(words[i - 2])
            }
            if (i - 7 >= 14) value += words[i - 7]
            if (i - 15 >= 14) {
                value += if (i == 29) sigma0(words[i - 15]) xor SIGMA0_ADJUSTMENT else sigma0(words[i - 15])
            }
            words[i] = value
            i++
        }
        words[30] = sigma1(words[28]) + words[23] + sigma0(words[15]) + words[14] +
            SHA256_ADJUSTMENT - ROUND_CONSTANTS[14]
        expand(words, 31)
        val working = rounds(INITIAL_STATE, words, 14)
        val out = IntArray(8)
        for (k in 0 until 8) out[k] = INITIAL_HASH[k] + working[k]
        return out
    }

    private fun shaDigest(data: ByteArray): ByteArray {
        val length = 57 + data.size
        val buffer = ByteArrayOutputStream(length + 16)
        buffer.write(data, 7, data.size - 7)
        buffer.write(0x80)
        val zeros = (((55 - length) % 64) + 64) % 64
        for (k in 0 until zeros) buffer.write(0)
        val bitLength = length.toLong() * 8L
        for (shift in intArrayOf(56, 48, 40, 32, 24, 16, 8, 0)) {
            buffer.write(((bitLength ushr shift) and 0xFF).toInt())
        }
        val padded = buffer.toByteArray()

        var state = shaInit(data)
        var offset = 0
        while (offset + 64 <= padded.size) {
            val words = IntArray(64)
            for (k in 0 until 16) {
                val p = offset + k * 4
                words[k] = ((padded[p].toInt() and 0xFF) shl 24) or
                    ((padded[p + 1].toInt() and 0xFF) shl 16) or
                    ((padded[p + 2].toInt() and 0xFF) shl 8) or
                    (padded[p + 3].toInt() and 0xFF)
            }
            expand(words, 16)
            val working = rounds(state, words, 0)
            val next = IntArray(8)
            for (k in 0 until 8) next[k] = state[k] + working[k]
            state = next
            offset += 64
        }

        val out = ByteArray(32)
        for (k in 0 until 8) {
            out[k * 4] = ((state[k] ushr 24) and 0xFF).toByte()
            out[k * 4 + 1] = ((state[k] ushr 16) and 0xFF).toByte()
            out[k * 4 + 2] = ((state[k] ushr 8) and 0xFF).toByte()
            out[k * 4 + 3] = (state[k] and 0xFF).toByte()
        }
        return out
    }

    private fun cs64Digest(data: ByteArray, digest: ByteArray): ByteArray {
        var keyA = leInt(digest, 0)
        var keyB = leInt(digest, 4)
        keyA = keyA or 1
        keyB = keyB or 1
        val factorA = keyA * CS64_FACTOR
        val factorB = keyB * CS64_FACTOR
        val factors = intArrayOf(factorA, factorB)

        val dataWords = leWordsEven(data)
        val count = CS64_COEFFICIENTS.size + dataWords.size
        val terms = IntArray(count)
        val offsets = IntArray(count)
        var i = 0
        while (i < CS64_COEFFICIENTS.size) {
            terms[i] = CS64_COEFFICIENTS[i][0] * factors[i % 2]
            offsets[i] = CS64_COEFFICIENTS[i][1]
            i++
        }
        i = 0
        while (i < dataWords.size) {
            val word = dataWords[i]
            var term = word * (if (i % 2 == 0) keyA else keyB)
            var offset = rol16(word) * (if (i % 2 == 0) 0xEF0569FB.toInt() else 0xC31713DB.toInt())
            if (i == 0) {
                term += CS64_ADJUSTMENT0 * factorA
                offset += CS64_ADJUSTMENT1
            }
            terms[CS64_COEFFICIENTS.size + i] = term
            offsets[CS64_COEFFICIENTS.size + i] = offset
            i++
        }

        var swapAcc = 0
        var swapLast = 0
        var state = 0
        var acc = 0
        var index = 0
        while (index < terms.size) {
            val x = terms[index]
            val y = terms[index + 1]

            var t = rol16(offsets[index] + x)
            var q = t * 0x76F50F34
            swapAcc += rol16(q) * 0xC3EFEA97.toInt() + q

            t = rol16(offsets[index + 1] + y)
            q = t * 0x1881CE3C
            swapLast = rol16(q) * 0x35BD1EC9.toInt() + q
            swapAcc += swapLast

            state = state * keyA + x
            state = rol16(state) * 0xCF98B111.toInt()
            state = rol16(state) * 0x87085B9F.toInt()
            state = rol16(state) * 0x12CEB96D
            state = rol16(state) * 0x257E1D83
            acc += state

            t = state * keyB + y
            t = rol16(t) * 0xA27416F5.toInt()
            t = rol16(t) * 0xD38396FF.toInt()
            state = rol16(rol16(t) * 0x7C932B89) * 0xBFA49F69.toInt()
            acc += state

            index += 2
        }

        val first = swapLast xor state
        val second = swapAcc xor acc
        val out = ByteArray(8)
        writeLe(out, 0, first)
        writeLe(out, 4, second)
        return out
    }

    private fun leInt(bytes: ByteArray, offset: Int): Int {
        return (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)
    }

    private fun writeLe(out: ByteArray, offset: Int, value: Int) {
        out[offset] = (value and 0xFF).toByte()
        out[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        out[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        out[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    /** 0x00 을 앞에 붙인 데이터를 리틀엔디언 32비트 단어로 자르고, 개수가 홀수면 0 을 붙입니다. */
    private fun leWordsEven(data: ByteArray): IntArray {
        val withLead = ByteArray(data.size + 1)
        System.arraycopy(data, 0, withLead, 1, data.size)
        val padded = if (withLead.size % 4 == 0) withLead else {
            val extra = ByteArray(withLead.size + (4 - withLead.size % 4))
            System.arraycopy(withLead, 0, extra, 0, withLead.size)
            extra
        }
        val words = IntArray(padded.size / 4) { leInt(padded, it * 4) }
        return if (words.size % 2 == 0) words else words + intArrayOf(0)
    }

    private val ROUND_CONSTANTS = intArrayOf(
        0x428A2F98, 0x71374491, 0xB5C0FBCF.toInt(), 0xE9B5DBA5.toInt(),
        0x3956C25B, 0x59F111F1, 0x923F82A4.toInt(), 0xAB1C5ED5.toInt(),
        0xD807AA98.toInt(), 0x12835B01, 0x243185BE, 0x550C7DC3,
        0x72BE5D74, 0x80DEB1FE.toInt(), 0x9BDC06A7.toInt(), 0xC19BF174.toInt(),
        0xE49B69C1.toInt(), 0xEFBE4786.toInt(), 0x0FC19DC6, 0x240CA1CC,
        0x2DE92C6F, 0x4A7484AA, 0x5CB0A9DC, 0x76F988DA,
        0x983E5152.toInt(), 0xA831C66D.toInt(), 0xB00327C8.toInt(), 0xBF597FC7.toInt(),
        0xC6E00BF3.toInt(), 0xD5A79147.toInt(), 0x06CA6351, 0x14292967,
        0x27B70A85, 0x2E1B2138, 0x4D2C6DFC, 0x53380D13,
        0x650A7354, 0x766A0ABB, 0x81C2C92E.toInt(), 0x92722C85.toInt(),
        0xA2BFE8A1.toInt(), 0xA81A664B.toInt(), 0xC24B8B70.toInt(), 0xC76C51A3.toInt(),
        0xD192E819.toInt(), 0xD6990624.toInt(), 0xF40E3585.toInt(), 0x106AA070,
        0x19A4C116, 0x1E376C08, 0x2748774C, 0x34B0BCB5,
        0x391C0CB3, 0x4ED8AA4A, 0x5B9CCA4F, 0x682E6FF3,
        0x748F82EE, 0x78A5636F, 0x84C87814.toInt(), 0x8CC70208.toInt(),
        0x90BEFFFA.toInt(), 0xA4506CEB.toInt(), 0xBEF9A3F7.toInt(), 0xC67178F2.toInt()
    )

    private val SCHEDULE_CONSTANTS = intArrayOf(
        0xEB24BF9E.toInt(), 0x1558691F, 0xA0C09EE2.toInt(), 0x0CFA32BA,
        0xA622EE8C.toInt(), 0xD1DD9491.toInt(), 0xC0DD25A0.toInt(), 0xF9E70AB6.toInt(),
        0xF0C31573.toInt(), 0x7058CE4E, 0x7188E606, 0x00E5AB33,
        0xD258B060.toInt(), 0x72766564
    )

    private val INITIAL_HASH = intArrayOf(
        0x6A09E667, 0xBB67AE85.toInt(), 0x3C6EF372, 0xA54FF53A.toInt(),
        0x510E527F, 0x9B05688C.toInt(), 0x1F83D9AB, 0x5BE0CD19
    )

    private val INITIAL_STATE = intArrayOf(
        0xFD9FBEA2.toInt(), 0x91243CE7.toInt(), 0xBE499094.toInt(), 0xCD2E1E0A.toInt(),
        0x6C006F49, 0x04BD35AB, 0xFEB0A7E4.toInt(), 0x03EFFBD2
    )

    private val CS64_COEFFICIENTS = arrayOf(
        intArrayOf(0xE82E91B1.toInt(), 0xB32700D0.toInt()),
        intArrayOf(0x44DE24C6, 0x88DFF51D.toInt()),
        intArrayOf(0x3BEB65BC, 0x29514038),
        intArrayOf(0xC89C5933.toInt(), 0xB328CBDF.toInt()),
        intArrayOf(0x8D1EC211.toInt(), 0xD405B4D5.toInt()),
        intArrayOf(0x314EF5D5, 0x26E55F3C),
        intArrayOf(0xE92491B1.toInt(), 0x607801C6),
        intArrayOf(0xF0A5B9D5.toInt(), 0x82B2C1FB.toInt()),
        intArrayOf(0x06064CF3, 0xFA51A3DA.toInt()),
        intArrayOf(0xDA79FA60.toInt(), 0x207CC464),
        intArrayOf(0xBED20560.toInt(), 0x3C3C74F3),
        intArrayOf(0x89F9C9F8.toInt(), 0xD2D14B61.toInt()),
        intArrayOf(0x35FA38C6, 0xBB04A2C1.toInt()),
        intArrayOf(0xCB49E3C6.toInt(), 0xC5626167.toInt())
    )

    private val HEX_DIGITS = "0123456789ABCDEF".toCharArray()

    private val CS64_FACTOR = 0x82893933.toInt()
    private val CS64_ADJUSTMENT0 = 0xF2F90B1A.toInt()
    private val CS64_ADJUSTMENT1 = 0x0B1A0000
    private val SHA256_ADJUSTMENT = 0xC9DC06A7.toInt()
    private val SIGMA0_ADJUSTMENT = 0x059C0B80
    private val SIGMA1_ADJUSTMENT = 0x000B92C0
}
