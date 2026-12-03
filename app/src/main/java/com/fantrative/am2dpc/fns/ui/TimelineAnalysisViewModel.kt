package com.fantrative.am2dpc.fns.ui

import androidx.lifecycle.ViewModel
import com.fantrative.am2dpc.fns.model.LayerType
import com.fantrative.am2dpc.fns.model.ParseStatus
import com.fantrative.am2dpc.fns.model.ProjectTimeline
import com.fantrative.am2dpc.fns.model.TimelineLayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class TimelineLayerFilter(val label: String) {
    ALL("Semua"),
    MEDIA("Media"),
    AUDIO("Audio"),
    SHAPE("Shape"),
    NULL_OBJECT("Null"),
    WITH_KEYFRAMES("Keyframe"),
    WITH_EFFECTS("Efek"),
    WITH_WARNINGS("Warning")
}

data class TimelineAnalysisUiState(
    val timeline: ProjectTimeline? = null,
    val selectedLayerKey: String? = null,
    val activeFilter: TimelineLayerFilter = TimelineLayerFilter.ALL,
    val timelineZoom: Float = 1f,
    val showWarningsExpanded: Boolean = true
) {
    val filteredLayers: List<TimelineLayer>
        get() {
            val all = timeline?.layers.orEmpty()
            return when (activeFilter) {
                TimelineLayerFilter.ALL -> all
                TimelineLayerFilter.MEDIA -> all.filter { it.type == LayerType.MEDIA }
                TimelineLayerFilter.AUDIO -> all.filter { it.type == LayerType.AUDIO }
                TimelineLayerFilter.SHAPE -> all.filter {
                    it.type == LayerType.SHAPE || it.type == LayerType.VECTOR
                }
                TimelineLayerFilter.NULL_OBJECT -> all.filter { it.type == LayerType.NULL_OBJECT }
                TimelineLayerFilter.WITH_KEYFRAMES -> all.filter { it.keyframeCount > 0 }
                TimelineLayerFilter.WITH_EFFECTS -> all.filter { it.effectCount > 0 }
                TimelineLayerFilter.WITH_WARNINGS -> all.filter {
                    it.parseStatus == ParseStatus.PARSED_WITH_WARNINGS ||
                        it.parseStatus == ParseStatus.UNSUPPORTED ||
                        it.warnings.isNotEmpty()
                }
            }
        }

    val selectedLayer: TimelineLayer?
        get() = timeline?.findLayerByKey(selectedLayerKey)
}

/**
 * ViewModel for Timeline Analysis screen, managing project overview state,
 * timeline zoom, layer filtering, and selected layer detail inspection.
 */
class TimelineAnalysisViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(TimelineAnalysisUiState())
    val uiState: StateFlow<TimelineAnalysisUiState> = _uiState.asStateFlow()

    fun loadTimeline(timeline: ProjectTimeline?, preselectedLayerKey: String? = null) {
        _uiState.update { current ->
            val validSelectedKey = preselectedLayerKey?.takeIf { timeline?.findLayerByKey(it) != null }
                ?: current.selectedLayerKey?.takeIf { timeline?.findLayerByKey(it) != null }
            current.copy(
                timeline = timeline,
                selectedLayerKey = validSelectedKey
            )
        }
    }

    fun selectLayer(layerKey: String?) {
        _uiState.update { state ->
            state.copy(selectedLayerKey = layerKey)
        }
    }

    fun clearSelection() {
        _uiState.update { state ->
            state.copy(selectedLayerKey = null)
        }
    }

    fun setFilter(filter: TimelineLayerFilter) {
        _uiState.update { state ->
            state.copy(activeFilter = filter)
        }
    }

    fun setZoom(zoom: Float) {
        _uiState.update { state ->
            state.copy(timelineZoom = zoom.coerceIn(1f, 4f))
        }
    }

    fun toggleWarningsExpanded() {
        _uiState.update { state ->
            state.copy(showWarningsExpanded = !state.showWarningsExpanded)
        }
    }
}
