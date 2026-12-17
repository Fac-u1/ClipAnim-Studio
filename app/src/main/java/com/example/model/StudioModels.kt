package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class TrackType(val label: String) {
    SCENE_3D("Escena 3D"),
    VIDEO_IMAGE("Video / Imagen"),
    TEXT("Texto / Títulos"),
    AUDIO("Audio / SFX");

    companion object {
        fun safeValueOf(raw: String): TrackType =
            entries.firstOrNull { it.name == raw } ?: SCENE_3D
    }
}

enum class TransitionType(val label: String) {
    NONE("Sin transición"),
    FADE("Fundido"),
    SLIDE("Deslizar"),
    ZOOM("Zoom Dinámico"),
    WIPE("Barrido");

    companion object {
        fun safeValueOf(raw: String): TransitionType =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

enum class FilterType(val label: String) {
    NONE("Original"),
    ANIME_CEL("Anime Cel"),
    CYBERPUNK("Cyberpunk"),
    VINTAGE("Vintage 35mm"),
    CINEMA("Cine HDR");

    companion object {
        fun safeValueOf(raw: String): FilterType =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

enum class Shape3DType(val label: String) {
    NONE("Ninguno"),
    CUBE("Cubo"),
    SPHERE("Esfera"),
    CYLINDER("Cilindro"),
    CONE("Cono"),
    TORUS("Toroide"),
    CHARACTER("Personaje 3D");

    companion object {
        fun safeValueOf(raw: String): Shape3DType =
            entries.firstOrNull { it.name == raw } ?: CUBE
    }
}

enum class ExportFormat(val label: String, val extension: String, val mimeType: String, val category: String) {
    MP4_4K("Video 4K (3840×2160)", "mp4", "video/mp4", "Video"),
    MP4_1080P("Video Full HD 1080p", "mp4", "video/mp4", "Video"),
    MP4_720P("Video HD 720p", "mp4", "video/mp4", "Video"),
    GIF("GIF Animado", "gif", "image/gif", "Imagen / GIF"),
    PNG("Imagen PNG (Fotograma)", "png", "image/png", "Imagen / GIF"),
    OBJ_3D("Modelo 3D Wavefront (.obj)", "obj", "text/plain", "Modelos 3D"),
    GLTF_3D("Modelo 3D glTF 2.0 (.gltf)", "gltf", "model/gltf+json", "Modelos 3D"),
    MP3("Solo Audio MP3 (.mp3)", "mp3", "audio/mpeg", "Solo Audio"),
    WAV("Solo Audio WAV (.wav)", "wav", "audio/wav", "Solo Audio");

    companion object {
        fun safeValueOf(raw: String): ExportFormat =
            entries.firstOrNull { it.name == raw } ?: MP4_1080P
    }
}

enum class ExportDestination(val label: String) {
    LOCAL("Memoria Local"),
    DRIVE("Google Drive");

    companion object {
        fun safeValueOf(raw: String): ExportDestination =
            entries.firstOrNull { it.name == raw } ?: LOCAL
    }
}

@Keep
data class Transform3D(
    val x: Double = 0.0,
    val y: Double = 0.0,
    val z: Double = 0.0,
    val rotX: Double = 18.0,
    val rotY: Double = 25.0,
    val rotZ: Double = 0.0,
    val scale: Double = 1.0
) {
    fun toFirestoreMap(): Map<String, Double> = mapOf(
        "x" to x.coerceIn(-100.0, 100.0),
        "y" to y.coerceIn(-100.0, 100.0),
        "z" to z.coerceIn(-100.0, 100.0),
        "rotX" to rotX.coerceIn(-3600.0, 3600.0),
        "rotY" to rotY.coerceIn(-3600.0, 3600.0),
        "rotZ" to rotZ.coerceIn(-3600.0, 3600.0),
        "scale" to scale.coerceIn(0.05, 20.0)
    )

    companion object {
        fun defaultMap(): Map<String, Double> = Transform3D().toFirestoreMap()

        fun fromMap(map: Map<String, Any?>?): Transform3D {
            if (map == null) return Transform3D()
            return Transform3D(
                x = (map["x"] as? Number)?.toDouble() ?: 0.0,
                y = (map["y"] as? Number)?.toDouble() ?: 0.0,
                z = (map["z"] as? Number)?.toDouble() ?: 0.0,
                rotX = (map["rotX"] as? Number)?.toDouble() ?: 18.0,
                rotY = (map["rotY"] as? Number)?.toDouble() ?: 25.0,
                rotZ = (map["rotZ"] as? Number)?.toDouble() ?: 0.0,
                scale = ((map["scale"] as? Number)?.toDouble() ?: 1.0).coerceIn(0.05, 20.0)
            )
        }
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String? = null,
    val preferredAspectRatio: String = "16:9",
    val studioUsername: String? = null,
    val studioPasswordHash: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StudioProject(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "Nuevo Proyecto",
    val seriesName: String = "Temporada 1 - Episodio 1",
    val aspectRatio: String = "16:9",
    val durationMs: Long = 12000L,
    val fps: Long = 30L,
    val backgroundHex: String = "#0D0F14",
    val clipCount: Long = 0L,
    val sceneObjectCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TimelineClip(
    @DocumentId val id: String = "",
    val userId: String = "",
    val trackType: String = TrackType.SCENE_3D.name,
    val title: String = "Clip",
    val startMs: Long = 0L,
    val durationMs: Long = 4000L,
    val colorHex: String = "#6C5CE7",
    val transitionType: String = TransitionType.FADE.name,
    val filterType: String = FilterType.NONE.name,
    val speed: Double = 1.0,
    val volume: Double = 1.0,
    val textOverlay: String = "",
    val mediaUri: String? = null,
    val shape3d: String = Shape3DType.CUBE.name,
    val startTransform: Map<String, Any?> = Transform3D.defaultMap(),
    val endTransform: Map<String, Any?> = Transform3D(rotY = 205.0).toFirestoreMap(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun trackTypeEnum(): TrackType = TrackType.safeValueOf(trackType)
    fun transitionEnum(): TransitionType = TransitionType.safeValueOf(transitionType)
    fun filterEnum(): FilterType = FilterType.safeValueOf(filterType)
    fun shape3DEnum(): Shape3DType = Shape3DType.safeValueOf(shape3d)
    fun parsedStartTransform(): Transform3D = Transform3D.fromMap(startTransform)
    fun parsedEndTransform(): Transform3D = Transform3D.fromMap(endTransform)
}

@Keep
@IgnoreExtraProperties
data class ExportRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectTitle: String = "",
    val format: String = ExportFormat.MP4_1080P.name,
    val destination: String = ExportDestination.LOCAL.name,
    val fileName: String = "",
    val fileSizeBytes: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)
