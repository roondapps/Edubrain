package com.edubrain.mobile.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.edubrain.mobile.database.AppDatabase
import com.edubrain.mobile.database.DispatcherTaskEntity
import com.edubrain.mobile.database.ProjectEntity
import com.edubrain.mobile.repository.ProjectRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ProjectsViewModel(app: Application) : AndroidViewModel(app) {
    private val database = AppDatabase.get(app)
    private val repository = ProjectRepository(database.projectDao())
    val taskHistory: StateFlow<List<DispatcherTaskEntity>> = database.dispatcherDao()
        .observeTaskHistory(20)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** null = sedang memuat. */
    val projects: StateFlow<List<ProjectEntity>?> = repository.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    fun delete(id: Long) {
        viewModelScope.launch {
            try {
                repository.delete(id)
                _error.value = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = "Gagal menghapus: ${e.message ?: "kesalahan tidak diketahui"}"
            }
        }
    }
}
