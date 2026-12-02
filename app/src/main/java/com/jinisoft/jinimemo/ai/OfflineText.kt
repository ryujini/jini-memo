package com.jinisoft.jinimemo.ai

import android.content.Context
import android.graphics.Bitmap
import com.jinisoft.jinimemo.net.NetworkGate
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.Ink
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.jinisoft.jinimemo.data.InkStroke
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * 폰 안에서 도는 글자 인식(ML Kit).
 *
 * - **손글씨**: ML Kit Digital Ink Recognition. 한국어 모델을 처음 한 번만 내려받아(수 MB)
 *   그 뒤로는 인터넷 없이 동작합니다. 좌표(획)를 그대로 넣어 글자로 바꿉니다.
 * - **사진 속 글자**: ML Kit 한국어 텍스트 인식. 인쇄된 글자를 읽습니다.
 *
 * API 키가 필요 없고, 글자가 폰 밖으로 나가지 않습니다.
 *
 * 모델 확인·내려받기·인식은 모두 [awaitWithin] 으로 시간을 제한합니다(v1.1.4). 기기나
 * Google Play 서비스가 응답하지 않으면 기다리다 지나 null 이 되어, 화면의 "읽는 중…" 표시가
 * 무한히 돌지 않고 네트워크·Google Play 서비스를 확인하라는 안내로 바뀝니다.
 */
object OfflineText {

    data class Result(val text: String?, val error: String?)

    /** 손글씨 획을 글자로. [onStatus] 로 모델 내려받기 같은 진행 상황을 알려 줍니다. */
    suspend fun readHandwriting(
        context: Context,
        strokes: List<InkStroke>,
        onStatus: (String) -> Unit = {},
    ): Result = withContext(Dispatchers.IO) {
        if (strokes.isEmpty()) return@withContext Result(null, "손글씨가 없습니다.")
        try {
            val identifier = DigitalInkRecognitionModelIdentifier.fromLanguageTag(LANGUAGE)
                ?: return@withContext Result(null, "이 기기에서는 한국어 손글씨 인식 모델을 쓸 수 없습니다.")
            val model = DigitalInkRecognitionModel.builder(identifier).build()
            val manager = RemoteModelManager.getInstance()

            // ① 이미 받아 둔 모델이 있는지 — 기기가 응답하지 않으면 여기서 멈춥니다.
            val installed = awaitWithin(HANDWRITING_MODEL_TIMEOUT_MS) {
                manager.isModelDownloaded(model).await()
            } ?: return@withContext Result(null, MODEL_TIMEOUT_MESSAGE)

            // ② 없으면 한 번 내려받습니다. 내려받기도 같은 시간 제한을 겁니다.
            if (!installed) {
                // 손글씨 인식 모델은 처음 한 번 Google 서버에서 받아야 하므로 인터넷이 필요합니다.
                if (NetworkGate.isBlocked) {
                    return@withContext Result(
                        null,
                        NetworkGate.blockedMessage("손글씨 인식 모델 처음 내려받기") +
                            " 한 번 받아 둔 뒤에는 인터넷 없이도 손글씨를 읽습니다.",
                    )
                }
                onStatus("손글씨 인식 모델을 처음 한 번 내려받는 중입니다…")
                val downloaded = awaitWithin(HANDWRITING_MODEL_TIMEOUT_MS) {
                    manager.download(model, DownloadConditions.Builder().build()).await()
                    true
                } ?: return@withContext Result(null, MODEL_TIMEOUT_MESSAGE)
                if (!downloaded) return@withContext Result(null, MODEL_DOWNLOAD_FAILED_MESSAGE)
            }

            // ③ 받은 뒤 한 번 더 확인합니다(받다 만 채로 끝나는 경우).
            val ready = awaitWithin(HANDWRITING_MODEL_TIMEOUT_MS) {
                manager.isModelDownloaded(model).await()
            } ?: return@withContext Result(null, MODEL_TIMEOUT_MESSAGE)
            if (!ready) return@withContext Result(null, MODEL_DOWNLOAD_FAILED_MESSAGE)

            val ink = buildInk(strokes)
            val recognizer = DigitalInkRecognition.getClient(
                DigitalInkRecognizerOptions.builder(model).build()
            )
            try {
                val result = awaitWithin(HANDWRITING_RECOGNIZE_TIMEOUT_MS) {
                    recognizer.recognize(ink).await()
                } ?: return@withContext Result(null, RECOGNIZE_TIMEOUT_MESSAGE)
                val text = result.candidates.firstOrNull()?.text?.trim().orEmpty()
                if (text.isEmpty()) Result(null, "손글씨를 글자로 읽지 못했습니다. 조금 더 또박또박 써 보세요.")
                else Result(text, null)
            } finally {
                recognizer.close()
            }
        } catch (e: Exception) {
            Result(null, "손글씨를 읽지 못했습니다: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /** 사진 속 글자를 읽습니다. */
    suspend fun readImage(bitmap: Bitmap): Result = withContext(Dispatchers.IO) {
        try {
            val recognizer = TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
            try {
                val result = awaitWithin(HANDWRITING_RECOGNIZE_TIMEOUT_MS) {
                    recognizer.process(com.google.mlkit.vision.common.InputImage.fromBitmap(bitmap, 0)).await()
                } ?: return@withContext Result(null, "사진 속 글자를 읽는 데 시간이 너무 오래 걸렸습니다. 다시 시도해 주세요.")
                val text = result.text.trim()
                if (text.isEmpty()) Result(null, "사진에서 글자를 찾지 못했습니다.")
                else Result(text, null)
            } finally {
                recognizer.close()
            }
        } catch (e: Exception) {
            Result(null, "사진에서 글자를 읽지 못했습니다: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun buildInk(strokes: List<InkStroke>): Ink {
        val builder = Ink.builder()
        var time = 0L
        for (stroke in strokes) {
            if (stroke.points.size < 2) continue
            val strokeBuilder = Ink.Stroke.builder()
            for (point in stroke.points) {
                time += 10
                strokeBuilder.addPoint(Ink.Point.create(point.x, point.y, time))
            }
            builder.addStroke(strokeBuilder.build())
        }
        return builder.build()
    }

    private const val LANGUAGE = "ko"
}
