package com.example.data.drive

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.activity.result.IntentSenderRequest
import com.example.data.firebase.findActivity
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class DriveFileItem(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val modifiedTime: String
) {
    val isAudio: Boolean
        get() = mimeType.startsWith("audio/") ||
            name.endsWith(".mp3", ignoreCase = true) ||
            name.endsWith(".wav", ignoreCase = true)

    val isVideo: Boolean
        get() = mimeType.startsWith("video/") ||
            name.endsWith(".mp4", ignoreCase = true)

    val isImage: Boolean
        get() = mimeType.startsWith("image/") ||
            name.endsWith(".png", ignoreCase = true) ||
            name.endsWith(".jpg", ignoreCase = true) ||
            name.endsWith(".jpeg", ignoreCase = true) ||
            name.endsWith(".webp", ignoreCase = true)

    val friendlyType: String
        get() = when {
            isVideo -> "Video"
            isImage -> "Imagen"
            isAudio -> "Audio"
            name.endsWith(".obj", true) || name.endsWith(".gltf", true) -> "Modelo 3D"
            else -> "Archivo"
        }
}

data class DriveUploadResult(
    val fileId: String,
    val fileName: String,
    val webViewLink: String?
)

sealed interface DriveAuthOutcome {
    data class Authorized(val accessToken: String) : DriveAuthOutcome
    data class NeedsConsent(val intentSenderRequest: IntentSenderRequest) : DriveAuthOutcome
    data class Failed(val message: String) : DriveAuthOutcome
}

class DriveUnauthorizedException : Exception("El permiso de Google Drive expiró. Volvé a conectar tu cuenta.")

object GoogleDriveManager {

    private const val TAG = "GoogleDriveManager"

    private val DRIVE_SCOPES = listOf(
        Scope("https://www.googleapis.com/auth/drive.readonly"),
        Scope("https://www.googleapis.com/auth/drive.file")
    )

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    suspend fun requestDriveAuthorization(context: Context): DriveAuthOutcome {
        val activity: Activity = context.findActivity()
            ?: return DriveAuthOutcome.Failed("No se pudo abrir la pantalla de permisos de Google Drive.")
        return try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(DRIVE_SCOPES)
                .build()
            val result = Identity.getAuthorizationClient(activity)
                .authorize(request)
                .await()
            if (result.hasResolution()) {
                val pendingIntent = result.pendingIntent
                    ?: return DriveAuthOutcome.Failed("Google Drive no devolvió una pantalla de autorización.")
                DriveAuthOutcome.NeedsConsent(
                    IntentSenderRequest.Builder(pendingIntent).build()
                )
            } else {
                val token = result.accessToken
                if (token.isNullOrBlank()) {
                    DriveAuthOutcome.Failed("No se obtuvo el token de acceso de Google Drive.")
                } else {
                    DriveAuthOutcome.Authorized(token)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Drive authorization error", e)
            DriveAuthOutcome.Failed(
                e.localizedMessage ?: "No se pudo conectar con Google Drive."
            )
        }
    }

    fun extractTokenFromConsentResult(context: Context, data: Intent?): Result<String> {
        val activity = context.findActivity()
            ?: return Result.failure(IllegalStateException("Actividad no disponible."))
        return try {
            val authResult = Identity.getAuthorizationClient(activity)
                .getAuthorizationResultFromIntent(data)
            val token = authResult.accessToken
            if (token.isNullOrBlank()) {
                Result.failure(IllegalStateException("No se concedió acceso a Google Drive."))
            } else {
                Result.success(token)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun listMyDriveFiles(
        accessToken: String,
        searchQuery: String = ""
    ): List<DriveFileItem> = withContext(Dispatchers.IO) {
        val baseQ = "trashed = false and mimeType != 'application/vnd.google-apps.folder'"
        val escaped = searchQuery.trim().replace("'", "\\'")
        val q = if (escaped.isNotBlank()) "$baseQ and name contains '$escaped'" else baseQ
        val encodedQ = URLEncoder.encode(q, "UTF-8")
        val url = "https://www.googleapis.com/drive/v3/files" +
            "?q=$encodedQ" +
            "&pageSize=40" +
            "&orderBy=modifiedTime%20desc" +
            "&fields=files(id,name,mimeType,size,modifiedTime)"

        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        httpClient.newCall(req).execute().use { resp ->
            if (resp.code == 401 || resp.code == 403) {
                throw DriveUnauthorizedException()
            }
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Error al leer Google Drive (${resp.code}).")
            }
            val root = JSONObject(body)
            val filesArr = root.optJSONArray("files") ?: return@withContext emptyList()
            buildList {
                for (i in 0 until filesArr.length()) {
                    val obj = filesArr.getJSONObject(i)
                    add(
                        DriveFileItem(
                            id = obj.optString("id"),
                            name = obj.optString("name", "Archivo sin nombre"),
                            mimeType = obj.optString("mimeType", "application/octet-stream"),
                            sizeBytes = obj.optString("size", "0").toLongOrNull() ?: 0L,
                            modifiedTime = obj.optString("modifiedTime", "")
                        )
                    )
                }
            }
        }
    }

    suspend fun downloadDriveFileToCache(
        context: Context,
        accessToken: String,
        item: DriveFileItem
    ): String = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "drive_cache").apply { mkdirs() }
        val safeName = item.name.replace(Regex("[^a-zA-Z0-9._\\-]"), "_").ifBlank { item.id }
        val target = File(dir, "${item.id.take(10)}_$safeName")

        val url = "https://www.googleapis.com/drive/v3/files/${URLEncoder.encode(item.id, "UTF-8")}?alt=media"
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        httpClient.newCall(req).execute().use { resp ->
            if (resp.code == 401 || resp.code == 403) {
                throw DriveUnauthorizedException()
            }
            if (!resp.isSuccessful) {
                throw IllegalStateException("No se pudo descargar '${item.name}' desde Drive (${resp.code}).")
            }
            val stream = resp.body?.byteStream()
                ?: throw IllegalStateException("El archivo de Drive está vacío.")
            FileOutputStream(target).use { out ->
                stream.copyTo(out)
            }
        }
        Uri.fromFile(target).toString()
    }

    suspend fun uploadFileToDrive(
        accessToken: String,
        localFile: File,
        fileName: String,
        mimeType: String
    ): DriveUploadResult = withContext(Dispatchers.IO) {
        val metadataJson = JSONObject().apply {
            put("name", fileName)
            put("mimeType", mimeType)
        }.toString()

        val multipartBody = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(metadataJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .addPart(localFile.asRequestBody(mimeType.toMediaTypeOrNull()))
            .build()

        val req = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,webViewLink")
            .header("Authorization", "Bearer $accessToken")
            .post(multipartBody)
            .build()

        httpClient.newCall(req).execute().use { resp ->
            if (resp.code == 401 || resp.code == 403) {
                throw DriveUnauthorizedException()
            }
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Error al subir a Google Drive (${resp.code}).")
            }
            val json = JSONObject(body)
            DriveUploadResult(
                fileId = json.optString("id"),
                fileName = json.optString("name", fileName),
                webViewLink = json.optString("webViewLink").takeIf { it.isNotBlank() }
            )
        }
    }
}
