package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.firebase.signOutUser
import com.example.model.ExportRecord
import com.example.model.StudioProject
import com.example.model.UserProfile
import com.example.ui.components.StudioCredentialsBanner
import com.example.ui.components.StudioCredentialsDialog
import com.example.ui.components.StudioLockGate
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioElevated
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioMagenta
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioSlate
import com.example.ui.theme.StudioViolet
import com.example.viewmodel.ProjectsViewModel
import com.example.viewmodel.UiState
import com.google.firebase.auth.FirebaseUser

private data class StudioTemplate(
    val id: String,
    val title: String,
    val subtitle: String,
    val aspectRatio: String,
    val icon: ImageVector,
    val accent: Color
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectsScreen(
    user: FirebaseUser,
    viewModel: ProjectsViewModel,
    onOpenProject: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val userProfileState by viewModel.userProfileState.collectAsStateWithLifecycle()
    val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
    val exportsState by viewModel.exportsState.collectAsStateWithLifecycle()
    val actionError by viewModel.actionError.collectAsStateWithLifecycle()
    val isCreating by viewModel.isCreating.collectAsStateWithLifecycle()
    val isSessionUnlocked by viewModel.isSessionUnlocked.collectAsStateWithLifecycle()
    val credentialError by viewModel.credentialError.collectAsStateWithLifecycle()
    val isSavingCredentials by viewModel.isSavingCredentials.collectAsStateWithLifecycle()

    val currentProfile: UserProfile? = (userProfileState as? UiState.Success)?.data
    val requiresUnlock = currentProfile?.studioPasswordHash != null && !isSessionUnlocked

    val snackbarHostState = remember { SnackbarHostState() }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showCredentialsDialog by remember { mutableStateOf(false) }
    var initialTemplateId by remember { mutableStateOf("serie_3d") }
    var initialRatio by remember { mutableStateOf("16:9") }

    LaunchedEffect(user.uid) {
        viewModel.syncProfile(user)
    }

    LaunchedEffect(actionError) {
        if (actionError != null) {
            snackbarHostState.showSnackbar(actionError!!)
            viewModel.clearError()
        }
    }

    val templates = remember {
        listOf(
            StudioTemplate("serie_3d", "Serie Animada 3D", "Personaje + Portal + Audio", "16:9", Icons.Filled.Animation, StudioViolet),
            StudioTemplate("short_viral", "Short / Reel 9:16", "Cubo Neon + Título viral", "9:16", Icons.Filled.Smartphone, StudioMagenta),
            StudioTemplate("blank_3d", "Escena Blender-Lite", "Esfera 3D lista para animar", "16:9", Icons.Filled.ViewInAr, StudioCyan)
        )
    }

    Scaffold(
        containerColor = StudioObsidian,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = StudioSlate),
                title = {
                    Column {
                        Text(
                            text = "ClipAnim Studio",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Hola, ${currentProfile?.studioUsername ?: user.displayName ?: "Creador"}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (!requiresUnlock) {
                        if (currentProfile?.studioPasswordHash != null) {
                            IconButton(
                                onClick = { viewModel.lockStudio() },
                                modifier = Modifier.testTag("lock_studio_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = "Bloquear estudio",
                                    tint = StudioCyan
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                viewModel.clearCredentialError()
                                showCredentialsDialog = true
                            },
                            modifier = Modifier.testTag("studio_credentials_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Key,
                                contentDescription = "Nombre y Contraseña del Estudio",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(
                        onClick = { signOutUser(credentialManager, scope) },
                        modifier = Modifier.testTag("sign_out_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = "Cerrar sesión",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            if (!requiresUnlock) {
                FloatingActionButton(
                    onClick = {
                        initialTemplateId = "serie_3d"
                        initialRatio = "16:9"
                        showCreateDialog = true
                    },
                    containerColor = StudioViolet,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("new_project_fab")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Nuevo Proyecto")
                }
            }
        }
    ) { padding ->
        val lockedProfile = currentProfile?.takeIf { requiresUnlock }
        if (lockedProfile != null) {
            StudioLockGate(
                profile = lockedProfile,
                errorMessage = credentialError,
                onUnlock = { uname, pwd -> viewModel.unlockWithCredentials(lockedProfile, uname, pwd) },
                onSignOut = { signOutUser(credentialManager, scope) },
                modifier = Modifier.padding(padding)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                if (currentProfile?.studioPasswordHash == null) {
                    item {
                        StudioCredentialsBanner(
                            onOpenSetup = {
                                viewModel.clearCredentialError()
                                showCredentialsDialog = true
                            }
                        )
                    }
                }
                item {
                    Text(
                        text = "Plantillas Rápidas de Serie & Video",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(templates, key = { it.id }) { tpl ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = StudioCard),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .width(210.dp)
                                .border(1.dp, tpl.accent.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    initialTemplateId = tpl.id
                                    initialRatio = tpl.aspectRatio
                                    showCreateDialog = true
                                }
                                .testTag("template_${tpl.id}")
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(tpl.accent.copy(alpha = 0.18f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(tpl.icon, contentDescription = null, tint = tpl.accent)
                                    }
                                    Surface(
                                        color = StudioElevated,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = tpl.aspectRatio,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = tpl.accent,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = tpl.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = tpl.subtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "Mis Series y Proyectos",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            when (val state = projectsState) {
                is UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = StudioViolet)
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = state.message,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }
                is UiState.Success -> {
                    if (state.data.isEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = StudioCard),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp).fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.MovieCreation,
                                        contentDescription = null,
                                        tint = StudioCyan,
                                        modifier = Modifier.size(44.dp)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "Todavía no tenés proyectos",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Elegí una plantilla arriba o tocá + para empezar tu serie 3D o video.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        items(state.data, key = { it.id }) { project ->
                            ProjectCard(
                                project = project,
                                onOpen = { onOpenProject(project.id) },
                                onDelete = { viewModel.deleteProject(project.id) }
                            )
                        }
                    }
                }
            }

            if (exportsState is UiState.Success && (exportsState as UiState.Success<List<ExportRecord>>).data.isNotEmpty()) {
                val exports = (exportsState as UiState.Success<List<ExportRecord>>).data
                item {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Exportaciones Recientes",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                items(exports.take(5), key = { it.id }) { exp ->
                    Surface(
                        color = StudioSlate,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, StudioBorder, RoundedCornerShape(12.dp))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DownloadDone,
                                contentDescription = null,
                                tint = StudioEmerald
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = exp.fileName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${exp.projectTitle} • ${exp.format} • ${exp.destination}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
        }
    }

    if (showCredentialsDialog) {
        StudioCredentialsDialog(
            initialUsername = currentProfile?.studioUsername ?: user.displayName ?: "",
            isSaving = isSavingCredentials,
            errorMessage = credentialError,
            onDismiss = {
                viewModel.clearCredentialError()
                showCredentialsDialog = false
            },
            onSave = { uname, pwd ->
                viewModel.saveStudioCredentials(uname, pwd) {
                    showCredentialsDialog = false
                }
            }
        )
    }

    if (showCreateDialog) {
        CreateProjectDialog(
            initialTemplateId = initialTemplateId,
            initialAspectRatio = initialRatio,
            isCreating = isCreating,
            onDismiss = { showCreateDialog = false },
            onConfirm = { title, series, ratio, fps, tpl ->
                viewModel.createProject(title, series, ratio, fps, tpl) { newId ->
                    showCreateDialog = false
                    onOpenProject(newId)
                }
            }
        )
    }
}

@Composable
private fun ProjectCard(
    project: StudioProject,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = StudioCard),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, StudioBorder, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen)
            .testTag("project_card_${project.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(StudioCard, StudioElevated.copy(alpha = 0.6f))
                    )
                )
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(StudioViolet.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.ViewInAr,
                    contentDescription = null,
                    tint = StudioCyan,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = project.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (project.seriesName.isNotBlank()) {
                    Text(
                        text = project.seriesName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudioGold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetaTag(project.aspectRatio)
                    MetaTag("${project.fps} FPS")
                    MetaTag("${project.clipCount} clips")
                    MetaTag("${project.sceneObjectCount} 3D")
                }
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_project_${project.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = "Eliminar proyecto",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun MetaTag(text: String) {
    Surface(
        color = StudioObsidian.copy(alpha = 0.6f),
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun CreateProjectDialog(
    initialTemplateId: String,
    initialAspectRatio: String,
    isCreating: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, String, String, Long, String) -> Unit
) {
    var title by remember { mutableStateOf("Mi Serie Animada") }
    var seriesName by remember { mutableStateOf("Temporada 1 - Episodio 1") }
    var aspectRatio by remember { mutableStateOf(initialAspectRatio) }
    var fps by remember { mutableLongStateOf(30L) }
    var templateId by remember { mutableStateOf(initialTemplateId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioSlate,
        title = { Text("Nuevo Proyecto de Estudio", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título del proyecto") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("project_title_input")
                )
                OutlinedTextField(
                    value = seriesName,
                    onValueChange = { seriesName = it },
                    label = { Text("Serie / Episodio (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Relación de aspecto", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = aspectRatio == "16:9",
                        onClick = { aspectRatio = "16:9" },
                        leadingIcon = { Icon(Icons.Filled.AspectRatio, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("16:9 Horizontal") }
                    )
                    FilterChip(
                        selected = aspectRatio == "9:16",
                        onClick = { aspectRatio = "9:16" },
                        leadingIcon = { Icon(Icons.Filled.Smartphone, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("9:16 Vertical") }
                    )
                }
                Text("Velocidad (FPS)", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(24L, 30L, 60L).forEach { f ->
                        FilterChip(
                            selected = fps == f,
                            onClick = { fps = f },
                            label = { Text("$f FPS") }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(title, seriesName, aspectRatio, fps, templateId) },
                enabled = !isCreating && title.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = StudioViolet),
                modifier = Modifier.testTag("confirm_create_project")
            ) {
                Text(if (isCreating) "Creando..." else "Abrir Estudio")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
