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
import com.jinisoft.jinimemo.MainActivity
import com.jinisoft.jinimemo.R
import com.jinisoft.jinimemo.model.ModelShare
import com.jinisoft.jinimemo.model.ModelStatus
import com.jinisoft.jinimemo.model.ModelStore
import com.jinisoft.jinimemo.model.SharedModel
import com.jinisoft.jinimemo.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 온디바이스 AI 모델(약 555MB Gemma / 1.6GB Qwen)을 화면이 꺼지거나 다른 앱으로 넘어가도
 * 끝까지 받도록 하는 포그라운드 서비스.
 *
 * - 받는 동안 알림바에 `내려받는 중 42% (240MB / 555MB)` 와 진행 막대를 보여 줍니다.
 * - 끝나거나 실패하면 알림을 지우고 서비스를 스스로 멈춥니다.
 * - 진행 상황은 [ModelDownloadBus] 로 설정 화면과 나눠 봅니다.
 */
class ModelDownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastShownPercent: Int = -1
    private var lastShownAt: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        // 다른 다운로드가 이미 돌고 있으면 겹쳐 받지 않습니다.
        if (ModelDownloadBus.isRunning()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val title = when (action) {
            ACTION_GEMMA_DOWNLOAD -> "온디바이스 Gemma 모델"
            ACTION_QWEN_DOWNLOAD -> "온디바이스 Qwen 모델"
            ACTION_SHARED_IMPORT -> "다른 지니 앱의 모델"
            else -> "모델"
        }
        ModelDownloadBus.start("$title 준비 중…")
        startForegroundCompat(buildNotification("$title 준비 중…", indeterminate = true))

        scope.launch {
            val result = runCatching { work(action, intent) }
            val error = result.exceptionOrNull()?.message
            val success = error == null
            val message = when {
                !success -> error ?: "$title 을(를) 준비하지 못했습니다."
                action == ACTION_SHARED_IMPORT -> "$title 을(를) 가져왔습니다. 이제 폰 안에서 요약합니다."
                else -> "$title 을(를) 준비했습니다. 이제 폰 안에서 요약합니다."
            }
            ModelDownloadBus.finish(message, success)
            withContext(Dispatchers.Main) {
                ServiceCompat.stopForeground(this@ModelDownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    /** 실제 내려받기·가져오기. 실패하면 예외를 던져 알림과 안내에 남깁니다. */
    private suspend fun work(action: String, intent: Intent) {
        when (action) {
            ACTION_GEMMA_DOWNLOAD -> {
                val url = intent.getStringExtra(EXTRA_URL)?.takeIf { it.isNotBlank() }
                    ?: ModelStore.DEFAULT_URL
                ModelStore(applicationContext).download(url) { done, total ->
                    publish(DownloadProgress.of("내려받는 중", done, total))
                }
            }
            ACTION_QWEN_DOWNLOAD -> {
                val url = intent.getStringExtra(EXTRA_URL)?.takeIf { it.isNotBlank() }
                    ?: ModelDownloader.DEFAULT_MODEL_URL
                val result = ModelDownloader.download(applicationContext, url) { done, total ->
                    publish(DownloadProgress.of("내려받는 중", done, total))
                }
                val file = result.file ?: throw IllegalStateException(
                    result.error ?: "모델을 내려받지 못했습니다."
                )
                // 설정에 이 모델 파일 경로를 적어 두어, 다음에 앱을 열면 바로 씁니다.
                SettingsStore(applicationContext).setOnDeviceModelPath(file.absolutePath)
            }
            ACTION_SHARED_IMPORT -> {
                val authority = intent.getStringExtra(EXTRA_AUTHORITY) ?: return
                val sizeBytes = intent.getLongExtra(EXTRA_SIZE, 0L)
                val shared = SharedModel(
                    authority = authority,
                    status = ModelStatus(ready = true, sizeBytes = sizeBytes),
                )
                ModelShare.import(applicationContext, shared, ModelStore(applicationContext)) { done, total ->
                    publish(DownloadProgress.of("가져오는 중", done, total))
                }
            }
        }
    }

    private fun publish(text: ProgressText) {
        ModelDownloadBus.progress(text)
        val percent = text.percent
        val now = System.currentTimeMillis()
        // 알림은 1초에 한 번 정도만 새로 그립니다(너무 자주 그리면 배터리를 씁니다).
        val shown = percent?.let { (it * 100).toInt() } ?: -1
        if (shown == lastShownPercent && now - lastShownAt < 1000L) return
        lastShownPercent = shown
        lastShownAt = now
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(
            NOTIFICATION_ID,
            buildNotification(text.label, indeterminate = percent == null),
        )
    }

    private fun startForegroundCompat(notification: android.app.Notification) {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            },
        )
    }

    private fun buildNotification(label: String, indeterminate: Boolean): android.app.Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_model)
            .setContentTitle("지니메모 · 모델 준비")
            .setContentText(label)
            .setStyle(NotificationCompat.BigTextStyle().bigText(label))
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        val percent = ModelDownloadBus.state.value.percent
        if (indeterminate || percent == null) {
            builder.setProgress(0, 0, true)
        } else {
            builder.setProgress(100, (percent * 100).toInt().coerceIn(0, 100), false)
        }
        return builder.build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "모델 다운로드",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "온디바이스 AI 모델을 내려받는 동안 진행률을 보여 줍니다."
                setShowBadge(false)
            }
        )
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_GEMMA_DOWNLOAD = "com.jinisoft.jinimemo.action.GEMMA_DOWNLOAD"
        const val ACTION_QWEN_DOWNLOAD = "com.jinisoft.jinimemo.action.QWEN_DOWNLOAD"
        const val ACTION_SHARED_IMPORT = "com.jinisoft.jinimemo.action.SHARED_IMPORT"

        const val EXTRA_URL = "url"
        const val EXTRA_AUTHORITY = "authority"
        const val EXTRA_SIZE = "size"

        private const val CHANNEL_ID = "model_download"
        private const val NOTIFICATION_ID = 4201

        /** 공유 Gemma 4 모델을 내려받기 시작합니다. */
        fun startGemmaDownload(context: Context, url: String = ModelStore.DEFAULT_URL) {
            start(context, Intent(context, ModelDownloadService::class.java).apply {
                action = ACTION_GEMMA_DOWNLOAD
                putExtra(EXTRA_URL, url)
            })
        }

        /** 이 앱에만 두는 Qwen 모델을 내려받기 시작합니다. */
        fun startQwenDownload(context: Context, url: String = ModelDownloader.DEFAULT_MODEL_URL) {
            start(context, Intent(context, ModelDownloadService::class.java).apply {
                action = ACTION_QWEN_DOWNLOAD
                putExtra(EXTRA_URL, url)
            })
        }

        /** 다른 지니 앱이 나눠 주는 모델을 가져오기 시작합니다. */
        fun startSharedImport(context: Context, shared: SharedModel) {
            start(context, Intent(context, ModelDownloadService::class.java).apply {
                action = ACTION_SHARED_IMPORT
                putExtra(EXTRA_AUTHORITY, shared.authority)
                putExtra(EXTRA_SIZE, shared.status.sizeBytes)
            })
        }

        private fun start(context: Context, intent: Intent) {
            if (ModelDownloadBus.isRunning()) return
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                // 안드로이드가 백그라운드 시작을 막는 경우에도 앱이 죽지 않게 안내만 남깁니다.
                ModelDownloadBus.finish(
                    "모델 다운로드를 시작하지 못했습니다: ${e.message ?: e.javaClass.simpleName}",
                    success = false,
                )
            }
        }
    }
}
