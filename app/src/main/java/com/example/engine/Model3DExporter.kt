package com.example.engine

import android.graphics.Color
import android.util.Base64
import com.example.model.Shape3DType
import com.example.model.TimelineClip
import com.example.model.TrackType
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

object Model3DExporter {

    fun exportWavefrontObj(
        projectTitle: String,
        clips: List<TimelineClip>,
        playheadMs: Long
    ): ByteArray {
        val sb = StringBuilder()
        sb.append("# ClipAnim Studio - Exportacion Wavefront OBJ\n")
        sb.append("# Proyecto: ").append(projectTitle).append('\n')

        val sceneClips = clips.filter {
            it.trackTypeEnum() == TrackType.SCENE_3D && it.shape3DEnum() != Shape3DType.NONE
        }.ifEmpty {
            listOf(
                TimelineClip(
                    title = "CuboBase",
                    shape3d = Shape3DType.CUBE.name
                )
            )
        }

        var vertexOffset = 1
        sceneClips.forEachIndexed { index, clip ->
            val progress = if (clip.durationMs > 0) {
                ((playheadMs - clip.startMs).toFloat() / clip.durationMs).coerceIn(0f, 1f)
            } else 0f
            val transform = Mesh3DEngine.interpolateTransform(
                clip.parsedStartTransform(),
                clip.parsedEndTransform(),
                progress
            )
            val mesh = Mesh3DEngine.buildMesh(clip.shape3DEnum(), animPhase = progress * 2f)
            val safeObjName = clip.title.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { "Objeto_$index" }
            sb.append("\no ").append(safeObjName).append('\n')

            val transformed = mesh.vertices.map { Mesh3DEngine.transformVertex(it, transform) }
            for (v in transformed) {
                sb.append(String.format(Locale.US, "v %.6f %.6f %.6f\n", v.x, v.y, v.z))
            }

            mesh.faces.forEachIndexed { fIdx, f ->
                val v0 = transformed[f.a]
                val v1 = transformed[f.b]
                val v2 = transformed[f.c]
                val n = (v1 - v0).cross(v2 - v0).normalized()
                sb.append(String.format(Locale.US, "vn %.6f %.6f %.6f\n", n.x, n.y, n.z))
                val ia = vertexOffset + f.a
                val ib = vertexOffset + f.b
                val ic = vertexOffset + f.c
                val nIdx = vertexOffset - 1 + fIdx + 1
                sb.append("f $ia//$nIdx $ib//$nIdx $ic//$nIdx\n")
            }
            vertexOffset += transformed.size
        }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    fun exportGltf2(
        projectTitle: String,
        clips: List<TimelineClip>,
        playheadMs: Long
    ): ByteArray {
        val sceneClips = clips.filter {
            it.trackTypeEnum() == TrackType.SCENE_3D && it.shape3DEnum() != Shape3DType.NONE
        }.ifEmpty {
            listOf(
                TimelineClip(
                    title = "CuboBase",
                    shape3d = Shape3DType.CUBE.name
                )
            )
        }

        val binStream = ByteArrayOutputStream()
        val bufferViews = JSONArray()
        val accessors = JSONArray()
        val meshes = JSONArray()
        val materials = JSONArray()
        val nodes = JSONArray()
        val nodeIndices = JSONArray()

        sceneClips.forEachIndexed { idx, clip ->
            val progress = if (clip.durationMs > 0) {
                ((playheadMs - clip.startMs).toFloat() / clip.durationMs).coerceIn(0f, 1f)
            } else 0f
            val transform = Mesh3DEngine.interpolateTransform(
                clip.parsedStartTransform(),
                clip.parsedEndTransform(),
                progress
            )
            val mesh = Mesh3DEngine.buildMesh(clip.shape3DEnum(), animPhase = progress * 2f)
            val verts = mesh.vertices.map { Mesh3DEngine.transformVertex(it, transform) }

            var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
            val posBuffer = ByteBuffer.allocate(verts.size * 12).order(ByteOrder.LITTLE_ENDIAN)
            for (v in verts) {
                posBuffer.putFloat(v.x); posBuffer.putFloat(v.y); posBuffer.putFloat(v.z)
                if (v.x < minX) minX = v.x; if (v.y < minY) minY = v.y; if (v.z < minZ) minZ = v.z
                if (v.x > maxX) maxX = v.x; if (v.y > maxY) maxY = v.y; if (v.z > maxZ) maxZ = v.z
            }
            val posOffset = binStream.size()
            val posBytes = posBuffer.array()
            binStream.write(posBytes)
            padTo4(binStream)

            val idxBuffer = ByteBuffer.allocate(mesh.faces.size * 6).order(ByteOrder.LITTLE_ENDIAN)
            for (f in mesh.faces) {
                idxBuffer.putShort(f.a.toShort())
                idxBuffer.putShort(f.b.toShort())
                idxBuffer.putShort(f.c.toShort())
            }
            val idxOffset = binStream.size()
            val idxBytes = idxBuffer.array()
            binStream.write(idxBytes)
            padTo4(binStream)

            val posViewIdx = bufferViews.length()
            bufferViews.put(JSONObject().apply {
                put("buffer", 0)
                put("byteOffset", posOffset)
                put("byteLength", posBytes.size)
                put("target", 34962)
            })
            val idxViewIdx = bufferViews.length()
            bufferViews.put(JSONObject().apply {
                put("buffer", 0)
                put("byteOffset", idxOffset)
                put("byteLength", idxBytes.size)
                put("target", 34963)
            })

            val posAccIdx = accessors.length()
            accessors.put(JSONObject().apply {
                put("bufferView", posViewIdx)
                put("componentType", 5126)
                put("count", verts.size)
                put("type", "VEC3")
                put("min", JSONArray(listOf(minX, minY, minZ)))
                put("max", JSONArray(listOf(maxX, maxY, maxZ)))
            })
            val idxAccIdx = accessors.length()
            accessors.put(JSONObject().apply {
                put("bufferView", idxViewIdx)
                put("componentType", 5123)
                put("count", mesh.faces.size * 3)
                put("type", "SCALAR")
            })

            val col = CompositionRenderer.parseHexColor(clip.colorHex, Color.rgb(108, 92, 231))
            val matIdx = materials.length()
            materials.put(JSONObject().apply {
                put("name", clip.title.ifBlank { "Mat_$idx" })
                put("pbrMetallicRoughness", JSONObject().apply {
                    put("baseColorFactor", JSONArray(listOf(
                        Color.red(col) / 255.0,
                        Color.green(col) / 255.0,
                        Color.blue(col) / 255.0,
                        1.0
                    )))
                    put("metallicFactor", 0.25)
                    put("roughnessFactor", 0.45)
                })
            })

            val meshIdx = meshes.length()
            meshes.put(JSONObject().apply {
                put("name", clip.title.ifBlank { "Mesh_$idx" })
                put("primitives", JSONArray().put(JSONObject().apply {
                    put("attributes", JSONObject().put("POSITION", posAccIdx))
                    put("indices", idxAccIdx)
                    put("material", matIdx)
                }))
            })

            val nodeIdx = nodes.length()
            nodes.put(JSONObject().apply {
                put("name", clip.title.ifBlank { "Node_$idx" })
                put("mesh", meshIdx)
            })
            nodeIndices.put(nodeIdx)
        }

        val allBytes = binStream.toByteArray()
        val dataUri = "data:application/octet-stream;base64," +
            Base64.encodeToString(allBytes, Base64.NO_WRAP)

        val root = JSONObject().apply {
            put("asset", JSONObject().apply {
                put("version", "2.0")
                put("generator", "ClipAnim Studio Exporter ($projectTitle)")
            })
            put("scene", 0)
            put("scenes", JSONArray().put(JSONObject().put("nodes", nodeIndices)))
            put("nodes", nodes)
            put("meshes", meshes)
            put("materials", materials)
            put("accessors", accessors)
            put("bufferViews", bufferViews)
            put("buffers", JSONArray().put(JSONObject().apply {
                put("uri", dataUri)
                put("byteLength", allBytes.size)
            }))
        }

        return root.toString(2).toByteArray(Charsets.UTF_8)
    }

    private fun padTo4(out: ByteArrayOutputStream) {
        val rem = out.size() % 4
        if (rem != 0) {
            repeat(4 - rem) { out.write(0) }
        }
    }
}
