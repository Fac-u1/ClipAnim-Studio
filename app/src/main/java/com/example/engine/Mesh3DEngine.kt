package com.example.engine

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.example.model.Shape3DType
import com.example.model.Transform3D
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(other: Vec3) = Vec3(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: Vec3) = Vec3(x - other.x, y - other.y, z - other.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)

    fun cross(other: Vec3) = Vec3(
        y * other.z - z * other.y,
        z * other.x - x * other.z,
        x * other.y - y * other.x
    )

    fun dot(other: Vec3): Float = x * other.x + y * other.y + z * other.z

    fun normalized(): Vec3 {
        val len = sqrt(x * x + y * y + z * z)
        return if (len > 1e-6f) Vec3(x / len, y / len, z / len) else Vec3(0f, 1f, 0f)
    }
}

data class TriFace(val a: Int, val b: Int, val c: Int, val tintMix: Float = 0f, val tintColor: Int = Color.WHITE)

data class MeshPart(
    val name: String,
    val vertices: List<Vec3>,
    val faces: List<TriFace>
)

private data class ProjectedTriangle(
    val x0: Float, val y0: Float,
    val x1: Float, val y1: Float,
    val x2: Float, val y2: Float,
    val depth: Float,
    val fillColor: Int
)

object Mesh3DEngine {

    fun easeInOutCubic(t: Float): Float {
        val clamped = t.coerceIn(0f, 1f)
        return if (clamped < 0.5f) {
            4f * clamped * clamped * clamped
        } else {
            val f = -2f * clamped + 2f
            1f - (f * f * f) / 2f
        }
    }

    fun interpolateTransform(start: Transform3D, end: Transform3D, progress: Float): Transform3D {
        val t = easeInOutCubic(progress).toDouble()
        fun lerp(a: Double, b: Double) = a + (b - a) * t
        return Transform3D(
            x = lerp(start.x, end.x),
            y = lerp(start.y, end.y),
            z = lerp(start.z, end.z),
            rotX = lerp(start.rotX, end.rotX),
            rotY = lerp(start.rotY, end.rotY),
            rotZ = lerp(start.rotZ, end.rotZ),
            scale = lerp(start.scale, end.scale)
        )
    }

    fun buildMesh(shape: Shape3DType, animPhase: Float = 0f): MeshPart {
        return when (shape) {
            Shape3DType.CUBE -> createBoxMesh("Cubo", 1.1f, 1.1f, 1.1f)
            Shape3DType.SPHERE -> createSphereMesh("Esfera", 0.72f, 14, 10)
            Shape3DType.CYLINDER -> createCylinderMesh("Cilindro", 0.55f, 1.3f, 16)
            Shape3DType.CONE -> createConeMesh("Cono", 0.68f, 1.35f, 16)
            Shape3DType.TORUS -> createTorusMesh("Toroide", 0.62f, 0.24f, 16, 10)
            Shape3DType.CHARACTER -> createCharacterMesh(animPhase)
            Shape3DType.NONE -> MeshPart("Vacio", emptyList(), emptyList())
        }
    }

    fun transformVertex(v: Vec3, t: Transform3D, orbitYawDeg: Float = 0f, orbitPitchDeg: Float = 0f): Vec3 {
        val s = t.scale.toFloat().coerceIn(0.05f, 20f)
        var p = Vec3(v.x * s, v.y * s, v.z * s)

        p = rotateX(p, Math.toRadians(t.rotX).toFloat())
        p = rotateY(p, Math.toRadians(t.rotY).toFloat())
        p = rotateZ(p, Math.toRadians(t.rotZ).toFloat())

        p = Vec3(p.x + t.x.toFloat(), p.y + t.y.toFloat(), p.z + t.z.toFloat())

        if (orbitYawDeg != 0f || orbitPitchDeg != 0f) {
            p = rotateY(p, Math.toRadians(orbitYawDeg.toDouble()).toFloat())
            p = rotateX(p, Math.toRadians(orbitPitchDeg.toDouble()).toFloat())
        }
        return p
    }

    fun drawGridFloor(
        canvas: Canvas,
        width: Float,
        height: Float,
        orbitYawDeg: Float,
        orbitPitchDeg: Float
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1f, width * 0.0018f)
        }
        val fov = min(width, height) * 0.85f
        val camDist = 4.6f
        val yFloor = -1.1f
        val range = 4
        val step = 0.7f

        fun projectPoint(wx: Float, wy: Float, wz: Float): Pair<Float, Float>? {
            var p = Vec3(wx, wy, wz)
            p = rotateY(p, Math.toRadians(orbitYawDeg.toDouble()).toFloat())
            p = rotateX(p, Math.toRadians(orbitPitchDeg.toDouble()).toFloat())
            val zCam = camDist - p.z
            if (zCam < 0.4f) return null
            val sx = width * 0.5f + (p.x * fov) / zCam
            val sy = height * 0.5f - (p.y * fov) / zCam
            return sx to sy
        }

        for (i in -range..range) {
            val coord = i * step
            paint.color = if (i == 0) Color.argb(120, 0, 210, 211) else Color.argb(55, 130, 145, 180)
            val a = projectPoint(coord, yFloor, -range * step)
            val b = projectPoint(coord, yFloor, range * step)
            if (a != null && b != null) {
                canvas.drawLine(a.first, a.second, b.first, b.second, paint)
            }

            paint.color = if (i == 0) Color.argb(120, 255, 107, 107) else Color.argb(55, 130, 145, 180)
            val c = projectPoint(-range * step, yFloor, coord)
            val d = projectPoint(range * step, yFloor, coord)
            if (c != null && d != null) {
                canvas.drawLine(c.first, c.second, d.first, d.second, paint)
            }
        }
    }

    fun drawMesh(
        canvas: Canvas,
        width: Float,
        height: Float,
        mesh: MeshPart,
        transform: Transform3D,
        baseColor: Int,
        wireframeOverlay: Boolean,
        alphaMultiplier: Float = 1f,
        orbitYawDeg: Float = 0f,
        orbitPitchDeg: Float = 0f
    ) {
        if (mesh.vertices.isEmpty() || mesh.faces.isEmpty() || alphaMultiplier <= 0.01f) return

        val worldVerts = mesh.vertices.map { transformVertex(it, transform, orbitYawDeg, orbitPitchDeg) }
        val fov = min(width, height) * 0.85f
        val camDist = 4.6f
        val lightDir = Vec3(0.45f, 0.78f, 0.52f).normalized()
        val rimDir = Vec3(-0.6f, 0.3f, -0.5f).normalized()

        val projected = ArrayList<ProjectedTriangle>(mesh.faces.size)
        for (face in mesh.faces) {
            val v0 = worldVerts[face.a]
            val v1 = worldVerts[face.b]
            val v2 = worldVerts[face.c]

            val z0 = camDist - v0.z
            val z1 = camDist - v1.z
            val z2 = camDist - v2.z
            if (z0 < 0.35f || z1 < 0.35f || z2 < 0.35f) continue

            val sx0 = width * 0.5f + (v0.x * fov) / z0
            val sy0 = height * 0.5f - (v0.y * fov) / z0
            val sx1 = width * 0.5f + (v1.x * fov) / z1
            val sy1 = height * 0.5f - (v1.y * fov) / z1
            val sx2 = width * 0.5f + (v2.x * fov) / z2
            val sy2 = height * 0.5f - (v2.y * fov) / z2

            val normal = (v1 - v0).cross(v2 - v0).normalized()
            val toCam = Vec3(0f, 0f, 1f)
            // Backface culling in view space
            if (normal.dot(toCam) <= -0.08f) continue

            val diffuse = max(0f, normal.dot(lightDir))
            val rim = max(0f, normal.dot(rimDir)) * 0.35f
            val brightness = (0.32f + diffuse * 0.68f + rim).coerceIn(0.22f, 1.25f)

            val faceBaseColor = if (face.tintMix > 0f) {
                blendColors(baseColor, face.tintColor, face.tintMix)
            } else {
                baseColor
            }

            val r = (Color.red(faceBaseColor) * brightness).toInt().coerceIn(0, 255)
            val g = (Color.green(faceBaseColor) * brightness).toInt().coerceIn(0, 255)
            val b = (Color.blue(faceBaseColor) * brightness).toInt().coerceIn(0, 255)
            val a = (255 * alphaMultiplier).toInt().coerceIn(0, 255)

            val avgDepth = (z0 + z1 + z2) / 3f
            projected.add(
                ProjectedTriangle(
                    sx0, sy0, sx1, sy1, sx2, sy2,
                    depth = avgDepth,
                    fillColor = Color.argb(a, r, g, b)
                )
            )
        }

        // Painter's algorithm: farthest depth drawn first
        projected.sortByDescending { it.depth }

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val wirePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1f, width * 0.0016f)
            color = Color.argb((110 * alphaMultiplier).toInt().coerceIn(0, 255), 0, 210, 211)
        }
        val path = Path()

        for (tri in projected) {
            path.reset()
            path.moveTo(tri.x0, tri.y0)
            path.lineTo(tri.x1, tri.y1)
            path.lineTo(tri.x2, tri.y2)
            path.close()
            fillPaint.color = tri.fillColor
            canvas.drawPath(path, fillPaint)
            if (wireframeOverlay) {
                canvas.drawPath(path, wirePaint)
            }
        }
    }

    private fun blendColors(c1: Int, c2: Int, ratio: Float): Int {
        val inv = 1f - ratio
        val r = (Color.red(c1) * inv + Color.red(c2) * ratio).toInt().coerceIn(0, 255)
        val g = (Color.green(c1) * inv + Color.green(c2) * ratio).toInt().coerceIn(0, 255)
        val b = (Color.blue(c1) * inv + Color.blue(c2) * ratio).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun rotateX(v: Vec3, rad: Float): Vec3 {
        val c = cos(rad)
        val s = sin(rad)
        return Vec3(v.x, v.y * c - v.z * s, v.y * s + v.z * c)
    }

    private fun rotateY(v: Vec3, rad: Float): Vec3 {
        val c = cos(rad)
        val s = sin(rad)
        return Vec3(v.x * c + v.z * s, v.y, -v.x * s + v.z * c)
    }

    private fun rotateZ(v: Vec3, rad: Float): Vec3 {
        val c = cos(rad)
        val s = sin(rad)
        return Vec3(v.x * c - v.y * s, v.x * s + v.y * c, v.z)
    }

    private fun createBoxMesh(
        name: String,
        w: Float,
        h: Float,
        d: Float,
        offset: Vec3 = Vec3(0f, 0f, 0f),
        tintMix: Float = 0f,
        tintColor: Int = Color.WHITE
    ): MeshPart {
        val hw = w / 2f
        val hh = h / 2f
        val hd = d / 2f
        val verts = listOf(
            Vec3(-hw, -hh, hd) + offset,
            Vec3(hw, -hh, hd) + offset,
            Vec3(hw, hh, hd) + offset,
            Vec3(-hw, hh, hd) + offset,
            Vec3(-hw, -hh, -hd) + offset,
            Vec3(hw, -hh, -hd) + offset,
            Vec3(hw, hh, -hd) + offset,
            Vec3(-hw, hh, -hd) + offset
        )
        val faces = listOf(
            // Front
            TriFace(0, 1, 2, tintMix, tintColor), TriFace(0, 2, 3, tintMix, tintColor),
            // Back
            TriFace(5, 4, 7, tintMix, tintColor), TriFace(5, 7, 6, tintMix, tintColor),
            // Right
            TriFace(1, 5, 6, tintMix, tintColor), TriFace(1, 6, 2, tintMix, tintColor),
            // Left
            TriFace(4, 0, 3, tintMix, tintColor), TriFace(4, 3, 7, tintMix, tintColor),
            // Top
            TriFace(3, 2, 6, tintMix, tintColor), TriFace(3, 6, 7, tintMix, tintColor),
            // Bottom
            TriFace(4, 5, 1, tintMix, tintColor), TriFace(4, 1, 0, tintMix, tintColor)
        )
        return MeshPart(name, verts, faces)
    }

    private fun createSphereMesh(name: String, radius: Float, slices: Int, stacks: Int): MeshPart {
        val verts = mutableListOf<Vec3>()
        val faces = mutableListOf<TriFace>()
        for (i in 0..stacks) {
            val phi = PI * i / stacks
            val y = (radius * cos(phi)).toFloat()
            val r = (radius * sin(phi)).toFloat()
            for (j in 0 until slices) {
                val theta = 2.0 * PI * j / slices
                val x = (r * cos(theta)).toFloat()
                val z = (r * sin(theta)).toFloat()
                verts.add(Vec3(x, y, z))
            }
        }
        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                val nextJ = (j + 1) % slices
                val a = i * slices + j
                val b = (i + 1) * slices + j
                val c = (i + 1) * slices + nextJ
                val d = i * slices + nextJ
                if (i != 0) faces.add(TriFace(a, d, b))
                if (i != stacks - 1) faces.add(TriFace(d, c, b))
            }
        }
        return MeshPart(name, verts, faces)
    }

    private fun createCylinderMesh(name: String, radius: Float, height: Float, segs: Int): MeshPart {
        val verts = mutableListOf<Vec3>()
        val faces = mutableListOf<TriFace>()
        val hh = height / 2f
        val topCenter = 0
        val botCenter = 1
        verts.add(Vec3(0f, hh, 0f))
        verts.add(Vec3(0f, -hh, 0f))
        for (i in 0 until segs) {
            val a = 2.0 * PI * i / segs
            val x = (radius * cos(a)).toFloat()
            val z = (radius * sin(a)).toFloat()
            verts.add(Vec3(x, hh, z))
            verts.add(Vec3(x, -hh, z))
        }
        for (i in 0 until segs) {
            val next = (i + 1) % segs
            val t0 = 2 + i * 2
            val b0 = t0 + 1
            val t1 = 2 + next * 2
            val b1 = t1 + 1
            faces.add(TriFace(topCenter, t1, t0))
            faces.add(TriFace(botCenter, b0, b1))
            faces.add(TriFace(t0, t1, b1))
            faces.add(TriFace(t0, b1, b0))
        }
        return MeshPart(name, verts, faces)
    }

    private fun createConeMesh(name: String, radius: Float, height: Float, segs: Int): MeshPart {
        val verts = mutableListOf<Vec3>()
        val faces = mutableListOf<TriFace>()
        val hh = height / 2f
        val apex = 0
        val baseCenter = 1
        verts.add(Vec3(0f, hh, 0f))
        verts.add(Vec3(0f, -hh, 0f))
        for (i in 0 until segs) {
            val a = 2.0 * PI * i / segs
            verts.add(Vec3((radius * cos(a)).toFloat(), -hh, (radius * sin(a)).toFloat()))
        }
        for (i in 0 until segs) {
            val c0 = 2 + i
            val c1 = 2 + (i + 1) % segs
            faces.add(TriFace(apex, c1, c0))
            faces.add(TriFace(baseCenter, c0, c1))
        }
        return MeshPart(name, verts, faces)
    }

    private fun createTorusMesh(name: String, majorR: Float, minorR: Float, segs: Int, sides: Int): MeshPart {
        val verts = mutableListOf<Vec3>()
        val faces = mutableListOf<TriFace>()
        for (i in 0 until segs) {
            val u = 2.0 * PI * i / segs
            val cu = cos(u).toFloat()
            val su = sin(u).toFloat()
            for (j in 0 until sides) {
                val v = 2.0 * PI * j / sides
                val cv = cos(v).toFloat()
                val sv = sin(v).toFloat()
                val r = majorR + minorR * cv
                verts.add(Vec3(r * cu, minorR * sv, r * su))
            }
        }
        for (i in 0 until segs) {
            val ni = (i + 1) % segs
            for (j in 0 until sides) {
                val nj = (j + 1) % sides
                val a = i * sides + j
                val b = ni * sides + j
                val c = ni * sides + nj
                val d = i * sides + nj
                faces.add(TriFace(a, b, c))
                faces.add(TriFace(a, c, d))
            }
        }
        return MeshPart(name, verts, faces)
    }

    private fun createCharacterMesh(animPhase: Float): MeshPart {
        val swing = sin(animPhase * 2.0 * PI).toFloat() * 0.18f
        val bob = (sin(animPhase * 4.0 * PI).toFloat() * 0.04f)
        val parts = listOf(
            // Head
            createBoxMesh("Cabeza", 0.56f, 0.52f, 0.52f, Vec3(0f, 0.68f + bob, 0f)),
            // Visor (cyan glow)
            createBoxMesh("Visor", 0.44f, 0.18f, 0.08f, Vec3(0f, 0.70f + bob, 0.27f), 0.85f, Color.rgb(0, 235, 240)),
            // Torso
            createBoxMesh("Torso", 0.66f, 0.72f, 0.36f, Vec3(0f, 0.04f + bob, 0f)),
            // Left Arm
            createBoxMesh("BrazoIzq", 0.20f, 0.58f, 0.22f, Vec3(-0.48f, 0.05f + bob, swing), 0.25f, Color.rgb(254, 202, 87)),
            // Right Arm
            createBoxMesh("BrazoDer", 0.20f, 0.58f, 0.22f, Vec3(0.48f, 0.05f + bob, -swing), 0.25f, Color.rgb(254, 202, 87)),
            // Left Leg
            createBoxMesh("PiernaIzq", 0.24f, 0.58f, 0.26f, Vec3(-0.18f, -0.64f, -swing * 0.9f), 0.2f, Color.rgb(30, 35, 50)),
            // Right Leg
            createBoxMesh("PiernaDer", 0.24f, 0.58f, 0.26f, Vec3(0.18f, -0.64f, swing * 0.9f), 0.2f, Color.rgb(30, 35, 50))
        )

        val allVerts = mutableListOf<Vec3>()
        val allFaces = mutableListOf<TriFace>()
        for (part in parts) {
            val baseIdx = allVerts.size
            allVerts.addAll(part.vertices)
            part.faces.forEach { f ->
                allFaces.add(TriFace(baseIdx + f.a, baseIdx + f.b, baseIdx + f.c, f.tintMix, f.tintColor))
            }
        }
        return MeshPart("Personaje3D", allVerts, allFaces)
    }
}
