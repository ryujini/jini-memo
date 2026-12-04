package com.jinisoft.jinimemo.nearby

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * 받는 쪽의 블루투스 서버.
 *
 * 지니메모 전용 서비스 UUID 를 광고해 두면, 보내는 쪽이 그것을 보고 붙습니다.
 * 붙은 폰이 보내는 인사·본문·완료를 [NearbyReceiverCore] 에 넘기고, 답(ACK)을 그 폰에 알림으로 돌려줍니다.
 * 시스템의 "연결하시겠습니까?" 창을 띄우지 않는 것이 이 방식의 장점입니다(작은 메모는 완전 자동).
 */
class NearbyGattServer(
    private val context: Context,
    private val core: NearbyReceiverCore,
    private val onWifiOffer: (WifiOffer) -> Unit,
) {

    /** 지금 광고 중인지. */
    @Volatile
    var listening: Boolean = false
        private set

    @Volatile
    private var lastError: String = ""

    private var server: BluetoothGattServer? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var control: BluetoothGattCharacteristic? = null
    private var data: BluetoothGattCharacteristic? = null

    /** 알림을 켠 폰(ACK 를 돌려줄 대상). */
    private val subscribers = ConcurrentHashMap<String, BluetoothDevice>()
    private val connected = ConcurrentHashMap<String, BluetoothDevice>()
    private val worker = Executors.newSingleThreadExecutor()

    /**
     * 서버를 열고 광고를 시작합니다.
     * 권한이 없거나 블루투스가 꺼져 있으면 false.
     */
    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (listening) return true
        val manager = context.getSystemService(BluetoothManager::class.java)
        val adapter = manager?.adapter
        if (manager == null || adapter == null || !adapter.isEnabled) {
            lastError = "블루투스가 꺼져 있습니다."
            return false
        }
        return try {
            val gattServer = manager.openGattServer(context, callback) ?: run {
                lastError = "블루투스 서버를 열지 못했습니다."
                return false
            }
            val service = BluetoothGattService(NearbyIds.SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY)

            val controlCharacteristic = BluetoothGattCharacteristic(
                NearbyIds.CONTROL,
                BluetoothGattCharacteristic.PROPERTY_WRITE or
                    BluetoothGattCharacteristic.PROPERTY_NOTIFY or
                    BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_WRITE,
            )
            controlCharacteristic.addDescriptor(
                BluetoothGattDescriptor(NearbyIds.CCCD, BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE)
            )
            val dataCharacteristic = BluetoothGattCharacteristic(
                NearbyIds.DATA,
                BluetoothGattCharacteristic.PROPERTY_WRITE or
                    BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
                BluetoothGattCharacteristic.PERMISSION_WRITE,
            )
            service.addCharacteristic(controlCharacteristic)
            service.addCharacteristic(dataCharacteristic)

            if (!gattServer.addService(service)) {
                gattServer.close()
                lastError = "블루투스 서비스를 등록하지 못했습니다."
                return false
            }
            server = gattServer
            control = controlCharacteristic
            data = dataCharacteristic
            listening = true
            startAdvertising(adapter)
            true
        } catch (e: SecurityException) {
            lastError = "블루투스 권한이 없습니다."
            Log.w(TAG, "서버를 열 권한이 없습니다", e)
            false
        } catch (e: Exception) {
            lastError = "블루투스 서버를 열지 못했습니다: ${e.message}"
            Log.w(TAG, "서버를 열지 못했습니다", e)
            false
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAdvertising(adapter: android.bluetooth.BluetoothAdapter) {
        advertiser = adapter.bluetoothLeAdvertiser ?: run {
            Log.w(TAG, "이 폰은 블루투스 광고를 지원하지 않습니다.")
            return
        }
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
            .setConnectable(true)
            .setTimeout(0)
            .build()
        val payload = AdvertiseData.Builder()
            .addServiceUuid(ParcelUuid(NearbyIds.SERVICE))
            .setIncludeDeviceName(false)
            .build()
        val scanResponse = AdvertiseData.Builder()
            .setIncludeDeviceName(true)
            .build()
        try {
            advertiser?.startAdvertising(
                settings,
                payload,
                scanResponse,
                object : AdvertiseCallback() {
                    override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
                        Log.i(TAG, "근거리 수신 대기를 시작했습니다.")
                    }

                    override fun onStartFailure(errorCode: Int) {
                        lastError = advertiseError(errorCode)
                        Log.w(TAG, "광고를 시작하지 못했습니다: $errorCode")
                    }
                },
            )
        } catch (e: SecurityException) {
            lastError = "블루투스 광고 권한이 없습니다."
        }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        listening = false
        try {
            advertiser?.stopAdvertising(object : AdvertiseCallback() {})
        } catch (e: Exception) {
            // 이미 멈췄으면 그만입니다.
        }
        advertiser = null
        try {
            server?.close()
        } catch (e: Exception) {
            // 이미 닫혔으면 그만입니다.
        }
        server = null
        control = null
        data = null
        subscribers.clear()
        connected.clear()
    }

    /** 지금 상태를 사람이 읽을 문장으로. */
    fun statusText(): String = when {
        listening -> "근거리 수신 대기 중"
        lastError.isNotBlank() -> lastError
        else -> "수신 대기 꺼짐"
    }

    /** 연결된 폰들에 같은 알림을 보냅니다(진행 상황 표시용). */
    @SuppressLint("MissingPermission")
    fun notifyAll(frame: ByteArray) {
        val targets = if (subscribers.isNotEmpty()) subscribers.values.toList() else connected.values.toList()
        targets.forEach { send(it, frame) }
    }

    // -- 블루투스 서버 콜백 -----------------------------------------------

    private val callback = object : BluetoothGattServerCallback() {

        override fun onConnectionStateChange(device: BluetoothDevice?, status: Int, newState: Int) {
            if (device == null) return
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                connected[device.address] = device
            } else {
                connected.remove(device.address)
                subscribers.remove(device.address)
            }
        }

        override fun onDescriptorWriteRequest(
            device: BluetoothDevice?,
            requestId: Int,
            descriptor: BluetoothGattDescriptor?,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?,
        ) {
            if (device != null && descriptor?.uuid == NearbyIds.CCCD) {
                if (value != null && value.isNotEmpty() && value[0].toInt() != 0) {
                    subscribers[device.address] = device
                } else {
                    subscribers.remove(device.address)
                }
            }
            respond(device, requestId, responseNeeded)
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice?,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic?,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?,
        ) {
            // 쓰기 요청은 바로 "받았다"고 답하고, 내용 처리는 따로 합니다.
            respond(device, requestId, responseNeeded)
            if (device == null || characteristic == null || value == null) return
            if (preparedWrite) return
            val copy = value.copyOf()
            worker.execute {
                val frame = NearbyProtocol.parse(copy) ?: return@execute
                val reply = core.handle(frame) ?: return@execute
                send(device, reply)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun respond(device: BluetoothDevice?, requestId: Int, responseNeeded: Boolean) {
        if (!responseNeeded || device == null) return
        try {
            server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
        } catch (e: Exception) {
            Log.w(TAG, "응답을 보내지 못했습니다", e)
        }
    }

    @SuppressLint("MissingPermission")
    private fun send(device: BluetoothDevice, frame: ByteArray) {
        val gattServer = server ?: return
        val characteristic = control ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gattServer.notifyCharacteristicChanged(device, characteristic, false, frame)
            } else {
                @Suppress("DEPRECATION")
                characteristic.value = frame
                @Suppress("DEPRECATION")
                gattServer.notifyCharacteristicChanged(device, characteristic, false)
            }
        } catch (e: Exception) {
            Log.w(TAG, "알림을 보내지 못했습니다", e)
        }
    }

    private fun advertiseError(code: Int): String = when (code) {
        AdvertiseCallback.ADVERTISE_FAILED_DATA_TOO_LARGE -> "광고 데이터가 너무 큽니다."
        AdvertiseCallback.ADVERTISE_FAILED_TOO_MANY_ADVERTISERS -> "이미 다른 앱이 광고 중입니다. 그 앱을 끄고 다시 켜 주세요."
        AdvertiseCallback.ADVERTISE_FAILED_ALREADY_STARTED -> "이미 수신 대기 중입니다."
        AdvertiseCallback.ADVERTISE_FAILED_INTERNAL_ERROR -> "블루투스 광고에 문제가 생겼습니다."
        AdvertiseCallback.ADVERTISE_FAILED_FEATURE_UNSUPPORTED -> "이 폰은 블루투스 광고를 지원하지 않습니다."
        else -> "블루투스 광고를 시작하지 못했습니다($code)."
    }

    private companion object {
        const val TAG = "NearbyGatt"
    }
}
