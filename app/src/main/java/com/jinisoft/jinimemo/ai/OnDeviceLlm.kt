package com.jinisoft.jinimemo.ai

import android.content.Context
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 온디바이스 AI (MediaPipe LLM Inference).
 *
 * 폰에 있는 모델 파일(.task)을 그대로 읽어 **폰 안에서만** 요약합니다. 모델은 지니 앱 다섯이
 * 함께 쓰는 **Qwen2.5-1.5B Instruct**(`filesDir/models/qwen2.5-1.5b-instruct-q8.task`, 약 1.6GB)
 * 하나입니다. 한 앱이 받아 두면 같은 서명 키의 다른 지니 앱(브라우저·장기·자막·포토)은 다시
 * 받지 않고 그 파일을 그대로 넘겨받습니다(2026-12-01 통일 결정).
 *
 * 인터넷·API 키 없이 동작하고, 메모가 폰 밖으로 나가지 않습니다.
 */
object OnDeviceLlm {

    data class Answer(val text: String?, val error: String?)

    private val mutex = Mutex()
    private var engine: LlmInference? = null
    private var loadedPath: String? = null

    /** 메모를 3문장 안으로 요약합니다. 모델을 읽는 데 시간이 걸려 몇 초~수십 초가 걸릴 수 있습니다. */
    suspend fun summarize(
        context: Context,
        modelPath: String,
        text: String,
    ): Answer =
        withContext(Dispatchers.IO) {
            if (modelPath.isBlank() || !File(modelPath).isFile) {
                return@withContext Answer(null, "온디바이스 모델 파일이 없습니다. 설정에서 모델을 먼저 내려받아 주세요.")
            }
            mutex.withLock {
                try {
                    val model = engineFor(context.applicationContext, modelPath)
                    // 사용자가 정한 지시문(요약 2~3문장 + 핵심 내용 3줄)으로 요청합니다.
                    val result = model.generateResponse(SummaryPrompt.qwen(text)).trim()
                    val answer = SummaryPrompt.clean(result)
                    if (answer.isEmpty()) Answer(null, "온디바이스 모델이 빈 답을 보냈습니다.")
                    else Answer(answer, null)
                } catch (e: Throwable) {
                    Answer(null, "온디바이스 모델로 요약하지 못했습니다: ${e.message ?: e.javaClass.simpleName}")
                }
            }
        }

    /** 메모 본문을 읽기 쉽게 정리합니다(요약과 별개). */
    suspend fun cleanup(
        context: Context,
        modelPath: String,
        text: String,
    ): Answer =
        withContext(Dispatchers.IO) {
            if (modelPath.isBlank() || !File(modelPath).isFile) {
                return@withContext Answer(null, "온디바이스 모델 파일이 없습니다. 설정에서 모델을 먼저 내려받아 주세요.")
            }
            mutex.withLock {
                try {
                    val model = engineFor(context.applicationContext, modelPath)
                    val result = model.generateResponse(CleanupPrompt.qwen(text)).trim()
                    val answer = CleanupPrompt.clean(result)
                    if (answer.isEmpty()) Answer(null, "온디바이스 모델이 빈 답을 보냈습니다.")
                    else Answer(answer, null)
                } catch (e: Throwable) {
                    Answer(null, "온디바이스 모델로 본문을 정리하지 못했습니다: ${e.message ?: e.javaClass.simpleName}")
                }
            }
        }

    /**
     * 메모에서 일정(제목·시작·끝·설명)을 JSON 으로 뽑습니다.
     * 모델이 돌려준 글자를 그대로 넘겨 [EventJson] 이 읽습니다.
     */
    suspend fun extractEvent(
        context: Context,
        modelPath: String,
        text: String,
        now: java.time.ZonedDateTime,
    ): Answer =
        withContext(Dispatchers.IO) {
            if (modelPath.isBlank() || !File(modelPath).isFile) {
                return@withContext Answer(null, "온디바이스 모델 파일이 없습니다. 설정에서 모델을 먼저 내려받아 주세요.")
            }
            mutex.withLock {
                try {
                    val model = engineFor(context.applicationContext, modelPath)
                    val raw = model.generateResponse(EventJson.qwenPrompt(text, now)).trim()
                    if (raw.isEmpty()) Answer(null, "온디바이스 모델이 빈 답을 보냈습니다.")
                    else Answer(raw, null)
                } catch (e: Throwable) {
                    Answer(null, "온디바이스 모델로 일정을 뽑지 못했습니다: ${e.message ?: e.javaClass.simpleName}")
                }
            }
        }

    /** 모델을 메모리에서 내립니다(다른 모델을 고르거나 앱을 닫을 때). */
    fun release() {
        try {
            engine?.close()
        } catch (e: Throwable) {
        }
        engine = null
        loadedPath = null
    }

    fun isLoaded(path: String): Boolean = engine != null && loadedPath == path

    private fun engineFor(context: Context, modelPath: String): LlmInference {
        val current = engine
        if (current != null && loadedPath == modelPath) return current
        release()
        val options = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(modelPath)
            // MediaPipe 의 maxTokens 는 '입력+출력' 합계 상한이라, 요약(300)보다 긴 '본문 정리'(1024)를 넣을 수 있게
            // 1024로 둡니다. topK(20)는 엔진이 지원하는 옵션 그대로 넣고, temperature/topP/repeatPenalty/do_sample 은
            // 이 엔진 버전에 API 가 없어 넣지 못합니다(지시문과 출력 정리로 답 모양을 잡습니다).
            .setMaxTokens(maxOf(SummaryPrompt.MAX_TOKENS, CleanupPrompt.MAX_TOKENS))
            .setMaxTopK(CleanupPrompt.TOP_K)
            .build()
        val created = LlmInference.createFromOptions(context, options)
        engine = created
        loadedPath = modelPath
        return created
    }
}
