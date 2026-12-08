package com.example.speedalert

import kotlinx.coroutines.flow.MutableStateFlow

enum class GpsStatus { STOPPED, SEARCHING, WEAK, OK }

/** 畫面需要的全部狀態，由背景服務更新、主畫面訂閱。 */
data class SpeedUiState(
    val running: Boolean = false,
    val speedKmh: Int = 0,
    val limit: Int? = null,
    val source: String = "",
    val over: Boolean = false,
    val gps: GpsStatus = GpsStatus.STOPPED
)

object SpeedStateHolder {
    val state = MutableStateFlow(SpeedUiState())
}
