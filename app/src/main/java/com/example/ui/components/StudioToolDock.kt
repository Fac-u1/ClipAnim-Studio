package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MovieFilter
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.engine.CompositionRenderer
import com.example.model.FilterType
import com.example.model.Shape3DType
import com.example.model.StudioProject
import com.example.model.TimelineClip
import com.example.model.TrackType
import com.example.model.TransitionType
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
import com.example.viewmodel.AiTaskState
import com.example.viewmodel.StudioToolTab
import java.util.Locale

@Composable
fun StudioToolDock(
    activeTab: StudioToolTab,
    project: StudioProject,
    clips: List<TimelineClip>,
    selectedClip: TimelineClip?,
    aiTaskState: AiTaskState,
    onSelectTab: (StudioToolTab) -> Unit,
    onAdd3DObject: (Shape3DType) -> Unit,
    onAddMediaClip: (String, String?, String) -> Unit,
    onAddTextClip: (String, String) -> Unit,
    onAddAudioClip: (String, String?) -> Unit,
    onUpdateClip: (TimelineClip) -> Unit,
    onGenerateAiFromText: (String, String, Boolean) -> Unit,
    onAnimatePhoto: (String, String, String) -> Unit,
    onResetAiState: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(StudioObsidian)
    ) {
        // Horizontal Tab Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(StudioSlate)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioToolTab.entries.forEach { tab ->
                val isSelected = tab == activeTab
                val icon = when (tab) {
                    StudioToolTab.MEDIA -> Icons.Filled.PhotoLibrary
                    StudioToolTab.AI_MAGIC -> Icons.Filled.AutoAwesome
                    StudioToolTab.OBJECTS_3D -> Icons.Filled.ViewInAr
                    StudioToolTab.TEXT -> Icons.Filled.TextFields
                    StudioToolTab.EFFECTS -> Icons.Filled.MovieFilter
                    StudioToolTab.AUDIO -> Icons.Filled.MusicNote
                }
                Surface(
                    color = if (isSelected) StudioViolet else StudioCard,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .border(
                            1.dp,
                            if (isSelected) StudioCyan else StudioBorder,
                            RoundedCornerShape(12.dp)
                        )
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectTab(tab) }
                        .testTag("tool_tab_${tab.name}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = tab.label,
                            tint = if (isSelected) Color.White else StudioCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Active Tab Panel Content
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (activeTab) {
                StudioToolTab.MEDIA -> MediaTabPanel(onAddMediaClip = onAddMediaClip)
                StudioToolTab.AI_MAGIC -> AiMagicTabPanel(
                    defaultRatio = project.aspectRatio,
                    aiTaskState = aiTaskState,
                    onGenerateFromText = onGenerateAiFromText,
                    onAnimatePhoto = onAnimatePhoto,
                    onResetAiState = onResetAiState
                )
                StudioToolTab.OBJECTS_3D -> Objects3DTabPanel(
                    selectedClip = selectedClip,
                    onAdd3DObject = onAdd3DObject,
                    onUpdateClip = onUpdateClip
                )
                StudioToolTab.TEXT -> TextTabPanel(
                    selectedClip = selectedClip,
                    onAddTextClip = onAddTextClip,
                    onUpdateClip = onUpdateClip
                )
                StudioToolTab.EFFECTS -> EffectsTabPanel(
                    selectedClip = selectedClip,
                    onUpdateClip = onUpdateClip
                )
                StudioToolTab.AUDIO -> AudioTabPanel(
                    selectedClip = selectedClip,
                    onAddAudioClip = onAddAudioClip,
                    onUpdateClip = onUpdateClip
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun MediaTabPanel(
    onAddMediaClip: (String, String?, String) -> Unit
) {
    val context = LocalContext.current
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            onAddMediaClip("Foto / Video Local", uri.toString(), "#00D2D3")
        }
    }

    // SAF OpenDocument natively provides access to Google Drive & Local Device Storage
    val driveAndLocalPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            onAddMediaClip("Archivo Drive / Local", uri.toString(), "#6C5CE7")
        }
    }

    Text("Importar Medios (Clipchamp)", style = MaterialTheme.typography.titleMedium)
    Text(
        text = "Agregá fotos de tu galería o importá archivos directamente desde Google Drive y memoria local.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        Button(
            onClick = {
                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            colors = ButtonDefaults.buttonColors(containerColor = StudioViolet),
            modifier = Modifier.weight(1f).testTag("pick_photo_button")
        ) {
            Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Galería")
        }

        OutlinedButton(
            onClick = {
                driveAndLocalPicker.launch(arrayOf("image/*", "video/*"))
            },
            modifier = Modifier.weight(1f).testTag("pick_drive_media_button")
        ) {
            Icon(Icons.Filled.CloudUpload, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Drive / Local")
        }
    }

    Text("Fondos Animados Rápidos", style = MaterialTheme.typography.labelLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            "Nebula Violeta" to "#6C5CE7",
            "Aura Cyan" to "#00D2D3",
            "Atardecer Gold" to "#FECA57",
            "Neon Rosa" to "#FF79C6"
        ).forEach { (name, hex) ->
            FilterChip(
                selected = false,
                onClick = { onAddMediaClip(name, null, hex) },
                label = { Text(name) }
            )
        }
    }
}

@Composable
private fun AiMagicTabPanel(
    defaultRatio: String,
    aiTaskState: AiTaskState,
    onGenerateFromText: (String, String, Boolean) -> Unit,
    onAnimatePhoto: (String, String, String) -> Unit,
    onResetAiState: () -> Unit
) {
    var modeTextToVideo by remember { mutableStateOf(true) }
    var textPrompt by remember { mutableStateOf("Un robot astronauta explorando una ciudad cyber bajo lluvia de estrellas") }
    var motionPrompt by remember { mutableStateOf("Acercamiento cinematográfico de cámara con destellos mágicos") }
    var ratio by remember(defaultRatio) { mutableStateOf(defaultRatio) }
    var includeArtwork by remember { mutableStateOf(true) }
    var selectedPhotoUri by remember { mutableStateOf<String?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) selectedPhotoUri = uri.toString()
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = modeTextToVideo,
            onClick = { modeTextToVideo = true; onResetAiState() },
            label = { Text("Texto → Animación") }
        )
        FilterChip(
            selected = !modeTextToVideo,
            onClick = { modeTextToVideo = false; onResetAiState() },
            label = { Text("Foto → Video IA") }
        )
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Formato:", style = MaterialTheme.typography.labelLarge)
        FilterChip(selected = ratio == "16:9", onClick = { ratio = "16:9" }, label = { Text("16:9") })
        FilterChip(selected = ratio == "9:16", onClick = { ratio = "9:16" }, label = { Text("9:16") })
    }

    if (modeTextToVideo) {
        OutlinedTextField(
            value = textPrompt,
            onValueChange = { textPrompt = it },
            label = { Text("Describí la escena o animación para la línea de tiempo") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth().testTag("ai_text_prompt_input")
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Generar arte de fondo con IA", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Crea un fondo 16:9 o 9:16 + objetos 3D animados automáticamente",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = includeArtwork, onCheckedChange = { includeArtwork = it })
        }
        Button(
            onClick = { onGenerateFromText(textPrompt, ratio, includeArtwork) },
            enabled = aiTaskState !is AiTaskState.Running && textPrompt.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = StudioViolet),
            modifier = Modifier.fillMaxWidth().testTag("generate_ai_scene_button")
        ) {
            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Generar y Agregar a Línea de Tiempo")
        }
    } else {
        OutlinedButton(
            onClick = {
                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            modifier = Modifier.fillMaxWidth().testTag("pick_photo_for_video_button")
        ) {
            Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, tint = StudioCyan)
            Spacer(modifier = Modifier.width(8.dp))
            Text(if (selectedPhotoUri == null) "Seleccionar Foto para Animar" else "Foto lista ✓ (Cambiar)")
        }
        OutlinedTextField(
            value = motionPrompt,
            onValueChange = { motionPrompt = it },
            label = { Text("Estilo de movimiento y cámara") },
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { selectedPhotoUri?.let { onAnimatePhoto(it, motionPrompt, ratio) } },
            enabled = selectedPhotoUri != null && aiTaskState !is AiTaskState.Running,
            colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = StudioObsidian),
            modifier = Modifier.fillMaxWidth().testTag("animate_photo_button")
        ) {
            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Animar Foto y Agregar a Línea de Tiempo")
        }
    }

    when (aiTaskState) {
        is AiTaskState.Running -> {
            Surface(color = StudioCard, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), color = StudioCyan, strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(aiTaskState.status, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        is AiTaskState.Success -> {
            Surface(
                color = StudioEmerald.copy(alpha = 0.14f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("¡Escena agregada: ${aiTaskState.bundle.sceneTitle}!", color = StudioEmerald, style = MaterialTheme.typography.titleMedium)
                    if (aiTaskState.bundle.directorNotes.isNotBlank()) {
                        Text(aiTaskState.bundle.directorNotes, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        is AiTaskState.Error -> {
            Surface(
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = aiTaskState.message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
        AiTaskState.Idle -> Unit
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Objects3DTabPanel(
    selectedClip: TimelineClip?,
    onAdd3DObject: (Shape3DType) -> Unit,
    onUpdateClip: (TimelineClip) -> Unit
) {
    var editingEndKeyframe by remember { mutableStateOf(false) }

    Text("Crear Modelo 3D (Blender-Lite)", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            Shape3DType.CHARACTER,
            Shape3DType.CUBE,
            Shape3DType.SPHERE,
            Shape3DType.TORUS,
            Shape3DType.CYLINDER,
            Shape3DType.CONE
        ).forEach { shape ->
            FilterChip(
                selected = false,
                onClick = { onAdd3DObject(shape) },
                leadingIcon = { Icon(Icons.Filled.ViewInAr, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("+ ${shape.label}") },
                modifier = Modifier.testTag("add_3d_${shape.name}")
            )
        }
    }

    if (selectedClip != null && selectedClip.trackTypeEnum() == TrackType.SCENE_3D) {
        Surface(
            color = StudioCard,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Inspector 3D: ${selectedClip.title}", style = MaterialTheme.typography.titleMedium, color = StudioCyan)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = !editingEndKeyframe,
                            onClick = { editingEndKeyframe = false },
                            label = { Text("◆ Inicio") }
                        )
                        FilterChip(
                            selected = editingEndKeyframe,
                            onClick = { editingEndKeyframe = true },
                            label = { Text("◆ Final") }
                        )
                    }
                }

                val currentT = if (editingEndKeyframe) selectedClip.parsedEndTransform() else selectedClip.parsedStartTransform()
                fun commitTransform(newT: com.example.model.Transform3D) {
                    val updated = if (editingEndKeyframe) {
                        selectedClip.copy(endTransform = newT.toFirestoreMap())
                    } else {
                        selectedClip.copy(startTransform = newT.toFirestoreMap())
                    }
                    onUpdateClip(updated)
                }

                TransformSlider("Posición X", currentT.x.toFloat(), -2.5f..2.5f) {
                    commitTransform(currentT.copy(x = it.toDouble()))
                }
                TransformSlider("Posición Y", currentT.y.toFloat(), -2.0f..2.0f) {
                    commitTransform(currentT.copy(y = it.toDouble()))
                }
                TransformSlider("Rotación Y", currentT.rotY.toFloat(), -360f..360f) {
                    commitTransform(currentT.copy(rotY = it.toDouble()))
                }
                TransformSlider("Rotación X", currentT.rotX.toFloat(), -180f..180f) {
                    commitTransform(currentT.copy(rotX = it.toDouble()))
                }
                TransformSlider("Escala", currentT.scale.toFloat(), 0.25f..2.5f) {
                    commitTransform(currentT.copy(scale = it.toDouble()))
                }

                Text("Color del Material 3D", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("#6C5CE7", "#00D2D3", "#FECA57", "#FF6B6B", "#1DD1A1", "#FF79C6").forEach { hex ->
                        val c = Color(CompositionRenderer.parseHexColor(hex, StudioViolet.hashCode()))
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .padding(6.dp)
                                .clip(CircleShape)
                                .background(c)
                                .border(
                                    width = if (selectedClip.colorHex.equals(hex, true)) 2.5.dp else 1.dp,
                                    color = if (selectedClip.colorHex.equals(hex, true)) Color.White else StudioBorder,
                                    shape = CircleShape
                                )
                                .clickable { onUpdateClip(selectedClip.copy(colorHex = hex)) }
                        )
                    }
                }
            }
        }
    } else {
        Text(
            text = "Tocá un clip 3D en la línea de tiempo para animar sus fotogramas clave (◆ Inicio / ◆ Final).",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun TransformSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChangeFinished: (Float) -> Unit
) {
    var localVal by remember(value) { mutableStateOf(value) }
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(String.format(Locale.US, "%.2f", localVal), style = MaterialTheme.typography.labelMedium, color = StudioGold)
        }
        Slider(
            value = localVal.coerceIn(range.start, range.endInclusive),
            onValueChange = { localVal = it },
            onValueChangeFinished = { onValueChangeFinished(localVal) },
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = StudioCyan, activeTrackColor = StudioViolet)
        )
    }
}

@Composable
private fun TextTabPanel(
    selectedClip: TimelineClip?,
    onAddTextClip: (String, String) -> Unit,
    onUpdateClip: (TimelineClip) -> Unit
) {
    var newText by remember { mutableStateOf("EPISODIO 1: NUEVO MUNDO") }
    var textColor by remember { mutableStateOf("#FECA57") }

    Text("Títulos y Subtítulos Animados", style = MaterialTheme.typography.titleMedium)
    OutlinedTextField(
        value = newText,
        onValueChange = { newText = it },
        label = { Text("Texto para agregar a la escena") },
        modifier = Modifier.fillMaxWidth()
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("#FECA57" to "Dorado", "#00D2D3" to "Cyan", "#FFFFFF" to "Blanco", "#FF79C6" to "Neon").forEach { (hex, label) ->
            FilterChip(selected = textColor == hex, onClick = { textColor = hex }, label = { Text(label) })
        }
    }
    Button(
        onClick = { onAddTextClip(newText, textColor) },
        colors = ButtonDefaults.buttonColors(containerColor = StudioGold, contentColor = StudioObsidian),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Filled.TextFields, contentDescription = null)
        Spacer(modifier = Modifier.width(8.dp))
        Text("Agregar Título a Línea de Tiempo")
    }

    if (selectedClip != null && selectedClip.trackTypeEnum() == TrackType.TEXT) {
        var editedText by remember(selectedClip.id, selectedClip.textOverlay) { mutableStateOf(selectedClip.textOverlay) }
        OutlinedTextField(
            value = editedText,
            onValueChange = { editedText = it },
            label = { Text("Editar texto seleccionado") },
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { onUpdateClip(selectedClip.copy(textOverlay = editedText.take(300), title = editedText.take(28).ifBlank { "Texto" })) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Aplicar Cambio")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EffectsTabPanel(
    selectedClip: TimelineClip?,
    onUpdateClip: (TimelineClip) -> Unit
) {
    if (selectedClip == null) {
        Text(
            text = "Seleccioná cualquier clip en la línea de tiempo para configurar transiciones, filtros de color y velocidad.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }

    Text("Transición de Entrada (${selectedClip.title})", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TransitionType.entries.forEach { t ->
            FilterChip(
                selected = selectedClip.transitionEnum() == t,
                onClick = { onUpdateClip(selectedClip.copy(transitionType = t.name)) },
                label = { Text(t.label) }
            )
        }
    }

    Text("Filtro Visual / Estilo", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterType.entries.forEach { f ->
            FilterChip(
                selected = selectedClip.filterEnum() == f,
                onClick = { onUpdateClip(selectedClip.copy(filterType = f.name)) },
                label = { Text(f.label) }
            )
        }
    }

    TransformSlider(
        label = "Velocidad de reproducción (${String.format(Locale.US, "%.2fx", selectedClip.speed)})",
        value = selectedClip.speed.toFloat(),
        range = 0.25f..3.0f
    ) { newSpeed ->
        onUpdateClip(selectedClip.copy(speed = newSpeed.toDouble()))
    }
}

@Composable
private fun AudioTabPanel(
    selectedClip: TimelineClip?,
    onAddAudioClip: (String, String?) -> Unit,
    onUpdateClip: (TimelineClip) -> Unit
) {
    val context = LocalContext.current
    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {}
            onAddAudioClip("Audio Drive / Local", uri.toString())
        }
    }

    Text("Música y Efectos de Sonido", style = MaterialTheme.typography.titleMedium)
    OutlinedButton(
        onClick = { audioPicker.launch(arrayOf("audio/*")) },
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Filled.CloudUpload, contentDescription = null, tint = StudioEmerald)
        Spacer(modifier = Modifier.width(8.dp))
        Text("Importar MP3 / WAV desde Local o Google Drive")
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
        listOf("Synth Épico", "Lo-Fi Anime", "Cyber Beat", "Suspenso 3D").forEach { trackName ->
            FilterChip(
                selected = false,
                onClick = { onAddAudioClip(trackName, null) },
                leadingIcon = { Icon(Icons.Filled.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("+ $trackName") }
            )
        }
    }

    if (selectedClip != null && selectedClip.trackTypeEnum() == TrackType.AUDIO) {
        TransformSlider(
            label = "Volumen del Audio",
            value = selectedClip.volume.toFloat(),
            range = 0f..1f
        ) { newVol ->
            onUpdateClip(selectedClip.copy(volume = newVol.toDouble()))
        }
    }
}
