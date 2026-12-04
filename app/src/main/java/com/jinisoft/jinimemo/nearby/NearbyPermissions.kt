package com.jinisoft.jinimemo.nearby

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * 근거리 전송에 필요한 권한.
 *
 * 안드로이드 버전마다 이름이 다릅니다.
 * - 12(API 31) 이상: BLUETOOTH_SCAN · BLUETOOTH_ADVERTISE · BLUETOOTH_CONNECT
 * - 11(API 30) 이하: BLUETOOTH · BLUETOOTH_ADMIN + 위치(ACCESS_FINE_LOCATION)
 * - 13(API 33) 이상 Wi-Fi Direct: NEARBY_WIFI_DEVICES
 * - 12(API 32) 이하 Wi-Fi Direct: 위치(ACCESS_FINE_LOCATION)
 */
object NearbyPermissions {

    /** 블루투스로 찾고 보내고 받는 데 필요한 권한. */
    fun bluetooth(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE,
                Manifest.permission.BLUETOOTH_CONNECT,
            )
        } else {
            arrayOf(
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN,
                Manifest.permission.ACCESS_FINE_LOCATION,
            )
        }

    /** Wi-Fi Direct 로 큰 메모를 받을 때 필요한 권한. */
    fun wifi(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun all(): Array<String> = (bluetooth().toList() + wifi().toList()).distinct().toTypedArray()

    fun granted(context: Context): Boolean =
        all().all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }

    /** 하나라도 허용되지 않은 권한(안내 문구에 쓸 이름). */
    fun missing(context: Context): List<String> =
        all().filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }

    fun bluetoothOn(context: Context): Boolean {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? android.bluetooth.BluetoothManager
            ?: return false
        return manager.adapter?.isEnabled == true
    }

    /** 다른 앱 위에 표시 권한(받는 즉시 화면을 앞으로 꺼내는 데 씀). */
    fun canDrawOverlays(context: Context): Boolean =
        android.provider.Settings.canDrawOverlays(context)

    /** 이 폰이 Wi-Fi Direct 를 쓸 수 있는지. */
    fun wifiDirectSupported(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)
}
