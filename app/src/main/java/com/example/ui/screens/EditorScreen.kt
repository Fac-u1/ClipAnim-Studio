package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.AiDirectorModalSheet
import com.example.ui.components.ClipchampTimeline
import com.example.ui.components.ExportModalSheet
import com.example.ui.components.StudioToolDock
import com.example.ui.components.StudioViewportCanvas
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioSlate
import com.example.ui.theme.StudioViolet
import com.example.viewmodel.StudioEditorViewModel
import com.example.viewmodel.UiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    viewModel: StudioEditorViewModel,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val projectState by viewModel.projectState.collectAsStateWithLifecycle()
    val clipsState by viewModel.clipsState.collectAsStateWithLifecycle()
    val selectedClipId by viewModel.selectedClipId.collectAsStateWithLifecycle()
    val activeTab by viewModel.activeToolTab.collectAsStateWithLifecycle()
    val playheadMs by viewModel.playheadMs.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val show3DGrid by viewModel.show3DGrid.collectAsStateWithLifecycle()
    val orbitYawDeg by viewModel.orbitYawDeg.collectAsStateWithLifecycle()
    val orbitPitchDeg by viewModel.orbitPitchDeg.collectAsStateWithLifecycle()
    val timelineZoom by viewModel.timelineZoom.collectAsStateWithLifecycle()
    val editorMessage by viewModel.editorMessage.collectAsStateWithLifecycle()
    val aiTaskState by viewModel.aiTaskState.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val isChatStreaming by viewModel.isChatStreaming.collectAsStateWithLifecycle()
    val driveUiState by viewModel.driveUiState.collectAsStateWithLifecycle()
    val isDriveConnected by viewModel.isDriveConnected.collectAsStateWithLifecycle()
    val pendingDriveConsent by viewModel.pendingDriveConsent.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var showDirectorSheet by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }

    val driveConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.handleDriveConsentResult(context, result.resultCode, result.data)
    }

    LaunchedEffect(pendingDriveConsent) {
        val req = pendingDriveConsent
        if (req != null) {
            viewModel.clearPendingDriveConsent()
            driveConsentLauncher.launch(req)
        }
    }

    LaunchedEffect(editorMessage) {
        if (editorMessage != null) {
            snackbarHostState.showSnackbar(editorMessage!!)
            viewModel.clearMessage()
        }
    }

    val project = (projectState as? UiState.Success)?.data
    val clips = (clipsState as? UiState.Success)?.data.orEmpty()
    val selectedClip = clips.firstOrNull { it.id == selectedClipId }

    Scaffold(
        containerColor = StudioObsidian,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = StudioSlate),
                navigationIcon = {
                    IconButton(
                        onClick = {
                            viewModel.pausePlayback()
                            onNavigateBack()
                        },
                        modifier = Modifier.testTag("editor_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver a proyectos")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = project?.title ?: "Cargando estudio...",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (project != null && project.seriesName.isNotBlank()) {
                            Text(
                                text = project.seriesName,
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioGold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    if (project != null) {
                        IconButton(
                            onClick = { viewModel.toggleAspectRatio(project) },
                            modifier = Modifier.testTag("toggle_aspect_ratio_button")
                        ) {
                            Icon(Icons.Filled.AspectRatio, contentDescription = "Cambiar 16:9 / 9:16", tint = StudioCyan)
                        }
                    }
                    IconButton(
                        onClick = { showDirectorSheet = true },
                        modifier = Modifier.testTag("open_ai_director_button")
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = "Abrir Director IA", tint = StudioGold)
                    }
                    Button(
                        onClick = {
                            viewModel.pausePlayback()
                            showExportSheet = true
                        },
                        enabled = project != null,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = StudioViolet),
                        modifier = Modifier.padding(end = 8.dp).testTag("open_export_button")
                    ) {
                        Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Subir / MP4", style = MaterialTheme.typography.labelLarge)
                    }
                }
            )
        }
    ) { padding ->
        if (project == null) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) {
                when (val ps = projectState) {
                    is UiState.Error -> Surface(
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(ps.message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
                    }
                    else -> CircularProgressIndicator(color = StudioViolet)
                }
            }
            return@Scaffold
        }

        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().padding(padding)
        ) {
            val isWideScreen = maxWidth >= 720.dp

            if (isWideScreen) {
                // Tablet / Expanded Canonical Split Workstation
                Row(modifier = Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.weight(1.25f).fillMaxHeight()) {
                        StudioViewportCanvas(
                            project = project,
                            clips = clips,
                            playheadMs = playheadMs,
                            isPlaying = isPlaying,
                            show3DGrid = show3DGrid,
                            orbitYawDeg = orbitYawDeg,
                            orbitPitchDeg = orbitPitchDeg,
                            onTogglePlay = { viewModel.togglePlayPause(project.durationMs) },
                            onSeek = { viewModel.seekTo(it, project.durationMs) },
                            onToggleGrid = { viewModel.toggle3DGrid() },
                            onOrbitDrag = { dy, dp -> viewModel.adjustOrbit(dy, dp) },
                            onResetOrbit = { viewModel.resetOrbit() }
                        )
                        ClipchampTimeline(
                            clips = clips,
                            selectedClipId = selectedClipId,
                            playheadMs = playheadMs,
                            totalDurationMs = project.durationMs,
                            zoom = timelineZoom,
                            onSelectClip = { viewModel.selectClip(it) },
                            onSeek = { viewModel.seekTo(it, project.durationMs) },
                            onSplitSelected = { selectedClip?.let { viewModel.splitSelectedClip(it, clips, project) } },
                            onDuplicateSelected = { selectedClip?.let { viewModel.duplicateSelectedClip(it, clips, project) } },
                            onDeleteSelected = { selectedClip?.let { viewModel.deleteSelectedClip(it.id, clips, project) } },
                            onZoomChange = { viewModel.setTimelineZoom(it) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    StudioToolDock(
                        activeTab = activeTab,
                        project = project,
                        clips = clips,
                        selectedClip = selectedClip,
                        aiTaskState = aiTaskState,
                        driveUiState = driveUiState,
                        onSelectTab = { viewModel.selectToolTab(it) },
                        onAdd3DObject = { viewModel.add3DObjectClip(it, clips, project) },
                        onAddMediaClip = { title, uri, hex -> viewModel.addMediaClip(title, uri, hex, clips, project, context) },
                        onAddTextClip = { txt, hex -> viewModel.addTextClip(txt, hex, clips, project) },
                        onAddAudioClip = { title, uri -> viewModel.addAudioClip(title, uri, clips, project, context) },
                        onUpdateClip = { viewModel.updateClip(it, clips, project) },
                        onGenerateAiFromText = { p, r, art -> viewModel.generateAiSceneFromText(context, p, r, art, clips, project) },
                        onAnimatePhoto = { uri, m, r -> viewModel.animatePhotoToTimeline(context, uri, m, r, clips, project) },
                        onResetAiState = { viewModel.resetAiTaskState() },
                        onConnectDrive = { viewModel.connectGoogleDrive(context) },
                        onRefreshDrive = { q -> viewModel.refreshDriveFiles(q) },
                        onImportDriveFile = { item -> viewModel.importDriveFileToTimeline(context, item, clips, project) },
                        modifier = Modifier.weight(0.95f).fillMaxHeight()
                    )
                }
            } else {
                // Compact Handheld Studio Stack: Viewport -> Timeline -> Tool Dock
                Column(modifier = Modifier.fillMaxSize()) {
                    StudioViewportCanvas(
                        project = project,
                        clips = clips,
                        playheadMs = playheadMs,
                        isPlaying = isPlaying,
                        show3DGrid = show3DGrid,
                        orbitYawDeg = orbitYawDeg,
                        orbitPitchDeg = orbitPitchDeg,
                        onTogglePlay = { viewModel.togglePlayPause(project.durationMs) },
                        onSeek = { viewModel.seekTo(it, project.durationMs) },
                        onToggleGrid = { viewModel.toggle3DGrid() },
                        onOrbitDrag = { dy, dp -> viewModel.adjustOrbit(dy, dp) },
                        onResetOrbit = { viewModel.resetOrbit() }
                    )
                    ClipchampTimeline(
                        clips = clips,
                        selectedClipId = selectedClipId,
                        playheadMs = playheadMs,
                        totalDurationMs = project.durationMs,
                        zoom = timelineZoom,
                        onSelectClip = { viewModel.selectClip(it) },
                        onSeek = { viewModel.seekTo(it, project.durationMs) },
                        onSplitSelected = { selectedClip?.let { viewModel.splitSelectedClip(it, clips, project) } },
                        onDuplicateSelected = { selectedClip?.let { viewModel.duplicateSelectedClip(it, clips, project) } },
                        onDeleteSelected = { selectedClip?.let { viewModel.deleteSelectedClip(it.id, clips, project) } },
                        onZoomChange = { viewModel.setTimelineZoom(it) }
                    )
                    StudioToolDock(
                        activeTab = activeTab,
                        project = project,
                        clips = clips,
                        selectedClip = selectedClip,
                        aiTaskState = aiTaskState,
                        driveUiState = driveUiState,
                        onSelectTab = { viewModel.selectToolTab(it) },
                        onAdd3DObject = { viewModel.add3DObjectClip(it, clips, project) },
                        onAddMediaClip = { title, uri, hex -> viewModel.addMediaClip(title, uri, hex, clips, project, context) },
                        onAddTextClip = { txt, hex -> viewModel.addTextClip(txt, hex, clips, project) },
                        onAddAudioClip = { title, uri -> viewModel.addAudioClip(title, uri, clips, project, context) },
                        onUpdateClip = { viewModel.updateClip(it, clips, project) },
                        onGenerateAiFromText = { p, r, art -> viewModel.generateAiSceneFromText(context, p, r, art, clips, project) },
                        onAnimatePhoto = { uri, m, r -> viewModel.animatePhotoToTimeline(context, uri, m, r, clips, project) },
                        onResetAiState = { viewModel.resetAiTaskState() },
                        onConnectDrive = { viewModel.connectGoogleDrive(context) },
                        onRefreshDrive = { q -> viewModel.refreshDriveFiles(q) },
                        onImportDriveFile = { item -> viewModel.importDriveFileToTimeline(context, item, clips, project) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    if (showDirectorSheet) {
        AiDirectorModalSheet(
            messages = chatMessages,
            isStreaming = isChatStreaming,
            onSendMessage = { viewModel.sendChatMessage(it) },
            onDismiss = { showDirectorSheet = false }
        )
    }

    if (showExportSheet && project != null) {
        ExportModalSheet(
            exportState = exportState,
            isDriveConnected = isDriveConnected,
            onExport = { fmt, dest -> viewModel.exportProject(context, project, clips, fmt, dest) },
            onReset = { viewModel.resetExportState() },
            onDismiss = { showExportSheet = false }
        )
    }
}
