package com.edubrain.mobile.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.net.Uri
import com.edubrain.mobile.ai.ContextManager
import com.edubrain.mobile.ai.LocalModel
import com.edubrain.mobile.ai.NoFinalAnswerException
import com.edubrain.mobile.braincore.dispatcher.DispatcherContainer
import com.edubrain.mobile.braincore.dispatcher.DispatcherTaskStatus
import com.edubrain.mobile.braincore.dispatcher.TaskProgress
import com.edubrain.mobile.database.ConversationMessageEntity
import com.edubrain.mobile.domain.ProjectInputValidator
import com.edubrain.mobile.repository.ProjectRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CreateUiState(
    val title: String = "",
    val description: String = "",
    val saving: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
    val models: List<LocalModel> = emptyList(),
    val selectedModelName: String? = null,
    val loadedModelName: String? = null,
    val conversation: List<ConversationMessageEntity> = emptyList(),
    val aiPrompt: String = "",
    val aiResponse: String = "",
    val aiBusy: Boolean = false,
    val aiMessage: String? = null,
    val aiError: Boolean = false,
    val dispatcherPrompt: String = "",
    val dispatcherOutput: String = "",
    val dispatcherBusy: Boolean = false,
    val dispatcherStatus: String? = null,
    val dispatcherTaskId: String? = null,
)

class CreateViewModel(app: Application) : AndroidViewModel(app) {
    private val container = DispatcherContainer.get(app)
    private val repository = ProjectRepository(container.database.projectDao())
    private val modelManager = container.modelManager
    private val conversationManager = container.conversationManager
    private val dispatcher = container.executionEngine
    private val router = container.router
    private val contextManager = ContextManager()
    private val _state = MutableStateFlow(CreateUiState())
    val state: StateFlow<CreateUiState> = _state.asStateFlow()
    private var generationJob: Job? = null
    private var dispatcherJob: Job? = null

    init {
        viewModelScope.launch {
            try {
                val bundled = modelManager.installBundledModel(app.assets)
                val models = modelManager.listModels()
                _state.update { current ->
                    current.copy(
                        models = models,
                        selectedModelName = current.selectedModelName?.takeIf { name ->
                            models.any { it.fileName == name && it.isIntact }
                        } ?: bundled.fileName,
                        aiMessage = "AI lokal bawaan siap digunakan tanpa impor model.",
                        aiError = false,
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update {
                    it.copy(aiMessage = "Gagal menyiapkan AI bawaan: " + (error.message ?: "kesalahan tidak diketahui"), aiError = true)
                }
            }
        }
        viewModelScope.launch {
            conversationManager.observeMainConversation().collect { messages ->
                _state.update { it.copy(conversation = messages) }
            }
        }
    }

    fun onTitleChange(value: String) = _state.update { it.copy(title = value, message = null) }

    fun onDescriptionChange(value: String) = _state.update { it.copy(description = value, message = null) }

    fun onAiPromptChange(value: String) = _state.update {
        it.copy(aiPrompt = value, aiMessage = null, aiError = false)
    }

    fun onDispatcherPromptChange(value: String) = _state.update {
        it.copy(dispatcherPrompt = value, dispatcherStatus = null)
    }

    fun selectModel(fileName: String) = _state.update {
        it.copy(selectedModelName = fileName, aiMessage = null)
    }

    fun importModel(uri: Uri, contentResolver: android.content.ContentResolver) {
        viewModelScope.launch {
            _state.update { it.copy(aiBusy = true, aiMessage = "Mengimpor model...", aiError = false) }
            try {
                val imported = modelManager.importGguf(contentResolver, uri)
                val models = modelManager.listModels()
                _state.update {
                    it.copy(
                        models = models,
                        selectedModelName = imported.fileName,
                        aiBusy = false,
                        aiMessage = "Model diimpor dan checksum SHA-256 tersimpan.",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(aiBusy = false, aiMessage = "Impor gagal: ${e.message ?: "kesalahan tidak diketahui"}", aiError = true)
                }
            }
        }
    }

    fun refreshModels() {
        viewModelScope.launch {
            try {
                val models = modelManager.listModels()
                _state.update { current ->
                    val selected = current.selectedModelName?.takeIf { name ->
                        models.any { it.fileName == name && it.isIntact }
                    }
                        ?: models.firstOrNull { it.isIntact }?.fileName
                    current.copy(models = models, selectedModelName = selected)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(aiMessage = "Gagal membaca daftar model: ${e.message ?: "kesalahan tidak diketahui"}", aiError = true)
                }
            }
        }
    }

    fun generate() {
        val current = _state.value
        if (current.aiBusy || current.dispatcherBusy || current.aiPrompt.isBlank()) {
            if (current.aiPrompt.isBlank()) {
                _state.update { it.copy(aiMessage = "Tulis pertanyaan terlebih dahulu.", aiError = true) }
            }
            return
        }
        val model = current.models.firstOrNull {
            it.fileName == current.selectedModelName && it.isIntact
        }
        if (model == null) {
            _state.update { it.copy(aiMessage = "Model bawaan belum siap atau checksum tidak valid. Tunggu persiapan selesai.", aiError = true) }
            return
        }

        val userText = current.aiPrompt.trim()
        _state.update {
            it.copy(aiBusy = true, aiResponse = "", aiMessage = "Menyiapkan inferensi lokal...", aiError = false)
        }
        generationJob = viewModelScope.launch {
            try {
                val prompt = contextManager.buildPrompt(conversationManager.recentMessages(), userText)
                _state.update { it.copy(aiMessage = "Menghasilkan jawaban di perangkat...") }
                router.generate(prompt, GENERATION_TIMEOUT_MILLIS, preferredModel = model) { token ->
                    _state.update { it.copy(aiResponse = it.aiResponse + token) }
                }
                _state.update { it.copy(loadedModelName = model.fileName) }
                val answer = _state.value.aiResponse
                if (answer.isNotBlank()) {
                    conversationManager.saveTurn(userText, answer)
                    _state.update { it.copy(aiPrompt = "", aiMessage = "Jawaban lokal selesai.") }
                } else {
                    _state.update {
                        it.copy(
                            aiResponse = "",
                            aiMessage = "Model tidak menghasilkan jawaban final. Silakan coba lagi.",
                            aiError = true,
                        )
                    }
                }
            } catch (e: CancellationException) {
                _state.update {
                    it.copy(
                        aiResponse = "",
                        aiMessage = "Generasi dibatalkan; jawaban tidak disimpan.",
                        aiError = false,
                    )
                }
                throw e
            } catch (e: NoFinalAnswerException) {
                _state.update {
                    it.copy(
                        aiResponse = "",
                        aiMessage = "Model tidak menghasilkan jawaban final. Silakan coba lagi.",
                        aiError = true,
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(aiMessage = "Inferensi gagal: ${e.message ?: "kesalahan tidak diketahui"}", aiError = true)
                }
            } finally {
                _state.update { it.copy(aiBusy = false) }
            }
        }
    }

    fun cancelGeneration() {
        router.cancel()
        generationJob?.cancel()
        generationJob = null
    }

    fun unloadModel() {
        if (_state.value.aiBusy || _state.value.dispatcherBusy || router.loadedModelPath == null) return
        viewModelScope.launch {
            _state.update { it.copy(aiBusy = true, aiMessage = "Melepas model dari memori...") }
            try {
                router.unload()
                _state.update { it.copy(loadedModelName = null, aiMessage = "Model dilepas dari memori.") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(aiMessage = "Gagal melepas model: ${e.message ?: "kesalahan tidak diketahui"}", aiError = true)
                }
            } finally {
                _state.update { it.copy(aiBusy = false) }
            }
        }
    }

    fun submitDispatcherTask() {
        val current = _state.value
        val command = current.dispatcherPrompt.trim()
        if (current.dispatcherBusy || current.aiBusy) return
        if (command.isBlank()) {
            _state.update { it.copy(dispatcherStatus = "Masukkan perintah untuk Dispatcher.") }
            return
        }
        _state.update {
            it.copy(
                dispatcherBusy = true,
                dispatcherOutput = "",
                dispatcherStatus = "Memulai Dispatcher...",
                dispatcherTaskId = null,
            )
        }
        dispatcherJob = viewModelScope.launch {
            try {
                dispatcher.execute(command).collect { progress ->
                    updateDispatcherProgress(progress)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        dispatcherBusy = false,
                        dispatcherStatus = "Dispatcher gagal: ${error.message ?: "kesalahan tidak diketahui"}",
                    )
                }
            } finally {
                _state.update { it.copy(dispatcherBusy = false) }
            }
        }
    }

    private fun updateDispatcherProgress(progress: TaskProgress) {
        _state.update { current ->
            val isFinalAnswer = progress.status == DispatcherTaskStatus.COMPLETED &&
                progress.subtaskId == null && progress.streamedOutput.isNotEmpty()
            val isStreamingToken = progress.status == DispatcherTaskStatus.RUNNING &&
                progress.subtaskId != null && progress.streamedOutput.isNotEmpty()
            current.copy(
                dispatcherTaskId = progress.taskId,
                dispatcherOutput = when {
                    isFinalAnswer -> progress.streamedOutput
                    isStreamingToken -> current.dispatcherOutput + progress.streamedOutput
                    else -> current.dispatcherOutput
                },
                dispatcherBusy = progress.status !in setOf(
                    DispatcherTaskStatus.COMPLETED,
                    DispatcherTaskStatus.FAILED,
                    DispatcherTaskStatus.CANCELLED,
                ),
                dispatcherStatus = progress.message ?: when (progress.status) {
                    DispatcherTaskStatus.PLANNING -> "Menyusun rencana..."
                    DispatcherTaskStatus.QUEUED -> "Pekerjaan masuk antrean."
                    DispatcherTaskStatus.RUNNING -> "Sedang dikerjakan..."
                    DispatcherTaskStatus.WAITING -> "Menunggu atau mencoba kembali..."
                    DispatcherTaskStatus.COMPLETED -> "Pekerjaan selesai."
                    DispatcherTaskStatus.FAILED -> "Pekerjaan gagal."
                    DispatcherTaskStatus.CANCELLED -> "Pekerjaan dibatalkan."
                    DispatcherTaskStatus.PENDING -> "Menunggu..."
                },
            )
        }
    }

    fun cancelDispatcherTask() {
        if (!_state.value.dispatcherBusy) return
        _state.update { it.copy(dispatcherStatus = "Pembatalan diminta...") }
        router.cancel()
        dispatcherJob?.cancel()
        dispatcherJob = null
    }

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
                _state.update {
                    it.copy(
                        title = "",
                        description = "",
                        saving = false,
                        message = "Ide berhasil disimpan.",
                        isError = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(saving = false, message = "Gagal menyimpan: ${e.message ?: "kesalahan tidak diketahui"}", isError = true)
                }
            }
        }
    }

    override fun onCleared() {
        generationJob?.cancel()
        dispatcherJob?.cancel()
        super.onCleared()
    }

    private companion object {
        const val GENERATION_TIMEOUT_MILLIS = 120_000L
    }
}
