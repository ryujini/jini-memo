package com.jinisoft.jinimemo.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Gemini API (generativelanguage.googleapis.com) 호출.
 *
 * 설정에서 '제미나이 API' 를 고르고 API 키를 넣으면 요약과 손글씨/사진 글자 인식을
 * `gemini-2.5-flash` 로 처리합니다. 키는 폰(SharedPreferences)에만 있고 개발자 서버로 보내지 않습니다.
 *
 * v1.1.5 부터는 설정의 키 칸이 비어 있으면 앱에 넣어 둔 기본 키를 대신 씁니다(호출하는 쪽에서
 * `AppSettings.activeGeminiKey` 를 넘깁니다).
 */
object GeminiClient {

    /** 먼저 쓰는 모델. */
    const val MODEL = "gemini-2.5-flash"

    /**
     * [MODEL] 을 이 키로 더 이상 쓸 수 없을 때(404 "no longer available"·없는 모델) 차례로 시도하는 모델.
     *
     * 2026-12-01 확인: 새로 만든 키는 `gemini-2.5-flash` 에서 404("no longer available to new users")가
     * 나고 `gemini-3.5-flash-lite` 는 정상 응답합니다. 예전 키는 2.5 로도 되므로 순서는 2.5 가 먼저입니다.
     */
    val FALLBACK_MODELS = listOf("gemini-3.5-flash-lite", "gemini-flash-lite-latest")

    /** 이번 호출에 차례로 시도할 모델(첫 모델부터). */
    val models: List<String> get() = (listOf(MODEL) + FALLBACK_MODELS).distinct()

    private const val ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/models"

    /** 받아쓰기에 보낼 수 있는 녹음 크기 상한(약 5분). */
    const val MAX_AUDIO_BYTES = 12 * 1024 * 1024

    /** 요약에 쓰는 생성 설정(사용자 지정: 0.3 / 0.8 / 20 / 1.1 / 1024, 샘플링). */
    val SUMMARY_CONFIG = GenerationConfig(
        temperature = SummaryPrompt.TEMPERATURE,
        topP = SummaryPrompt.TOP_P,
        topK = SummaryPrompt.TOP_K,
        maxOutputTokens = SummaryPrompt.MAX_TOKENS,
    )

    /** '본문 내용 정리'에 쓰는 생성 설정(사용자 지정: 0.3 / 0.8 / 20 / 1.1 / 1024). */
    val CLEANUP_CONFIG = GenerationConfig(
        temperature = CleanupPrompt.TEMPERATURE,
        topP = CleanupPrompt.TOP_P,
        topK = CleanupPrompt.TOP_K,
        maxOutputTokens = CleanupPrompt.MAX_TOKENS,
    )

    /** 손글씨·사진·일정 뽑기 등 나머지 호출의 기본 설정(예전과 같게 topP·topK 는 보내지 않음). */
    val DEFAULT_CONFIG = GenerationConfig(
        temperature = 0.2,
        maxOutputTokens = 2048,
    )

    data class Answer(val text: String?, val error: String?) {
        val ok: Boolean get() = !text.isNullOrBlank()
    }

    /** 모델 하나를 부른 결과. [modelMissing] 이면 다른 모델로 다시 해 볼 수 있습니다. */
    private data class Attempt(val text: String?, val error: String?, val modelMissing: Boolean)

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    /** 메모를 사용자가 정한 지시문·파라미터(0.15/0.85/30, 300토큰)로 요약합니다. */
    suspend fun summarize(apiKey: String, text: String): Answer = ask(
        apiKey = apiKey,
        prompt = SummaryPrompt.build(text),
        imagePng = null,
        config = SUMMARY_CONFIG,
    )

    /** 손글씨 그림 속 글자를 그대로 옮겨 적습니다. */
    suspend fun readInk(apiKey: String, png: ByteArray): Answer = ask(
        apiKey = apiKey,
        prompt = "이미지는 손글씨 메모야. 손글씨를 최대한 그대로 한국어로 옮겨 적어 줘. " +
            "줄마다 줄바꿈을 넣고, 읽을 수 없는 부분은 생략해. 설명 없이 옮긴 글자만 보내 줘.",
        imagePng = png,
    )

    /** 메모 본문을 읽기 쉽게 정리합니다(요약과 별개, 0.3/0.8/20/1024). 지시문은 [CleanupPrompt] 로 만듭니다. */
    suspend fun cleanup(apiKey: String, text: String): Answer = ask(
        apiKey = apiKey,
        prompt = CleanupPrompt.build(text),
        imagePng = null,
        config = CLEANUP_CONFIG,
    )

    /** 메모에서 일정(제목·시작·끝·설명)을 JSON 으로 뽑습니다. 지시문은 [EventJson.geminiPrompt] 로 만듭니다. */
    suspend fun extractEvent(apiKey: String, prompt: String): Answer = ask(
        apiKey = apiKey,
        prompt = prompt,
        imagePng = null,
    )

    /**
     * 녹음 파일을 시스템 기본 언어로 받아씁니다.
     * 안드로이드 12 이하처럼 `SpeechRecognizer` 에 소리를 넣을 수 없는 폰에서 대신 씁니다.
     */
    suspend fun transcribeAudio(
        apiKey: String,
        audio: ByteArray,
        mime: String,
        languageTag: String,
    ): Answer = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext Answer(null, "설정에서 제미나이 API 키를 먼저 넣어 주세요.")
        if (audio.isEmpty()) return@withContext Answer(null, "녹음에 소리가 없습니다.")
        if (audio.size > MAX_AUDIO_BYTES) {
            return@withContext Answer(null, "녹음이 너무 깁니다. 5분 안으로 다시 녹음해 주세요.")
        }
        val parts = JSONArray()
            .put(
                JSONObject().put(
                    "text",
                    "이 녹음은 내가 메모에 넣으려고 한 말이야. 들리는 말을 $languageTag 언어로 그대로 받아써 줘. " +
                        "설명이나 인사말 없이 받아쓴 글만 보내 줘.",
                )
            )
            .put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", mime)
                        .put("data", android.util.Base64.encodeToString(audio, android.util.Base64.NO_WRAP)),
                )
            )
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            .put("generationConfig", JSONObject().put("temperature", 0.0).put("maxOutputTokens", 2048))
            .toString()
        var last = Attempt(null, "제미나이 API 를 부르지 못했습니다.", modelMissing = false)
        for (model in models) {
            val attempt = call(apiKey, model, body)
            if (!attempt.modelMissing || attempt.text != null) {
                return@withContext Answer(attempt.text, attempt.error)
            }
            last = attempt
        }
        Answer(last.text, last.error)
    }

    /** 사진 속 글자를 그대로 옮겨 적습니다. */
    suspend fun readImage(apiKey: String, png: ByteArray): Answer = ask(
        apiKey = apiKey,
        prompt = "이미지 속 글자를 한국어로 그대로 옮겨 적어 줘. 표나 목록은 줄 단위로 정리하고, " +
            "설명 없이 옮긴 글자만 보내 줘. 글자가 없으면 '글자 없음' 이라고만 보내 줘.",
        imagePng = png,
    )

    private suspend fun ask(
        apiKey: String,
        prompt: String,
        imagePng: ByteArray?,
        config: GenerationConfig = DEFAULT_CONFIG,
    ): Answer =
        withContext(Dispatchers.IO) {
            if (apiKey.isBlank()) return@withContext Answer(null, "설정에서 제미나이 API 키를 먼저 넣어 주세요.")
            val body = requestBody(prompt, imagePng, config)
            var last = Attempt(null, "제미나이 API 를 부르지 못했습니다.", modelMissing = false)
            for (model in models) {
                val attempt = call(apiKey, model, body)
                // 404(모델 없음)만 다음 모델로 넘어갑니다. 키·한도·연결 문제는 모델을 바꿔도 같습니다.
                if (!attempt.modelMissing || attempt.text != null) {
                    return@withContext Answer(attempt.text, attempt.error)
                }
                last = attempt
            }
            Answer(last.text, last.error)
        }

    /** generationConfig 값. */
    data class GenerationConfig(
        val temperature: Double,
        val topP: Double? = null,
        val topK: Int? = null,
        val maxOutputTokens: Int,
    )

    private fun requestBody(prompt: String, imagePng: ByteArray?, config: GenerationConfig): String {
        val parts = JSONArray().put(JSONObject().put("text", prompt))
        if (imagePng != null) {
            parts.put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", "image/png")
                        .put("data", android.util.Base64.encodeToString(imagePng, android.util.Base64.NO_WRAP)),
                )
            )
        }
        return JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            .put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", config.temperature)
                    config.topP?.let { put("topP", it) }
                    config.topK?.let { put("topK", it) }
                    put("maxOutputTokens", config.maxOutputTokens)
                },
            )
            .toString()
    }

    private fun call(apiKey: String, model: String, body: String): Attempt {
        val url = "$ENDPOINT/$model:generateContent"
        val request = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json; charset=utf-8")
            .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    Attempt(null, errorMessage(response.code, raw, model), modelMissing = response.code == 404)
                } else {
                    val text = extractText(raw)
                    if (text.isBlank()) {
                        Attempt(null, "제미나이 API 가 빈 답을 보냈습니다.", modelMissing = false)
                    } else {
                        Attempt(text, null, modelMissing = false)
                    }
                }
            }
        } catch (e: Exception) {
            Attempt(null, "제미나이 API 에 연결하지 못했습니다: ${e.message ?: e.javaClass.simpleName}", false)
        }
    }

    private fun errorMessage(code: Int, raw: String, model: String): String {
        val detail = try {
            JSONArray().let {
                JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty()
            }
        } catch (e: Exception) {
            ""
        }
        val hint = when (code) {
            400 -> "API 키가 올바르지 않거나 요청 형식이 잘못되었습니다."
            401, 403 -> "API 키가 이 모델을 쓸 권한이 없습니다. AI Studio 에서 키와 API 사용 설정을 확인해 주세요."
            404 -> "이 모델($model)을 이 키로 쓸 수 없습니다."
            429 -> "오늘 쓸 수 있는 무료 한도를 넘었습니다. 잠시 뒤 다시 시도해 주세요."
            else -> "제미나이 API 오류($code)"
        }
        return if (detail.isBlank()) hint else "$hint\n$detail"
    }

    private fun extractText(raw: String): String {
        val root = JSONObject(raw)
        val candidates = root.optJSONArray("candidates") ?: return ""
        val builder = StringBuilder()
        for (index in 0 until candidates.length()) {
            val parts = candidates.optJSONObject(index)
                ?.optJSONObject("content")
                ?.optJSONArray("parts") ?: continue
            for (partIndex in 0 until parts.length()) {
                val text = parts.optJSONObject(partIndex)?.optString("text").orEmpty()
                if (text.isNotBlank()) {
                    if (builder.isNotEmpty()) builder.append('\n')
                    builder.append(text.trim())
                }
            }
        }
        return builder.toString().trim()
    }
}
