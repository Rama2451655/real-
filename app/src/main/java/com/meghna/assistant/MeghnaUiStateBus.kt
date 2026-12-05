package com.meghna.assistant

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class MeghnaLiveStatus(
    val isServiceRunning: Boolean = false,
    val visualState: MeghnaVisualState = MeghnaVisualState.IDLE,
    val activeLanguage: String = "te",
    val lastHeardText: String = "",
    val lastReplyText: String = ""
)

object MeghnaUiStateBus {
    private val _state = MutableStateFlow(MeghnaLiveStatus())
    val state: StateFlow<MeghnaLiveStatus> = _state.asStateFlow()

    fun update(transform: (MeghnaLiveStatus) -> MeghnaLiveStatus) {
        _state.value = transform(_state.value)
    }
}
