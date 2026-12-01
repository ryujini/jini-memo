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
 * 폰에 내려받은 모델 파일(.task / .bin)을 그대로 읽어 **폰 안에서만** 요약합니다.
 * 모델은 앱에 넣지 않고 설정에서 필요할 때 내려받습니다(기본 예: Qwen2.5-0.5B, 약 550MB).
 * 인터넷·API 키 없이 동작하고, 메모가 폰 밖으로 나가지 않습니다.
 */
object OnDeviceLlm {

    data class Answer(val text: String?, val error: String?)

    private val mutex = Mutex()
    private var engine: LlmInference? = null
    private var loadedPath: String? = null

    /** 메모를 3문장 안으로 요약합니다. 모델을 읽는 데 시간이 걸려 몇 초~수십 초가 걸릴 수 있습니다. */
    suspend fun summarize(context: Context, modelPath: String, text: String): Answer =
        withContext(Dispatchers.IO) {
            if (modelPath.isBlank() || !File(modelPath).isFile) {
                return@withContext Answer(null, "온디바이스 모델 파일이 없습니다. 설정에서 모델을 먼저 내려받아 주세요.")
            }
            mutex.withLock {
                try {
                    val model = engineFor(context.applicationContext, modelPath)
                    val prompt = "다음 메모를 한국어로 3문장 이내로 요약해 줘. " +
                        "요약한 문장만 출력하고 다른 말은 하지 마.\n\n" + text.take(6000)
                    val result = model.generateResponse(prompt).trim()
                    if (result.isEmpty()) Answer(null, "온디바이스 모델이 빈 답을 보냈습니다.")
                    else Answer(clean(result), null)
                } catch (e: Throwable) {
                    Answer(null, "온디바이스 모델로 요약하지 못했습니다: ${e.message ?: e.javaClass.simpleName}")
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
            .setMaxTokens(512)
            .build()
        val created = LlmInference.createFromOptions(context, options)
        engine = created
        loadedPath = modelPath
        return created
    }

    /** 모델이 프롬프트를 그대로 되풀이하는 경우가 있어 앞의 지시문을 걷어 냅니다. */
    private fun clean(text: String): String =
        text.replace("\r\n", "\n")
            .substringAfterLast("요약:", text)
            .substringAfterLast("요약해 줘.", text)
            .trim()
}
