package com.jinisoft.jinimemo.media

/**
 * 긴 녹음을 음성 인식기에 넣기 좋은 길이로 나눕니다 (v1.1.8).
 *
 * 안드로이드 `SpeechRecognizer` 에 소리(EXTRA_AUDIO_SOURCE)를 한 번에 밀어 넣으면,
 * 10초를 넘어서는 녹음에서 Google 음성 서비스가 `ERROR_NETWORK`("인터넷 연결 안 됨")로
 * 끝나 버렸습니다. 그래서 녹음을 7초 안팎의 조각으로 잘라 **조각마다 따로** 인식합니다.
 *
 * 자르는 자리는 조각 끝 300ms 안에서 **가장 조용한 곳**으로 옮겨, 말소리 중간에서
 * 끊기지 않게 합니다(조용한 곳이 없으면 원래 자리에서 자릅니다).
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
object SttChunking {

    /** 한 조각의 기본 길이(ms). */
    const val DEFAULT_CHUNK_MS = 7_000

    /** 자를 자리를 찾을 때 조각 끝에서 살펴보는 범위(ms). */
    const val SEARCH_BACK_MS = 300

    /** 이보다 짧게 남는 꼬리는 앞 조각에 붙입니다(너무 짧은 조각은 인식이 잘 안 됩니다). */
    const val MIN_TAIL_MS = 900

    /**
     * 16비트 모노 PCM([pcm])을 [chunkMs] 길이 안팎의 조각으로 나눕니다.
     *
     * @param sampleRate 초당 샘플 수(예: 16000)
     */
    fun split(
        pcm: ByteArray,
        sampleRate: Int = 16_000,
        chunkMs: Int = DEFAULT_CHUNK_MS,
    ): List<ByteArray> {
        val bytesPerMs = (sampleRate * 2) / 1000
        if (bytesPerMs <= 0) return listOf(pcm)
        val total = pcm.size
        val chunkBytes = (chunkMs * bytesPerMs) / 2 * 2
        if (total <= chunkBytes) return listOf(pcm)

        val minTailBytes = MIN_TAIL_MS * bytesPerMs
        val searchBytes = (SEARCH_BACK_MS * bytesPerMs) / 2 * 2

        val chunks = mutableListOf<ByteArray>()
        var start = 0
        while (start < total) {
            val remaining = total - start
            if (remaining <= chunkBytes) {
                chunks += pcm.copyOfRange(start, total)
                break
            }
            val target = start + chunkBytes
            val cut = quietCut(pcm, start, target, searchBytes, bytesPerMs)
            if (total - cut < minTailBytes) {
                // 꼬리가 너무 짧으면 앞 조각에 붙입니다.
                chunks += pcm.copyOfRange(start, total)
                break
            }
            chunks += pcm.copyOfRange(start, cut)
            start = cut
        }
        return chunks.ifEmpty { listOf(pcm) }
    }

    /**
     * [target] 앞 [searchBytes] 범위에서 가장 조용한 20ms 창의 가운데를 자를 자리로 씁니다.
     * 조용한 곳을 못 찾으면 [target] 그대로.
     */
    private fun quietCut(
        pcm: ByteArray,
        start: Int,
        target: Int,
        searchBytes: Int,
        bytesPerMs: Int,
    ): Int {
        val window = (20 * bytesPerMs).coerceAtLeast(2)
        val from = (target - searchBytes).coerceAtLeast(start + 1)
        if (from >= target) return target
        var bestAt = target
        var bestEnergy = Long.MAX_VALUE
        var at = from
        while (at + window <= target) {
            var energy = 0L
            var index = at
            while (index < at + window) {
                val low = pcm[index].toInt() and 0xFF
                val high = pcm[index + 1].toInt()
                val sample = (high shl 8) or low
                energy += if (sample < 0) -sample else sample
                index += 2
            }
            if (energy < bestEnergy) {
                bestEnergy = energy
                bestAt = at + window / 2
            }
            at += window
        }
        // 아주 조용한 곳(말이 없는 곳)이 있을 때만 옮깁니다. 아니면 원래 자리 그대로.
        val threshold = window / 2 * 400L
        return if (bestEnergy <= threshold) bestAt else target
    }
}
