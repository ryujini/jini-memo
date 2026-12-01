package com.jinisoft.jinimemo.ai

/**
 * '기본' AI 모델의 요약. API 키나 모델 다운로드 없이 폰 안에서 바로 돕니다.
 *
 * 외부 AI 를 부르지 않고, 글에서 **중요한 문장을 골라** 짧게 줄이는 방식(추출 요약)입니다.
 * 1. 문장으로 나누고
 * 2. 자주 나오는 낱말(불용어 제외)을 세어 문장마다 점수를 매기고
 * 3. 점수가 높은 문장 몇 개를 원래 순서대로 이어 붙입니다.
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
object Summarizer {

    const val DEFAULT_SENTENCES = 3

    /** [text] 를 [maxSentences] 문장으로 줄입니다. 짧은 글은 그대로 돌려줍니다. */
    fun summarize(text: String, maxSentences: Int = DEFAULT_SENTENCES): String {
        val clean = text.replace("\r\n", "\n").trim()
        if (clean.isEmpty()) return ""
        if (clean.length <= SHORT_LENGTH) return clean

        val sentences = splitSentences(clean)
        if (sentences.size <= maxSentences) return sentences.joinToString(" ").trim()

        val frequency = wordFrequency(clean)
        val scored = sentences.mapIndexed { index, sentence ->
            index to score(sentence, frequency, index, sentences.size)
        }
        val chosen = scored.sortedByDescending { it.second }
            .take(maxSentences)
            .map { it.first }
            .sorted()

        var result = chosen.joinToString(" ") { sentences[it].trim() }.trim()
        if (result.length > MAX_LENGTH) {
            result = result.take(MAX_LENGTH).trimEnd() + "…"
        }
        return result
    }

    /** 문장 단위로 나눕니다. 줄바꿈도 문장 경계로 봅니다. */
    fun splitSentences(text: String): List<String> {
        val result = mutableListOf<String>()
        val buffer = StringBuilder()
        for (char in text) {
            buffer.append(char)
            if (char in ENDINGS) {
                val sentence = buffer.toString().trim()
                if (sentence.isNotEmpty()) result += sentence
                buffer.clear()
            } else if (char == '\n') {
                val sentence = buffer.toString().trim()
                if (sentence.isNotEmpty()) result += sentence
                buffer.clear()
            }
        }
        val tail = buffer.toString().trim()
        if (tail.isNotEmpty()) result += tail
        return result.filter { it.any { ch -> ch.isLetterOrDigit() } }
    }

    /** 낱말 빈도. 두 글자 이상만 셉니다. */
    fun wordFrequency(text: String): Map<String, Int> {
        val counts = mutableMapOf<String, Int>()
        for (word in WORDS.findAll(text)) {
            val value = word.value.lowercase()
            if (value in STOP_WORDS) continue
            counts[value] = (counts[value] ?: 0) + 1
        }
        return counts
    }

    private fun score(sentence: String, frequency: Map<String, Int>, index: Int, total: Int): Double {
        val words = WORDS.findAll(sentence).map { it.value.lowercase() }.toList()
        if (words.isEmpty()) return 0.0
        var sum = 0.0
        for (word in words.distinct()) sum += frequency[word] ?: 0
        // 긴 문장이 무조건 이기지 않게 낱말 수의 제곱근으로 나눕니다.
        val lengthPenalty = Math.sqrt(words.size.toDouble())
        var value = sum / lengthPenalty
        // 첫 문장과 끝 문장은 글의 요지를 담기 쉬워 조금 더 봅니다.
        if (index == 0) value *= 1.25
        if (index == total - 1) value *= 1.05
        return value
    }

    private const val SHORT_LENGTH = 140
    private const val MAX_LENGTH = 480

    private val ENDINGS = setOf('.', '!', '?', '。', '！', '？', '…')

    private val WORDS = Regex("[가-힣A-Za-z0-9]{2,}")

    /** 요약에 도움이 되지 않는 흔한 말. */
    private val STOP_WORDS = setOf(
        "그리고", "그러나", "하지만", "그래서", "그런데", "또한", "또는", "즉", "및", "등",
        "이것", "저것", "그것", "여기", "거기", "저기", "때문", "위해", "위한", "대한", "대해",
        "있는", "있습니다", "없는", "없습니다", "합니다", "했습니다", "한다", "했다", "하는",
        "입니다", "이었다", "되었다", "되면", "하면", "해서", "에서", "으로", "로는", "에게",
        "보다", "처럼", "만약", "아주", "정말", "너무", "매우", "조금", "다시", "이제",
    )
}
