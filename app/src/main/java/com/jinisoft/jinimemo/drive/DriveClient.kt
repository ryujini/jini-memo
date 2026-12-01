package com.jinisoft.jinimemo.drive

import com.jinisoft.jinimemo.data.NotesJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** 드라이브에 있는 메모 파일 하나. */
data class DriveNoteFile(
    val id: String,
    val modifiedTime: String,
    val json: String,
)

class DriveException(val code: Int, val body: String, message: String) : Exception(message)

/**
 * Google Drive REST v3 로 앱 전용 폴더(`appDataFolder`)의 파일을 읽고 씁니다.
 *
 * - 앱이 만든 파일만 보이는 숨은 공간이라 사용자의 다른 드라이브 파일은 건드리지 않습니다.
 * - [tokenProvider] 는 `drive.appdata` 권한의 액세스 토큰을 돌려줍니다.
 *   `forceRefresh = true` 이면 캐시를 버리고 새로 받습니다.
 */
class DriveClient(
    private val tokenProvider: suspend (forceRefresh: Boolean) -> String,
) {
    private val jsonMediaType = "application/json; charset=UTF-8".toMediaType()
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val filesUrl: HttpUrl = "https://www.googleapis.com/drive/v3/files".toHttpUrl()
    private val uploadUrl: HttpUrl = "https://www.googleapis.com/upload/drive/v3/files".toHttpUrl()

    /** 앱 폴더에서 메모 파일을 찾습니다. 없으면 null. */
    suspend fun findFile(name: String = NotesJson.FILE_NAME): String? {
        val url = filesUrl.newBuilder()
            .addQueryParameter("spaces", "appDataFolder")
            .addQueryParameter("q", "name = '$name' and trashed = false")
            .addQueryParameter("fields", "files(id,modifiedTime)")
            .addQueryParameter("pageSize", "10")
            .build()
        val body = execute(Request.Builder().url(url).get().build())
        val files = JSONObject(body).optJSONArray("files") ?: return null
        if (files.length() == 0) return null
        return files.getJSONObject(0).optString("id").takeIf { it.isNotBlank() }
    }

    /** 파일 내용을 내려받습니다. */
    suspend fun download(fileId: String): DriveNoteFile {
        val metaUrl = filesUrl.newBuilder()
            .addPathSegment(fileId)
            .addQueryParameter("fields", "id,modifiedTime")
            .build()
        val meta = JSONObject(execute(Request.Builder().url(metaUrl).get().build()))
        val mediaUrl = filesUrl.newBuilder()
            .addPathSegment(fileId)
            .addQueryParameter("alt", "media")
            .build()
        val content = execute(Request.Builder().url(mediaUrl).get().build())
        return DriveNoteFile(
            id = meta.optString("id", fileId),
            modifiedTime = meta.optString("modifiedTime"),
            json = content,
        )
    }

    /** 새 파일을 앱 폴더에 만듭니다. */
    suspend fun create(name: String, json: String): DriveNoteFile {
        val metadata = JSONObject().apply {
            put("name", name)
            put("parents", org.json.JSONArray().put("appDataFolder"))
        }.toString()
        val multipart = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(metadata.toRequestBody(jsonMediaType))
            .addPart(json.toRequestBody(jsonMediaType))
            .build()
        val url = uploadUrl.newBuilder()
            .addQueryParameter("uploadType", "multipart")
            .addQueryParameter("fields", "id,modifiedTime")
            .build()
        val body = execute(Request.Builder().url(url).post(multipart).build())
        val result = JSONObject(body)
        return DriveNoteFile(
            id = result.optString("id"),
            modifiedTime = result.optString("modifiedTime"),
            json = json,
        )
    }

    /** 이미 있는 파일 내용을 새 내용으로 바꿉니다. */
    suspend fun update(fileId: String, json: String): DriveNoteFile {
        val url = uploadUrl.newBuilder()
            .addPathSegment(fileId)
            .addQueryParameter("uploadType", "media")
            .addQueryParameter("fields", "id,modifiedTime")
            .build()
        val body = execute(Request.Builder().url(url).patch(json.toRequestBody(jsonMediaType)).build())
        val result = JSONObject(body)
        return DriveNoteFile(
            id = result.optString("id", fileId),
            modifiedTime = result.optString("modifiedTime"),
            json = json,
        )
    }

    private suspend fun execute(request: Request): String = withContext(Dispatchers.IO) {
        var token = tokenProvider(false)
        var response = call(request, token)
        if (response.code == 401) {
            response.close()
            token = tokenProvider(true)
            response = call(request, token)
        }
        response.use { result ->
            val text = result.body?.string().orEmpty()
            if (!result.isSuccessful) {
                throw DriveException(result.code, text, "드라이브 요청이 실패했습니다(${result.code})")
            }
            text
        }
    }

    private fun call(request: Request, token: String) =
        http.newCall(request.newBuilder().header("Authorization", "Bearer $token").build()).execute()
}
