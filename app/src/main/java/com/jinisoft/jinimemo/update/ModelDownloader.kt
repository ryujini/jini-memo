package com.jinisoft.jinimemo.update

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * 온디바이스 AI 모델 파일을 폰에 내려받습니다.
 *
 * 모델은 앱(APK)에 넣지 않고 처음 쓸 때만 내려받습니다. 기본 모델은 Qwen2.5-1.5B Instruct
 * (q8, 약 1.6GB)로 MediaPipe LLM Inference 가 바로 읽습니다. 다른 .task 파일을 골라 쓸 수도 있습니다.
 */
object ModelDownloader {

    const val DEFAULT_MODEL_URL =
        "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/" +
            "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"

    const val DEFAULT_MODEL_NAME = "qwen2.5-1.5b-instruct-q8.task"
    const val DEFAULT_MODEL_LABEL = "Qwen2.5-1.5B Instruct (약 1.6GB)"

    /** 예전 버전이 받아 두었던 0.5B 모델 파일 이름. 새 모델을 받으면 지워 폰 용량을 돌려줍니다. */
    private const val LEGACY_MODEL_NAME = "qwen2.5-0.5b-instruct-q8.task"

    data class Result(val file: File?, val error: String?)

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun folder(context: Context): File = File(context.filesDir, "ondevice").apply { mkdirs() }

    fun defaultFile(context: Context): File = File(folder(context), DEFAULT_MODEL_NAME)

    fun installedFile(context: Context, path: String): Boolean =
        path.isNotBlank() && File(path).isFile && File(path).length() > 0

    fun installedBytes(context: Context): Long {
        val file = defaultFile(context)
        return if (file.isFile) file.length() else 0L
    }

    /** 기본 모델을 내려받습니다. [onProgress] 는 (받은 바이트, 전체 바이트). */
    suspend fun download(
        context: Context,
        url: String = DEFAULT_MODEL_URL,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ): Result = withContext(Dispatchers.IO) {
        val target = defaultFile(context)
        val temp = File(folder(context), DEFAULT_MODEL_NAME + ".part")
        try {
            val request = Request.Builder().url(url).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result(null, "모델을 내려받지 못했습니다(오류 ${response.code}).")
                }
                val total = response.body?.contentLength() ?: -1L
                response.body?.byteStream()?.use { input ->
                    FileOutputStream(temp).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var copied = 0L
                        var lastReport = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            copied += read
                            if (copied - lastReport > 4L * 1024 * 1024) {
                                lastReport = copied
                                onProgress(copied, total)
                            }
                        }
                        onProgress(copied, total)
                    }
                }
            }
            if (temp.length() < 1024 * 1024) {
                temp.delete()
                return@withContext Result(null, "받은 모델 파일이 너무 작습니다. 다시 시도해 주세요.")
            }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.delete()
                return@withContext Result(null, "모델 파일을 저장하지 못했습니다.")
            }
            // 예전 0.5B 모델이 남아 있으면 지워 폰 용량을 돌려줍니다.
            try {
                File(folder(context), LEGACY_MODEL_NAME).takeIf { it.isFile }?.delete()
            } catch (e: Exception) {
            }
            Result(target, null)
        } catch (e: Exception) {
            temp.delete()
            Result(null, "모델을 내려받지 못했습니다: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /** 폰에 이미 있는 모델 파일을 골라 앱 폴더로 복사합니다. */
    suspend fun importFromUri(
        context: Context,
        uri: Uri,
        onProgress: (Long) -> Unit = {},
    ): Result = withContext(Dispatchers.IO) {
        val target = File(folder(context), "user-model.task")
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: return@withContext Result(null, "고른 파일을 열 수 없습니다.")
            input.use { source ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var copied = 0L
                    var lastReport = 0L
                    while (true) {
                        val read = source.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        copied += read
                        if (copied - lastReport > 16L * 1024 * 1024) {
                            lastReport = copied
                            onProgress(copied)
                        }
                    }
                }
            }
            Result(target, null)
        } catch (e: Exception) {
            Result(null, "모델 파일을 복사하지 못했습니다: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    fun delete(context: Context) {
        try {
            folder(context).listFiles()?.forEach { it.delete() }
        } catch (e: Exception) {
        }
    }

    fun formatSize(bytes: Long): String = when {
        bytes >= 1024L * 1024 * 1024 -> String.format(java.util.Locale.US, "%.1fGB", bytes / (1024.0 * 1024 * 1024))
        bytes >= 1024L * 1024 -> String.format(java.util.Locale.US, "%.0fMB", bytes / (1024.0 * 1024))
        bytes >= 1024 -> String.format(java.util.Locale.US, "%.0fKB", bytes / 1024.0)
        else -> "${bytes}B"
    }
}
