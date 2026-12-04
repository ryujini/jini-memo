package com.jinisoft.jinimemo.nearby

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import com.jinisoft.jinimemo.data.Note
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID

/**
 * 메모 한 장을 근처의 지니메모로 보냅니다(v1.2.0).
 *
 * 순서는 이렇습니다.
 * 1. 블루투스 저전력으로 지니메모 전용 서비스를 광고하는 폰을 찾습니다(신호 세기로 '바로 옆' 판정).
 * 2. 찾은 폰에 붙어 인사(HELLO: 전송 번호·크기·지문)를 보내고, 받는 쪽이 알려 주는 위치부터 시작합니다.
 * 3. 가벼운 메모는 그대로 블루투스로, 큰 메모(첨부 파일 포함)는 Wi-Fi Direct 그룹을 만들어 소켓으로 보냅니다.
 * 4. 다 보내면 DONE 을 보내고, 받는 쪽이 확인(ACK)하면 끝냅니다.
 *
 * 화면 가장자리 불빛 상태는 [NearbyEngine] 에 남겨 두어 UI 가 그립니다.
 */
class NearbySender(private val context: Context) {

    private var scope: CoroutineScope? = null
    private var job: Job? = null

    @Volatile
    private var cancelled = false

    /** 지금 보내고 있는지. */
    val busy: Boolean get() = job?.isActive == true

    fun start(note: Note, sensitivity: NearbySensitivity = NearbySensitivity.NORMAL) {
        cancel()
        cancelled = false
        val worker = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = worker
        job = worker.launch {
            try {
                run(note, sensitivity)
            } catch (e: Exception) {
                Log.w(TAG, "보내기 실패", e)
                NearbyEngine.fail("보내지 못했습니다: ${e.message ?: "알 수 없는 오류"}")
            }
        }
    }

    fun cancel() {
        cancelled = true
        job?.cancel()
        job = null
        scope?.cancel()
        scope = null
        link?.close()
        link = null
        wifi?.release()
        wifi = null
    }

    // -- 보내기 -----------------------------------------------------------

    @SuppressLint("MissingPermission")
    private suspend fun run(note: Note, sensitivity: NearbySensitivity) {
        val packResult = NearbyPacker.pack(context, note)
        val packed = packResult.packed
        if (packed == null) {
            NearbyEngine.fail(packResult.error ?: "보낼 수 없는 메모입니다.")
            return
        }
        if (!NearbyPermissions.granted(context)) {
            NearbyEngine.fail("근거리 전송 권한이 필요합니다. 설정에서 블루투스·주변 기기 권한을 허용해 주세요.")
            return
        }
        if (!NearbyPermissions.bluetoothOn(context)) {
            NearbyEngine.fail("블루투스가 꺼져 있습니다. 폰에서 블루투스를 켜 주세요.")
            return
        }

        val transferId = UUID.randomUUID().toString()
        val cipher = SessionCipher(transferId)
        val sha = packed.sha256()
        val hello = NearbyHello(
            transferId = transferId,
            totalBytes = packed.totalBytes,
            sha256 = sha,
            envelopeBytes = packed.envelope.size,
            noteTitle = note.title.ifBlank { "제목 없는 메모" },
            senderName = NearbyIds.senderName(context),
            fileCount = packed.fileCount,
            createdAt = System.currentTimeMillis(),
        )
        val wifiSupported = NearbyPermissions.wifiDirectSupported(context)
        var transport = TransportChoice.choose(
            payloadBytes = packed.totalBytes,
            hasFiles = packed.parts.isNotEmpty(),
            bleFailed = false,
            wifiDirectSupported = wifiSupported,
        )

        NearbyEngine.begin(
            role = NearbyRole.SENDER,
            title = note.title.ifBlank { "제목 없는 메모" },
            message = "주변에서 지니메모를 찾는 중…",
        )

        // 찾기 → 연결. 한 번 실패하면 다시 찾아 한 번 더 시도합니다.
        var device: BluetoothDevice? = null
        var connected: BleLink? = null
        for (attempt in 0 until 2) {
            if (cancelled) return
            NearbyEngine.phase(NearbyPhase.SEARCHING, "주변에서 지니메모를 찾는 중…")
            device = findPeer(sensitivity)
            if (device == null) continue
            NearbyEngine.phase(NearbyPhase.CONNECTING, "${device.name ?: "상대 폰"}에 잇는 중…")
            val candidate = BleLink()
            if (candidate.connect(device) && candidate.awaitReady(15_000L)) {
                connected = candidate
                break
            }
            candidate.close()
        }
        if (connected == null) {
            NearbyEngine.fail(
                "상대 폰을 찾지 못했습니다. 상대 폰에서 지니메모 › 설정 › 근거리 전송 › '근거리 수신 대기'를 켜고, 두 폰을 30cm 안에 붙여 주세요."
            )
            return
        }
        link = connected

        try {
            val control = connected.control ?: run {
                NearbyEngine.fail("상대 폰과 약속을 맞추지 못했습니다.")
                return
            }
            // 인사하고, 받는 쪽이 알려 주는 위치부터 시작합니다(이어받기).
            if (!connected.write(control, NearbyProtocol.hello(hello))) {
                NearbyEngine.fail("상대 폰에 인사를 보내지 못했습니다.")
                return
            }
            val firstAck = connected.awaitAck(8_000L)
            if (firstAck != null && firstAck.status == AckStatus.FAILED) {
                NearbyEngine.fail(firstAck.message.ifBlank { "상대 폰이 받을 수 없다고 했습니다." })
                return
            }
            var offset = firstAck?.offset ?: 0L

            var done = false
            if (transport == Transport.BLE) {
                NearbyEngine.phase(NearbyPhase.TRANSFERRING, "블루투스로 보내는 중…", Transport.BLE)
                done = sendOverBle(connected, packed, cipher, sha, offset)
                if (!done) {
                    if (!wifiSupported) {
                        NearbyEngine.fail("블루투스로 보내지 못했습니다. 두 폰을 더 가까이하고 다시 시도해 주세요.")
                        return
                    }
                    Log.i(TAG, "블루투스 전송 실패 — Wi-Fi Direct 로 다시 시도합니다.")
                    transport = Transport.WIFI_DIRECT
                }
            }
            if (!done && transport == Transport.WIFI_DIRECT) {
                done = sendOverWifi(connected, packed, hello, cipher, sha)
            }
            if (done) {
                NearbyEngine.complete("메모를 보냈습니다.")
            } else if (!cancelled) {
                NearbyEngine.fail("보내지 못했습니다. 두 폰을 가까이하고 다시 시도해 주세요.")
            }
        } finally {
            connected.close()
            link = null
            wifi?.release()
            wifi = null
        }
    }

    // -- 블루투스 ---------------------------------------------------------

    @SuppressLint("MissingPermission")
    private suspend fun findPeer(sensitivity: NearbySensitivity): BluetoothDevice? =
        withTimeoutOrNull(SCAN_TIMEOUT_MS) {
            val manager = context.getSystemService(BluetoothManager::class.java)
                ?: return@withTimeoutOrNull null
            val scanner = manager.adapter?.bluetoothLeScanner ?: return@withTimeoutOrNull null
            val gate = ProximityGate(sensitivity)
            val seen = HashSet<String>()
            var found: BluetoothDevice? = null
            val callback = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult?) {
                    val device = result?.device ?: return
                    if (found != null) return
                    // 같은 기기를 여러 번 보고해도 한 번만 셉니다.
                    seen += device.address
                    if (gate.onRssi(result.rssi)) found = device
                }

                override fun onBatchScanResults(results: MutableList<ScanResult>?) {
                    results?.forEach { onScanResult(0, it) }
                }

                override fun onScanFailed(errorCode: Int) {
                    Log.w(TAG, "블루투스 찾기 실패: $errorCode")
                }
            }
            val filters = listOf(
                ScanFilter.Builder().setServiceUuid(ParcelUuid(NearbyIds.SERVICE)).build()
            )
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            scanner.startScan(filters, settings, callback)
            try {
                while (found == null && !cancelled) delay(120L)
                found
            } finally {
                runCatching { scanner.stopScan(callback) }
            }
        }

    /**
     * 가벼운 메모를 블루투스(GATT)로 보냅니다. MTU 만큼씩 잘라 순서대로 씁니다.
     * 한 토막이라도 쓰기가 실패하면 false(부르는 쪽이 Wi-Fi Direct 로 넘어감).
     */
    private suspend fun sendOverBle(
        link: BleLink,
        packed: NearbyPackage.Packed,
        cipher: SessionCipher,
        sha: String,
        startOffset: Long,
    ): Boolean {
        val data = link.data ?: return false
        // 한 번에 쓸 수 있는 양이 우리 프레임보다 작으면 억지로 보내지 않고 Wi-Fi Direct 로 넘깁니다.
        if (!BleChunk.usable(link.mtu)) return false
        var offset = startOffset
        val chunk = BleChunk.chunkSize(link.mtu)
        while (offset < packed.totalBytes) {
            if (cancelled) return false
            val bytes = packed.slice(offset, chunk)
            if (bytes.isEmpty()) break
            if (!link.write(data, NearbyProtocol.data(offset, bytes, cipher))) return false
            offset += bytes.size
            NearbyEngine.progress(
                progress = offset.toFloat() / packed.totalBytes.toFloat(),
                message = "블루투스로 보내는 중 ${percent(offset, packed.totalBytes)}",
            )
        }
        val control = link.control ?: return false
        if (!link.write(control, NearbyProtocol.done(NearbyDone(packed.totalBytes, sha)))) return false
        val ack = link.awaitAck(10_000L)
        return ack == null || ack.status == AckStatus.COMPLETE
    }

    // -- Wi-Fi Direct ------------------------------------------------------

    private var wifi: WifiDirectLink? = null
    private var link: BleLink? = null

    private suspend fun sendOverWifi(
        link: BleLink,
        packed: NearbyPackage.Packed,
        hello: NearbyHello,
        cipher: SessionCipher,
        sha: String,
    ): Boolean {
        NearbyEngine.phase(NearbyPhase.CONNECTING, "Wi-Fi Direct 로 잇는 중…", Transport.WIFI_DIRECT)
        val direct = WifiDirectLink(context)
        wifi = direct
        if (!direct.available) return false

        val server = try {
            ServerSocket(0).apply { soTimeout = 35_000 }
        } catch (e: Exception) {
            Log.w(TAG, "소켓을 열지 못했습니다", e)
            return false
        }
        val port = server.localPort
        try {
            val group = direct.createGroup() ?: run {
                Log.w(TAG, "Wi-Fi Direct 그룹을 만들지 못했습니다.")
                return false
            }
            val offer = WifiOffer(
                transferId = hello.transferId,
                ssid = group.ssid,
                passphrase = group.passphrase,
                groupOwner = group.ownerAddress,
                port = port,
                totalBytes = packed.totalBytes,
                sha256 = sha,
                envelopeBytes = hello.envelopeBytes,
                noteTitle = hello.noteTitle,
            )
            val control = link.control
            if (control == null || !link.write(control, NearbyProtocol.wifiOffer(offer, cipher))) {
                Log.w(TAG, "Wi-Fi Direct 제안을 보내지 못했습니다.")
                return false
            }
            NearbyEngine.phase(NearbyPhase.CONNECTING, "상대 폰이 Wi-Fi Direct 로 들어오기를 기다리는 중…", Transport.WIFI_DIRECT)
            val socket = try {
                server.accept()
            } catch (e: Exception) {
                Log.w(TAG, "Wi-Fi Direct 접속을 기다리다 시간이 지났습니다", e)
                null
            } ?: return false

            socket.use { client ->
                client.soTimeout = 30_000
                val out = client.getOutputStream()
                val input = client.getInputStream()
                NearbyEngine.phase(NearbyPhase.TRANSFERRING, "Wi-Fi Direct 로 보내는 중…", Transport.WIFI_DIRECT)
                writeFrame(out, NearbyProtocol.hello(hello))
                var offset = readAck(input)?.offset ?: 0L
                val chunk = 16 * 1024
                while (offset < packed.totalBytes) {
                    if (cancelled) return false
                    val bytes = packed.slice(offset, chunk)
                    if (bytes.isEmpty()) break
                    writeFrame(out, NearbyProtocol.data(offset, bytes, cipher))
                    offset += bytes.size
                    NearbyEngine.progress(
                        progress = offset.toFloat() / packed.totalBytes.toFloat(),
                        message = "Wi-Fi Direct 로 보내는 중 ${percent(offset, packed.totalBytes)}",
                    )
                }
                writeFrame(out, NearbyProtocol.done(NearbyDone(packed.totalBytes, sha)))
                val ack = readAck(input)
                return ack == null || ack.status == AckStatus.COMPLETE
            }
        } catch (e: Exception) {
            Log.w(TAG, "Wi-Fi Direct 전송 실패", e)
            return false
        } finally {
            runCatching { server.close() }
            direct.release()
        }
    }

    // -- 소켓 프레임 -------------------------------------------------------

    private fun writeFrame(out: OutputStream, frame: ByteArray) {
        out.write(NearbyProtocol.lengthPrefix(frame.size))
        out.write(frame)
        out.flush()
    }

    /** 소켓에서 ACK 가 올 때까지 몇 개의 프레임을 건너뛰며 읽습니다. 시간이 지나면 null. */
    private fun readAck(input: InputStream): NearbyAck? {
        val deadline = System.currentTimeMillis() + 30_000L
        while (System.currentTimeMillis() < deadline) {
            val frame = readFrame(input) ?: return null
            val parsed = NearbyProtocol.parse(frame) ?: continue
            when (parsed.kind) {
                NearbyFrame.ACK -> return NearbyProtocol.decodeAck(parsed)
                NearbyFrame.ERROR -> return NearbyAck(AckStatus.FAILED, 0L, NearbyProtocol.decodeError(parsed).orEmpty())
            }
        }
        return null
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

    private fun percent(done: Long, total: Long): String {
        if (total <= 0L) return "0%"
        return "${(done * 100 / total)}%"
    }

    // -- 블루투스 연결 -----------------------------------------------------

    /**
     * 상대 폰 하나와의 블루투스 연결.
     * 연결 → 서비스 찾기 → MTU 키우기 → 쓰기/알림.
     */
    @SuppressLint("MissingPermission")
    private inner class BleLink : BluetoothGattCallback() {

        @Volatile
        private var gatt: BluetoothGatt? = null

        @Volatile
        private var connected = false

        @Volatile
        private var ready = false

        @Volatile
        private var closed = false

        @Volatile
        private var writeStatus: Int? = null

        @Volatile
        private var ackFrame: NearbyAck? = null

        @Volatile
        var mtu: Int = 23
            private set

        var control: BluetoothGattCharacteristic? = null
            private set

        var data: BluetoothGattCharacteristic? = null
            private set

        fun connect(device: BluetoothDevice): Boolean {
            val created = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                device.connectGatt(context, false, this, BluetoothDevice.TRANSPORT_LE)
            } else {
                @Suppress("DEPRECATION")
                device.connectGatt(context, false, this)
            }
            gatt = created
            return created != null
        }

        /** 연결되고 서비스까지 찾았는지 기다립니다. */
        suspend fun awaitReady(timeoutMs: Long): Boolean {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                if (ready) return true
                if (closed || cancelled) return false
                delay(100L)
            }
            return ready
        }

        suspend fun write(characteristic: BluetoothGattCharacteristic, bytes: ByteArray): Boolean {
            val gatt = gatt ?: return false
            if (closed) return false
            writeStatus = null
            val started = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeCharacteristic(characteristic, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) ==
                        android.bluetooth.BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    @Suppress("DEPRECATION")
                    characteristic.value = bytes
                    @Suppress("DEPRECATION")
                    gatt.writeCharacteristic(characteristic)
                }
            } catch (e: Exception) {
                Log.w(TAG, "쓰기 실패", e)
                false
            }
            if (!started) return false
            val deadline = System.currentTimeMillis() + 8_000L
            while (System.currentTimeMillis() < deadline) {
                val status = writeStatus
                if (status != null) return status == BluetoothGatt.GATT_SUCCESS
                if (closed) return false
                delay(20L)
            }
            return false
        }

        /** 받는 쪽이 알려 주는 다음 위치를 기다립니다(없으면 null). */
        suspend fun awaitAck(timeoutMs: Long): NearbyAck? {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                ackFrame?.let { return it }
                if (closed) return null
                delay(50L)
            }
            return null
        }

        fun close() {
            if (closed) return
            closed = true
            connected = false
            ready = false
            val current = gatt
            gatt = null
            if (current != null) {
                try {
                    current.disconnect()
                } catch (e: Exception) {
                    // 이미 끊겼으면 그만입니다.
                }
                try {
                    current.close()
                } catch (e: Exception) {
                    // 이미 닫혔으면 그만입니다.
                }
            }
        }

        override fun onConnectionStateChange(gatt: BluetoothGatt?, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                connected = true
                try {
                    gatt?.discoverServices()
                } catch (e: Exception) {
                    Log.w(TAG, "서비스 찾기 실패", e)
                }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                connected = false
                ready = false
                if (!closed) {
                    // 저절로 끊기면 닫힌 것으로 표시해 기다리던 쪽이 빨리 빠져나옵니다.
                    closed = true
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt?, status: Int) {
            val connection = gatt ?: return
            val service = connection.getService(NearbyIds.SERVICE) ?: return
            val controlCharacteristic = service.getCharacteristic(NearbyIds.CONTROL)
            val dataCharacteristic = service.getCharacteristic(NearbyIds.DATA)
            if (controlCharacteristic == null || dataCharacteristic == null) {
                Log.w(TAG, "상대 폰에 필요한 서비스가 없습니다.")
                return
            }
            control = controlCharacteristic
            data = dataCharacteristic
            val raised = try {
                connection.requestMtu(517)
            } catch (e: Exception) {
                false
            }
            if (!raised) {
                ready = true
            }
            enableNotifications(connection, controlCharacteristic)
        }

        override fun onMtuChanged(gatt: BluetoothGatt?, mtu: Int, status: Int) {
            this.mtu = if (status == BluetoothGatt.GATT_SUCCESS) mtu else 23
            ready = true
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt?,
            characteristic: BluetoothGattCharacteristic?,
            status: Int,
        ) {
            writeStatus = status
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            handleNotification(value)
        }

        /** Android 13 미만에서는 값이 실린 이 함수가 불립니다. */
        @Deprecated("Android 13 미만에서 불립니다.")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            @Suppress("DEPRECATION")
            val value = characteristic.value ?: return
            handleNotification(value)
        }

        private fun handleNotification(value: ByteArray) {
            val frame = NearbyProtocol.parse(value) ?: return
            when (frame.kind) {
                NearbyFrame.ACK -> ackFrame = NearbyProtocol.decodeAck(frame)
                NearbyFrame.ERROR -> ackFrame = NearbyAck(
                    status = AckStatus.FAILED,
                    offset = 0L,
                    message = NearbyProtocol.decodeError(frame).orEmpty(),
                )
            }
        }

        private fun enableNotifications(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            try {
                gatt.setCharacteristicNotification(characteristic, true)
                val descriptor = characteristic.getDescriptor(NearbyIds.CCCD) ?: return
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    gatt.writeDescriptor(descriptor)
                }
            } catch (e: Exception) {
                Log.w(TAG, "알림을 켜지 못했습니다(전송은 그대로 진행).", e)
            }
        }
    }

    private companion object {
        const val TAG = "NearbySender"
        const val SCAN_TIMEOUT_MS = 30_000L
    }
}
