package com.edubrain.mobile.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.edubrain.mobile.database.AppDatabase
import com.edubrain.mobile.domain.ProjectInputValidator
import com.edubrain.mobile.repository.ProjectRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CreateUiState(
    val title: String = "",
    val description: String = "",
    val saving: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
)

class CreateViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = ProjectRepository(AppDatabase.get(app).projectDao())
    private val _state = MutableStateFlow(CreateUiState())
    val state: StateFlow<CreateUiState> = _state.asStateFlow()

    fun onTitleChange(value: String) = _state.update { it.copy(title = value, message = null) }

    fun onDescriptionChange(value: String) = _state.update { it.copy(description = value, message = null) }

    fun save() {
        val current = _state.value
        if (current.saving) return
        val error = ProjectInputValidator.validate(current.title, current.description)
        if (error != null) {
            _state.update { it.copy(message = error, isError = true) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            try {
                repository.add(current.title.trim(), current.description.trim())
                _state.value = CreateUiState(message = "Ide berhasil disimpan.", isError = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(saving = false, message = "Gagal menyimpan: ${e.message ?: "kesalahan tidak diketahui"}", isError = true)
                }
            }
        }
    }
}
