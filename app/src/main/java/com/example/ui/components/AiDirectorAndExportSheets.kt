package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Gif
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.ExportDestination
import com.example.model.ExportFormat
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioSlate
import com.example.ui.theme.StudioViolet
import com.example.viewmodel.ChatMessage
import com.example.viewmodel.ExportTaskState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiDirectorModalSheet(
    messages: List<ChatMessage>,
    isStreaming: Boolean,
    onSendMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioSlate
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = StudioGold)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Asistente IA • Ayuda Fácil", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "Dame una idea divertida de 3 escenas",
                    "¿Cómo muevo un personaje paso a paso?",
                    "Sugerí música y títulos copados"
                ).forEach { quick ->
                    FilterChip(
                        selected = false,
                        onClick = { if (!isStreaming) onSendMessage(quick) },
                        label = { Text(quick, maxLines = 1) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp, max = 380.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(StudioObsidian)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
                    ) {
                        Surface(
                            color = if (msg.isUser) StudioViolet else StudioCard,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(0.86f)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = if (msg.text.isBlank() && msg.isStreaming) "Pensando..." else msg.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text("Escribí tu pregunta acá...") },
                    modifier = Modifier.weight(1f).testTag("director_chat_input"),
                    maxLines = 3
                )
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        val toSend = inputText
                        inputText = ""
                        onSendMessage(toSend)
                    },
                    enabled = !isStreaming && inputText.isNotBlank(),
                    modifier = Modifier.testTag("director_chat_send")
                ) {
                    if (isStreaming) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Enviar", tint = StudioCyan)
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExportModalSheet(
    exportState: ExportTaskState,
    isDriveConnected: Boolean,
    onExport: (ExportFormat, ExportDestination) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedFormat by remember { mutableStateOf(ExportFormat.MP4_1080P) }
    var selectedDest by remember { mutableStateOf(ExportDestination.LOCAL) }
    var safMessage by remember { mutableStateOf<String?>(null) }

    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { targetUri ->
        val doneState = exportState as? ExportTaskState.Done ?: return@rememberLauncherForActivityResult
        if (targetUri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    try {
                        context.contentResolver.openOutputStream(targetUri)?.use { out ->
                            doneState.artifact.file.inputStream().use { input -> input.copyTo(out) }
                        }
                        true
                    } catch (_: Exception) {
                        false
                    }
                }
                safMessage = if (ok) {
                    "Archivo guardado en la carpeta elegida."
                } else {
                    "No se pudo guardar en esa ubicación."
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            onReset()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = StudioSlate
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Descargar o Subir Video", style = MaterialTheme.typography.titleLarge)
            Text(
                text = "Descargalo en MP4 (4K, 1080p, 720p), GIF, foto, modelo 3D o audio MP3/WAV, o subilo directo a tu Google Drive.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            val grouped = remember { ExportFormat.entries.groupBy { it.category } }
            grouped.forEach { (category, formats) ->
                Text(category, style = MaterialTheme.typography.labelLarge, color = StudioCyan)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    formats.forEach { fmt ->
                        val icon = when (fmt.category) {
                            "Video" -> Icons.Filled.VideoFile
                            "Modelos 3D" -> Icons.Filled.ViewInAr
                            "Solo Audio" -> Icons.Filled.AudioFile
                            else -> if (fmt == ExportFormat.GIF) Icons.Filled.Gif else Icons.Filled.Image
                        }
                        FilterChip(
                            selected = selectedFormat == fmt,
                            onClick = { selectedFormat = fmt; safMessage = null },
                            leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(fmt.label) },
                            modifier = Modifier.testTag("export_format_${fmt.name}")
                        )
                    }
                }
            }

            Text("¿Dónde lo querés guardar o subir?", style = MaterialTheme.typography.labelLarge, color = StudioGold)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                ExportDestination.entries.forEach { dest ->
                    val isSel = selectedDest == dest
                    val label = if (dest == ExportDestination.LOCAL) "Descargar en Celular" else "Subir a Google Drive"
                    Surface(
                        color = if (isSel) StudioViolet.copy(alpha = 0.28f) else StudioCard,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, if (isSel) StudioCyan else StudioBorder, RoundedCornerShape(12.dp))
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { selectedDest = dest }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = if (dest == ExportDestination.LOCAL) Icons.Filled.Download
                                else if (isDriveConnected) Icons.Filled.CloudDone else Icons.Filled.CloudUpload,
                                contentDescription = label,
                                tint = if (isSel) StudioCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(label, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            if (selectedDest == ExportDestination.DRIVE && !isDriveConnected) {
                Surface(
                    color = StudioCyan.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Al tocar el botón abajo te llevamos a la pantalla de Google Drive para darle permiso y subir tu video directo a tu unidad.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudioCyan,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            when (exportState) {
                is ExportTaskState.Idle -> {
                    Button(
                        onClick = { onExport(selectedFormat, selectedDest) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selectedDest == ExportDestination.DRIVE) StudioCyan else StudioViolet,
                            contentColor = if (selectedDest == ExportDestination.DRIVE) StudioObsidian else MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("start_export_button")
                    ) {
                        Icon(
                            imageVector = if (selectedDest == ExportDestination.DRIVE) Icons.Filled.CloudUpload else Icons.Filled.Download,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (selectedDest == ExportDestination.DRIVE) {
                                if (isDriveConnected) "Subir ${selectedFormat.extension.uppercase()} a Drive"
                                else "Dar permisos y Subir a Drive"
                            } else {
                                "Descargar ${selectedFormat.label}"
                            }
                        )
                    }
                }
                is ExportTaskState.Exporting -> {
                    Surface(color = StudioCard, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(exportState.status, style = MaterialTheme.typography.bodyMedium)
                            LinearProgressIndicator(
                                progress = { exportState.progress.coerceIn(0f, 1f) },
                                color = StudioCyan,
                                trackColor = StudioBorder,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
                is ExportTaskState.Done -> {
                    val artifact = exportState.artifact
                    Surface(
                        color = StudioEmerald.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = StudioEmerald)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (exportState.uploadedToDrive) "¡Subido a tu Google Drive!" else "¡Archivo listo y descargado!",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = StudioEmerald
                                )
                            }
                            Text("${artifact.fileName} (${(artifact.sizeBytes / 1024).coerceAtLeast(1)} KB)", style = MaterialTheme.typography.bodyMedium)
                            if (artifact.mediaStoreUri != null) {
                                Text(
                                    "Guardado en Descargas/ClipAnimStudio.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioCyan
                                )
                            }
                            if (artifact.resolutionNote != null) {
                                Text(
                                    artifact.resolutionNote,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioGold
                                )
                            }
                            if (safMessage != null) {
                                Text(safMessage!!, style = MaterialTheme.typography.labelSmall, color = StudioEmerald)
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { saveDocumentLauncher.launch(artifact.fileName) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Guardar copia")
                        }
                        if (exportState.driveLink != null) {
                            Button(
                                onClick = {
                                    val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(exportState.driveLink))
                                    context.startActivity(viewIntent)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = StudioObsidian),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Ver en Drive")
                            }
                        } else {
                            Button(
                                onClick = {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = exportState.format.mimeType
                                        putExtra(Intent.EXTRA_STREAM, artifact.shareUri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Compartir archivo"))
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = StudioObsidian),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Compartir")
                            }
                        }
                    }

                    OutlinedButton(onClick = onReset, modifier = Modifier.fillMaxWidth()) {
                        Text("Descargar o subir otro formato")
                    }
                }
                is ExportTaskState.Error -> {
                    Surface(color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f), shape = RoundedCornerShape(12.dp)) {
                        Text(exportState.message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp))
                    }
                    Button(onClick = onReset, modifier = Modifier.fillMaxWidth()) {
                        Text("Reintentar")
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
