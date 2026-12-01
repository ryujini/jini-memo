package com.jinisoft.jinimemo.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * 새 버전 확인·미리 받기 한 번의 상태. 포그라운드 서비스가 채우고 화면이 지켜봅니다.
 */
data class UpdateState(
    val checking: Boolean = false,
    val info: UpdateChecker.Info? = null,
    val error: String? = null,
    val downloading: Boolean = false,
    /** 알림·화면에 보여 줄 한 줄(예: `내려받는 중 42% (3MB / 8MB)`). */
    val label: String = "",
    val percent: Float? = null,
    /** 다 받아서 기다림 없이 바로 설치할 수 있는 버전. */
    val readyVersion: String? = null,
    /** 확인해 보니 지금이 최신일 때. */
    val upToDate: Boolean = false,
    /** 끝난 뒤 화면에 한 번 보여 줄 안내. */
    val message: String? = null,
)

/**
 * 새 버전 미리 받기 진행 상황을 화면과 나눠 보는 곳.
 *
 * 서비스와 화면이 같은 앱 프로세스 안에서 도므로, 이 객체 하나로 진행률과 결과를 나눠 봅니다.
 */
object UpdateBus {

    private val _state = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    @Synchronized
    fun start() {
        _state.value = UpdateState(checking = true, label = "새 버전 확인 중…")
    }

    @Synchronized
    fun found(info: UpdateChecker.Info) {
        _state.value = UpdateState(info = info, downloading = true, label = "새 버전 준비 중…")
    }

    @Synchronized
    fun progress(text: ProgressText) {
        val current = _state.value
        _state.value = current.copy(
            checking = false,
            downloading = true,
            label = text.label,
            percent = text.percent,
        )
    }

    /** 확인했더니 이미 최신일 때. */
    @Synchronized
    fun latest() {
        _state.value = UpdateState(upToDate = true)
    }

    /** '나중에'를 눌러 둔 버전이라 조용히 넘어갈 때. */
    @Synchronized
    fun idle() {
        _state.value = UpdateState()
    }

    @Synchronized
    fun fail(message: String) {
        _state.value = UpdateState(error = message, message = message)
    }

    @Synchronized
    fun ready(version: String, message: String) {
        _state.value = UpdateState(readyVersion = version, message = message)
    }

    /** 안내를 화면이 읽어 갔으면 지웁니다(같은 안내가 다시 뜨지 않게). */
    @Synchronized
    fun consumeMessage() {
        if (_state.value.message != null) {
            _state.value = _state.value.copy(message = null)
        }
    }

    /** 확인·내려받기가 도는 중인지(중복 시작을 막을 때). */
    fun isRunning(): Boolean {
        val current = _state.value
        return current.checking || current.downloading
    }
}

/**
 * 새 버전 APK 를 앱 전용 폴더(`cacheDir/updates/`)에 받아 두고 설치 화면을 여는 일.
 *
 * 안드로이드 `DownloadManager` 를 쓰지 않습니다(내 파일 앱을 거치지 않고 바로 설치).
 * `FileProvider` 로 안전한 주소를 만들어 설치 화면에 넘깁니다.
 */
object UpdateManager {

    private const val PREFS = "jinimemo_update"
    private const val KEY_DEFERRED = "deferred_version"
    private const val KEY_READY = "ready_version"
    private const val DIR = "updates"

    fun apkName(version: String): String = "jini-memo-v$version.apk"

    fun updatesDir(context: Context): File = File(context.cacheDir, DIR).apply { mkdirs() }

    /** 이 버전 APK 가 받아질 자리. */
    fun apkFile(context: Context, version: String): File = File(updatesDir(context), apkName(version))

    /** 이미 다 받아 둔 APK(파일이 있고 비어 있지 않을 때만). */
    fun downloadedFile(context: Context, version: String): File? {
        val file = apkFile(context, version)
        return if (file.isFile && file.length() > 0L) file else null
    }

    /** 다 받은 버전을 기억하고, 예전 버전 APK 는 지워 저장 공간을 아낍니다. */
    fun rememberReady(context: Context, version: String) {
        // 곱 바로 읽어도 보이도록 바로 저장합니다(작은 값이고 드물게 씁니다).
        prefs(context).edit().putString(KEY_READY, version).commit()
        runCatching {
            updatesDir(context).listFiles()?.forEach { file ->
                if (file.name != apkName(version) && file.name.endsWith(".apk")) file.delete()
            }
        }
    }

    /** 지금 바로 설치할 수 있는 새 버전(기록과 파일이 모두 있을 때만). */
    fun readyVersion(context: Context): String? {
        val version = prefs(context).getString(KEY_READY, "").orEmpty()
        if (version.isBlank()) return null
        return if (downloadedFile(context, version) != null) version else null
    }

    fun forgetReady(context: Context) {
        prefs(context).edit().remove(KEY_READY).commit()
    }

    /** '나중에'를 누른 버전은 그 버전을 다시 묻지 않습니다(더 새 버전이 나오면 다시 물어봅니다). */
    fun defer(context: Context, version: String) {
        prefs(context).edit().putString(KEY_DEFERRED, version).commit()
    }

    fun isDeferred(context: Context, version: String): Boolean =
        prefs(context).getString(KEY_DEFERRED, "").orEmpty() == version

    /** 받아 둔 APK 의 설치 화면을 여는 인텐트. */
    fun installIntent(context: Context, file: File): Intent {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /** 이 앱이 APK 를 설치하도록 허용되어 있는지(안드로이드 8부터는 사용자가 허용해야 합니다). */
    fun canInstall(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        return context.packageManager.canRequestPackageInstalls()
    }

    /** '알 수 없는 앱 설치' 허용 화면. */
    fun unknownSourcesIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    /** 설치 화면 열기. 열지 못하면 false. */
    fun install(context: Context, file: File): Boolean = try {
        context.startActivity(installIntent(context, file))
        true
    } catch (e: Exception) {
        false
    }

    fun openUnknownSources(context: Context): Boolean = try {
        context.startActivity(unknownSourcesIntent(context))
        true
    } catch (e: Exception) {
        false
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
