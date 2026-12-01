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
 * 폰에 있는 모델 파일(.task)을 그대로 읽어 **폰 안에서만** 요약합니다. 모델은 두 가지입니다.
 *  - **Gemma 4**(공유): `filesDir/models/gemma4.task`. 같은 서명 키의 다른 지니 앱(브라우저·장기·
 *    자막·포토)과 파일을 나눠 씁니다. 한 앱이 받아 두면 나머지는 다시 받지 않습니다.
 *  - **Qwen2.5-1.5B**(이 앱만): 설정에서 내려받은 큰 모델. 지시를 잘 따르지만 앱마다 따로 받습니다.
 *
 * 인터넷·API 키 없이 동작하고, 메모가 폰 밖으로 나가지 않습니다.
 */
object OnDeviceLlm {

    data class Answer(val text: String?, val error: String?)

    /** 어느 모델에 맞춰 물어볼지. 모델마다 지시문 형식이 다릅니다. */
    enum class Template { GEMMA, QWEN }

    private val mutex = Mutex()
    private var engine: LlmInference? = null
    private var loadedPath: String? = null

    /** 메모를 3문장 안으로 요약합니다. 모델을 읽는 데 시간이 걸려 몇 초~수십 초가 걸릴 수 있습니다. */
    suspend fun summarize(
        context: Context,
        modelPath: String,
        text: String,
        template: Template = Template.QWEN,
    ): Answer =
        withContext(Dispatchers.IO) {
            if (modelPath.isBlank() || !File(modelPath).isFile) {
                return@withContext Answer(null, "온디바이스 모델 파일이 없습니다. 설정에서 모델을 먼저 내려받아 주세요.")
            }
            mutex.withLock {
                try {
                    val model = engineFor(context.applicationContext, modelPath)
                    val prompt = when (template) {
                        Template.QWEN -> QwenPrompt.build(text)
                        Template.GEMMA -> gemmaPrompt(text)
                    }
                    val result = model.generateResponse(prompt).trim()
                    val answer = QwenPrompt.clean(result)
                    if (answer.isEmpty()) Answer(null, "온디바이스 모델이 빈 답을 보냈습니다.")
                    else Answer(answer, null)
                } catch (e: Throwable) {
                    Answer(null, "온디바이스 모델로 요약하지 못했습니다: ${e.message ?: e.javaClass.simpleName}")
                }
            }
        }

    /**
     * Gemma 에 보낼 물음. 지시를 길게 따르지 못하므로 짧게 쓰고, 무엇을 쓸지 예로 보여 줍니다.
     * (안드로이드 클래스에 기대지 않아 단위 테스트로 확인합니다.)
     */
    fun gemmaPrompt(text: String): String = buildString {
        append("다음 메모를 한국어로 3문장 이내로 요약해 줘. ")
        append("없는 내용은 만들지 말고, 인사말 없이 요약한 문장만 출력해.\n\n")
        append("메모:\n")
        append(text.trim().take(GEMMA_INPUT_CHARS))
        append("\n\n요약:")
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

    /** Gemma 에 넣을 메모 길이나 생성 토큰이 모델 한도를 넘지 않게 잡습니다. */
    private const val GEMMA_INPUT_CHARS = 3000

    private fun engineFor(context: Context, modelPath: String): LlmInference {
        val current = engine
        if (current != null && loadedPath == modelPath) return current
        release()
        val options = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(modelPath)
            .setMaxTokens(QwenPrompt.MAX_TOKENS)
            .build()
        val created = LlmInference.createFromOptions(context, options)
        engine = created
        loadedPath = modelPath
        return created
    }
}
