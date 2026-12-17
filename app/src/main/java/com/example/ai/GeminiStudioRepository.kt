package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import com.example.model.FilterType
import com.example.model.Shape3DType
import com.example.model.TimelineClip
import com.example.model.TrackType
import com.example.model.Transform3D
import com.example.model.TransitionType
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

private const val TAG = "GeminiStudioRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_GEN_TIMEOUT_MS = 60_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

data class GeneratedSceneBundle(
    val sceneTitle: String,
    val directorNotes: String,
    val clips: List<TimelineClip>,
    val generatedArtUri: String?
)

class GeminiStudioRepository {

    private val directorSystemInstruction = content {
        text(
            """
            Sos Director IA, un asistente experto de ClipAnim Studio que combina la facilidad de Clipchamp con animación 3D estilo Blender simplificado para crear series animadas, cortos y videos.
            Responde siempre en español claro, práctico y creativo.
            Ayudás a los usuarios a:
            1. Escribir guiones y escenas para series animadas.
            2. Configurar fotogramas clave 3D (posición X/Y/Z, rotación, escala) y cámaras en la línea de tiempo.
            3. Elegir transiciones (Fundido, Deslizar, Zoom, Barrido), filtros (Anime Cel, Cyberpunk, Vintage, Cine HDR) y ritmos de edición.
            4. Preparar exportaciones en 4K, 1080p, 720p, GIF, PNG, modelos 3D (.obj / .gltf) y audio MP3/WAV.
            Sé conciso, estructurado y accionable.
            """.trimIndent()
        )
    }

    private fun createChatModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = directorSystemInstruction
        )

    private val primaryChatModel by lazy {
        createChatModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackChatModel by lazy {
        createChatModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val sceneSchema = Schema.obj(
        properties = mapOf(
            "sceneTitle" to Schema.string(description = "Título corto de la escena animada"),
            "directorNotes" to Schema.string(description = "Breve descripción de la coreografía y cámara"),
            "visualPrompt" to Schema.string(description = "Prompt en inglés detallado para generar el fondo o arte clave de la escena"),
            "clips" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "trackType" to Schema.enumeration(listOf("SCENE_3D", "VIDEO_IMAGE", "TEXT", "AUDIO")),
                        "title" to Schema.string(),
                        "startMs" to Schema.integer(),
                        "durationMs" to Schema.integer(),
                        "colorHex" to Schema.string(description = "Hex color like #6C5CE7 or #00D2D3"),
                        "transitionType" to Schema.enumeration(listOf("NONE", "FADE", "SLIDE", "ZOOM", "WIPE")),
                        "filterType" to Schema.enumeration(listOf("NONE", "ANIME_CEL", "CYBERPUNK", "VINTAGE", "CINEMA")),
                        "textOverlay" to Schema.string(),
                        "shape3d" to Schema.enumeration(listOf("NONE", "CUBE", "SPHERE", "CYLINDER", "CONE", "TORUS", "CHARACTER")),
                        "startX" to Schema.double(),
                        "startY" to Schema.double(),
                        "startRotY" to Schema.double(),
                        "startScale" to Schema.double(),
                        "endX" to Schema.double(),
                        "endY" to Schema.double(),
                        "endRotY" to Schema.double(),
                        "endScale" to Schema.double()
                    )
                ),
                description = "Entre 3 y 5 clips coordinados para la línea de tiempo"
            )
        )
    )

    private fun sceneConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = sceneSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primarySceneModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = sceneConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackSceneModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = sceneConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun createImageModel(aspectRatio: String): GenerativeModel {
        val ar = if (aspectRatio == "9:16") AspectRatio.PORTRAIT_9x16 else AspectRatio.LANDSCAPE_16x9
        return Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
                imageConfig = ImageConfig.builder()
                    .setAspectRatio(ar)
                    .setImageSize(ImageSize.SIZE_1K)
                    .build()
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun streamChatReply(
        history: List<Content>,
        userMessage: String,
        onPartialText: (String) -> Unit
    ): String {
        return runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            val chat = model.startChat(history = history)
            val buffer = StringBuilder()
            chat.sendMessageStream(userMessage).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onPartialText(buffer.toString())
                }
            }
            buffer.toString()
        }
    }

    suspend fun generateAnimationSceneFromText(
        context: Context,
        promptText: String,
        aspectRatio: String,
        userId: String,
        timelineOffsetMs: Long,
        includeGeneratedArtwork: Boolean,
        onStatus: (String) -> Unit
    ): GeneratedSceneBundle {
        onStatus("Diseñando animación, cámara y fotogramas clave con Gemini...")
        val instruction = """
            Diseñá una escena animada estilo serie 3D / video para agregar a la línea de tiempo.
            Relación de aspecto: $aspectRatio.
            Descripción del usuario: "$promptText".
            Generá entre 3 y 4 clips coordinados (por ejemplo: 1 VIDEO_IMAGE de fondo, 1 o 2 SCENE_3D con startX/startRotY/endX/endRotY dinámicos, y 1 TEXT con título o diálogo corto en español).
            Usá coordenadas X/Y entre -1.5 y 1.5, escalas entre 0.6 y 1.6, rotY entre -180 y 360, startMs desde 0 y durationMs entre 3000 y 6000.
        """.trimIndent()

        val jsonStr = runWithFallback(primarySceneModel, fallbackSceneModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(instruction).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonStr.isBlank()) {
            throw IllegalStateException("El modelo devolvió una escena vacía.")
        }

        val json = JSONObject(jsonStr)
        val sceneTitle = json.optString("sceneTitle", "Escena IA").take(80)
        val directorNotes = json.optString("directorNotes", "")
        val visualPrompt = json.optString("visualPrompt", promptText)

        var artUri: String? = null
        if (includeGeneratedArtwork) {
            onStatus("Generando arte visual $aspectRatio con Nano Banana...")
            val imgModel = createImageModel(aspectRatio)
            val bmp = withTimeout(IMAGE_GEN_TIMEOUT_MS) {
                val res = imgModel.generateContent(
                    "Cinematic animated series backdrop, vibrant lighting, high detail, no text: $visualPrompt"
                )
                res.candidates.firstOrNull()?.content?.parts
                    ?.filterIsInstance<ImagePart>()
                    ?.firstOrNull()?.image
            }
            if (bmp != null) {
                artUri = saveBitmapToAppMedia(context, bmp, "ai_scene")
            }
        }

        val clipsArray = json.optJSONArray("clips")
        val clips = mutableListOf<TimelineClip>()
        if (clipsArray != null) {
            for (i in 0 until clipsArray.length()) {
                val item = clipsArray.optJSONObject(i) ?: continue
                val track = TrackType.safeValueOf(item.optString("trackType", TrackType.SCENE_3D.name))
                val shape = if (track == TrackType.SCENE_3D) {
                    Shape3DType.safeValueOf(item.optString("shape3d", Shape3DType.CHARACTER.name))
                        .let { if (it == Shape3DType.NONE) Shape3DType.CUBE else it }
                } else {
                    Shape3DType.NONE
                }
                val startT = Transform3D(
                    x = item.optDouble("startX", 0.0).coerceIn(-2.5, 2.5),
                    y = item.optDouble("startY", 0.0).coerceIn(-2.0, 2.0),
                    rotY = item.optDouble("startRotY", -20.0).coerceIn(-720.0, 720.0),
                    scale = item.optDouble("startScale", 1.0).coerceIn(0.3, 3.0)
                )
                val endT = Transform3D(
                    x = item.optDouble("endX", 0.4).coerceIn(-2.5, 2.5),
                    y = item.optDouble("endY", 0.1).coerceIn(-2.0, 2.0),
                    rotY = item.optDouble("endRotY", 140.0).coerceIn(-720.0, 720.0),
                    scale = item.optDouble("endScale", 1.2).coerceIn(0.3, 3.0)
                )
                val clipMedia = if (track == TrackType.VIDEO_IMAGE) artUri else null
                clips.add(
                    TimelineClip(
                        userId = userId,
                        trackType = track.name,
                        title = item.optString("title", "Clip IA").take(80),
                        startMs = timelineOffsetMs + item.optLong("startMs", 0L).coerceIn(0L, 30000L),
                        durationMs = item.optLong("durationMs", 4000L).coerceIn(1000L, 15000L),
                        colorHex = sanitizeHex(item.optString("colorHex", "#6C5CE7")),
                        transitionType = TransitionType.safeValueOf(item.optString("transitionType", "FADE")).name,
                        filterType = FilterType.safeValueOf(item.optString("filterType", "CINEMA")).name,
                        textOverlay = item.optString("textOverlay", "").take(300),
                        mediaUri = clipMedia,
                        shape3d = shape.name,
                        startTransform = startT.toFirestoreMap(),
                        endTransform = endT.toFirestoreMap()
                    )
                )
            }
        }

        if (clips.isEmpty()) {
            clips.add(
                TimelineClip(
                    userId = userId,
                    trackType = TrackType.VIDEO_IMAGE.name,
                    title = sceneTitle,
                    startMs = timelineOffsetMs,
                    durationMs = 5000L,
                    colorHex = "#6C5CE7",
                    transitionType = TransitionType.ZOOM.name,
                    filterType = FilterType.CINEMA.name,
                    mediaUri = artUri,
                    shape3d = Shape3DType.NONE.name
                )
            )
        }

        return GeneratedSceneBundle(
            sceneTitle = sceneTitle,
            directorNotes = directorNotes,
            clips = clips,
            generatedArtUri = artUri
        )
    }

    suspend fun animatePhotoToVideoClips(
        context: Context,
        inputBitmap: Bitmap,
        motionPrompt: String,
        aspectRatio: String,
        userId: String,
        timelineOffsetMs: Long,
        onStatus: (String) -> Unit
    ): GeneratedSceneBundle {
        onStatus("Analizando imagen y coreografía de cámara con Gemini...")
        val analysisText = runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            val prompt = content {
                image(inputBitmap)
                text(
                    "Analizá esta imagen y sugerí en 2 líneas una descripción breve en español del movimiento de cámara y estilo para animarla según: '$motionPrompt'."
                )
            }
            model.generateContent(prompt).text.orEmpty()
        }

        onStatus("Sintetizando fotograma animado $aspectRatio con IA...")
        val imgModel = createImageModel(aspectRatio)
        val stylizedBitmap = withTimeout(IMAGE_GEN_TIMEOUT_MS) {
            val res = imgModel.generateContent(
                content {
                    image(inputBitmap)
                    text(
                        "Animate and evolve this scene into a cinematic dynamic frame with dramatic lighting and motion energy, preserving the main subject: $motionPrompt"
                    )
                }
            )
            res.candidates.firstOrNull()?.content?.parts
                ?.filterIsInstance<ImagePart>()
                ?.firstOrNull()?.image
        }

        val startUri = saveBitmapToAppMedia(context, inputBitmap, "photo_start")
        val endUri = stylizedBitmap?.let { saveBitmapToAppMedia(context, it, "photo_anim") }

        val clips = mutableListOf(
            TimelineClip(
                userId = userId,
                trackType = TrackType.VIDEO_IMAGE.name,
                title = "Foto Animada (Inicio)",
                startMs = timelineOffsetMs,
                durationMs = 3000L,
                colorHex = "#00D2D3",
                transitionType = TransitionType.ZOOM.name,
                filterType = FilterType.CINEMA.name,
                mediaUri = startUri,
                shape3d = Shape3DType.NONE.name
            )
        )
        if (endUri != null) {
            clips.add(
                TimelineClip(
                    userId = userId,
                    trackType = TrackType.VIDEO_IMAGE.name,
                    title = "Foto Animada (Evolución IA)",
                    startMs = timelineOffsetMs + 2600L,
                    durationMs = 3400L,
                    colorHex = "#6C5CE7",
                    transitionType = TransitionType.FADE.name,
                    filterType = FilterType.CINEMA.name,
                    mediaUri = endUri,
                    shape3d = Shape3DType.NONE.name
                )
            )
        }

        return GeneratedSceneBundle(
            sceneTitle = "Animación de Foto IA",
            directorNotes = analysisText.ifBlank { "Animación con zoom dinámico y transición fluida." },
            clips = clips,
            generatedArtUri = endUri ?: startUri
        )
    }

    private suspend fun saveBitmapToAppMedia(context: Context, bmp: Bitmap, prefix: String): String =
        withContext(Dispatchers.IO) {
            val dir = File(context.filesDir, "ai_media").apply { mkdirs() }
            val file = File(dir, "${prefix}_${System.currentTimeMillis()}.png")
            FileOutputStream(file).use { fos ->
                bmp.compress(Bitmap.CompressFormat.PNG, 95, fos)
            }
            Uri.fromFile(file).toString()
        }

    private fun sanitizeHex(raw: String): String {
        val clean = raw.trim()
        return if (Regex("^#[0-9A-Fa-f]{6}$").matches(clean)) clean else "#6C5CE7"
    }
}
