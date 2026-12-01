package com.jinisoft.jinimemo.ai

import android.content.Context
import android.graphics.Bitmap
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
            if (!manager.isModelDownloaded(model).await()) {
                onStatus("손글씨 인식 모델을 처음 한 번 내려받는 중입니다…")
                manager.download(model, DownloadConditions.Builder().build()).await()
            }
            if (!manager.isModelDownloaded(model).await()) {
                return@withContext Result(null, "손글씨 인식 모델을 내려받지 못했습니다. 인터넷 연결을 확인해 주세요.")
            }
            val ink = buildInk(strokes)
            val recognizer = DigitalInkRecognition.getClient(
                DigitalInkRecognizerOptions.builder(model).build()
            )
            try {
                val result = recognizer.recognize(ink).await()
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
                val result = recognizer.process(com.google.mlkit.vision.common.InputImage.fromBitmap(bitmap, 0)).await()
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
