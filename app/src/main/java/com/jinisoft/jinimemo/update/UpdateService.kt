package com.jinisoft.jinimemo.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.jinisoft.jinimemo.BuildConfig
import com.jinisoft.jinimemo.MainActivity
import com.jinisoft.jinimemo.R
import com.jinisoft.jinimemo.data.Version
import com.jinisoft.jinimemo.settings.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 새 버전을 조용히 확인하고 APK 를 미리 받아 두는 포그라운드 서비스(dataSync).
 *
 * - 앱이 시작될 때 부르면 GitHub 최신 릴리스를 확인해, 새 버전이 있으면 사용자가 아무것도
 *   누르지 않아도 `cacheDir/updates/jini-memo-vX.Y.Z.apk` 로 받아 둡니다.
 * - 받는 동안 알림바에 진행률을 조용히 보여 주고, 다 받으면 "새 버전 준비됨" 알림을 띄웁니다.
 *   그 알림을 누르면 `내 파일` 앱을 거치지 않고 바로 안드로이드 설치 화면이 열립니다.
 * - 앱 화면에는 [UpdateBus] 로 "지금 바로 업데이트할까요?" 를 띄웁니다.
 * - `DownloadManager` 를 쓰지 않습니다.
 */
class UpdateService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastShownPercent: Int = -1
    private var lastShownAt: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val force = intent?.getBooleanExtra(EXTRA_FORCE, false) ?: false
        UpdateBus.start()
        startForegroundCompat(buildProgressNotification("새 버전 확인 중…", null))
        scope.launch {
            try {
                work(force)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                UpdateBus.fail(
                    "새 버전을 준비하지 못했습니다: ${e.message ?: e.javaClass.simpleName}"
                )
            } finally {
                withContext(Dispatchers.Main) {
                    ServiceCompat.stopForeground(this@UpdateService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                }
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun work(force: Boolean) {
        val context = applicationContext
        val local = BuildConfig.VERSION_NAME

        // 도는 사이에 사용자가 '외부 인터넷 연결 허용'을 끈 경우: 더 받지 않고 조용히 끝냅니다.
        if (!SettingsStore(context).load().internetAllowed) {
            UpdateBus.idle()
            return
        }

        // 지난번에 미리 받아 둔 새 버전이 있으면 다시 받지 않고 바로 알려 줍니다.
        val ready = UpdateManager.readyVersion(context)
        if (ready != null && Version.isNewer(ready, local)) {
            notifyReady(ready)
            UpdateBus.ready(ready, "새 버전 v$ready 이(가) 준비되어 있습니다.")
            return
        }

        val result = UpdateChecker.fetch()
        val info = result.info
        if (info == null) {
            UpdateBus.fail(result.error ?: "새 버전을 확인하지 못했습니다.")
            return
        }
        if (!UpdateChecker.hasUpdate(local, info)) {
            UpdateBus.latest()
            return
        }
        // '나중에'를 누른 버전은 저절로 다시 받지 않습니다(설정에서 직접 확인하면 받습니다).
        if (!force && UpdateManager.isDeferred(context, info.version)) {
            UpdateBus.idle()
            return
        }
        val url = info.apkUrl
        if (url.isNullOrBlank()) {
            UpdateBus.fail("새 버전 릴리스에 APK 파일이 없습니다.")
            return
        }

        UpdateBus.found(info)
        publish(DownloadProgress.of("새 버전 내려받는 중", 0L, 0L))
        download(context, info.version, url)
        UpdateManager.rememberReady(context, info.version)
        notifyReady(info.version)
        UpdateBus.ready(info.version, "새 버전 v${info.version} 이(가) 준비되어 있습니다.")
    }

    /** APK 를 앱 전용 폴더로 받습니다. 조각 파일로 받은 뒤 확인하고 이름을 바꿉니다. */
    private suspend fun download(context: Context, version: String, url: String) =
        withContext(Dispatchers.IO) {
            val target = UpdateManager.apkFile(context, version)
            val temp = File(target.parentFile, target.name + ".part")
            temp.delete()
            val client = OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "JiniMemo")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("GitHub 에서 APK 를 받지 못했습니다(오류 ${response.code}).")
                }
                val body = response.body ?: throw IOException("내려받을 내용이 없습니다.")
                val total = body.contentLength()
                body.byteStream().use { input ->
                    temp.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        var lastPublish = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            done += read
                            val now = System.currentTimeMillis()
                            if (now - lastPublish >= 300L) {
                                lastPublish = now
                                publish(DownloadProgress.of("새 버전 내려받는 중", done, total))
                            }
                        }
                    }
                }
            }
            if (temp.length() <= 0L) {
                temp.delete()
                throw IOException("빈 파일을 받았습니다.")
            }
            if (!looksLikeApk(temp)) {
                temp.delete()
                throw IOException("받은 파일이 앱 설치 파일이 아닙니다. GitHub 릴리스에서 직접 받아 주세요.")
            }
            target.delete()
            if (!temp.renameTo(target)) {
                temp.delete()
                throw IOException("받은 파일을 저장하지 못했습니다.")
            }
        }

    /** APK(zip)는 `PK` 로 시작합니다. 오류 페이지(HTML)를 받은 경우를 걸러 냅니다. */
    private fun looksLikeApk(file: File): Boolean = try {
        file.inputStream().use { input ->
            val head = ByteArray(2)
            input.read(head) == 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()
        }
    } catch (e: Exception) {
        false
    }

    private fun publish(text: ProgressText) {
        UpdateBus.progress(text)
        val percent = text.percent
        val now = System.currentTimeMillis()
        val shown = percent?.let { (it * 100).toInt() } ?: -1
        if (shown == lastShownPercent && now - lastShownAt < 1000L) return
        lastShownPercent = shown
        lastShownAt = now
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFY_PROGRESS_ID, buildProgressNotification(text.label, percent))
    }

    private fun startForegroundCompat(notification: android.app.Notification) {
        ServiceCompat.startForeground(
            this,
            NOTIFY_PROGRESS_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            },
        )
    }

    /** 다 받았을 때: 누르면 바로 설치 화면이 열리는 알림. */
    private fun notifyReady(version: String) {
        val file = UpdateManager.downloadedFile(this, version) ?: return
        val install = PendingIntent.getActivity(
            this,
            READY_REQUEST_CODE,
            UpdateManager.installIntent(this, file),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_READY)
            .setSmallIcon(R.drawable.ic_stat_model)
            .setContentTitle("지니메모 v$version 준비됨")
            .setContentText("눌러서 바로 설치하세요.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("새 버전 v$version 을(를) 미리 받아 두었습니다. 눌러서 바로 설치하세요."))
            .setAutoCancel(true)
            .setContentIntent(install)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFY_READY_ID, notification)
    }

    private fun buildProgressNotification(label: String, percent: Float?): android.app.Notification {
        val open = PendingIntent.getActivity(
            this,
            OPEN_REQUEST_CODE,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_model)
            .setContentTitle("지니메모 · 새 버전")
            .setContentText(label)
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        if (percent == null) {
            builder.setProgress(0, 0, true)
        } else {
            builder.setProgress(100, (percent * 100).toInt().coerceIn(0, 100), false)
        }
        return builder.build()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_PROGRESS) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_PROGRESS,
                    "새 버전 내려받기",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "새 버전을 미리 받는 동안 진행률을 조용히 보여 줍니다."
                    setShowBadge(false)
                }
            )
        }
        if (manager.getNotificationChannel(CHANNEL_READY) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_READY,
                    "새 버전 준비됨",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "새 버전을 다 받으면 눌러서 바로 설치할 수 있게 알려 줍니다."
                }
            )
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_FORCE = "force"

        private const val CHANNEL_PROGRESS = "app_update_download"
        private const val CHANNEL_READY = "app_update_ready"
        private const val NOTIFY_PROGRESS_ID = 4301
        private const val NOTIFY_READY_ID = 4302
        private const val OPEN_REQUEST_CODE = 4311
        private const val READY_REQUEST_CODE = 4312

        /**
         * 새 버전 확인·내려받기를 지금 멈춥니다.
         * '외부 인터넷 연결 허용'을 껐을 때 부릅니다(받던 도중이면 그만두고 진행률 알림도 지웁니다).
         */
        fun cancel(context: Context) {
            runCatching { context.stopService(Intent(context, UpdateService::class.java)) }
            UpdateBus.idle()
        }

        /**
         * 새 버전을 확인하고 미리 받습니다.
         * [force] 가 true 면 '나중에'를 눌러 둔 버전이라도 다시 받습니다(설정의 직접 확인).
         */
        fun checkAndDownload(context: Context, force: Boolean = false) {
            // '외부 인터넷 연결 허용'이 꺼져 있으면 확인도 내려받기도 하지 않습니다.
            if (SettingsStore(context).load().internetAllowed.not()) {
                UpdateBus.idle()
                return
            }
            if (UpdateBus.isRunning()) return
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, UpdateService::class.java).putExtra(EXTRA_FORCE, force),
                )
            } catch (e: Exception) {
                UpdateBus.fail(
                    "새 버전 확인을 시작하지 못했습니다: ${e.message ?: e.javaClass.simpleName}"
                )
            }
        }
    }
}
