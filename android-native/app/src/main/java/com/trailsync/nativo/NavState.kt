package com.trailsync.nativo

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Navegación en curso, compartida entre la app del móvil y la pantalla de Android Auto. */
data class ActiveNav(
    val points: List<TrackPoint> = emptyList(),
    val title: String = "",
    val color: String = "#22C55E",
    val info: NavInfo? = null,
)

object NavState {
    private val _state = MutableStateFlow(ActiveNav())
    val state: StateFlow<ActiveNav> = _state.asStateFlow()

    fun start(points: List<TrackPoint>, title: String, color: String) { _state.value = ActiveNav(points, title, color, null) }
    fun update(info: NavInfo?) { _state.value = _state.value.copy(info = info) }
    fun stop() { _state.value = ActiveNav() }
}
