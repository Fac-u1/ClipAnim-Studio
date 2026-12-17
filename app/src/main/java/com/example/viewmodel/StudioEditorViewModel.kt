package com.example.viewmodel

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.GeminiStudioRepository
import com.example.ai.GeneratedSceneBundle
import com.example.data.drive.DriveAuthOutcome
import com.example.data.drive.DriveFileItem
import com.example.data.drive.DriveUnauthorizedException
import com.example.data.drive.GoogleDriveManager
import com.example.data.repository.StudioRepository
import com.example.engine.CompositionRenderer
import com.example.engine.ExportedArtifact
import com.example.engine.MediaExporter
import com.example.engine.MediaInspector
import com.example.model.ExportDestination
import com.example.model.ExportFormat
import com.example.model.FilterType
import com.example.model.Shape3DType
import com.example.model.StudioProject
import com.example.model.TimelineClip
import com.example.model.TrackType
import com.example.model.Transform3D
import com.example.model.TransitionType
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val isStreaming: Boolean = false
)

sealed interface AiTaskState {
    data object Idle : AiTaskState
    data class Running(val status: String) : AiTaskState
    data class Success(val bundle: GeneratedSceneBundle) : AiTaskState
    data class Error(val message: String) : AiTaskState
}

sealed interface DriveUiState {
    data class Disconnected(val error: String? = null) : DriveUiState
    data object Authorizing : DriveUiState
    data class Connected(
        val files: List<DriveFileItem>,
        val isLoadingFiles: Boolean = false,
        val importingFileId: String? = null,
        val error: String? = null
    ) : DriveUiState
}

sealed interface ExportTaskState {
    data object Idle : ExportTaskState
    data class Exporting(val progress: Float, val status: String) : ExportTaskState
    data class Done(
        val artifact: ExportedArtifact,
        val format: ExportFormat,
        val destination: ExportDestination,
        val uploadedToDrive: Boolean = false,
        val driveLink: String? = null
    ) : ExportTaskState
    data class Error(val message: String) : ExportTaskState
}

enum class StudioToolTab(val label: String) {
    MEDIA("Cargar"),
    AI_MAGIC("IA Fácil"),
    OBJECTS_3D("Objetos 3D"),
    TEXT("Texto"),
    EFFECTS("Efectos"),
    AUDIO("Audio")
}

class StudioEditorViewModel(
    private val repository: StudioRepository,
    private val aiRepository: GeminiStudioRepository,
    private val currentUserId: String,
    private val projectId: String
) : ViewModel() {

    val projectState: StateFlow<UiState<StudioProject>> = repository.observeProjects(currentUserId)
        .map<List<StudioProject>, UiState<StudioProject>> { list ->
            val found = list.firstOrNull { it.id == projectId }
            if (found != null) UiState.Success(found)
            else UiState.Error("Proyecto no encontrado.")
        }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            val root = fsErr ?: error
            Log.w(TAG, "Error observing project", root)
            emit(UiState.Error(root.localizedMessage ?: "Error al cargar el proyecto."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val clipsState: StateFlow<UiState<List<TimelineClip>>> = repository.observeClips(currentUserId, projectId)
        .map<List<TimelineClip>, UiState<List<TimelineClip>>> { UiState.Success(it) }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            val root = fsErr ?: error
            Log.w(TAG, "Error observing clips", root)
            emit(UiState.Error(root.localizedMessage ?: "Error al cargar pistas."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val _selectedClipId = MutableStateFlow<String?>(null)
    val selectedClipId: StateFlow<String?> = _selectedClipId.asStateFlow()

    private val _activeToolTab = MutableStateFlow(StudioToolTab.OBJECTS_3D)
    val activeToolTab: StateFlow<StudioToolTab> = _activeToolTab.asStateFlow()

    private val _playheadMs = MutableStateFlow(0L)
    val playheadMs: StateFlow<Long> = _playheadMs.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _show3DGrid = MutableStateFlow(true)
    val show3DGrid: StateFlow<Boolean> = _show3DGrid.asStateFlow()

    private val _orbitYawDeg = MutableStateFlow(0f)
    val orbitYawDeg: StateFlow<Float> = _orbitYawDeg.asStateFlow()

    private val _orbitPitchDeg = MutableStateFlow(0f)
    val orbitPitchDeg: StateFlow<Float> = _orbitPitchDeg.asStateFlow()

    private val _timelineZoom = MutableStateFlow(1.0f)
    val timelineZoom: StateFlow<Float> = _timelineZoom.asStateFlow()

    private val _editorMessage = MutableStateFlow<String?>(null)
    val editorMessage: StateFlow<String?> = _editorMessage.asStateFlow()

    private val _aiTaskState = MutableStateFlow<AiTaskState>(AiTaskState.Idle)
    val aiTaskState: StateFlow<AiTaskState> = _aiTaskState.asStateFlow()

    private val _exportState = MutableStateFlow<ExportTaskState>(ExportTaskState.Idle)
    val exportState: StateFlow<ExportTaskState> = _exportState.asStateFlow()

    private val _driveAccessToken = MutableStateFlow<String?>(null)
    val isDriveConnected: StateFlow<Boolean> = _driveAccessToken
        .map { !it.isNullOrBlank() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _driveUiState = MutableStateFlow<DriveUiState>(DriveUiState.Disconnected())
    val driveUiState: StateFlow<DriveUiState> = _driveUiState.asStateFlow()

    private val _pendingDriveConsent = MutableStateFlow<IntentSenderRequest?>(null)
    val pendingDriveConsent: StateFlow<IntentSenderRequest?> = _pendingDriveConsent.asStateFlow()

    private val _chatMessages = MutableStateFlow(
        listOf(
            ChatMessage(
                id = "welcome",
                isUser = false,
                text = "¡Hola! Soy tu asistente de ClipAnim. Decime qué idea tenés para tu video o animación y te ayudo a armarla paso a paso de forma súper simple."
            )
        )
    )
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _isChatStreaming = MutableStateFlow(false)
    val isChatStreaming: StateFlow<Boolean> = _isChatStreaming.asStateFlow()

    private val chatHistory = mutableListOf<Content>()
    private var playbackJob: Job? = null
    private var pendingPostAuthAction: ((String) -> Unit)? = null

    fun selectToolTab(tab: StudioToolTab) {
        _activeToolTab.value = tab
    }

    fun selectClip(clipId: String?) {
        _selectedClipId.value = clipId
    }

    fun seekTo(ms: Long, maxDurationMs: Long) {
        _playheadMs.value = ms.coerceIn(0L, maxDurationMs.coerceAtLeast(1000L))
    }

    fun togglePlayPause(maxDurationMs: Long) {
        if (_isPlaying.value) {
            pausePlayback()
        } else {
            startPlayback(maxDurationMs)
        }
    }

    private fun startPlayback(maxDurationMs: Long) {
        playbackJob?.cancel()
        _isPlaying.value = true
        val safeMax = maxDurationMs.coerceAtLeast(1000L)
        if (_playheadMs.value >= safeMax) {
            _playheadMs.value = 0L
        }
        playbackJob = viewModelScope.launch {
            var lastTick = SystemClock.elapsedRealtime()
            while (_isPlaying.value) {
                delay(33L)
                val now = SystemClock.elapsedRealtime()
                val delta = (now - lastTick).coerceIn(1L, 250L)
                lastTick = now
                val next = _playheadMs.value + delta
                if (next >= safeMax) {
                    _playheadMs.value = 0L
                } else {
                    _playheadMs.value = next
                }
            }
        }
    }

    fun pausePlayback() {
        _isPlaying.value = false
        playbackJob?.cancel()
        playbackJob = null
    }

    fun toggle3DGrid() {
        _show3DGrid.value = !_show3DGrid.value
    }

    fun adjustOrbit(deltaYaw: Float, deltaPitch: Float) {
        _orbitYawDeg.value = (_orbitYawDeg.value + deltaYaw) % 360f
        _orbitPitchDeg.value = (_orbitPitchDeg.value + deltaPitch).coerceIn(-65f, 65f)
    }

    fun resetOrbit() {
        _orbitYawDeg.value = 0f
        _orbitPitchDeg.value = 0f
    }

    fun setTimelineZoom(zoom: Float) {
        _timelineZoom.value = zoom.coerceIn(0.6f, 2.5f)
    }

    fun toggleAspectRatio(currentProject: StudioProject) {
        val next = if (currentProject.aspectRatio == "16:9") "9:16" else "16:9"
        viewModelScope.launch {
            repository.updateProjectMetadata(projectId, aspectRatio = next).onFailure {
                _editorMessage.value = it.localizedMessage ?: "No se pudo cambiar la relación de aspecto."
            }
        }
    }

    fun add3DObjectClip(shape: Shape3DType, currentClips: List<TimelineClip>, currentProject: StudioProject) {
        viewModelScope.launch {
            val newClip = TimelineClip(
                userId = currentUserId,
                trackType = TrackType.SCENE_3D.name,
                title = shape.label,
                startMs = _playheadMs.value,
                durationMs = 5000L,
                colorHex = when (shape) {
                    Shape3DType.CHARACTER -> "#6C5CE7"
                    Shape3DType.TORUS -> "#00D2D3"
                    Shape3DType.SPHERE -> "#FF79C6"
                    Shape3DType.CONE -> "#FECA57"
                    else -> "#1DD1A1"
                },
                transitionType = TransitionType.FADE.name,
                filterType = FilterType.NONE.name,
                shape3d = shape.name,
                startTransform = Transform3D(x = 0.0, y = 0.0, rotY = -25.0, scale = 1.0).toFirestoreMap(),
                endTransform = Transform3D(x = 0.3, y = 0.1, rotY = 180.0, scale = 1.15).toFirestoreMap()
            )
            repository.addClip(projectId, newClip)
                .onSuccess { newId ->
                    _selectedClipId.value = newId
                    syncProjectCounters(currentProject, currentClips + newClip)
                }
                .onFailure { _editorMessage.value = it.localizedMessage ?: "Error al agregar objeto 3D." }
        }
    }

    fun addMediaClip(
        title: String,
        mediaUri: String?,
        colorHex: String,
        currentClips: List<TimelineClip>,
        currentProject: StudioProject,
        context: Context? = null
    ) {
        viewModelScope.launch {
            val probedDuration = if (context != null && !mediaUri.isNullOrBlank()) {
                withContext(Dispatchers.IO) {
                    if (MediaInspector.isVideoUri(context, mediaUri)) {
                        MediaInspector.probeDurationMs(context, mediaUri)?.coerceIn(1500L, 120_000L)
                    } else null
                }
            } else null
            val newClip = TimelineClip(
                userId = currentUserId,
                trackType = TrackType.VIDEO_IMAGE.name,
                title = title.take(80),
                startMs = _playheadMs.value,
                durationMs = probedDuration ?: 4500L,
                colorHex = colorHex,
                transitionType = TransitionType.FADE.name,
                filterType = FilterType.NONE.name,
                mediaUri = mediaUri,
                shape3d = Shape3DType.NONE.name
            )
            repository.addClip(projectId, newClip)
                .onSuccess { newId ->
                    _selectedClipId.value = newId
                    syncProjectCounters(currentProject, currentClips + newClip)
                }
                .onFailure { _editorMessage.value = it.localizedMessage ?: "Error al agregar medio." }
        }
    }

    fun addTextClip(text: String, colorHex: String, currentClips: List<TimelineClip>, currentProject: StudioProject) {
        viewModelScope.launch {
            val cleanText = text.trim().ifBlank { "Nuevo Título" }.take(300)
            val newClip = TimelineClip(
                userId = currentUserId,
                trackType = TrackType.TEXT.name,
                title = cleanText.take(28),
                startMs = _playheadMs.value,
                durationMs = 3500L,
                colorHex = colorHex,
                transitionType = TransitionType.SLIDE.name,
                textOverlay = cleanText,
                shape3d = Shape3DType.NONE.name
            )
            repository.addClip(projectId, newClip)
                .onSuccess { newId ->
                    _selectedClipId.value = newId
                    syncProjectCounters(currentProject, currentClips + newClip)
                }
                .onFailure { _editorMessage.value = it.localizedMessage ?: "Error al agregar texto." }
        }
    }

    fun addAudioClip(
        title: String,
        mediaUri: String?,
        currentClips: List<TimelineClip>,
        currentProject: StudioProject,
        context: Context? = null
    ) {
        viewModelScope.launch {
            val probedDuration = if (context != null && !mediaUri.isNullOrBlank()) {
                withContext(Dispatchers.IO) {
                    MediaInspector.probeDurationMs(context, mediaUri)?.coerceIn(1500L, 120_000L)
                }
            } else null
            val newClip = TimelineClip(
                userId = currentUserId,
                trackType = TrackType.AUDIO.name,
                title = title.take(80),
                startMs = _playheadMs.value,
                durationMs = probedDuration ?: 6000L,
                colorHex = "#1DD1A1",
                volume = 0.85,
                mediaUri = mediaUri,
                shape3d = Shape3DType.NONE.name
            )
            repository.addClip(projectId, newClip)
                .onSuccess { newId ->
                    _selectedClipId.value = newId
                    syncProjectCounters(currentProject, currentClips + newClip)
                }
                .onFailure { _editorMessage.value = it.localizedMessage ?: "Error al agregar audio." }
        }
    }

    fun updateClip(clip: TimelineClip, allClips: List<TimelineClip>, currentProject: StudioProject) {
        viewModelScope.launch {
            repository.updateClip(projectId, clip)
                .onSuccess {
                    val updatedList = allClips.map { if (it.id == clip.id) clip else it }
                    syncProjectCounters(currentProject, updatedList)
                }
                .onFailure { _editorMessage.value = it.localizedMessage ?: "Error al actualizar el clip." }
        }
    }

    fun splitSelectedClip(clip: TimelineClip, allClips: List<TimelineClip>, currentProject: StudioProject) {
        val cutMs = _playheadMs.value
        val clipEnd = clip.startMs + clip.durationMs
        if (cutMs <= clip.startMs + 250L || cutMs >= clipEnd - 250L) {
            _editorMessage.value = "Mové el cabezal dentro del clip para dividirlo."
            return
        }
        viewModelScope.launch {
            val firstDur = cutMs - clip.startMs
            val secondDur = clipEnd - cutMs
            val firstHalf = clip.copy(durationMs = firstDur)
            val secondHalf = clip.copy(
                id = "",
                title = "${clip.title} (2)",
                startMs = cutMs,
                durationMs = secondDur
            )
            val res1 = repository.updateClip(projectId, firstHalf)
            if (res1.isSuccess) {
                repository.addClip(projectId, secondHalf)
                    .onSuccess {
                        syncProjectCounters(currentProject, allClips + secondHalf)
                        _editorMessage.value = "Clip dividido en dos partes."
                    }
                    .onFailure { _editorMessage.value = it.localizedMessage ?: "Error al crear segunda mitad." }
            }
        }
    }

    fun duplicateSelectedClip(clip: TimelineClip, allClips: List<TimelineClip>, currentProject: StudioProject) {
        viewModelScope.launch {
            val copyClip = clip.copy(
                id = "",
                title = "${clip.title} (Copia)",
                startMs = clip.startMs + clip.durationMs + 150L
            )
            repository.addClip(projectId, copyClip)
                .onSuccess { newId ->
                    _selectedClipId.value = newId
                    syncProjectCounters(currentProject, allClips + copyClip)
                }
                .onFailure { _editorMessage.value = it.localizedMessage ?: "No se pudo duplicar el clip." }
        }
    }

    fun deleteSelectedClip(clipId: String, allClips: List<TimelineClip>, currentProject: StudioProject) {
        viewModelScope.launch {
            repository.deleteClip(projectId, clipId)
                .onSuccess {
                    if (_selectedClipId.value == clipId) _selectedClipId.value = null
                    syncProjectCounters(currentProject, allClips.filterNot { it.id == clipId })
                }
                .onFailure { _editorMessage.value = it.localizedMessage ?: "No se pudo eliminar el clip." }
        }
    }

    private suspend fun syncProjectCounters(project: StudioProject, clips: List<TimelineClip>) {
        val maxEnd = (clips.maxOfOrNull { it.startMs + it.durationMs } ?: 8000L)
            .coerceIn(3000L, 3600000L)
        val objCount = clips.count { it.shape3d != Shape3DType.NONE.name }.toLong()
        repository.updateProjectMetadata(
            projectId = project.id,
            durationMs = maxEnd,
            clipCount = clips.size.toLong(),
            sceneObjectCount = objCount
        )
    }

    fun generateAiSceneFromText(
        context: Context,
        promptText: String,
        aspectRatio: String,
        includeArtwork: Boolean,
        currentClips: List<TimelineClip>,
        currentProject: StudioProject
    ) {
        if (promptText.isBlank()) {
            _aiTaskState.value = AiTaskState.Error("Escribí una descripción de la animación o video.")
            return
        }
        viewModelScope.launch {
            _aiTaskState.value = AiTaskState.Running("Iniciando generación con Gemini...")
            try {
                val offset = currentClips.maxOfOrNull { it.startMs + it.durationMs } ?: 0L
                val bundle = aiRepository.generateAnimationSceneFromText(
                    context = context.applicationContext,
                    promptText = promptText,
                    aspectRatio = aspectRatio,
                    userId = currentUserId,
                    timelineOffsetMs = offset,
                    includeGeneratedArtwork = includeArtwork,
                    onStatus = { status -> _aiTaskState.value = AiTaskState.Running(status) }
                )
                repository.addClipsBatch(projectId, bundle.clips)
                    .onSuccess {
                        syncProjectCounters(currentProject, currentClips + bundle.clips)
                        _playheadMs.value = offset
                        _aiTaskState.value = AiTaskState.Success(bundle)
                    }
                    .onFailure { err ->
                        _aiTaskState.value = AiTaskState.Error(err.localizedMessage ?: "No se pudieron guardar los clips IA.")
                    }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI scene generation timed out", e)
                _aiTaskState.value = AiTaskState.Error("La generación tardó demasiado. Probá de nuevo o desactivá el arte de fondo.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI scene generation failed", e)
                _aiTaskState.value = AiTaskState.Error(e.localizedMessage ?: "Error al generar la animación con IA.")
            }
        }
    }

    fun animatePhotoToTimeline(
        context: Context,
        photoUri: String,
        motionPrompt: String,
        aspectRatio: String,
        currentClips: List<TimelineClip>,
        currentProject: StudioProject
    ) {
        viewModelScope.launch {
            _aiTaskState.value = AiTaskState.Running("Cargando imagen...")
            try {
                val bmp: Bitmap = CompositionRenderer.loadBitmapSafe(context, photoUri, 1024)
                    ?: throw IllegalArgumentException("No se pudo leer la imagen seleccionada.")
                val offset = currentClips.maxOfOrNull { it.startMs + it.durationMs } ?: 0L
                val bundle = aiRepository.animatePhotoToVideoClips(
                    context = context.applicationContext,
                    inputBitmap = bmp,
                    motionPrompt = motionPrompt.ifBlank { "Zoom cinematográfico y energía animada" },
                    aspectRatio = aspectRatio,
                    userId = currentUserId,
                    timelineOffsetMs = offset,
                    onStatus = { status -> _aiTaskState.value = AiTaskState.Running(status) }
                )
                repository.addClipsBatch(projectId, bundle.clips)
                    .onSuccess {
                        syncProjectCounters(currentProject, currentClips + bundle.clips)
                        _playheadMs.value = offset
                        _aiTaskState.value = AiTaskState.Success(bundle)
                    }
                    .onFailure { err ->
                        _aiTaskState.value = AiTaskState.Error(err.localizedMessage ?: "Error al guardar animación de foto.")
                    }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Photo animation timed out", e)
                _aiTaskState.value = AiTaskState.Error("Tiempo agotado animando la foto. Reintentá.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Photo animation failed", e)
                _aiTaskState.value = AiTaskState.Error(e.localizedMessage ?: "No se pudo animar la foto.")
            }
        }
    }

    fun sendChatMessage(text: String) {
        val clean = text.trim()
        if (clean.isBlank() || _isChatStreaming.value) return
        val userMsg = ChatMessage(id = "u_${System.currentTimeMillis()}", isUser = true, text = clean)
        val botMsgId = "m_${System.currentTimeMillis() + 1}"
        _chatMessages.value = _chatMessages.value + userMsg + ChatMessage(botMsgId, isUser = false, text = "", isStreaming = true)
        _isChatStreaming.value = true

        viewModelScope.launch {
            try {
                val reply = aiRepository.streamChatReply(
                    history = chatHistory.toList(),
                    userMessage = clean,
                    onPartialText = { partial ->
                        _chatMessages.value = _chatMessages.value.map {
                            if (it.id == botMsgId) it.copy(text = partial, isStreaming = true) else it
                        }
                    }
                )
                if (reply.isNotBlank()) {
                    chatHistory.add(content("user") { text(clean) })
                    chatHistory.add(content("model") { text(reply) })
                    _chatMessages.value = _chatMessages.value.map {
                        if (it.id == botMsgId) it.copy(text = reply, isStreaming = false) else it
                    }
                } else {
                    _chatMessages.value = _chatMessages.value.map {
                        if (it.id == botMsgId) it.copy(text = "El asistente no devolvió texto.", isStreaming = false) else it
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat timed out", e)
                _chatMessages.value = _chatMessages.value.map {
                    if (it.id == botMsgId) it.copy(text = "Tiempo de espera agotado. Intentá de nuevo.", isStreaming = false) else it
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat failed", e)
                _chatMessages.value = _chatMessages.value.map {
                    if (it.id == botMsgId) it.copy(text = "Error de IA: ${e.localizedMessage ?: "No disponible"}", isStreaming = false) else it
                }
            } finally {
                _isChatStreaming.value = false
            }
        }
    }

    fun connectGoogleDrive(context: Context, onAuthorized: ((String) -> Unit)? = null) {
        val existing = _driveAccessToken.value
        if (!existing.isNullOrBlank()) {
            onAuthorized?.invoke(existing)
            refreshDriveFiles()
            return
        }
        pendingPostAuthAction = onAuthorized
        _driveUiState.value = DriveUiState.Authorizing
        viewModelScope.launch {
            when (val outcome = GoogleDriveManager.requestDriveAuthorization(context)) {
                is DriveAuthOutcome.Authorized -> {
                    _driveAccessToken.value = outcome.accessToken
                    refreshDriveFiles()
                    pendingPostAuthAction?.invoke(outcome.accessToken)
                    pendingPostAuthAction = null
                }
                is DriveAuthOutcome.NeedsConsent -> {
                    _pendingDriveConsent.value = outcome.intentSenderRequest
                }
                is DriveAuthOutcome.Failed -> {
                    pendingPostAuthAction = null
                    _driveUiState.value = DriveUiState.Disconnected(outcome.message)
                    _editorMessage.value = outcome.message
                }
            }
        }
    }

    fun clearPendingDriveConsent() {
        _pendingDriveConsent.value = null
    }

    fun handleDriveConsentResult(context: Context, resultCode: Int, data: Intent?) {
        _pendingDriveConsent.value = null
        if (resultCode != android.app.Activity.RESULT_OK) {
            pendingPostAuthAction = null
            _driveUiState.value = DriveUiState.Disconnected("Permiso de Google Drive cancelado.")
            return
        }
        GoogleDriveManager.extractTokenFromConsentResult(context, data)
            .onSuccess { token ->
                _driveAccessToken.value = token
                refreshDriveFiles()
                pendingPostAuthAction?.invoke(token)
                pendingPostAuthAction = null
            }
            .onFailure { err ->
                pendingPostAuthAction = null
                val msg = err.localizedMessage ?: "No se pudo autorizar Google Drive."
                _driveUiState.value = DriveUiState.Disconnected(msg)
                _editorMessage.value = msg
            }
    }

    fun refreshDriveFiles(searchQuery: String = "") {
        val token = _driveAccessToken.value
        if (token.isNullOrBlank()) {
            _driveUiState.value = DriveUiState.Disconnected()
            return
        }
        val currentFiles = (_driveUiState.value as? DriveUiState.Connected)?.files.orEmpty()
        _driveUiState.value = DriveUiState.Connected(files = currentFiles, isLoadingFiles = true)
        viewModelScope.launch {
            try {
                val files = GoogleDriveManager.listMyDriveFiles(token, searchQuery)
                _driveUiState.value = DriveUiState.Connected(files = files, isLoadingFiles = false)
            } catch (e: DriveUnauthorizedException) {
                _driveAccessToken.value = null
                _driveUiState.value = DriveUiState.Disconnected(e.message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _driveUiState.value = DriveUiState.Connected(
                    files = currentFiles,
                    isLoadingFiles = false,
                    error = e.localizedMessage ?: "Error al cargar archivos de Drive."
                )
            }
        }
    }

    fun importDriveFileToTimeline(
        context: Context,
        item: DriveFileItem,
        currentClips: List<TimelineClip>,
        currentProject: StudioProject
    ) {
        val token = _driveAccessToken.value ?: return
        val connected = _driveUiState.value as? DriveUiState.Connected
        if (connected != null) {
            _driveUiState.value = connected.copy(importingFileId = item.id, error = null)
        }
        viewModelScope.launch {
            try {
                val localUri = GoogleDriveManager.downloadDriveFileToCache(context.applicationContext, token, item)
                if (item.isAudio) {
                    addAudioClip(item.name, localUri, currentClips, currentProject, context.applicationContext)
                } else {
                    addMediaClip(item.name, localUri, "#00D2D3", currentClips, currentProject, context.applicationContext)
                }
                _editorMessage.value = "'${item.name}' agregado a la línea de tiempo."
                val now = _driveUiState.value as? DriveUiState.Connected
                if (now != null) _driveUiState.value = now.copy(importingFileId = null)
            } catch (e: DriveUnauthorizedException) {
                _driveAccessToken.value = null
                _driveUiState.value = DriveUiState.Disconnected(e.message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val now = _driveUiState.value as? DriveUiState.Connected
                if (now != null) {
                    _driveUiState.value = now.copy(
                        importingFileId = null,
                        error = e.localizedMessage ?: "No se pudo importar '${item.name}'."
                    )
                }
            }
        }
    }

    fun exportProject(
        context: Context,
        project: StudioProject,
        clips: List<TimelineClip>,
        format: ExportFormat,
        destination: ExportDestination
    ) {
        if (destination == ExportDestination.DRIVE && _driveAccessToken.value.isNullOrBlank()) {
            connectGoogleDrive(context) {
                exportProject(context, project, clips, format, destination)
            }
            return
        }
        viewModelScope.launch {
            _exportState.value = ExportTaskState.Exporting(0.05f, "Preparando archivo...")
            try {
                val artifact = MediaExporter.exportProject(
                    context = context.applicationContext,
                    project = project,
                    clips = clips,
                    playheadMs = _playheadMs.value,
                    format = format,
                    saveToDownloads = destination == ExportDestination.LOCAL,
                    onProgress = { pct, status ->
                        val scaled = if (destination == ExportDestination.DRIVE) pct * 0.8f else pct
                        _exportState.value = ExportTaskState.Exporting(scaled, status)
                    }
                )
                var uploaded = false
                var driveLink: String? = null
                if (destination == ExportDestination.DRIVE) {
                    val token = _driveAccessToken.value
                        ?: throw DriveUnauthorizedException()
                    _exportState.value = ExportTaskState.Exporting(0.88f, "Subiendo ${artifact.fileName} a Google Drive...")
                    val uploadRes = GoogleDriveManager.uploadFileToDrive(
                        accessToken = token,
                        localFile = artifact.file,
                        fileName = artifact.fileName,
                        mimeType = format.mimeType
                    )
                    uploaded = true
                    driveLink = uploadRes.webViewLink
                }
                repository.recordExport(
                    projectTitle = project.title,
                    format = format,
                    destination = destination,
                    fileName = artifact.fileName,
                    fileSizeBytes = artifact.sizeBytes
                )
                _exportState.value = ExportTaskState.Done(
                    artifact = artifact,
                    format = format,
                    destination = destination,
                    uploadedToDrive = uploaded,
                    driveLink = driveLink
                )
            } catch (e: DriveUnauthorizedException) {
                _driveAccessToken.value = null
                _driveUiState.value = DriveUiState.Disconnected(e.message)
                _exportState.value = ExportTaskState.Error(e.message ?: "Permiso de Google Drive requerido.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Export failed", e)
                _exportState.value = ExportTaskState.Error(e.localizedMessage ?: "No se pudo completar la subida/descarga.")
            }
        }
    }

    fun resetAiTaskState() {
        _aiTaskState.value = AiTaskState.Idle
    }

    fun resetExportState() {
        _exportState.value = ExportTaskState.Idle
    }

    fun clearMessage() {
        _editorMessage.value = null
    }

    override fun onCleared() {
        super.onCleared()
        playbackJob?.cancel()
    }

    companion object {
        private const val TAG = "StudioEditorVM"

        fun provideFactory(
            db: FirebaseFirestore,
            currentUserId: String,
            projectId: String
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                StudioEditorViewModel(
                    repository = StudioRepository(db),
                    aiRepository = GeminiStudioRepository(),
                    currentUserId = currentUserId,
                    projectId = projectId
                )
            }
        }
    }
}
