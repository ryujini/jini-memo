package com.jinisoft.jinimemo.update

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import com.jinisoft.jinimemo.data.Version
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * 새 버전 확인. GitHub 공개 저장소의 최신 릴리스
 * (`api.github.com/repos/ryujini/jini-memo/releases/latest`)를 읽어 지금 앱 버전과 비교합니다.
 * 토큰이 필요 없고, 실패해도 앱 사용에는 지장이 없습니다.
 */
object UpdateChecker {

    const val REPO = "ryujini/jini-memo"
    private const val API = "https://api.github.com/repos/$REPO/releases/latest"

    data class Info(
        val tag: String,
        val version: String,
        val pageUrl: String,
        val apkUrl: String?,
        val apkName: String?,
        val notes: String,
        val publishedAt: String,
    )

    data class Result(val info: Info?, val error: String?)

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /** 최신 릴리스를 읽어 옵니다. */
    suspend fun fetch(): Result = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "JiniMemo")
                .build()
            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result(null, "GitHub 에서 답을 받지 못했습니다(오류 ${response.code}).")
                }
                val info = parse(raw) ?: return@withContext Result(null, "릴리스 내용을 읽지 못했습니다.")
                Result(info, null)
            }
        } catch (e: Exception) {
            Result(null, "인터넷 연결을 확인해 주세요. (${e.message ?: e.javaClass.simpleName})")
        }
    }

    /** 지금 버전보다 새 릴리스인지. */
    fun hasUpdate(localVersion: String, info: Info?): Boolean =
        info != null && Version.isNewer(info.version, localVersion)

    private fun parse(raw: String): Info? {
        return try {
        val json = JSONObject(raw)
        val tag = json.optString("tag_name")
        if (tag.isBlank()) return null
        var apkUrl: String? = null
        var apkName: String? = null
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (index in 0 until assets.length()) {
                val item = assets.optJSONObject(index) ?: continue
                val name = item.optString("name")
                if (!name.endsWith(".apk", ignoreCase = true)) continue
                val url = item.optString("browser_download_url")
                if (apkUrl == null) {
                    apkUrl = url
                    apkName = name
                }
                if (name.startsWith("jini-memo")) {
                    apkUrl = url
                    apkName = name
                    break
                }
            }
        }
        Info(
            tag = tag,
            version = Version.normalize(tag),
            pageUrl = json.optString("html_url"),
            apkUrl = apkUrl,
            apkName = apkName,
            notes = json.optString("body"),
            publishedAt = json.optString("published_at"),
        )
        } catch (e: Exception) {
            null
        }
    }

    /**
     * 새 APK 를 폰의 다운로드 폴더로 받습니다. 앱이 직접 설치하지 않으므로 설치 권한이 필요 없고,
     * 다운로드 알림을 누르면 폰의 기본 설치 화면이 열립니다. 시작하지 못하면 false.
     */
    fun download(context: Context, info: Info): Boolean {
        return try {
        val url = info.apkUrl ?: return false
        val name = info.apkName ?: "jini-memo-v${info.version}.apk"
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle(name)
            .setDescription("지니메모 v${info.version} 내려받는 중")
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .addRequestHeader("User-Agent", "JiniMemo")
        try {
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
        } catch (t: Throwable) {
            // 안드로이드 9 이하에서 저장소 권한이 없으면 앱 전용 폴더로 받습니다.
            request.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, name)
        }
        manager.enqueue(request)
        true
        } catch (e: Exception) {
            false
        }
    }

    /** 릴리스 페이지 주소(브라우저로 열기). */
    fun pageUrl(info: Info?): String = info?.pageUrl?.takeIf { it.isNotBlank() }
        ?: "https://github.com/$REPO/releases"
}
