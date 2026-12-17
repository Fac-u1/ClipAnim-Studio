package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.model.FilterType
import com.example.model.Shape3DType
import com.example.model.StudioProject
import com.example.model.TimelineClip
import com.example.model.TrackType
import com.example.model.TransitionType
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

object CompositionRenderer {

    fun loadBitmapSafe(context: Context, uriString: String?, maxDim: Int = 1280): Bitmap? {
        if (uriString.isNullOrBlank()) return null
        val decodedImage = try {
            val uri = Uri.parse(uriString)
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            if (uri.scheme == "file" && uri.path != null) {
                BitmapFactory.decodeFile(uri.path, boundsOpts)
            } else {
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, boundsOpts)
                }
            }
            if (boundsOpts.outWidth > 0 && boundsOpts.outHeight > 0) {
                var sampleSize = 1
                while (boundsOpts.outWidth / sampleSize > maxDim || boundsOpts.outHeight / sampleSize > maxDim) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                if (uri.scheme == "file" && uri.path != null) {
                    BitmapFactory.decodeFile(uri.path, decodeOpts)
                } else {
                    context.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it, null, decodeOpts)
                    }
                }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
        return decodedImage ?: extractVideoFrame(context, uriString, 0L, maxDim)
    }

    fun extractVideoFrame(
        context: Context,
        uriString: String?,
        timeMs: Long,
        maxDim: Int = 1280
    ): Bitmap? {
        if (uriString.isNullOrBlank()) return null
        val retriever = MediaMetadataRetriever()
        return try {
            val uri = Uri.parse(uriString)
            if (uri.scheme == "file" && uri.path != null) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            val raw = retriever.getFrameAtTime(
                timeMs.coerceAtLeast(0L) * 1000L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            ) ?: return null
            val maxSide = max(raw.width, raw.height)
            if (maxSide > maxDim && maxSide > 0) {
                val scale = maxDim.toFloat() / maxSide
                val scaled = Bitmap.createScaledBitmap(
                    raw,
                    (raw.width * scale).toInt().coerceAtLeast(1),
                    (raw.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                if (scaled !== raw) raw.recycle()
                scaled
            } else {
                raw
            }
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    fun renderFrame(
        canvas: Canvas,
        width: Float,
        height: Float,
        playheadMs: Long,
        project: StudioProject,
        clips: List<TimelineClip>,
        bitmapCache: Map<String, Bitmap>,
        show3DGrid: Boolean = true,
        orbitYawDeg: Float = 0f,
        orbitPitchDeg: Float = 0f,
        liveVideoClipId: String? = null
    ) {
        if (liveVideoClipId == null) {
            val bgBase = parseHexColor(project.backgroundHex, Color.rgb(13, 15, 20))
            val bgAccent = Color.rgb(
                (Color.red(bgBase) + 18).coerceAtMost(255),
                (Color.green(bgBase) + 22).coerceAtMost(255),
                (Color.blue(bgBase) + 38).coerceAtMost(255)
            )
            val bgPaint = Paint().apply {
                shader = LinearGradient(
                    0f, 0f, width, height,
                    bgBase, bgAccent,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, width, height, bgPaint)
        }

        val activeClips = clips.filter { clip ->
            val endMs = clip.startMs + (clip.durationMs / clip.speed.coerceAtLeast(0.25)).toLong()
            playheadMs in clip.startMs..endMs
        }

        // 1. Video / Image Layer (with Ken Burns motion + transitions + filters)
        activeClips.filter { it.trackTypeEnum() == TrackType.VIDEO_IMAGE }.forEach { clip ->
            if (liveVideoClipId != null && clip.id == liveVideoClipId) {
                return@forEach
            }
            val localProgress = computeClipProgress(clip, playheadMs)
            val transitionAlpha = computeTransitionAlpha(clip, localProgress)
            val offsetX = computeTransitionOffsetX(clip, localProgress, width)
            val zoomScale = computeTransitionScale(clip, localProgress) * (1f + localProgress * 0.08f)

            val bmp = clip.mediaUri?.let { bitmapCache[it] }
            if (bmp != null) {
                canvas.save()
                canvas.translate(width / 2f + offsetX, height / 2f)
                canvas.scale(zoomScale, zoomScale)
                val bmpRatio = bmp.width.toFloat() / max(1, bmp.height)
                val viewRatio = width / max(1f, height)
                val drawW: Float
                val drawH: Float
                if (bmpRatio > viewRatio) {
                    drawH = height
                    drawW = height * bmpRatio
                } else {
                    drawW = width
                    drawH = width / bmpRatio
                }
                val dst = RectF(-drawW / 2f, -drawH / 2f, drawW / 2f, drawH / 2f)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    alpha = (255 * transitionAlpha).toInt().coerceIn(0, 255)
                    colorFilter = buildColorFilter(clip.filterEnum())
                }
                canvas.drawBitmap(bmp, null, dst, paint)
                canvas.restore()
            } else {
                // Procedural animated backdrop when no photo/video file is attached
                val clipColor = parseHexColor(clip.colorHex, Color.rgb(108, 92, 231))
                val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    alpha = (90 * transitionAlpha).toInt().coerceIn(0, 255)
                    color = clipColor
                }
                val cx = width * (0.3f + 0.4f * localProgress) + offsetX
                val cy = height * (0.45f + 0.1f * sin(localProgress * Math.PI).toFloat())
                canvas.drawCircle(cx, cy, min(width, height) * 0.34f * zoomScale, glowPaint)
            }
        }

        // 2. 3D Blender-lite Scene Layer
        val scene3DClips = activeClips.filter { it.trackTypeEnum() == TrackType.SCENE_3D }
        if (show3DGrid && scene3DClips.isNotEmpty()) {
            Mesh3DEngine.drawGridFloor(canvas, width, height, orbitYawDeg, orbitPitchDeg)
        }

        scene3DClips.forEach { clip ->
            val shape = clip.shape3DEnum()
            if (shape != Shape3DType.NONE) {
                val p = computeClipProgress(clip, playheadMs)
                val alpha = computeTransitionAlpha(clip, p)
                val t = Mesh3DEngine.interpolateTransform(
                    clip.parsedStartTransform(),
                    clip.parsedEndTransform(),
                    p
                )
                val mesh = Mesh3DEngine.buildMesh(shape, animPhase = p * 2f)
                val color = parseHexColor(clip.colorHex, Color.rgb(108, 92, 231))
                Mesh3DEngine.drawMesh(
                    canvas = canvas,
                    width = width,
                    height = height,
                    mesh = mesh,
                    transform = t,
                    baseColor = color,
                    wireframeOverlay = show3DGrid,
                    alphaMultiplier = alpha,
                    orbitYawDeg = orbitYawDeg,
                    orbitPitchDeg = orbitPitchDeg
                )
            }
        }

        // 3. Apply Global Filter Atmosphere from top active visual clip
        val topFilter = activeClips
            .firstOrNull { it.filterEnum() != FilterType.NONE }
            ?.filterEnum() ?: FilterType.NONE
        drawFilterAtmosphere(canvas, width, height, topFilter, playheadMs)

        // 4. Text / Series Subtitle Layer
        activeClips.filter { it.trackTypeEnum() == TrackType.TEXT }.forEach { clip ->
            val text = clip.textOverlay.ifBlank { clip.title }
            val p = computeClipProgress(clip, playheadMs)
            val alpha = computeTransitionAlpha(clip, p)
            val offsetX = computeTransitionOffsetX(clip, p, width)
            val scale = computeTransitionScale(clip, p)
            val textColor = parseHexColor(clip.colorHex, Color.rgb(254, 202, 87))

            canvas.save()
            canvas.translate(width / 2f + offsetX, height * 0.80f)
            canvas.scale(scale, scale)

            val textSizePx = max(18f, min(width, height) * 0.065f)
            val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(
                    (255 * alpha).toInt().coerceIn(0, 255),
                    Color.red(textColor),
                    Color.green(textColor),
                    Color.blue(textColor)
                )
                textSize = textSizePx
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                setShadowLayer(textSizePx * 0.18f, 0f, textSizePx * 0.06f, Color.BLACK)
            }

            val maxTextW = (width * 0.84f).toInt().coerceAtLeast(100)
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, textPaint, maxTextW)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .build()

            val pillPadX = textSizePx * 0.7f
            val pillPadY = textSizePx * 0.35f
            val pillRect = RectF(
                -maxTextW / 2f - pillPadX,
                -layout.height / 2f - pillPadY,
                maxTextW / 2f + pillPadX,
                layout.height / 2f + pillPadY
            )
            val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb((150 * alpha).toInt().coerceIn(0, 255), 13, 15, 20)
            }
            canvas.drawRoundRect(pillRect, pillPadY, pillPadY, pillPaint)

            canvas.translate(-maxTextW / 2f, -layout.height / 2f)
            layout.draw(canvas)
            canvas.restore()
        }
    }

    private fun computeClipProgress(clip: TimelineClip, playheadMs: Long): Float {
        val effectiveDur = max(100f, (clip.durationMs / clip.speed.coerceAtLeast(0.25)).toFloat())
        return ((playheadMs - clip.startMs).toFloat() / effectiveDur).coerceIn(0f, 1f)
    }

    private fun computeTransitionAlpha(clip: TimelineClip, progress: Float): Float {
        return when (clip.transitionEnum()) {
            TransitionType.FADE -> {
                when {
                    progress < 0.18f -> progress / 0.18f
                    progress > 0.85f -> (1f - progress) / 0.15f
                    else -> 1f
                }
            }
            TransitionType.WIPE -> if (progress < 0.12f) progress / 0.12f else 1f
            else -> 1f
        }.coerceIn(0f, 1f)
    }

    private fun computeTransitionOffsetX(clip: TimelineClip, progress: Float, width: Float): Float {
        return when (clip.transitionEnum()) {
            TransitionType.SLIDE -> {
                if (progress < 0.2f) {
                    val ease = 1f - progress / 0.2f
                    -width * 0.45f * ease * ease
                } else 0f
            }
            TransitionType.WIPE -> {
                if (progress < 0.15f) width * (1f - progress / 0.15f) * 0.35f else 0f
            }
            else -> 0f
        }
    }

    private fun computeTransitionScale(clip: TimelineClip, progress: Float): Float {
        return when (clip.transitionEnum()) {
            TransitionType.ZOOM -> {
                if (progress < 0.22f) 0.72f + (progress / 0.22f) * 0.28f else 1f
            }
            else -> 1f
        }
    }

    private fun buildColorFilter(filter: FilterType): ColorMatrixColorFilter? {
        return when (filter) {
            FilterType.NONE -> null
            FilterType.VINTAGE -> {
                val cm = ColorMatrix().apply { setSaturation(0.55f) }
                val sepia = ColorMatrix(
                    floatArrayOf(
                        1.08f, 0.12f, 0.05f, 0f, 10f,
                        0.05f, 0.98f, 0.04f, 0f, 4f,
                        0.02f, 0.04f, 0.82f, 0f, -8f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                cm.postConcat(sepia)
                ColorMatrixColorFilter(cm)
            }
            FilterType.CYBERPUNK -> {
                val cm = ColorMatrix(
                    floatArrayOf(
                        1.15f, 0f, 0.18f, 0f, 8f,
                        0f, 1.05f, 0.12f, 0f, 0f,
                        0.15f, 0.10f, 1.32f, 0f, 16f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                ColorMatrixColorFilter(cm)
            }
            FilterType.ANIME_CEL -> {
                val cm = ColorMatrix().apply { setSaturation(1.45f) }
                ColorMatrixColorFilter(cm)
            }
            FilterType.CINEMA -> {
                val cm = ColorMatrix(
                    floatArrayOf(
                        1.12f, 0f, 0f, 0f, -8f,
                        0f, 1.08f, 0.04f, 0f, -6f,
                        0f, 0.06f, 1.16f, 0f, -4f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                ColorMatrixColorFilter(cm)
            }
        }
    }

    private fun drawFilterAtmosphere(
        canvas: Canvas,
        width: Float,
        height: Float,
        filter: FilterType,
        playheadMs: Long
    ) {
        when (filter) {
            FilterType.CYBERPUNK -> {
                val scanPaint = Paint().apply {
                    color = Color.argb(26, 0, 210, 211)
                    strokeWidth = max(1f, height * 0.002f)
                }
                val step = max(6f, height * 0.025f)
                var y = (playheadMs % 400L) / 400f * step
                while (y < height) {
                    canvas.drawLine(0f, y, width, y, scanPaint)
                    y += step
                }
            }
            FilterType.CINEMA -> {
                val barH = height * 0.08f
                val barPaint = Paint().apply { color = Color.argb(220, 6, 8, 12) }
                canvas.drawRect(0f, 0f, width, barH, barPaint)
                canvas.drawRect(0f, height - barH, width, height, barPaint)
            }
            FilterType.VINTAGE -> {
                val tintPaint = Paint().apply { color = Color.argb(28, 255, 190, 110) }
                canvas.drawRect(0f, 0f, width, height, tintPaint)
            }
            FilterType.ANIME_CEL -> {
                val borderPaint = Paint().apply {
                    style = Paint.Style.STROKE
                    strokeWidth = max(2f, width * 0.006f)
                    color = Color.argb(120, 254, 202, 87)
                }
                canvas.drawRect(0f, 0f, width, height, borderPaint)
            }
            FilterType.NONE -> Unit
        }
    }

    fun parseHexColor(hex: String, fallback: Int): Int {
        return try {
            Color.parseColor(hex)
        } catch (_: Exception) {
            fallback
        }
    }
}
