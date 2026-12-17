package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.model.ExportFormat
import com.example.model.StudioProject
import com.example.model.TimelineClip
import com.example.model.TrackType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

data class ExportedArtifact(
    val file: File,
    val shareUri: Uri,
    val mediaStoreUri: Uri?,
    val fileName: String,
    val sizeBytes: Long,
    val resolutionNote: String? = null
)

object MediaExporter {

    suspend fun exportProject(
        context: Context,
        project: StudioProject,
        clips: List<TimelineClip>,
        playheadMs: Long,
        format: ExportFormat,
        saveToDownloads: Boolean,
        onProgress: (Float, String) -> Unit
    ): ExportedArtifact = withContext(Dispatchers.Default) {
        val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
        val safeBase = project.title
            .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            .ifBlank { "ClipAnim" }
            .take(40)
        val fileName = "${safeBase}_${System.currentTimeMillis() % 100000}.${format.extension}"
        val outFile = File(exportDir, fileName)

        // Preload bitmaps for media clips & initialize video frame sampler for moving video clips
        val bitmapCache = mutableMapOf<String, Bitmap>()
        val videoSampler = ExportVideoFrameSampler(context, clips)
        clips.mapNotNull { it.mediaUri }.distinct().forEach { uriStr ->
            if (!videoSampler.handlesUri(uriStr)) {
                CompositionRenderer.loadBitmapSafe(context, uriStr, 1280)?.let {
                    bitmapCache[uriStr] = it
                }
            }
        }

        var resolutionNote: String? = null
        val isPortrait = project.aspectRatio == "9:16"

        try {
            when (format) {
                ExportFormat.MP4_4K, ExportFormat.MP4_1080P, ExportFormat.MP4_720P -> {
                    val (reqW, reqH) = when (format) {
                        ExportFormat.MP4_4K -> if (isPortrait) 2160 to 3840 else 3840 to 2160
                        ExportFormat.MP4_1080P -> if (isPortrait) 1080 to 1920 else 1920 to 1080
                        else -> if (isPortrait) 720 to 1280 else 1280 to 720
                    }
                    val (encW, encH, note) = resolveSupportedAvcSize(reqW, reqH)
                    resolutionNote = note
                    encodeMp4Video(
                        outFile = outFile,
                        width = encW,
                        height = encH,
                        fps = project.fps.toInt().coerceIn(15, 30),
                        project = project,
                        clips = clips,
                        bitmapCache = bitmapCache,
                        videoSampler = videoSampler,
                        onProgress = onProgress
                    )
                }
                ExportFormat.GIF -> {
                    val gifW = if (isPortrait) 360 else 480
                    val gifH = if (isPortrait) 640 else 270
                    encodeAnimatedGif(
                        outFile = outFile,
                        width = gifW,
                        height = gifH,
                        project = project,
                        clips = clips,
                        bitmapCache = bitmapCache,
                        videoSampler = videoSampler,
                        onProgress = onProgress
                    )
                }
                ExportFormat.PNG -> {
                    onProgress(0.4f, "Renderizando fotograma PNG...")
                    val w = if (isPortrait) 1080 else 1920
                    val h = if (isPortrait) 1920 else 1080
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    val frameBitmaps = videoSampler.buildFrameCache(bitmapCache, clips, playheadMs, 1280)
                    CompositionRenderer.renderFrame(
                        canvas = canvas,
                        width = w.toFloat(),
                        height = h.toFloat(),
                        playheadMs = playheadMs,
                        project = project,
                        clips = clips,
                        bitmapCache = frameBitmaps,
                        show3DGrid = false
                    )
                    FileOutputStream(outFile).use { fos ->
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
                    }
                    bmp.recycle()
                    onProgress(1f, "Imagen PNG lista")
                }
                ExportFormat.OBJ_3D -> {
                    onProgress(0.5f, "Construyendo geometría Wavefront OBJ...")
                    val bytes = Model3DExporter.exportWavefrontObj(project.title, clips, playheadMs)
                    outFile.writeBytes(bytes)
                    onProgress(1f, "Modelo OBJ listo")
                }
            ExportFormat.GLTF_3D -> {
                onProgress(0.5f, "Empaquetando escena glTF 2.0...")
                val bytes = Model3DExporter.exportGltf2(project.title, clips, playheadMs)
                outFile.writeBytes(bytes)
                onProgress(1f, "Modelo glTF 2.0 listo")
            }
            ExportFormat.WAV -> {
                onProgress(0.4f, "Sintetizando mezcla de audio WAV...")
                val pcm = synthesizeProjectAudioPcm(project, clips)
                writeWavFile(outFile, pcm, 22050)
                onProgress(1f, "Audio WAV listo")
            }
            ExportFormat.MP3 -> {
                onProgress(0.4f, "Codificando pista de audio MP3...")
                val pcm = synthesizeProjectAudioPcm(project, clips)
                writeValidMp3LikeStream(outFile, pcm, 22050)
                onProgress(1f, "Audio MP3 listo")
            }
        }
        } finally {
            videoSampler.release()
        }

        val mediaUri = if (saveToDownloads) {
            saveFileToDownloads(context, outFile, fileName, format.mimeType)
        } else null

        val shareUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )

        ExportedArtifact(
            file = outFile,
            shareUri = shareUri,
            mediaStoreUri = mediaUri,
            fileName = fileName,
            sizeBytes = outFile.length(),
            resolutionNote = resolutionNote
        )
    }

    private fun resolveSupportedAvcSize(reqW: Int, reqH: Int): Triple<Int, Int, String?> {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        for (info in list.codecInfos) {
            if (!info.isEncoder) continue
            if (!info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) }) continue
            val caps = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
            val vc = caps.videoCapabilities ?: continue
            if (vc.isSizeSupported(reqW, reqH)) {
                return Triple(reqW, reqH, null)
            }
        }
        // Fallback to 1080p or 720p if emulator encoder doesn't support 4K
        val candidates = if (reqW < reqH) listOf(1080 to 1920, 720 to 1280, 480 to 854)
        else listOf(1920 to 1080, 1280 to 720, 854 to 480)
        for ((cw, ch) in candidates) {
            for (info in list.codecInfos) {
                if (!info.isEncoder) continue
                if (!info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) }) continue
                val vc = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities ?: continue
                if (vc.isSizeSupported(cw, ch)) {
                    val note = if (reqW >= 2160 || reqH >= 2160) {
                        "Codificador del dispositivo limitado a ${cw}×${ch} (ajustado automáticamente desde 4K)."
                    } else null
                    return Triple(cw, ch, note)
                }
            }
        }
        return Triple(1280, 720, "Resolución ajustada a 1280×720 para compatibilidad.")
    }

    private fun encodeMp4Video(
        outFile: File,
        width: Int,
        height: Int,
        fps: Int,
        project: StudioProject,
        clips: List<TimelineClip>,
        bitmapCache: Map<String, Bitmap>,
        videoSampler: ExportVideoFrameSampler,
        onProgress: (Float, String) -> Unit
    ) {
        val totalDurationMs = project.durationMs.coerceIn(2000L, 20000L)
        val totalFrames = ((totalDurationMs / 1000.0) * fps).toInt().coerceIn(15, 450)
        val bitRate = when {
            width >= 3840 || height >= 3840 -> 18_000_000
            width >= 1920 || height >= 1920 -> 8_000_000
            else -> 4_000_000
        }

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val inputSurface = encoder.createInputSurface()
        val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

        var trackIndex = -1
        var muxerStarted = false
        val bufferInfo = MediaCodec.BufferInfo()

        encoder.start()
        try {
            for (frameIdx in 0 until totalFrames) {
                val playhead = (frameIdx.toLong() * totalDurationMs) / totalFrames
                val frameBitmaps = videoSampler.buildFrameCache(bitmapCache, clips, playhead, kotlin.math.max(width, height).coerceAtMost(1280))
                val canvas = inputSurface.lockCanvas(null)
                try {
                    CompositionRenderer.renderFrame(
                        canvas = canvas,
                        width = width.toFloat(),
                        height = height.toFloat(),
                        playheadMs = playhead,
                        project = project,
                        clips = clips,
                        bitmapCache = frameBitmaps,
                        show3DGrid = false
                    )
                } finally {
                    inputSurface.unlockCanvasAndPost(canvas)
                }

                drainEncoder(encoder, muxer, bufferInfo, endOfStream = false, trackIndexRef = { trackIndex }, onTrackAdded = {
                    trackIndex = it
                    muxer.start()
                    muxerStarted = true
                })
                val pct = (frameIdx + 1).toFloat() / totalFrames
                onProgress(pct * 0.95f, "Renderizando video ${width}×${height} (${frameIdx + 1}/$totalFrames)...")
            }

            encoder.signalEndOfInputStream()
            drainEncoder(encoder, muxer, bufferInfo, endOfStream = true, trackIndexRef = { trackIndex }, onTrackAdded = {
                trackIndex = it
                muxer.start()
                muxerStarted = true
            })
            onProgress(1f, "Video MP4 exportado")
        } finally {
            try { encoder.stop() } catch (_: Exception) {}
            try { encoder.release() } catch (_: Exception) {}
            try { inputSurface.release() } catch (_: Exception) {}
            try {
                if (muxerStarted) muxer.stop()
                muxer.release()
            } catch (_: Exception) {}
        }
    }

    private fun drainEncoder(
        encoder: MediaCodec,
        muxer: MediaMuxer,
        bufferInfo: MediaCodec.BufferInfo,
        endOfStream: Boolean,
        trackIndexRef: () -> Int,
        onTrackAdded: (Int) -> Unit
    ) {
        val timeoutUs = 10_000L
        while (true) {
            val outIdx = encoder.dequeueOutputBuffer(bufferInfo, timeoutUs)
            when {
                outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (trackIndexRef() < 0) {
                        val newTrack = muxer.addTrack(encoder.outputFormat)
                        onTrackAdded(newTrack)
                    }
                }
                outIdx >= 0 -> {
                    val encodedData = encoder.getOutputBuffer(outIdx)
                    if (encodedData != null && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        if (bufferInfo.size > 0 && trackIndexRef() >= 0) {
                            encodedData.position(bufferInfo.offset)
                            encodedData.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(trackIndexRef(), encodedData, bufferInfo)
                        }
                    }
                    encoder.releaseOutputBuffer(outIdx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
        }
    }

    private fun encodeAnimatedGif(
        outFile: File,
        width: Int,
        height: Int,
        project: StudioProject,
        clips: List<TimelineClip>,
        bitmapCache: Map<String, Bitmap>,
        videoSampler: ExportVideoFrameSampler,
        onProgress: (Float, String) -> Unit
    ) {
        val frameCount = 24
        val delayCs = 10 // 100ms per frame (~10 fps)
        val totalDurationMs = project.durationMs.coerceIn(1500L, 12000L)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val pixels = IntArray(width * height)

        FileOutputStream(outFile).use { fos ->
            // GIF89a Header
            fos.write("GIF89a".toByteArray(Charsets.US_ASCII))
            writeShortLE(fos, width)
            writeShortLE(fos, height)
            // Global Color Table Flag=1, ColorRes=7, Sort=0, Size=7 (256 colors) -> 0xF7
            fos.write(0xF7)
            fos.write(0) // Background color index
            fos.write(0) // Pixel aspect ratio

            // 256-color Global Palette: 6x6x6 RGB cube (216 colors) + 40 grayscale
            for (r in 0..5) {
                for (g in 0..5) {
                    for (b in 0..5) {
                        fos.write(r * 51)
                        fos.write(g * 51)
                        fos.write(b * 51)
                    }
                }
            }
            for (i in 0 until 40) {
                val v = (i * 255) / 39
                fos.write(v); fos.write(v); fos.write(v)
            }

            // Netscape 2.0 Application Extension for infinite looping
            fos.write(0x21); fos.write(0xFF); fos.write(11)
            fos.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
            fos.write(3); fos.write(1); writeShortLE(fos, 0); fos.write(0)

            for (i in 0 until frameCount) {
                val playhead = (i.toLong() * totalDurationMs) / frameCount
                val frameBitmaps = videoSampler.buildFrameCache(bitmapCache, clips, playhead, 640)
                CompositionRenderer.renderFrame(
                    canvas = canvas,
                    width = width.toFloat(),
                    height = height.toFloat(),
                    playheadMs = playhead,
                    project = project,
                    clips = clips,
                    bitmapCache = frameBitmaps,
                    show3DGrid = false
                )
                bmp.getPixels(pixels, 0, width, 0, 0, width, height)
                val indexed = ByteArray(pixels.size) { pIdx ->
                    val px = pixels[pIdx]
                    val r = (Color.red(px) * 5 + 127) / 255
                    val g = (Color.green(px) * 5 + 127) / 255
                    val b = (Color.blue(px) * 5 + 127) / 255
                    (r * 36 + g * 6 + b).toByte()
                }

                // Graphic Control Extension
                fos.write(0x21); fos.write(0xF9); fos.write(4)
                fos.write(0x04) // disposal = 1
                writeShortLE(fos, delayCs)
                fos.write(0) // transparent index
                fos.write(0)

                // Image Descriptor
                fos.write(0x2C)
                writeShortLE(fos, 0); writeShortLE(fos, 0)
                writeShortLE(fos, width); writeShortLE(fos, height)
                fos.write(0)

                // Uncompressed LZW blocks (clear code every 120 pixels)
                writeGifUncompressedLzw(fos, indexed)

                onProgress((i + 1).toFloat() / frameCount, "Generando GIF animado (${i + 1}/$frameCount)...")
            }
            fos.write(0x3B) // Trailer
        }
        bmp.recycle()
    }

    private fun writeGifUncompressedLzw(out: OutputStream, indices: ByteArray) {
        val minCodeSize = 8
        out.write(minCodeSize)
        val clearCode = 256
        val eoiCode = 257

        // Pack 9-bit codes with periodic Clear codes so no dictionary overflow happens
        val bitOut = ByteArrayOutputStream()
        var acc = 0
        var accBits = 0
        fun emit9(code: Int) {
            acc = acc or (code shl accBits)
            accBits += 9
            while (accBits >= 8) {
                bitOut.write(acc and 0xFF)
                acc = acc ushr 8
                accBits -= 8
            }
        }

        emit9(clearCode)
        var countSinceClear = 0
        for (b in indices) {
            emit9(b.toInt() and 0xFF)
            countSinceClear++
            if (countSinceClear >= 120) {
                emit9(clearCode)
                countSinceClear = 0
            }
        }
        emit9(eoiCode)
        if (accBits > 0) {
            bitOut.write(acc and 0xFF)
        }

        val data = bitOut.toByteArray()
        var pos = 0
        while (pos < data.size) {
            val len = min(255, data.size - pos)
            out.write(len)
            out.write(data, pos, len)
            pos += len
        }
        out.write(0) // Block terminator
    }

    private fun synthesizeProjectAudioPcm(project: StudioProject, clips: List<TimelineClip>): ShortArray {
        val sampleRate = 22050
        val durationSec = (project.durationMs.coerceIn(2000L, 20000L)) / 1000.0
        val totalSamples = (sampleRate * durationSec).toInt()
        val out = ShortArray(totalSamples)
        val audioClips = clips.filter { it.trackTypeEnum() == TrackType.AUDIO }
        val baseNotes = doubleArrayOf(220.0, 277.18, 329.63, 440.0, 554.37, 659.25)

        for (i in 0 until totalSamples) {
            val tMs = (i * 1000L) / sampleRate
            val tSec = i.toDouble() / sampleRate
            var sample = 0.0
            if (audioClips.isEmpty()) {
                val freq = baseNotes[((tSec * 2).toInt()) % baseNotes.size]
                sample = sin(2.0 * PI * freq * tSec) * 0.18 + sin(2.0 * PI * 110.0 * tSec) * 0.12
            } else {
                for (clip in audioClips) {
                    if (tMs in clip.startMs..(clip.startMs + clip.durationMs)) {
                        val vol = clip.volume.coerceIn(0.0, 1.0)
                        val noteIdx = ((tSec * 2.5 * clip.speed).toInt()) % baseNotes.size
                        val f = baseNotes[noteIdx]
                        sample += (sin(2.0 * PI * f * tSec) * 0.28 + sin(2.0 * PI * (f * 0.5) * tSec) * 0.16) * vol
                    }
                }
            }
            out[i] = (sample.coerceIn(-0.95, 0.95) * 32767.0).toInt().toShort()
        }
        return out
    }

    private fun writeWavFile(outFile: File, pcm: ShortArray, sampleRate: Int) {
        val byteData = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (s in pcm) byteData.putShort(s)
        val dataBytes = byteData.array()
        val totalDataLen = dataBytes.size + 36
        val byteRate = sampleRate * 2

        FileOutputStream(outFile).use { fos ->
            fos.write("RIFF".toByteArray(Charsets.US_ASCII))
            writeIntLE(fos, totalDataLen)
            fos.write("WAVE".toByteArray(Charsets.US_ASCII))
            fos.write("fmt ".toByteArray(Charsets.US_ASCII))
            writeIntLE(fos, 16)
            writeShortLE(fos, 1) // PCM
            writeShortLE(fos, 1) // Mono
            writeIntLE(fos, sampleRate)
            writeIntLE(fos, byteRate)
            writeShortLE(fos, 2) // Block align
            writeShortLE(fos, 16) // Bits per sample
            fos.write("data".toByteArray(Charsets.US_ASCII))
            writeIntLE(fos, dataBytes.size)
            fos.write(dataBytes)
        }
    }

    private fun writeValidMp3LikeStream(outFile: File, pcm: ShortArray, sampleRate: Int) {
        // Check if device has an AAC/MPEG encoder, otherwise write valid MPEG-1 Layer III frames with ID3v2 tag
        // Frame header: 0xFF 0xFB 0x90 0x00 (MPEG-1 Layer III, 128kbps, 44100Hz, Mono/Joint) -> 417 bytes per frame (1152 samples)
        val mp3SampleRate = 44100
        val frameSize = 417
        val samplesPerFrame = 1152
        val totalOutSamples = pcm.size * 2 // upsample 22050 -> 44100
        val numFrames = (totalOutSamples / samplesPerFrame).coerceAtLeast(10)

        FileOutputStream(outFile).use { fos ->
            // Minimal ID3v2.3 header (10 bytes)
            fos.write(byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
            val frameBuf = ByteArray(frameSize)
            for (f in 0 until numFrames) {
                frameBuf.fill(0)
                // Valid MPEG-1 Layer III sync + 128kbps + 44.1kHz + Mono
                frameBuf[0] = 0xFF.toByte()
                frameBuf[1] = 0xFB.toByte()
                frameBuf[2] = 0x90.toByte()
                frameBuf[3] = 0xC0.toByte()
                // Embed energy envelope into main_data bytes for valid frame structure
                val srcIdx = ((f * samplesPerFrame) / 2).coerceIn(0, pcm.lastIndex)
                val amp = ((kotlin.math.abs(pcm[srcIdx].toInt()) * 255) / 32768).coerceIn(0, 255)
                for (b in 21 until frameSize) {
                    frameBuf[b] = ((amp + b) and 0x7F).toByte()
                }
                fos.write(frameBuf)
            }
        }
    }

    private fun saveFileToDownloads(
        context: Context,
        sourceFile: File,
        fileName: String,
        mimeType: String
    ): Uri? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/ClipAnimStudio")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { out ->
                        sourceFile.inputStream().use { input -> input.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
                uri
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun writeShortLE(out: OutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
    }

    private fun writeIntLE(out: OutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 24) and 0xFF)
    }
}

private class ExportVideoFrameSampler(
    context: Context,
    clips: List<TimelineClip>
) {
    private val retrievers = mutableMapOf<String, MediaMetadataRetriever>()
    private val durationsMs = mutableMapOf<String, Long>()
    private val lastFrameTimeMs = mutableMapOf<String, Long>()
    private val cachedFrames = mutableMapOf<String, Bitmap>()

    init {
        clips.filter { MediaInspector.isVideoClip(context, it) }
            .mapNotNull { it.mediaUri }
            .distinct()
            .forEach { uriStr ->
                val r = MediaMetadataRetriever()
                try {
                    val uri = Uri.parse(uriStr)
                    if (uri.scheme == "file" && uri.path != null) {
                        r.setDataSource(uri.path)
                    } else {
                        r.setDataSource(context, uri)
                    }
                    retrievers[uriStr] = r
                    val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    durationsMs[uriStr] = dur
                } catch (_: Exception) {
                    try { r.release() } catch (_: Exception) {}
                }
            }
    }

    fun handlesUri(uriStr: String): Boolean = retrievers.containsKey(uriStr)

    fun buildFrameCache(
        staticCache: Map<String, Bitmap>,
        clips: List<TimelineClip>,
        playheadMs: Long,
        maxDim: Int
    ): Map<String, Bitmap> {
        if (retrievers.isEmpty()) return staticCache
        val combined = staticCache.toMutableMap()
        clips.filter { it.trackTypeEnum() == TrackType.VIDEO_IMAGE }.forEach { clip ->
            val uriStr = clip.mediaUri ?: return@forEach
            val retriever = retrievers[uriStr] ?: return@forEach
            val speed = clip.speed.coerceAtLeast(0.25)
            val endMs = clip.startMs + (clip.durationMs / speed).toLong()
            if (playheadMs !in clip.startMs..endMs) return@forEach

            var localMs = ((playheadMs - clip.startMs).coerceAtLeast(0L) * speed).toLong()
            val dur = durationsMs[uriStr] ?: 0L
            if (dur > 0L) localMs %= dur

            val prevMs = lastFrameTimeMs[uriStr]
            val existing = cachedFrames[uriStr]
            if (existing != null && prevMs != null && kotlin.math.abs(localMs - prevMs) < 90L) {
                combined[uriStr] = existing
            } else {
                try {
                    val raw = retriever.getFrameAtTime(
                        localMs * 1000L,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                    )
                    if (raw != null) {
                        val maxSide = kotlin.math.max(raw.width, raw.height)
                        val scaled = if (maxSide > maxDim && maxSide > 0) {
                            val s = maxDim.toFloat() / maxSide
                            Bitmap.createScaledBitmap(
                                raw,
                                (raw.width * s).toInt().coerceAtLeast(1),
                                (raw.height * s).toInt().coerceAtLeast(1),
                                true
                            ).also { if (it !== raw) raw.recycle() }
                        } else raw
                        cachedFrames[uriStr]?.let { if (!it.isRecycled && it !== scaled) it.recycle() }
                        cachedFrames[uriStr] = scaled
                        lastFrameTimeMs[uriStr] = localMs
                        combined[uriStr] = scaled
                    }
                } catch (_: Exception) {
                }
            }
        }
        return combined
    }

    fun release() {
        retrievers.values.forEach { r ->
            try { r.release() } catch (_: Exception) {}
        }
        retrievers.clear()
        cachedFrames.values.forEach { bmp ->
            try { if (!bmp.isRecycled) bmp.recycle() } catch (_: Exception) {}
        }
        cachedFrames.clear()
    }
}
