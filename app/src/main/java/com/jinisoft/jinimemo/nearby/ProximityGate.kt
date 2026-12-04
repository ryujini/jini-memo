package com.jinisoft.jinimemo.nearby

/**
 * BLE 신호 세기(RSSI)로 "바로 옆에 있다"를 판정합니다.
 *
 * 퀀텀6 은 UWB 를 지원하지 않으므로, 몇 미터 안에 들어왔다는 것을 신호 세기로 봅니다.
 * 신호는 순간순간 흔들리므로 한 번의 값으로 정하지 않고,
 * - 가까움: 기준([thresholdDbm])보다 센 값이 [requiredHits] 번 연속
 * - 멀어짐: 기준보다 확실히 약한 값([releaseDbm])이 [requiredHits] 번 연속
 * 일 때만 상태를 바꿉니다(히스테리시스). 그래야 경계에서 깜빡이지 않습니다.
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
enum class NearbySensitivity(
    val label: String,
    /** 이 값 이상이면 "가깝다"고 봅니다(dBm, 0에 가까울수록 셈). */
    val thresholdDbm: Int,
    /** 이 값 이하가 되면 "멀어졌다"고 봅니다. */
    val releaseDbm: Int,
    /** 연속으로 몇 번 보여야 상태를 바꿀지. */
    val requiredHits: Int,
    val description: String,
) {
    HIGH("민감", -80, -90, 2, "조금 떨어져 있어도 잡습니다. 책상 건너편 정도."),
    NORMAL("보통", -70, -80, 3, "같은 방 안에 있을 때 잡습니다."),
    LOW("둔감", -58, -70, 4, "두 폰을 맞대야 잡힙니다. 옆자리 폰에 덜 흔들립니다.");

    companion object {
        fun fromStored(name: String?): NearbySensitivity =
            entries.firstOrNull { it.name == name } ?: NORMAL
    }
}

/**
 * 신호 세기 몇 번을 보고 가까운지 정합니다. 기기(주소)마다 하나씩 만듭니다.
 */
class ProximityGate(
    private val sensitivity: NearbySensitivity = NearbySensitivity.NORMAL,
) {

    private var near = false
    private var nearHits = 0
    private var farHits = 0

    /** 이 기기가 지금 "바로 옆"인지. */
    val isNear: Boolean get() = near

    /** 신호 세기 하나를 넣고, 지금 가까운지 돌려줍니다. */
    fun onRssi(rssi: Int): Boolean {
        // 0 은 "잰 값 없음"이라 판단하지 않습니다.
        if (rssi >= 0) return near
        if (rssi >= sensitivity.thresholdDbm) {
            nearHits += 1
            farHits = 0
            if (nearHits >= sensitivity.requiredHits) near = true
        } else if (rssi <= sensitivity.releaseDbm) {
            farHits += 1
            nearHits = 0
            if (farHits >= sensitivity.requiredHits) near = false
        } else {
            // 경계 구간: 지금 상태를 그대로 둡니다(히스테리시스).
            nearHits = 0
            farHits = 0
        }
        return near
    }

    fun reset() {
        near = false
        nearHits = 0
        farHits = 0
    }
}
