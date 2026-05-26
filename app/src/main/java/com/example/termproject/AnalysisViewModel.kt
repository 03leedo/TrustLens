package com.example.termproject

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.termproject.data.repository.AnalysisRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AnalysisViewModel(
    private val repository: AnalysisRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow<AnalysisUiState>(AnalysisUiState.Idle)
    val uiState: StateFlow<AnalysisUiState> = _uiState.asStateFlow()

    fun analyze(imageUri: Uri) {
        if (_uiState.value == AnalysisUiState.Loading) return

        _uiState.value = AnalysisUiState.Loading
        viewModelScope.launch {
            runCatching { repository.analyzeImage(imageUri) }
                .onSuccess { id -> _uiState.value = AnalysisUiState.Success(id) }
                .onFailure { error ->
                    _uiState.value = AnalysisUiState.Error(
                        error.localizedMessage ?: "분석 중 오류가 발생했습니다.",
                    )
                }
        }
    }
}

sealed interface AnalysisUiState {
    object Idle : AnalysisUiState
    object Loading : AnalysisUiState
    data class Success(val historyId: Long) : AnalysisUiState
    data class Error(val message: String) : AnalysisUiState
}

class AnalysisViewModelFactory(
    private val repository: AnalysisRepository,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        AnalysisViewModel(repository) as T
}
