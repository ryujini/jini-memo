package com.jinisoft.jinimemo.data

/**
 * 버전 이름 비교. `v1.1.0`, `1.2`, `v2.0.0-beta` 같은 글자를 숫자 목록으로 바꿔 비교합니다.
 * 안드로이드 클래스에 기대지 않아 단위 테스트로 확인합니다.
 */
object Version {

    /** "v1.1.0" → [1, 1, 0]. 숫자가 아닌 부분은 0 으로 봅니다. */
    fun parts(text: String): List<Int> {
        val cleaned = text.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
        if (cleaned.isEmpty()) return listOf(0, 0, 0)
        val out = cleaned.split('.').map { part ->
            part.filter { it.isDigit() }.toIntOrNull() ?: 0
        }.toMutableList()
        while (out.size < 3) out.add(0)
        return out
    }

    /** [remote] 가 [local] 보다 새 버전인지. */
    fun isNewer(remote: String, local: String): Boolean {
        val a = parts(remote)
        val b = parts(local)
        for (index in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrNull(index) ?: 0
            val y = b.getOrNull(index) ?: 0
            if (x != y) return x > y
        }
        return false
    }

    /** 화면에 보여 줄 이름. `v1.1.0` → `1.1.0` */
    fun normalize(text: String): String = text.trim().removePrefix("v").removePrefix("V").trim()
}
