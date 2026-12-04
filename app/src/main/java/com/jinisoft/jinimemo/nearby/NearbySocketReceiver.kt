package com.jinisoft.jinimemo.nearby

import android.content.Context
import android.util.Log
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * 받는 쪽에서 Wi-Fi Direct 로 이어받습니다.
 *
 * 보내는 쪽이 블루투스로 알려 준 그룹(이름·암호·방장 주소·포트)에 들어가,
 * 방장의 소켓에 붙어 같은 약속(프레임)으로 본문을 받습니다.
 */
class NearbySocketReceiver(private val context: Context, private val core: NearbyReceiverCore) {

    /**
     * Wi-Fi Direct 로 붙어 다 받을 때까지 읽습니다.
     * 성공(완료 확인까지)하면 true.
     */
    fun receive(offer: WifiOffer): Boolean {
        val link = WifiDirectLink(context)
        if (!link.available) return false
        val host = link.joinGroup(offer)
        if (host.isNullOrBlank()) {
            Log.w(TAG, "Wi-Fi Direct 그룹에 들어가지 못했습니다.")
            return false
        }
        NearbyEngine.phase(NearbyPhase.CONNECTING, "Wi-Fi Direct 로 잇는 중…", Transport.WIFI_DIRECT)
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(host, offer.port), 15_000)
            socket.soTimeout = 45_000
            socket.use { client ->
                NearbyEngine.phase(NearbyPhase.TRANSFERRING, "Wi-Fi Direct 로 받는 중…", Transport.WIFI_DIRECT)
                val input = client.getInputStream()
                val output = client.getOutputStream()
                while (true) {
                    val frame = readFrame(input) ?: break
                    val parsed = NearbyProtocol.parse(frame) ?: continue
                    val reply = core.handle(parsed)
                    if (reply != null) writeFrame(output, reply)
                    if (parsed.kind == NearbyFrame.DONE) {
                        // 완료 확인까지 보내고 끝냅니다.
                        val ack = reply
                            ?.let { NearbyProtocol.parse(it) }
                            ?.let { NearbyProtocol.decodeAck(it) }
                        return ack?.status == AckStatus.COMPLETE
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Wi-Fi Direct 수신 실패", e)
            core.abort("Wi-Fi Direct 로 받지 못했습니다.")
            return false
        } finally {
            runCatching { socket.close() }
        }
        // 연결이 먼저 끊기면 받던 것을 그만두지 않고 이어받기를 위해 남겨 둡니다.
        return false
    }

    private fun writeFrame(out: OutputStream, frame: ByteArray) {
        out.write(NearbyProtocol.lengthPrefix(frame.size))
        out.write(frame)
        out.flush()
    }

    private fun readFrame(input: InputStream): ByteArray? {
        val header = ByteArray(4)
        if (!readFully(input, header)) return null
        val length = NearbyProtocol.getInt(header, 0)
        if (length <= 0 || length > NearbyProtocol.MAX_PAYLOAD + NearbyProtocol.HEADER_BYTES) return null
        val body = ByteArray(length)
        return if (readFully(input, body)) body else null
    }

    private fun readFully(input: InputStream, target: ByteArray): Boolean {
        var read = 0
        while (read < target.size) {
            val n = input.read(target, read, target.size - read)
            if (n < 0) return false
            read += n
        }
        return true
    }

    private companion object {
        const val TAG = "NearbySocket"
    }
}
