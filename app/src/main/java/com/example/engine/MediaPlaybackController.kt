package com.example.engine

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.view.View
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.model.TimelineClip
import com.example.model.TrackType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

object MediaInspector {

    private val videoExtensions = setOf("mp4", "mov", "mkv", "webm", "3gp", "avi", "m4v")
    private val audioExtensions = setOf("mp3", "wav", "m4a", "aac", "ogg", "flac", "opus")

    fun isVideoUri(context: Context, uriStr: String?): Boolean {
        if (uriStr.isNullOrBlank()) return false
        val lower = uriStr.substringBefore('?').lowercase()
        val ext = lower.substringAfterLast('.', "")
        if (ext in videoExtensions) return true
        return try {
            val mime = context.contentResolver.getType(Uri.parse(uriStr))
            mime?.startsWith("video/", ignoreCase = true) == true
        } catch (_: Exception) {
            false
        }
    }

    fun isAudioUri(context: Context, uriStr: String?): Boolean {
        if (uriStr.isNullOrBlank()) return false
        val lower = uriStr.substringBefore('?').lowercase()
        val ext = lower.substringAfterLast('.', "")
        if (ext in audioExtensions) return true
        return try {
            val mime = context.contentResolver.getType(Uri.parse(uriStr))
            mime?.startsWith("audio/", ignoreCase = true) == true
        } catch (_: Exception) {
            false
        }
    }

    fun isVideoClip(context: Context, clip: TimelineClip): Boolean {
        if (clip.trackTypeEnum() != TrackType.VIDEO_IMAGE) return false
        val uri = clip.mediaUri ?: return false
        return isVideoUri(context, uri)
    }

    fun probeDurationMs(context: Context, uriStr: String?): Long? {
        if (uriStr.isNullOrBlank()) return null
        val retriever = MediaMetadataRetriever()
        return try {
            val uri = Uri.parse(uriStr)
            if (uri.scheme == "file" && uri.path != null) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            durStr?.toLongOrNull()?.takeIf { it in 500L..600_000L }
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }
}

@Stable
class StudioMediaPlaybackController(
    private val context: Context,
    private val scope: CoroutineScope
) {
    var hasPreparedLiveVideo by mutableStateOf(false)
        private set

    var activeLiveVideoClipId by mutableStateOf<String?>(null)
        private set

    private var textureView: TextureView? = null
    private var videoSurface: Surface? = null

    private var videoPlayer: MediaPlayer? = null
    private var videoPrepared = false
    private var loadedVideoClipId: String? = null
    private var loadedVideoUri: String? = null
    private var videoWidth: Int = 0
    private var videoHeight: Int = 0
    private var pendingVideoSeekMs: Int = 0
    private var latestIsPlaying: Boolean = false

    private var audioPlayer: MediaPlayer? = null
    private var audioPrepared = false
    private var loadedAudioClipId: String? = null
    private var loadedAudioUri: String? = null
    private var pendingAudioSeekMs: Int = 0

    private var synthJob: Job? = null
    private var activeSynthClipId: String? = null

    fun attachTextureView(view: TextureView) {
        if (textureView === view) return
        textureView = view
        view.isOpaque = false
        view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                videoSurface?.release()
                videoSurface = Surface(surface)
                try {
                    videoPlayer?.setSurface(videoSurface)
                } catch (_: Exception) {
                }
                applyVideoAspectTransform()
            }

            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                applyVideoAspectTransform()
            }

            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                try {
                    videoPlayer?.setSurface(null)
                } catch (_: Exception) {
                }
                videoSurface?.release()
                videoSurface = null
                return true
            }

            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
        }
        val st = view.surfaceTexture
        if (st != null) {
            videoSurface?.release()
            videoSurface = Surface(st)
            try {
                videoPlayer?.setSurface(videoSurface)
            } catch (_: Exception) {
            }
            applyVideoAspectTransform()
        }
    }

    fun sync(clips: List<TimelineClip>, playheadMs: Long, isPlaying: Boolean) {
        latestIsPlaying = isPlaying

        val activeVideoClip = clips.firstOrNull { clip ->
            clip.trackTypeEnum() == TrackType.VIDEO_IMAGE &&
                isPlayheadInside(clip, playheadMs) &&
                MediaInspector.isVideoClip(context, clip)
        }
        syncVideoClip(activeVideoClip, playheadMs, isPlaying)

        val activeAudioClip = clips.firstOrNull { clip ->
            clip.trackTypeEnum() == TrackType.AUDIO &&
                isPlayheadInside(clip, playheadMs)
        }
        syncAudioClip(activeAudioClip, playheadMs, isPlaying)
    }

    private fun isPlayheadInside(clip: TimelineClip, playheadMs: Long): Boolean {
        val speed = clip.speed.coerceAtLeast(0.25)
        val endMs = clip.startMs + (clip.durationMs / speed).toLong()
        return playheadMs in clip.startMs..endMs
    }

    private fun syncVideoClip(clip: TimelineClip?, playheadMs: Long, isPlaying: Boolean) {
        if (clip == null || clip.mediaUri.isNullOrBlank()) {
            pauseAndHideVideo()
            return
        }

        val uriStr = clip.mediaUri
        val speed = clip.speed.toFloat().coerceIn(0.25f, 3.0f)
        val vol = clip.volume.toFloat().coerceIn(0f, 1f)
        val localPosMs = (((playheadMs - clip.startMs).coerceAtLeast(0L)) * speed).toInt()

        if (loadedVideoClipId != clip.id || loadedVideoUri != uriStr) {
            loadVideoPlayer(clip.id, uriStr, localPosMs, vol, speed, isPlaying)
            return
        }

        textureView?.visibility = View.VISIBLE
        val player = videoPlayer ?: return
        if (!videoPrepared) {
            pendingVideoSeekMs = localPosMs
            return
        }

        activeLiveVideoClipId = clip.id
        hasPreparedLiveVideo = true

        try {
            player.setVolume(vol, vol)
            applySpeedIfNeeded(player, speed)

            val dur = player.duration.takeIf { it > 0 }
            val clampedTarget = if (dur != null) localPosMs % dur else localPosMs
            val diff = abs(player.currentPosition - clampedTarget)
            val threshold = if (isPlaying) 450 else 80
            if (diff > threshold) {
                player.seekTo(clampedTarget)
            }

            if (isPlaying && !player.isPlaying) {
                player.start()
            } else if (!isPlaying && player.isPlaying) {
                player.pause()
            }
        } catch (e: Exception) {
            Log.w(TAG, "syncVideoClip error", e)
        }
    }

    private fun loadVideoPlayer(
        clipId: String,
        uriStr: String,
        initialSeekMs: Int,
        volume: Float,
        speed: Float,
        shouldPlay: Boolean
    ) {
        releaseVideoPlayer()
        loadedVideoClipId = clipId
        loadedVideoUri = uriStr
        pendingVideoSeekMs = initialSeekMs
        videoPrepared = false
        hasPreparedLiveVideo = false
        activeLiveVideoClipId = null
        textureView?.visibility = View.VISIBLE

        val player = MediaPlayer()
        videoPlayer = player
        try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build()
            )
            setPlayerDataSource(player, uriStr)
            player.isLooping = true
            videoSurface?.let { player.setSurface(it) }

            player.setOnVideoSizeChangedListener { _, w, h ->
                videoWidth = w
                videoHeight = h
                applyVideoAspectTransform()
            }

            player.setOnPreparedListener { mp ->
                if (videoPlayer !== mp) return@setOnPreparedListener
                videoPrepared = true
                videoWidth = mp.videoWidth
                videoHeight = mp.videoHeight
                applyVideoAspectTransform()
                try {
                    mp.setVolume(volume, volume)
                    applySpeedIfNeeded(mp, speed)
                    val dur = mp.duration.takeIf { it > 0 }
                    val target = if (dur != null) pendingVideoSeekMs % dur else pendingVideoSeekMs
                    mp.seekTo(target)
                    hasPreparedLiveVideo = true
                    activeLiveVideoClipId = loadedVideoClipId
                    if (latestIsPlaying || shouldPlay) {
                        mp.start()
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Video onPrepared error", e)
                }
            }

            player.setOnErrorListener { _, what, extra ->
                Log.w(TAG, "Video MediaPlayer error what=$what extra=$extra uri=$uriStr")
                hasPreparedLiveVideo = false
                activeLiveVideoClipId = null
                true
            }

            player.prepareAsync()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to prepare video player for $uriStr", e)
            releaseVideoPlayer()
        }
    }

    private fun pauseAndHideVideo() {
        hasPreparedLiveVideo = false
        activeLiveVideoClipId = null
        textureView?.visibility = View.INVISIBLE
        try {
            if (videoPrepared && videoPlayer?.isPlaying == true) {
                videoPlayer?.pause()
            }
        } catch (_: Exception) {
        }
    }

    private fun applyVideoAspectTransform() {
        val tv = textureView ?: return
        val vw = tv.width.toFloat()
        val vh = tv.height.toFloat()
        if (vw <= 0f || vh <= 0f || videoWidth <= 0 || videoHeight <= 0) return

        val viewRatio = vw / vh
        val videoRatio = videoWidth.toFloat() / videoHeight.toFloat()
        val scaleX: Float
        val scaleY: Float
        if (videoRatio > viewRatio) {
            scaleX = videoRatio / viewRatio
            scaleY = 1f
        } else {
            scaleX = 1f
            scaleY = viewRatio / videoRatio
        }
        val matrix = Matrix()
        matrix.setScale(scaleX, scaleY, vw / 2f, vh / 2f)
        tv.setTransform(matrix)
    }

    private fun syncAudioClip(clip: TimelineClip?, playheadMs: Long, isPlaying: Boolean) {
        if (clip == null) {
            pauseAudioFilePlayer()
            stopSynthPlayback()
            return
        }

        val uriStr = clip.mediaUri
        if (uriStr.isNullOrBlank()) {
            // Built-in synthesized audio track
            pauseAudioFilePlayer()
            if (isPlaying) {
                startOrKeepSynthPlayback(clip)
            } else {
                stopSynthPlayback()
            }
            return
        }

        // Imported audio file (MP3, WAV, M4A, Drive audio, etc.)
        stopSynthPlayback()
        val speed = clip.speed.toFloat().coerceIn(0.25f, 3.0f)
        val vol = clip.volume.toFloat().coerceIn(0f, 1f)
        val localPosMs = (((playheadMs - clip.startMs).coerceAtLeast(0L)) * speed).toInt()

        if (loadedAudioClipId != clip.id || loadedAudioUri != uriStr) {
            loadAudioPlayer(clip.id, uriStr, localPosMs, vol, speed, isPlaying)
            return
        }

        val player = audioPlayer ?: return
        if (!audioPrepared) {
            pendingAudioSeekMs = localPosMs
            return
        }

        try {
            player.setVolume(vol, vol)
            applySpeedIfNeeded(player, speed)

            val dur = player.duration.takeIf { it > 0 }
            val clampedTarget = if (dur != null) localPosMs % dur else localPosMs
            val diff = abs(player.currentPosition - clampedTarget)
            val threshold = if (isPlaying) 450 else 120
            if (diff > threshold) {
                player.seekTo(clampedTarget)
            }

            if (isPlaying && !player.isPlaying) {
                player.start()
            } else if (!isPlaying && player.isPlaying) {
                player.pause()
            }
        } catch (e: Exception) {
            Log.w(TAG, "syncAudioClip error", e)
        }
    }

    private fun loadAudioPlayer(
        clipId: String,
        uriStr: String,
        initialSeekMs: Int,
        volume: Float,
        speed: Float,
        shouldPlay: Boolean
    ) {
        releaseAudioPlayer()
        loadedAudioClipId = clipId
        loadedAudioUri = uriStr
        pendingAudioSeekMs = initialSeekMs
        audioPrepared = false

        val player = MediaPlayer()
        audioPlayer = player
        try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            setPlayerDataSource(player, uriStr)
            player.isLooping = true

            player.setOnPreparedListener { mp ->
                if (audioPlayer !== mp) return@setOnPreparedListener
                audioPrepared = true
                try {
                    mp.setVolume(volume, volume)
                    applySpeedIfNeeded(mp, speed)
                    val dur = mp.duration.takeIf { it > 0 }
                    val target = if (dur != null) pendingAudioSeekMs % dur else pendingAudioSeekMs
                    if (target > 0) mp.seekTo(target)
                    if (latestIsPlaying || shouldPlay) {
                        mp.start()
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Audio onPrepared error", e)
                }
            }

            player.setOnErrorListener { _, what, extra ->
                Log.w(TAG, "Audio MediaPlayer error what=$what extra=$extra uri=$uriStr")
                true
            }

            player.prepareAsync()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to prepare audio player for $uriStr", e)
            releaseAudioPlayer()
        }
    }

    private fun setPlayerDataSource(player: MediaPlayer, uriStr: String) {
        val uri = Uri.parse(uriStr)
        if (uri.scheme == "file" && uri.path != null) {
            val file = File(uri.path!!)
            if (file.exists()) {
                player.setDataSource(file.absolutePath)
                return
            }
        }
        player.setDataSource(context, uri)
    }

    private fun applySpeedIfNeeded(player: MediaPlayer, speed: Float) {
        try {
            val currentSpeed = player.playbackParams.speed
            if (abs(currentSpeed - speed) > 0.03f) {
                val params = PlaybackParams().setSpeed(speed)
                player.playbackParams = params
            }
        } catch (_: Exception) {
        }
    }

    private fun pauseAudioFilePlayer() {
        try {
            if (audioPrepared && audioPlayer?.isPlaying == true) {
                audioPlayer?.pause()
            }
        } catch (_: Exception) {
        }
    }

    private fun startOrKeepSynthPlayback(clip: TimelineClip) {
        if (synthJob?.isActive == true && activeSynthClipId == clip.id) return
        stopSynthPlayback()
        activeSynthClipId = clip.id
        val titleLower = clip.title.lowercase()
        val notes = when {
            titleLower.contains("lo-fi") -> doubleArrayOf(261.63, 311.13, 392.0, 466.16)
            titleLower.contains("cyber") -> doubleArrayOf(146.83, 220.0, 293.66, 349.23, 440.0)
            titleLower.contains("suspenso") -> doubleArrayOf(130.81, 138.59, 196.0, 207.65)
            else -> doubleArrayOf(220.0, 277.18, 329.63, 440.0, 554.37, 659.25)
        }
        val volume = clip.volume.toFloat().coerceIn(0f, 1f)
        val speed = clip.speed.coerceIn(0.25, 3.0)

        synthJob = scope.launch(Dispatchers.Default) {
            val sampleRate = 22050
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            var track: AudioTrack? = null
            try {
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                track.play()
                val chunkSamples = 1024
                val buffer = ShortArray(chunkSamples)
                var sampleIndex = 0L

                while (isActive) {
                    for (i in 0 until chunkSamples) {
                        val tSec = sampleIndex.toDouble() / sampleRate
                        val noteIdx = ((tSec * 2.5 * speed).toInt()) % notes.size
                        val f = notes[noteIdx]
                        val env = 0.7 + 0.3 * sin(2.0 * PI * 2.5 * speed * tSec)
                        val wave = (sin(2.0 * PI * f * tSec) * 0.24 + sin(2.0 * PI * (f * 0.5) * tSec) * 0.14) * env * volume
                        buffer[i] = (wave.coerceIn(-0.9, 0.9) * 32767.0).toInt().toShort()
                        sampleIndex++
                    }
                    track.write(buffer, 0, chunkSamples)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Synth AudioTrack error", e)
            } finally {
                try {
                    track?.pause()
                    track?.flush()
                    track?.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun stopSynthPlayback() {
        synthJob?.cancel()
        synthJob = null
        activeSynthClipId = null
    }

    private fun releaseVideoPlayer() {
        hasPreparedLiveVideo = false
        activeLiveVideoClipId = null
        videoPrepared = false
        loadedVideoClipId = null
        loadedVideoUri = null
        try {
            videoPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            videoPlayer?.release()
        } catch (_: Exception) {
        }
        videoPlayer = null
    }

    private fun releaseAudioPlayer() {
        audioPrepared = false
        loadedAudioClipId = null
        loadedAudioUri = null
        try {
            audioPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            audioPlayer?.release()
        } catch (_: Exception) {
        }
        audioPlayer = null
    }

    fun release() {
        stopSynthPlayback()
        releaseVideoPlayer()
        releaseAudioPlayer()
        videoSurface?.release()
        videoSurface = null
        textureView = null
    }

    companion object {
        private const val TAG = "MediaPlaybackCtrl"
    }
}
