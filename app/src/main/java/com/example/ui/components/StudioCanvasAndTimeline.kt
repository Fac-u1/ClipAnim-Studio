package com.example.ui.components

import android.graphics.Bitmap
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.engine.CompositionRenderer
import com.example.engine.StudioMediaPlaybackController
import com.example.model.StudioProject
import com.example.model.TimelineClip
import com.example.model.TrackType
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCrimson
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioElevated
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioSlate
import com.example.ui.theme.StudioViolet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun StudioViewportCanvas(
    project: StudioProject,
    clips: List<TimelineClip>,
    playheadMs: Long,
    isPlaying: Boolean,
    show3DGrid: Boolean,
    orbitYawDeg: Float,
    orbitPitchDeg: Float,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleGrid: () -> Unit,
    onOrbitDrag: (Float, Float) -> Unit,
    onResetOrbit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val playbackController = remember(context) { StudioMediaPlaybackController(context, scope) }
    val bitmapCache = remember { mutableStateMapOf<String, Bitmap>() }
    val mediaUris = clips.mapNotNull { it.mediaUri }.distinct()

    DisposableEffect(playbackController) {
        onDispose { playbackController.release() }
    }

    LaunchedEffect(clips, playheadMs, isPlaying) {
        playbackController.sync(clips, playheadMs, isPlaying)
    }

    LaunchedEffect(mediaUris) {
        mediaUris.forEach { uriStr ->
            if (!bitmapCache.containsKey(uriStr)) {
                val bmp = withContext(Dispatchers.IO) {
                    CompositionRenderer.loadBitmapSafe(context, uriStr, 1024)
                }
                if (bmp != null) bitmapCache[uriStr] = bmp
            }
        }
    }

    val ratio = if (project.aspectRatio == "9:16") 9f / 16f else 16f / 9f
    val liveVideoClipId = if (playbackController.hasPreparedLiveVideo) {
        playbackController.activeLiveVideoClipId
    } else null

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(StudioObsidian)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (project.aspectRatio == "9:16") 220.dp else 195.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(ratio, matchHeightConstraintsFirst = true)
                    .clip(RoundedCornerShape(14.dp))
                    .background(StudioObsidian)
                    .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            onOrbitDrag(dragAmount.x * 0.35f, -dragAmount.y * 0.25f)
                        }
                    }
            ) {
                AndroidView(
                    factory = { ctx ->
                        TextureView(ctx).also { tv ->
                            playbackController.attachTextureView(tv)
                        }
                    },
                    update = { tv ->
                        playbackController.attachTextureView(tv)
                    },
                    modifier = Modifier.fillMaxSize()
                )

                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawIntoCanvas { canvas ->
                        CompositionRenderer.renderFrame(
                            canvas = canvas.nativeCanvas,
                            width = size.width,
                            height = size.height,
                            playheadMs = playheadMs,
                            project = project,
                            clips = clips,
                            bitmapCache = bitmapCache,
                            show3DGrid = show3DGrid,
                            orbitYawDeg = orbitYawDeg,
                            orbitPitchDeg = orbitPitchDeg,
                            liveVideoClipId = liveVideoClipId
                        )
                    }
                }

                // Viewport overlay badges (Blender-style 3D gizmo info)
                Surface(
                    color = StudioObsidian.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = "${project.aspectRatio} • ${project.fps} FPS",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioCyan,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                if (orbitYawDeg != 0f || orbitPitchDeg != 0f) {
                    IconButton(
                        onClick = onResetOrbit,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Restablecer cámara 3D",
                            tint = StudioGold,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Transport & Scrubber Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(StudioSlate)
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onTogglePlay,
                modifier = Modifier.testTag("play_pause_button")
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) "Pausar" else "Reproducir",
                    tint = StudioCyan
                )
            }

            Text(
                text = formatTimecode(playheadMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Slider(
                value = playheadMs.toFloat(),
                onValueChange = { onSeek(it.toLong()) },
                valueRange = 0f..project.durationMs.coerceAtLeast(1000L).toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = StudioCrimson,
                    activeTrackColor = StudioViolet,
                    inactiveTrackColor = StudioBorder
                ),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
            )

            Text(
                text = formatTimecode(project.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            IconButton(
                onClick = onToggleGrid,
                modifier = Modifier.testTag("toggle_3d_grid_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.GridOn,
                    contentDescription = "Mostrar u ocultar grilla 3D",
                    tint = if (show3DGrid) StudioCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun ClipchampTimeline(
    clips: List<TimelineClip>,
    selectedClipId: String?,
    playheadMs: Long,
    totalDurationMs: Long,
    zoom: Float,
    onSelectClip: (String) -> Unit,
    onSeek: (Long) -> Unit,
    onSplitSelected: () -> Unit,
    onDuplicateSelected: () -> Unit,
    onDeleteSelected: () -> Unit,
    onZoomChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val pxPerSecDp = 42f * zoom
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    val totalSec = (totalDurationMs.coerceAtLeast(6000L) / 1000f) + 2f
    val timelineWidthDp = (totalSec * pxPerSecDp).dp

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(StudioSlate)
            .border(1.dp, StudioBorder)
    ) {
        // Clipchamp Action Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(StudioCard)
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onSplitSelected,
                    enabled = selectedClipId != null,
                    modifier = Modifier.testTag("split_clip_button")
                ) {
                    Icon(
                        Icons.Filled.ContentCut,
                        contentDescription = "Dividir clip en cabezal",
                        tint = if (selectedClipId != null) StudioGold else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onDuplicateSelected,
                    enabled = selectedClipId != null,
                    modifier = Modifier.testTag("duplicate_clip_button")
                ) {
                    Icon(
                        Icons.Filled.ContentCopy,
                        contentDescription = "Duplicar clip",
                        tint = if (selectedClipId != null) StudioCyan else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onDeleteSelected,
                    enabled = selectedClipId != null,
                    modifier = Modifier.testTag("delete_clip_button")
                ) {
                    Icon(
                        Icons.Filled.DeleteOutline,
                        contentDescription = "Eliminar clip",
                        tint = if (selectedClipId != null) StudioCrimson else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onZoomChange(zoom - 0.25f) }) {
                    Icon(Icons.Filled.ZoomOut, contentDescription = "Alejar línea de tiempo", modifier = Modifier.size(18.dp))
                }
                Text(
                    text = "${(zoom * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                IconButton(onClick = { onZoomChange(zoom + 0.25f) }) {
                    Icon(Icons.Filled.ZoomIn, contentDescription = "Acercar línea de tiempo", modifier = Modifier.size(18.dp))
                }
            }
        }

        // Scrollable Multi-Track Area
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState)
                .padding(bottom = 6.dp)
        ) {
            Box(modifier = Modifier.width(timelineWidthDp)) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Time Ruler
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .background(StudioObsidian)
                    ) {
                        val secCount = totalSec.toInt()
                        for (s in 0..secCount) {
                            Box(
                                modifier = Modifier
                                    .width(pxPerSecDp.dp)
                                    .fillMaxHeight()
                                    .clickable { onSeek(s * 1000L) }
                                    .padding(start = 4.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    text = "${s}s",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // 4 Tracks: SCENE_3D, VIDEO_IMAGE, TEXT, AUDIO
                    val trackOrder = listOf(
                        TrackType.SCENE_3D to StudioViolet,
                        TrackType.VIDEO_IMAGE to StudioCyan,
                        TrackType.TEXT to StudioGold,
                        TrackType.AUDIO to StudioEmerald
                    )
                    trackOrder.forEach { (trackType, accent) ->
                        val trackClips = clips.filter { it.trackTypeEnum() == trackType }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(36.dp)
                                .background(StudioSlate)
                                .border(0.5.dp, StudioBorder.copy(alpha = 0.5f))
                        ) {
                            if (trackClips.isEmpty()) {
                                Text(
                                    text = trackType.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .padding(start = 8.dp)
                                )
                            }
                            trackClips.forEach { clip ->
                                val startDp = ((clip.startMs / 1000f) * pxPerSecDp).dp
                                val widthDp = (((clip.durationMs / 1000f) * pxPerSecDp).coerceAtLeast(36f)).dp
                                val isSelected = clip.id == selectedClipId
                                val clipColor = Color(CompositionRenderer.parseHexColor(clip.colorHex, accent.hashCode()))

                                Surface(
                                    color = clipColor.copy(alpha = if (isSelected) 0.42f else 0.26f),
                                    shape = RoundedCornerShape(7.dp),
                                    modifier = Modifier
                                        .offset(x = startDp)
                                        .width(widthDp)
                                        .fillMaxHeight()
                                        .padding(vertical = 3.dp)
                                        .border(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) StudioGold else accent.copy(alpha = 0.7f),
                                            shape = RoundedCornerShape(7.dp)
                                        )
                                        .clip(RoundedCornerShape(7.dp))
                                        .clickable { onSelectClip(clip.id) }
                                        .testTag("timeline_clip_${clip.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        if (trackType == TrackType.SCENE_3D) {
                                            Text("◆", color = StudioGold, style = MaterialTheme.typography.labelSmall)
                                            Spacer(modifier = Modifier.width(3.dp))
                                        }
                                        Text(
                                            text = clip.title,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (trackType == TrackType.SCENE_3D) {
                                            Text("◆", color = StudioCyan, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Playhead Needle
                val needlePx = with(density) { ((playheadMs / 1000f) * pxPerSecDp).dp.roundToPx() }
                Box(
                    modifier = Modifier
                        .offset { IntOffset(needlePx, 0) }
                        .width(2.dp)
                        .height(166.dp)
                        .background(StudioCrimson)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .offset(x = (-4).dp)
                            .clip(CircleShape)
                            .background(StudioCrimson)
                    )
                }
            }
        }
    }
}

fun formatTimecode(ms: Long): String {
    val totalSec = ms / 1000
    val mins = totalSec / 60
    val secs = totalSec % 60
    val tenths = (ms % 1000) / 10
    return String.format(Locale.US, "%02d:%02d.%02d", mins, secs, tenths)
}
