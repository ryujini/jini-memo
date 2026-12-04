package com.jinisoft.jinimemo.nearby

import android.content.Context
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.net.wifi.WpsInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Wi-Fi Direct 로 두 폰을 직접 잇는 도구.
 *
 * 큰 메모(사진·손글씨·첨부 포함)는 블루투스로 보내기엔 느리므로,
 * 보내는 쪽이 그룹 방장이 되어 Wi-Fi Direct 그룹을 만들고, 받는 쪽이 그 그룹에 들어와
 * 방장의 소켓에 접속합니다. 그룹 이름·암호·방장 주소는 블루투스로 미리 알려 줍니다.
 *
 * WifiP2pManager 는 만들 때 정한 스레드(메인)에서만 부를 수 있어서,
 * 명령은 메인으로 보내고 결과는 기다렸다 받는 식으로 감쌌습니다.
 */
@android.annotation.SuppressLint("MissingPermission")
class WifiDirectLink(context: Context) {

    data class Group(val ssid: String, val passphrase: String, val ownerAddress: String)

    private val app = context.applicationContext
    private val manager: WifiP2pManager? =
        app.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private val channel: WifiP2pManager.Channel? = manager?.initialize(app, Looper.getMainLooper()) { }
    private val main = Handler(Looper.getMainLooper())

    val available: Boolean get() = manager != null && channel != null

    /**
     * 이 폰의 Wi-Fi Direct 주소(방장 주소로 알려 줄 값).
     *
     * 안드로이드 10(API 29)부터 바로 물어볼 수 있고, 그 전에는 그룹을 만든 뒤
     * 그룹 정보의 방장 주소로 대신합니다([createGroup]).
     */
    fun ownAddress(): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return ""
        val manager = manager ?: return ""
        val channel = channel ?: return ""
        return onMain {
            var address = ""
            manager.requestDeviceInfo(channel) { device: WifiP2pDevice? ->
                address = device?.deviceAddress.orEmpty()
            }
            address
        }.orEmpty()
    }

    /**
     * 그룹을 만들고 방장이 됩니다. 그룹 이름·암호를 돌려줍니다. 실패하면 null.
     */
    fun createGroup(timeoutMs: Long = 15_000L): Group? {
        val manager = manager ?: return null
        val channel = channel ?: return null
        val latch = CountDownLatch(1)
        var created = false
        main.post {
            try {
                manager.createGroup(channel, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        created = true
                        latch.countDown()
                    }

                    override fun onFailure(reason: Int) {
                        Log.w(TAG, "Wi-Fi Direct 그룹 만들기 실패: $reason")
                        latch.countDown()
                    }
                })
            } catch (e: SecurityException) {
                Log.w(TAG, "Wi-Fi Direct 권한 없음", e)
                latch.countDown()
            }
        }
        if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS) || !created) return null

        // 그룹 정보(이름·암호)가 채워질 때까지 조금 기다립니다.
        val group = awaitGroupInfo(8_000L) ?: return null
        // 방장 주소는 그룹 정보에서 먼저 얻고(모든 버전), 없으면 직접 물어봅니다.
        var address = group.owner?.deviceAddress.orEmpty()
        if (address.isBlank()) address = ownAddress()
        if (address.isBlank()) {
            Log.w(TAG, "Wi-Fi Direct 주소를 읽지 못했습니다.")
        }
        return Group(
            ssid = group.networkName.orEmpty(),
            passphrase = group.passphrase.orEmpty(),
            ownerAddress = address,
        )
    }

    /**
     * 보내는 쪽이 만든 그룹에 들어가 방장의 IP 주소를 받습니다. 실패하면 null.
     */
    fun joinGroup(offer: WifiOffer, timeoutMs: Long = 30_000L): String? {
        val manager = manager ?: return null
        val channel = channel ?: return null
        val owner = offer.groupOwner.trim()
        if (owner.isBlank()) return null

        // 1) 주변 기기 찾기를 켜고, 방장이 보이면 그 기기로 connect 합니다.
        val discover = CountDownLatch(1)
        main.post {
            try {
                manager.discoverPeers(channel, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() = discover.countDown()
                    override fun onFailure(reason: Int) {
                        Log.w(TAG, "주변 기기 찾기 실패: $reason")
                        discover.countDown()
                    }
                })
            } catch (e: SecurityException) {
                discover.countDown()
            }
        }
        discover.await(5, TimeUnit.SECONDS)

        if (!waitForPeer(owner, 15_000L)) {
            Log.w(TAG, "방장($owner)을 주변에서 찾지 못했습니다. 그래도 connect 를 시도합니다.")
        }

        val connected = CountDownLatch(1)
        var accepted = false
        main.post {
            try {
                val config = WifiP2pConfig().apply {
                    deviceAddress = owner
                    wps.setup = WpsInfo.PBC
                }
                manager.connect(channel, config, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        accepted = true
                        connected.countDown()
                    }

                    override fun onFailure(reason: Int) {
                        Log.w(TAG, "Wi-Fi Direct 연결 실패: $reason")
                        connected.countDown()
                    }
                })
            } catch (e: SecurityException) {
                Log.w(TAG, "Wi-Fi Direct 권한 없음", e)
                connected.countDown()
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Wi-Fi Direct 주소가 올바르지 않습니다: $owner", e)
                connected.countDown()
            }
        }
        if (!connected.await(timeoutMs, TimeUnit.MILLISECONDS) || !accepted) return null

        // 2) 연결이 자리 잡고 방장 주소가 나올 때까지 기다립니다.
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val info = requestConnectionInfo()
            if (info != null && info.groupFormed) {
                val host = info.groupOwnerAddress?.hostAddress
                if (!host.isNullOrBlank()) return host
            }
            Thread.sleep(400L)
        }
        return null
    }

    /** 그룹을 없애고 원래대로 돌립니다(보내는 쪽이 끝난 뒤). */
    fun release() {
        val manager = manager ?: return
        val channel = channel ?: return
        main.post {
            try {
                manager.removeGroup(channel, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() = Unit
                    override fun onFailure(reason: Int) = Unit
                })
            } catch (e: Exception) {
                // 이미 없어졌으면 그만입니다.
            }
        }
    }

    // -- 안쪽 -------------------------------------------------------------

    private fun awaitGroupInfo(timeoutMs: Long): WifiP2pGroup? {
        val manager = manager ?: return null
        val channel = channel ?: return null
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val group = onMain {
                var value: WifiP2pGroup? = null
                manager.requestGroupInfo(channel) { info: WifiP2pGroup? -> value = info }
                value
            }
            if (group != null && !group.networkName.isNullOrBlank()) return group
            Thread.sleep(300L)
        }
        return null
    }

    private fun requestConnectionInfo(): WifiP2pInfo? {
        val manager = manager ?: return null
        val channel = channel ?: return null
        return onMain {
            var value: WifiP2pInfo? = null
            manager.requestConnectionInfo(channel) { info: WifiP2pInfo? -> value = info }
            value
        }
    }

    private fun waitForPeer(address: String, timeoutMs: Long): Boolean {
        val manager = manager ?: return false
        val channel = channel ?: return false
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val peers = onMain {
                var list: Collection<WifiP2pDevice> = emptyList()
                manager.requestPeers(channel) { peerList -> list = peerList.deviceList.orEmpty() }
                list
            }.orEmpty()
            if (peers.any { it.deviceAddress.equals(address, ignoreCase = true) }) return true
            Thread.sleep(300L)
        }
        return false
    }

    /**
     * WifiP2pManager 호출은 메인 스레드에서만 해야 합니다.
     * 결과를 바로 주는 호출은 메인에서 돌리고 값을 받아 옵니다.
     */
    private fun <T> onMain(block: () -> T): T? {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return try {
                block()
            } catch (e: Exception) {
                Log.w(TAG, "WifiP2p 호출 실패", e)
                null
            }
        }
        val latch = CountDownLatch(1)
        var result: T? = null
        main.post {
            try {
                result = block()
            } catch (e: Exception) {
                Log.w(TAG, "WifiP2p 호출 실패", e)
            } finally {
                latch.countDown()
            }
        }
        latch.await(3, TimeUnit.SECONDS)
        return result
    }

    private companion object {
        const val TAG = "NearbyWifi"
    }
}
