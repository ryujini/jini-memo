package com.jinisoft.jinimemo.nearby

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.jinisoft.jinimemo.MainActivity
import com.jinisoft.jinimemo.R
import com.jinisoft.jinimemo.data.NotesLocalStore
import com.jinisoft.jinimemo.settings.SettingsStore
import com.jinisoft.jinimemo.widget.MemoWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 근거리 수신 대기 서비스(v1.2.0).
 *
 * 설정에서 '근거리 수신 대기'를 켜면 앱을 닫아도 이 서비스가 조용히 떠 있으면서
 * 지니메모 전용 블루투스 광고를 계속합니다(연결된 기기(connectedDevice) 타입 포그라운드 서비스).
 * 메모가 들어오면
 * - '다른 앱 위에 표시' 권한이 있으면 바로 앱 화면을 앞으로 꺼내 받은 메모를 보여 주고,
 * - 없으면 높은 우선순위 알림으로 한 번만 눌러 열 수 있게 합니다.
 */
class NearbyReceiveService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: NearbyGattServer? = null
    private lateinit var core: NearbyReceiverCore

    override fun onCreate() {
        super.onCreate()
        createChannel()
        NearbyInbox.cleanOld(this)
        core = NearbyReceiverCore(
            context = this,
            onProgress = { progress, message ->
                NearbyEngine.updateReceiver(progress, message)
                updateNotification(message.ifBlank { "메모를 받는 중…" })
            },
            onReceived = { noteId, title -> onNoteReceived(noteId, title) },
            onWifiOffer = { offer ->
                scope.launch {
                    NearbyEngine.phase(NearbyPhase.CONNECTING, "Wi-Fi Direct 로 잇는 중…", Transport.WIFI_DIRECT)
                    NearbySocketReceiver(this@NearbyReceiveService, core).receive(offer)
                }
            },
            onFailed = { message ->
                NearbyEngine.fail(message)
                updateNotification(message)
            },
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == NearbyIds.ACTION_STOP_RECEIVE) {
            stopListening()
            stopSelf()
            return START_NOT_STICKY
        }
        startInForeground()
        if (server == null) {
            val gatt = NearbyGattServer(
                context = this,
                core = core,
                onWifiOffer = { offer ->
                    scope.launch {
                        NearbyEngine.phase(NearbyPhase.CONNECTING, "Wi-Fi Direct 로 잇는 중…", Transport.WIFI_DIRECT)
                        NearbySocketReceiver(this@NearbyReceiveService, core).receive(offer)
                    }
                },
            )
            val started = gatt.start()
            server = gatt
            if (!started) {
                updateNotification(gatt.statusText())
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopListening()
        scope.cancel()
        super.onDestroy()
    }

    private fun stopListening() {
        server?.stop()
        server = null
    }

    // -- 화면 앞으로 / 알림 -------------------------------------------------

    private fun onNoteReceived(noteId: String, title: String) {
        NearbyEngine.complete(
            message = if (title.isBlank()) "메모를 받았습니다." else "받은 메모: $title",
            noteId = noteId,
        )
        MemoWidgetProvider.refreshAll(this)
        // 다른 폰에서 받은 메모를 폰 저장소에서 다시 읽어 목록에 바로 보이게 합니다.
        runCatching { NotesLocalStore(this).loadVisible() }

        val canOverlay = NearbyPermissions.canDrawOverlays(this)
        if (canOverlay) {
            // '다른 앱 위에 표시' 권한이 있으면 바로 화면을 꺼냅니다.
            val open = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                action = NearbyIds.ACTION_OPEN_NEARBY_NOTE
                putExtra(NearbyIds.EXTRA_NOTE_ID, noteId)
            }
            try {
                startActivity(open)
                notifyArrived(noteId, title, headsUp = false)
            } catch (e: Exception) {
                Log.w(TAG, "화면을 앞으로 꺼내지 못했습니다", e)
                notifyArrived(noteId, title, headsUp = true)
            }
        } else {
            notifyArrived(noteId, title, headsUp = true)
        }
        updateNotification("근거리 수신 대기 중")
    }

    private fun startInForeground() {
        val notification = buildNotification("근거리 수신 대기 중", quiet = true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NearbyIds.NOTIFICATION_ID_RECEIVING,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
            )
        } else {
            startForeground(NearbyIds.NOTIFICATION_ID_RECEIVING, notification)
        }
    }

    private fun buildNotification(text: String, quiet: Boolean): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(this, NearbyIds.NOTIFICATION_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_model)
            .setContentTitle("지니메모")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(quiet)
            .setOnlyAlertOnce(true)
            .setPriority(if (quiet) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_HIGH)
        if (quiet) builder.setSilent(true)
        return builder.build()
    }

    /** 받은 메모가 도착했다는 알림(권한이 없으면 한 번 눌러 열 수 있게). */
    private fun notifyArrived(noteId: String, title: String, headsUp: Boolean) {
        val open = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java).apply {
                action = NearbyIds.ACTION_OPEN_NEARBY_NOTE
                putExtra(NearbyIds.EXTRA_NOTE_ID, noteId)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, NearbyIds.NOTIFICATION_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_model)
            .setContentTitle("지니메모 · 새 메모가 도착했습니다")
            .setContentText(title.ifBlank { "눌러서 확인하세요" })
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(if (headsUp) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setDefaults(if (headsUp) NotificationCompat.DEFAULT_ALL else 0)
            .build()
        try {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(NearbyIds.NOTIFICATION_ID_ARRIVED, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "알림을 보낼 권한이 없습니다", e)
        }
    }

    private fun updateNotification(text: String) {
        try {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(NearbyIds.NOTIFICATION_ID_RECEIVING, buildNotification(text, quiet = true))
        } catch (e: SecurityException) {
            Log.w(TAG, "알림을 바꿀 권한이 없습니다", e)
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(NearbyIds.NOTIFICATION_CHANNEL) != null) return
        val channel = NotificationChannel(
            NearbyIds.NOTIFICATION_CHANNEL,
            "근거리 메모 수신",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "근거리에서 메모를 받을 때 알려 줍니다."
            setShowBadge(false)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {

        private const val TAG = "NearbyService"

        /** 설정에서 켜면 서비스를 시작합니다. 권한이 없으면 시작하지 않습니다. */
        fun start(context: Context): Boolean {
            if (!NearbyPermissions.granted(context)) return false
            val intent = Intent(context, NearbyReceiveService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                return true
            } catch (e: Exception) {
                Log.w(TAG, "수신 대기 서비스를 시작하지 못했습니다", e)
                return false
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, NearbyReceiveService::class.java).apply {
                action = NearbyIds.ACTION_STOP_RECEIVE
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                context.stopService(Intent(context, NearbyReceiveService::class.java))
            }
        }

        /** 설정이 켜져 있으면 앱을 열 때 서비스가 살아 있게 합니다. */
        fun ensureRunning(context: Context) {
            val settings = SettingsStore(context).load()
            if (!settings.nearbyReceiveEnabled) return
            if (!NearbyPermissions.granted(context)) return
            start(context)
        }
    }
}
