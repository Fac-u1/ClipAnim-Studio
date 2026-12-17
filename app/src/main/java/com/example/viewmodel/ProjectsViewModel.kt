package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.repository.StudioRepository
import com.example.model.ExportRecord
import com.example.model.StudioProject
import com.example.model.UserProfile
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

class ProjectsViewModel(
    private val repository: StudioRepository,
    private val currentUserId: String
) : ViewModel() {

    val userProfileState: StateFlow<UiState<UserProfile?>> = repository.observeUserProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            val root = fsError ?: error
            Log.w(TAG, "Error observing user profile", root)
            emit(UiState.Error(root.localizedMessage ?: "No se pudo cargar el perfil del estudio."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    val projectsState: StateFlow<UiState<List<StudioProject>>> = repository.observeProjects(currentUserId)
        .map<List<StudioProject>, UiState<List<StudioProject>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            val root = fsError ?: error
            Log.w(TAG, "Error observing projects", root)
            emit(UiState.Error(root.localizedMessage ?: "No se pudieron cargar los proyectos."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    val exportsState: StateFlow<UiState<List<ExportRecord>>> = repository.observeExports(currentUserId)
        .map<List<ExportRecord>, UiState<List<ExportRecord>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            val root = fsError ?: error
            Log.w(TAG, "Error observing exports", root)
            emit(UiState.Error(root.localizedMessage ?: "No se pudieron cargar las exportaciones."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    private val _actionError = MutableStateFlow<String?>(null)
    val actionError: StateFlow<String?> = _actionError.asStateFlow()

    private val _isCreating = MutableStateFlow(false)
    val isCreating: StateFlow<Boolean> = _isCreating.asStateFlow()

    private val _isSessionUnlocked = MutableStateFlow(false)
    val isSessionUnlocked: StateFlow<Boolean> = _isSessionUnlocked.asStateFlow()

    private val _credentialError = MutableStateFlow<String?>(null)
    val credentialError: StateFlow<String?> = _credentialError.asStateFlow()

    private val _isSavingCredentials = MutableStateFlow(false)
    val isSavingCredentials: StateFlow<Boolean> = _isSavingCredentials.asStateFlow()

    fun syncProfile(user: FirebaseUser) {
        viewModelScope.launch {
            repository.ensureUserProfile(user)
        }
    }

    fun saveStudioCredentials(username: String, password: String, onSaved: () -> Unit = {}) {
        if (_isSavingCredentials.value) return
        val cleanName = username.trim()
        if (cleanName.length !in 2..40) {
            _credentialError.value = "El nombre debe tener entre 2 y 40 caracteres."
            return
        }
        if (password.length < 4) {
            _credentialError.value = "La contraseña debe tener al menos 4 caracteres."
            return
        }
        viewModelScope.launch {
            _isSavingCredentials.value = true
            _credentialError.value = null
            val res = repository.saveStudioCredentials(cleanName, password)
            _isSavingCredentials.value = false
            res.onSuccess {
                _isSessionUnlocked.value = true
                onSaved()
            }.onFailure { err ->
                _credentialError.value = err.localizedMessage ?: "No se pudo guardar usuario y contraseña."
            }
        }
    }

    fun unlockWithCredentials(profile: UserProfile, username: String, password: String) {
        if (repository.verifyStudioCredentials(profile, username, password)) {
            _credentialError.value = null
            _isSessionUnlocked.value = true
        } else {
            _credentialError.value = "Nombre de usuario o contraseña incorrectos."
        }
    }

    fun lockStudio() {
        _isSessionUnlocked.value = false
        _credentialError.value = null
    }

    fun clearCredentialError() {
        _credentialError.value = null
    }

    fun createProject(
        title: String,
        seriesName: String,
        aspectRatio: String,
        fps: Long,
        templateId: String,
        onCreated: (String) -> Unit
    ) {
        if (_isCreating.value) return
        viewModelScope.launch {
            _isCreating.value = true
            _actionError.value = null
            val res = repository.createProjectWithStarterClips(
                title = title,
                seriesName = seriesName,
                aspectRatio = aspectRatio,
                fps = fps,
                templateId = templateId
            )
            _isCreating.value = false
            res.onSuccess { newId -> onCreated(newId) }
                .onFailure { err ->
                    _actionError.value = err.localizedMessage ?: "Error al crear proyecto."
                }
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            repository.deleteProject(projectId).onFailure { err ->
                _actionError.value = err.localizedMessage ?: "No se pudo eliminar el proyecto."
            }
        }
    }

    fun clearError() {
        _actionError.value = null
    }

    companion object {
        private const val TAG = "ProjectsVM"

        fun provideFactory(db: FirebaseFirestore, currentUserId: String): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    ProjectsViewModel(StudioRepository(db), currentUserId)
                }
            }
    }
}
