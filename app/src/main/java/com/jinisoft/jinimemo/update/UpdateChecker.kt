package com.jinisoft.jinimemo.update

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
     * v1.1.6 부터는 `DownloadManager` 를 쓰지 않습니다. 받아 두기·설치 화면 열기는
     * [UpdateService] 와 [UpdateManager] 가 앱 전용 폴더(`cacheDir/updates`)와
     * `FileProvider` 로 맡습니다.
     */

    /** 릴리스 페이지 주소(브라우저로 열기). */
    fun pageUrl(info: Info?): String = info?.pageUrl?.takeIf { it.isNotBlank() }
        ?: "https://github.com/$REPO/releases"
}
