package com.jinisoft.jinimemo.ai

/**
 * '기본' 모드의 AI 본문 정리 — AI 없이 앱 안에서 하는 규칙 기반 정리.
 *
 * 1. 줄마다 앞뒤 공백을 없앱니다.
 * 2. 여러 칸 띄우기를 한 칸으로, 문장부호 앞 공백을 없앱니다.
 * 3. 같은 줄이 연달아 반복되면 하나만 남깁니다.
 * 4. 빈 줄이 여러 개면 한 줄로 줄이고, 문단 사이는 한 줄 띄웁니다.
 * 5. 원문의 글자·숫자·날짜·이름은 바꾸지 않습니다(요약하지 않음).
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
object BasicCleanup {

    fun clean(text: String): String {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n')
            .split('\n')
            .map { tidyLine(it) }

        val kept = mutableListOf<String>()
        for (line in lines) {
            if (line.isEmpty() && kept.lastOrNull()?.isEmpty() == true) continue
            if (line.isNotEmpty() && kept.lastOrNull() == line) continue
            kept.add(line)
        }
        return kept.joinToString("\n").trim()
    }

    private fun tidyLine(line: String): String {
        var value = line.trim().replace(Regex("[ \\t\\u00A0]+"), " ")
        // 문장부호 앞의 공백은 없앱니다. (예: "회의 ." → "회의.")
        value = Regex(" +([,.!?;:])").replace(value, "$1")
        // 여는 괄호 뒤, 닫는 괄호 앞 공백도 정리합니다.
        value = value.replace(Regex("([(\\[{]) +"), "$1").replace(Regex(" +([)\\]}])"), "$1")
        return value.trim()
    }
}
