package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.model.ExportDestination
import com.example.model.ExportFormat
import com.example.model.ExportRecord
import com.example.model.FilterType
import com.example.model.Shape3DType
import com.example.model.StudioProject
import com.example.model.TimelineClip
import com.example.model.TrackType
import com.example.model.Transform3D
import com.example.model.TransitionType
import com.example.model.UserProfile
import java.security.MessageDigest
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class StudioRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("El usuario debe iniciar sesión con Google para acceder a Firestore.")
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Sesión cambiada; rechazando lectura de perfil." }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveStudioCredentials(username: String, password: String): Result<Unit> {
        var path = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val cleanName = username.trim()
            require(cleanName.length in 2..40) { "El nombre de usuario debe tener entre 2 y 40 caracteres." }
            require(password.length >= 4) { "La contraseña debe tener al menos 4 caracteres." }
            val hash = sha256Hex("$uid:$cleanName:$password")
            val docRef = db.collection("users").document(uid)
            path = docRef.path
            docRef.update(
                mapOf(
                    "studioUsername" to cleanName,
                    "studioPasswordHash" to hash,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun verifyStudioCredentials(profile: UserProfile, username: String, password: String): Boolean {
        val expectedHash = profile.studioPasswordHash ?: return true
        val expectedName = profile.studioUsername ?: return true
        if (!expectedName.equals(username.trim(), ignoreCase = true)) return false
        val actualHash = sha256Hex("${profile.userId}:${expectedName.trim()}:$password")
        return actualHash == expectedHash
    }

    private fun sha256Hex(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    suspend fun ensureUserProfile(user: FirebaseUser): Result<Unit> {
        val uid = user.uid
        val path = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            val safeName = (user.displayName?.takeIf { it.isNotBlank() } ?: "Creador").take(80)
            val safeEmail = user.email?.take(120)
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "email" to safeEmail,
                    "preferredAspectRatio" to "16:9",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "displayName" to safeName,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (safeEmail != null) updates["email"] = safeEmail
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeProjects(userId: String): Flow<List<StudioProject>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Sesión cambiada; rechazando lectura de otro usuario." }
        val path = "users/$uid/projects"
        emitAll(
            db.collection("users").document(uid).collection("projects")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        StudioProject::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeClips(userId: String, projectId: String): Flow<List<TimelineClip>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Sesión cambiada; rechazando lectura de clips." }
        val path = "users/$uid/projects/$projectId/clips"
        emitAll(
            db.collection("users").document(uid)
                .collection("projects").document(projectId)
                .collection("clips")
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        TimelineClip::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.startMs }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeExports(userId: String): Flow<List<ExportRecord>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Sesión cambiada; rechazando lectura de exportaciones." }
        val path = "users/$uid/exports"
        emitAll(
            db.collection("users").document(uid).collection("exports")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        ExportRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createProjectWithStarterClips(
        title: String,
        seriesName: String,
        aspectRatio: String,
        fps: Long,
        templateId: String
    ): Result<String> {
        var docPath = "users/unauthenticated/projects"
        return try {
            val uid = requireUserId()
            val safeTitle = title.trim().ifBlank { "Mi Serie Animada" }.take(80)
            val safeSeries = seriesName.trim().take(80)
            val safeRatio = if (aspectRatio == "9:16") "9:16" else "16:9"
            val safeFps = fps.coerceIn(12L, 60L)

            val starterClips = buildStarterClips(uid, templateId)
            val totalDuration = (starterClips.maxOfOrNull { it.startMs + it.durationMs } ?: 10000L)
                .coerceIn(1000L, 3600000L)
            val sceneObjCount = starterClips.count { it.shape3d != Shape3DType.NONE.name }.toLong()

            val projectRef = db.collection("users").document(uid).collection("projects").document()
            docPath = projectRef.path

            val batch = db.batch()
            batch.set(
                projectRef,
                mapOf(
                    "userId" to uid,
                    "title" to safeTitle,
                    "seriesName" to safeSeries,
                    "aspectRatio" to safeRatio,
                    "durationMs" to totalDuration,
                    "fps" to safeFps,
                    "backgroundHex" to "#0D0F14",
                    "clipCount" to starterClips.size.toLong(),
                    "sceneObjectCount" to sceneObjCount,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            starterClips.forEach { clip ->
                val clipRef = projectRef.collection("clips").document()
                batch.set(clipRef, clipToCreateMap(uid, clip))
            }
            batch.commit().await()
            Result.success(projectRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProjectMetadata(
        projectId: String,
        title: String? = null,
        seriesName: String? = null,
        aspectRatio: String? = null,
        durationMs: Long? = null,
        fps: Long? = null,
        backgroundHex: String? = null,
        clipCount: Long? = null,
        sceneObjectCount: Long? = null
    ): Result<Unit> {
        var docPath = "users/unauthenticated/projects/$projectId"
        return try {
            val uid = requireUserId()
            require(projectId.isNotBlank()) { "El ID del proyecto no puede estar vacío." }
            val docRef = db.collection("users").document(uid).collection("projects").document(projectId)
            docPath = docRef.path
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            if (title != null) updates["title"] = title.trim().ifBlank { "Proyecto" }.take(80)
            if (seriesName != null) updates["seriesName"] = seriesName.trim().take(80)
            if (aspectRatio != null) updates["aspectRatio"] = if (aspectRatio == "9:16") "9:16" else "16:9"
            if (durationMs != null) updates["durationMs"] = durationMs.coerceIn(1000L, 3600000L)
            if (fps != null) updates["fps"] = fps.coerceIn(12L, 60L)
            if (backgroundHex != null) updates["backgroundHex"] = backgroundHex.take(16)
            if (clipCount != null) updates["clipCount"] = clipCount.coerceIn(0L, 500L)
            if (sceneObjectCount != null) updates["sceneObjectCount"] = sceneObjectCount.coerceIn(0L, 200L)
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteProject(projectId: String): Result<Unit> {
        var docPath = "users/unauthenticated/projects/$projectId"
        return try {
            val uid = requireUserId()
            val projectRef = db.collection("users").document(uid).collection("projects").document(projectId)
            docPath = projectRef.path
            val clipsSnap = projectRef.collection("clips").get().await()
            val batch = db.batch()
            clipsSnap.documents.forEach { batch.delete(it.reference) }
            batch.delete(projectRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addClip(projectId: String, clip: TimelineClip): Result<String> {
        var docPath = "users/unauthenticated/projects/$projectId/clips"
        return try {
            val uid = requireUserId()
            val projectRef = db.collection("users").document(uid).collection("projects").document(projectId)
            val clipRef = projectRef.collection("clips").document()
            docPath = clipRef.path
            clipRef.set(clipToCreateMap(uid, clip)).await()
            Result.success(clipRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addClipsBatch(projectId: String, clips: List<TimelineClip>): Result<Unit> {
        var docPath = "users/unauthenticated/projects/$projectId/clips"
        return try {
            val uid = requireUserId()
            val projectRef = db.collection("users").document(uid).collection("projects").document(projectId)
            docPath = projectRef.path
            val batch = db.batch()
            clips.forEach { clip ->
                val clipRef = projectRef.collection("clips").document()
                batch.set(clipRef, clipToCreateMap(uid, clip))
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateClip(projectId: String, clip: TimelineClip): Result<Unit> {
        var docPath = "users/unauthenticated/projects/$projectId/clips/${clip.id}"
        return try {
            val uid = requireUserId()
            require(clip.id.isNotBlank()) { "El ID del clip no puede estar vacío." }
            val clipRef = db.collection("users").document(uid)
                .collection("projects").document(projectId)
                .collection("clips").document(clip.id)
            docPath = clipRef.path
            val payload = mutableMapOf<String, Any>(
                "title" to clip.title.trim().ifBlank { "Clip" }.take(80),
                "startMs" to clip.startMs.coerceIn(0L, 3600000L),
                "durationMs" to clip.durationMs.coerceIn(100L, 600000L),
                "colorHex" to clip.colorHex.take(16),
                "transitionType" to TransitionType.safeValueOf(clip.transitionType).name,
                "filterType" to FilterType.safeValueOf(clip.filterType).name,
                "speed" to clip.speed.coerceIn(0.25, 4.0),
                "volume" to clip.volume.coerceIn(0.0, 1.0),
                "textOverlay" to clip.textOverlay.take(300),
                "shape3d" to Shape3DType.safeValueOf(clip.shape3d).name,
                "startTransform" to clip.parsedStartTransform().toFirestoreMap(),
                "endTransform" to clip.parsedEndTransform().toFirestoreMap(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!clip.mediaUri.isNullOrBlank()) {
                payload["mediaUri"] = clip.mediaUri.take(1000)
            }
            clipRef.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteClip(projectId: String, clipId: String): Result<Unit> {
        var docPath = "users/unauthenticated/projects/$projectId/clips/$clipId"
        return try {
            val uid = requireUserId()
            val clipRef = db.collection("users").document(uid)
                .collection("projects").document(projectId)
                .collection("clips").document(clipId)
            docPath = clipRef.path
            clipRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordExport(
        projectTitle: String,
        format: ExportFormat,
        destination: ExportDestination,
        fileName: String,
        fileSizeBytes: Long
    ): Result<Unit> {
        var docPath = "users/unauthenticated/exports"
        return try {
            val uid = requireUserId()
            val exportRef = db.collection("users").document(uid).collection("exports").document()
            docPath = exportRef.path
            exportRef.set(
                mapOf(
                    "userId" to uid,
                    "projectTitle" to projectTitle.trim().ifBlank { "Proyecto" }.take(80),
                    "format" to format.name,
                    "destination" to destination.name,
                    "fileName" to fileName.trim().ifBlank { "export.${format.extension}" }.take(120),
                    "fileSizeBytes" to fileSizeBytes.coerceIn(0L, 2_000_000_000L),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    private fun clipToCreateMap(uid: String, clip: TimelineClip): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "userId" to uid,
            "trackType" to TrackType.safeValueOf(clip.trackType).name,
            "title" to clip.title.trim().ifBlank { "Clip" }.take(80),
            "startMs" to clip.startMs.coerceIn(0L, 3600000L),
            "durationMs" to clip.durationMs.coerceIn(100L, 600000L),
            "colorHex" to clip.colorHex.take(16),
            "transitionType" to TransitionType.safeValueOf(clip.transitionType).name,
            "filterType" to FilterType.safeValueOf(clip.filterType).name,
            "speed" to clip.speed.coerceIn(0.25, 4.0),
            "volume" to clip.volume.coerceIn(0.0, 1.0),
            "textOverlay" to clip.textOverlay.take(300),
            "mediaUri" to clip.mediaUri?.takeIf { it.isNotBlank() }?.take(1000),
            "shape3d" to Shape3DType.safeValueOf(clip.shape3d).name,
            "startTransform" to clip.parsedStartTransform().toFirestoreMap(),
            "endTransform" to clip.parsedEndTransform().toFirestoreMap(),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }

    private fun buildStarterClips(uid: String, templateId: String): List<TimelineClip> {
        return when (templateId) {
            "serie_3d" -> listOf(
                TimelineClip(
                    userId = uid,
                    trackType = TrackType.SCENE_3D.name,
                    title = "Protagonista 3D",
                    startMs = 0L,
                    durationMs = 5000L,
                    colorHex = "#6C5CE7",
                    transitionType = TransitionType.FADE.name,
                    filterType = FilterType.CINEMA.name,
                    shape3d = Shape3DType.CHARACTER.name,
                    startTransform = Transform3D(x = -0.8, y = 0.0, rotY = -30.0, scale = 1.0).toFirestoreMap(),
                    endTransform = Transform3D(x = 0.8, y = 0.2, rotY = 45.0, scale = 1.15).toFirestoreMap()
                ),
                TimelineClip(
                    userId = uid,
                    trackType = TrackType.SCENE_3D.name,
                    title = "Portal Toroide",
                    startMs = 3500L,
                    durationMs = 5500L,
                    colorHex = "#00D2D3",
                    transitionType = TransitionType.ZOOM.name,
                    filterType = FilterType.CYBERPUNK.name,
                    shape3d = Shape3DType.TORUS.name,
                    startTransform = Transform3D(x = 0.0, y = 0.0, rotX = 15.0, rotY = 0.0, scale = 0.7).toFirestoreMap(),
                    endTransform = Transform3D(x = 0.0, y = 0.0, rotX = 75.0, rotY = 360.0, scale = 1.4).toFirestoreMap()
                ),
                TimelineClip(
                    userId = uid,
                    trackType = TrackType.TEXT.name,
                    title = "Título Episodio",
                    startMs = 200L,
                    durationMs = 3500L,
                    colorHex = "#FECA57",
                    transitionType = TransitionType.SLIDE.name,
                    textOverlay = "EPISODIO 1: EL ORIGEN",
                    shape3d = Shape3DType.NONE.name
                ),
                TimelineClip(
                    userId = uid,
                    trackType = TrackType.AUDIO.name,
                    title = "Synth Cinematográfico",
                    startMs = 0L,
                    durationMs = 9000L,
                    colorHex = "#1DD1A1",
                    volume = 0.8,
                    shape3d = Shape3DType.NONE.name
                )
            )
            "short_viral" -> listOf(
                TimelineClip(
                    userId = uid,
                    trackType = TrackType.SCENE_3D.name,
                    title = "Cubo Neon Dinámico",
                    startMs = 0L,
                    durationMs = 6000L,
                    colorHex = "#FF79C6",
                    transitionType = TransitionType.ZOOM.name,
                    filterType = FilterType.CYBERPUNK.name,
                    shape3d = Shape3DType.CUBE.name,
                    startTransform = Transform3D(rotX = 15.0, rotY = 0.0, scale = 0.9).toFirestoreMap(),
                    endTransform = Transform3D(rotX = 45.0, rotY = 360.0, scale = 1.3).toFirestoreMap()
                ),
                TimelineClip(
                    userId = uid,
                    trackType = TrackType.TEXT.name,
                    title = "Hook Viral",
                    startMs = 0L,
                    durationMs = 4000L,
                    colorHex = "#FECA57",
                    transitionType = TransitionType.FADE.name,
                    textOverlay = "¡MIRÁ ESTA ANIMACIÓN 3D!",
                    shape3d = Shape3DType.NONE.name
                )
            )
            else -> listOf(
                TimelineClip(
                    userId = uid,
                    trackType = TrackType.SCENE_3D.name,
                    title = "Escena Inicial 3D",
                    startMs = 0L,
                    durationMs = 5000L,
                    colorHex = "#6C5CE7",
                    transitionType = TransitionType.FADE.name,
                    shape3d = Shape3DType.SPHERE.name,
                    startTransform = Transform3D(rotX = 20.0, rotY = 0.0).toFirestoreMap(),
                    endTransform = Transform3D(rotX = 20.0, rotY = 180.0).toFirestoreMap()
                )
            )
        }
    }
}
