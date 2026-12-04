package com.jinisoft.jinimemo.nearby

import android.content.Context
import android.util.Log
import java.io.File
import java.io.RandomAccessFile

/**
 * 받는 쪽의 속 내용. 블루투스(GATT)로 받든 Wi-Fi Direct 소켓으로 받든 같은 규칙을 씁니다.
 *
 * - 인사(HELLO)가 오면 임시 파일을 열고, 이미 받던 것이 있으면 그 위치부터 이어받습니다.
 * - 본문(DATA)이 오면 겹치는 부분은 건너뛰고 새 부분만 붙입니다(중복 무시).
 * - 완료(DONE)가 오면 크기와 SHA-256 을 확인하고, 맞으면 메모로 저장합니다.
 * - 이미 받은 전송번호는 다시 저장하지 않습니다.
 *
 * 부르는 쪽(블루투스 서버·소켓 읽기)은 [handle] 이 돌려주는 바이트를 그대로 상대에게 보내면 됩니다.
 */
class NearbyReceiverCore(
    private val context: Context,
    private val onProgress: (Float, String) -> Unit,
    private val onReceived: (noteId: String, title: String) -> Unit,
    private val onWifiOffer: (WifiOffer) -> Unit,
    private val onFailed: (String) -> Unit,
) {

    private class Session(
        val hello: NearbyHello,
        val cipher: SessionCipher,
        val temp: File,
        val file: RandomAccessFile,
        var goodOffset: Long,
    )

    private var session: Session? = null
    private val ledger = TransferLedger(loadLedger())

    /** 프레임 하나를 처리하고, 상대에게 보낼 답이 있으면 그 바이트를 돌려줍니다. */
    @Synchronized
    fun handle(frame: NearbyProtocol.Frame): ByteArray? {
        return try {
            when (frame.kind) {
                NearbyFrame.HELLO -> onHello(frame)
                NearbyFrame.DATA -> onData(frame)
                NearbyFrame.DONE -> onDone(frame)
                NearbyFrame.WIFI_OFFER -> onWifiOffer(frame)
                NearbyFrame.ERROR -> {
                    Log.w(TAG, "상대가 오류를 알렸습니다: ${NearbyProtocol.decodeError(frame)}")
                    abort("상대가 보내기를 그만두었습니다.")
                    NearbyProtocol.ack(NearbyAck(AckStatus.FAILED, session?.goodOffset ?: 0L))
                }
                else -> null
            }
        } catch (e: Exception) {
            Log.w(TAG, "받기 처리 실패", e)
            NearbyProtocol.error("받는 중 문제가 생겼습니다: ${e.message ?: "알 수 없는 오류"}")
        }
    }

    /** 지금 받고 있는지. */
    @Synchronized
    fun receiving(): Boolean = session != null

    /** 받던 것을 그만둡니다(임시 파일은 이어받기를 위해 그대로 둡니다). */
    @Synchronized
    fun abort(message: String = "") {
        session?.let { close(it) }
        session = null
        if (message.isNotBlank()) onFailed(message)
    }

    // -- 처리 -------------------------------------------------------------

    private fun onHello(frame: NearbyProtocol.Frame): ByteArray {
        val hello = NearbyProtocol.decodeHello(frame)
            ?: return NearbyProtocol.error("인사 형식이 맞지 않습니다.")
        if (ledger.isDuplicate(hello.transferId)) {
            return NearbyProtocol.ack(
                NearbyAck(AckStatus.FAILED, hello.totalBytes, "이미 받은 메모입니다.")
            )
        }
        session?.let { close(it) }
        session = null

        val dir = File(context.cacheDir, NearbyIds.TEMP_DIR).apply { mkdirs() }
        val temp = File(dir, "in_${hello.transferId}.part")
        var resume = if (temp.isFile) temp.length().coerceAtMost(hello.totalBytes) else 0L
        val file = RandomAccessFile(temp, "rw")
        if (resume == 0L || temp.length() > hello.totalBytes) {
            file.setLength(0)
            resume = 0L
        }
        file.seek(resume)
        session = Session(
            hello = hello,
            cipher = SessionCipher(hello.transferId),
            temp = temp,
            file = file,
            goodOffset = resume,
        )
        onProgress(
            Receive.progress(resume, hello.totalBytes),
            if (resume > 0L) "이어받는 중 ${hello.noteTitle}" else "메모를 받는 중…",
        )
        return NearbyProtocol.ack(NearbyAck(AckStatus.MORE, resume))
    }

    private fun onData(frame: NearbyProtocol.Frame): ByteArray? {
        val current = session ?: return NearbyProtocol.error("인사 없이 본문이 왔습니다.")
        val decoded = NearbyProtocol.decodeData(frame) ?: return null
        val offset = decoded.first
        val plain = current.cipher.open(offset, decoded.second)
            ?: return NearbyProtocol.ack(
                NearbyAck(AckStatus.FAILED, current.goodOffset, "암호를 풀지 못했습니다.")
            )
        val plan = Receive.plan(current.goodOffset, current.hello.totalBytes, offset, plain.size)
        return when (plan.code) {
            Receive.ACCEPT -> {
                current.file.seek(current.goodOffset)
                current.file.write(plain, plan.skip, plan.length)
                current.goodOffset = plan.nextOffset
                onProgress(
                    Receive.progress(current.goodOffset, current.hello.totalBytes),
                    "메모를 받는 중 ${(current.goodOffset * 100 / current.hello.totalBytes)}%",
                )
                null
            }
            // 중간이 비었으면 받은 위치를 알려 다시 보내게 합니다.
            Receive.GAP -> NearbyProtocol.ack(NearbyAck(AckStatus.MORE, current.goodOffset))
            // 이미 받은 부분·넘치는 부분은 그냥 무시합니다.
            else -> null
        }
    }

    private fun onDone(frame: NearbyProtocol.Frame): ByteArray {
        val done = NearbyProtocol.decodeDone(frame)
            ?: return NearbyProtocol.error("완료 형식이 맞지 않습니다.")
        val current = session ?: return NearbyProtocol.ack(
            NearbyAck(AckStatus.FAILED, 0L, "인사 없이 완료가 왔습니다.")
        )
        try {
            current.file.fd.sync()
            current.file.close()
        } catch (e: Exception) {
            Log.w(TAG, "임시 파일을 닫지 못했습니다", e)
        }
        val size = current.temp.length()
        if (size != current.hello.totalBytes || done.totalBytes != current.hello.totalBytes) {
            current.temp.delete()
            session = null
            val message = "받은 크기가 맞지 않습니다(${size}/${current.hello.totalBytes})."
            onFailed(message)
            return NearbyProtocol.ack(NearbyAck(AckStatus.FAILED, 0L, message))
        }
        val sha = Sha256.ofFile(current.temp)
        if (!sha.equals(done.sha256, ignoreCase = true) || !sha.equals(current.hello.sha256, ignoreCase = true)) {
            current.temp.delete()
            session = null
            val message = "받은 내용이 보낸 내용과 다릅니다(무결성 확인 실패)."
            onFailed(message)
            return NearbyProtocol.ack(NearbyAck(AckStatus.FAILED, 0L, message))
        }
        val noteId = NearbyInbox.save(context, current.temp, current.hello.envelopeBytes)
        session = null
        if (noteId == null) {
            current.temp.delete()
            val message = "받은 메모를 저장하지 못했습니다."
            onFailed(message)
            return NearbyProtocol.ack(NearbyAck(AckStatus.FAILED, 0L, message))
        }
        rememberLedger(current.hello.transferId)
        current.temp.delete()
        onProgress(1f, "받기 완료")
        onReceived(noteId, current.hello.noteTitle)
        return NearbyProtocol.ack(NearbyAck(AckStatus.COMPLETE, current.hello.totalBytes))
    }

    private fun onWifiOffer(frame: NearbyProtocol.Frame): ByteArray? {
        val current = session ?: return NearbyProtocol.error("인사 없이 제안이 왔습니다.")
        val offer = NearbyProtocol.decodeWifiOffer(frame, current.cipher) ?: return null
        onWifiOffer(offer)
        return NearbyProtocol.frame(
            NearbyFrame.WIFI_READY,
            offer.transferId.toByteArray(Charsets.UTF_8),
        )
    }

    private fun close(session: Session) {
        try {
            session.file.fd.sync()
        } catch (e: Exception) {
            // 이미 닫혔으면 그만입니다.
        }
        try {
            session.file.close()
        } catch (e: Exception) {
            // 이미 닫혔으면 그만입니다.
        }
    }

    // -- 이미 받은 전송 기억 ----------------------------------------------

    private fun loadLedger(): List<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_LEDGER, emptySet())
            .orEmpty()
            .toList()

    private fun rememberLedger(transferId: String) {
        val snapshot = ledger.remember(transferId)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_LEDGER, snapshot.toSet())
            .apply()
    }

    private companion object {
        const val TAG = "NearbyReceiver"
        const val PREFS = "jinimemo_nearby"
        const val KEY_LEDGER = "received_transfers"
    }
}
