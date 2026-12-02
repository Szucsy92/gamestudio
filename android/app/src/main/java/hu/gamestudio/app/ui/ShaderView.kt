package hu.gamestudio.app.ui

import hu.gamestudio.app.CrashLog
import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import hu.gamestudio.app.studio.ShaderProgram
import hu.gamestudio.app.studio.uniformDefault
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tan

class ShaderFloat(val name: String, val default: Float)

/** A fordítás eredménye: hibaüzenet (vagy null) és az állítható float uniformok. */
class ShaderStatus(val error: String?, val floats: List<ShaderFloat>)

/**
 * A játék egy shaderét a valódi forrásával, élőben futtatja (OpenGL ES 3): a csúcs- és töredék-shadert lefordítja, az uniformokat
 * és attribútumokat a lefordított programból olvassa ki, és névből sejtett alapértékeket ad nekik (idő, kamera, köd, textúra…).
 * Egy ujj forgat, két ujj nagyít, egy koppintás `onTap`.
 */
@Composable
fun ShaderView(program: ShaderProgram, overrides: Map<String, Float>, onStatus: (ShaderStatus) -> Unit, onTap: () -> Unit, modifier: Modifier = Modifier, bottomInsetPx: Int = 0, resetKey: Int = 0) {
    val gl = rememberGlHolder()
    GlLifecycle(gl)
    AndroidView(
        modifier = modifier,
        factory = { ctx -> GlShaderView(ctx).also { gl.view = it } },
        update = { v ->
            v.onStatus = onStatus
            v.onTap = onTap
            v.renderer.overrides = overrides
            v.renderer.want = program
            v.renderer.insetPx = bottomInsetPx
            v.resetIfChanged(resetKey)
        },
    )
}

private class GlShaderView(ctx: Context) : GLSurfaceView(ctx) {
    var onStatus: (ShaderStatus) -> Unit = {}
    var onTap: () -> Unit = {}
    val renderer = ShaderRenderer { st -> post { onStatus(st) } }
    private val scale = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            renderer.dist = (renderer.dist / detector.scaleFactor).coerceIn(1.5f, 30f)
            return true
        }
    })
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop.toFloat()
    private var lastX = 0f
    private var lastY = 0f
    private var downX = 0f
    private var downY = 0f
    private var tapOk = false
    private var lastMidX = 0f
    private var lastMidY = 0f
    private var resetSeen = 0

    fun resetIfChanged(key: Int) {
        if (key == resetSeen) return
        resetSeen = key
        renderer.yaw = 25f; renderer.pitch = 12f; renderer.dist = 4.5f
        renderer.tx = 0f; renderer.ty = 0f; renderer.tz = 0f
    }

    init {
        setEGLContextClientVersion(3)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        scale.onTouchEvent(e)
        if (tapOk && e.actionMasked == MotionEvent.ACTION_MOVE && hypot(e.x - downX, e.y - downY) > slop) tapOk = false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { lastX = e.x; lastY = e.y; downX = e.x; downY = e.y; tapOk = true }
            MotionEvent.ACTION_CANCEL -> tapOk = false
            MotionEvent.ACTION_POINTER_DOWN -> { tapOk = false; lastMidX = (e.getX(0) + e.getX(1)) / 2; lastMidY = (e.getY(0) + e.getY(1)) / 2 }
            MotionEvent.ACTION_MOVE -> if (e.pointerCount == 1 && !scale.isInProgress) {
                renderer.yaw -= (e.x - lastX) * 0.4f
                renderer.pitch = (renderer.pitch + (e.y - lastY) * 0.3f).coerceIn(-89f, 89f)
                lastX = e.x; lastY = e.y
            } else if (e.pointerCount >= 2) {
                val mx = (e.getX(0) + e.getX(1)) / 2
                val my = (e.getY(0) + e.getY(1)) / 2
                renderer.pan(mx - lastMidX, my - lastMidY, height)
                lastMidX = mx; lastMidY = my
            }
            MotionEvent.ACTION_UP -> {
                if (tapOk) onTap()
                tapOk = false
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val i = if (e.actionIndex == 0) 1 else 0
                lastX = e.getX(i); lastY = e.getY(i)
            }
        }
        return true
    }
}

private class UInfo(val name: String, val base: String, val type: Int, val size: Int, val loc: Int)
private class AInfo(val name: String, val type: Int, val loc: Int)

private class ShaderRenderer(val report: (ShaderStatus) -> Unit) : GLSurfaceView.Renderer {
    @Volatile var want: ShaderProgram? = null
    @Volatile var overrides: Map<String, Float> = emptyMap()
    @Volatile var yaw = 25f
    @Volatile var pitch = 12f
    @Volatile var dist = 4.5f
    @Volatile var insetPx = 0
    @Volatile var tx = 0f
    @Volatile var ty = 0f
    @Volatile var tz = 0f

    /** Két ujjas eltolás: a kamera síkjában viszi a célpontot. */
    fun pan(dx: Float, dy: Float, viewH: Int) {
        val k = dist * 1.1f / max(1, viewH)
        val yawR = Math.toRadians(yaw.toDouble())
        tx -= (cos(yawR) * dx * k).toFloat()
        tz += (sin(yawR) * dx * k).toFloat()
        ty += dy * k
    }

    private var built: ShaderProgram? = null
    private var pending: ShaderProgram? = null
    private var pendingAt = 0L
    private var program = 0
    private var uniforms: List<UInfo> = emptyList()
    private var attribs: List<AInfo> = emptyList()
    private var screenMode = false
    private var premult = false
    private var width = 1
    private var height = 1
    private val t0 = SystemClock.uptimeMillis()
    private var sceneTex = 0
    private var softTex = 0

    private val proj = FloatArray(16)
    private val view = FloatArray(16)
    private val vp = FloatArray(16)
    private val invVp = FloatArray(16)
    private val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val eye = FloatArray(3)
    private val shiftM = FloatArray(16)
    private val pvM = FloatArray(16)

    private lateinit var spherePos: FloatBuffer
    private lateinit var sphereNor: FloatBuffer
    private lateinit var sphereUv: FloatBuffer
    private lateinit var sphereIdx: ShortBuffer
    private var sphereCount = 0

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        program = 0; built = null; pending = null
        sceneTex = makeTexture(256, 256) { u, v -> sceneColor(u, v) }
        softTex = makeTexture(128, 128) { u, v ->
            val d = hypot(u - 0.5f, v - 0.5f) * 2f
            val a = max(1f - d, 0f)
            val k = a * a
            intArrayOf(255, 255, 255, (k * 255f).toInt())
        }
        buildSphere()
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = max(w, 1); height = max(h, 1)
    }

    @Volatile private var uniformErr = false
    @Volatile private var drawFailed = false

    override fun onDrawFrame(gl: GL10?) {
        if (drawFailed) return
        try { draw() } catch (t: Throwable) { drawFailed = true; CrashLog.record("shader rajzolás", t) }
    }

    private fun draw() {
        val w = want
        val now = SystemClock.uptimeMillis()
        if (w != null && !same(w, built)) {
            if (!same(w, pending)) { pending = w; pendingAt = now }
            // a csúszka húzása közben nem fordít minden képkockán: kis késleltetéssel, az első fordítás azonnal
            if (built == null || now - pendingAt >= 150) { rebuild(w); built = w; pending = null }
        }
        GLES20.glViewport(0, 0, width, height)
        GLES20.glClearColor(0.10f, 0.14f, 0.13f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        if (program == 0) return

        val yr = Math.toRadians(yaw.toDouble())
        val pr = Math.toRadians(pitch.toDouble())
        eye[0] = tx + (dist * cos(pr) * sin(yr)).toFloat()
        eye[1] = ty + (dist * sin(pr)).toFloat()
        eye[2] = tz + (dist * cos(pr) * cos(yr)).toFloat()
        Matrix.perspectiveM(proj, 0, 40f, width.toFloat() / height, 0.2f, 600f)
        // a munkaasztal által takart sáv fölé tolja a képet (a teljes képernyős shadereket nem)
        val sh = if (screenMode) 0f else insetPx.toFloat() / height
        Matrix.setIdentityM(shiftM, 0)
        Matrix.translateM(shiftM, 0, 0f, sh, 0f)
        Matrix.multiplyMM(pvM, 0, shiftM, 0, proj, 0)
        Matrix.setLookAtM(view, 0, eye[0], eye[1], eye[2], tx, ty, tz, 0f, 1f, 0f)
        Matrix.multiplyMM(vp, 0, pvM, 0, view, 0)
        if (!Matrix.invertM(invVp, 0, vp, 0)) Matrix.setIdentityM(invVp, 0)

        GLES20.glUseProgram(program)
        for (i in 0 until 16) GLES20.glDisableVertexAttribArray(i)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(if (premult) GLES20.GL_ONE else GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        if (screenMode) GLES20.glDisable(GLES20.GL_DEPTH_TEST) else GLES20.glEnable(GLES20.GL_DEPTH_TEST)

        val sec = (now - t0) / 1000.0
        val unit = intArrayOf(0)
        for (u in uniforms) try { setUniform(u, sec, unit) } catch (t: Throwable) { if (!uniformErr) { uniformErr = true; CrashLog.record("shader uniform ${u.name}", t) } }
        for (a in attribs) try { setAttrib(a) } catch (t: Throwable) { if (!uniformErr) { uniformErr = true; CrashLog.record("shader attribútum ${a.name}", t) } }

        if (screenMode) GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        else GLES20.glDrawElements(GLES20.GL_TRIANGLES, sphereCount, GLES20.GL_UNSIGNED_SHORT, sphereIdx)
        for (i in 0 until 16) GLES20.glDisableVertexAttribArray(i)
    }

    private fun same(a: ShaderProgram?, b: ShaderProgram?): Boolean = a != null && b != null && a.vs == b.vs && a.fs == b.fs

    // ---- fordítás

    private fun compile(type: Int, src: String): Pair<Int, String?> {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(s)
            GLES20.glDeleteShader(s)
            return Pair(0, log)
        }
        return Pair(s, null)
    }

    private fun rebuild(w: ShaderProgram) {
        if (program != 0) { GLES20.glDeleteProgram(program); program = 0 }
        uniforms = emptyList(); attribs = emptyList()
        val (vs, e1) = compile(GLES20.GL_VERTEX_SHADER, rpWithDefines(w.vs))
        if (vs == 0) { report(ShaderStatus("Csúcs-shader: " + (e1 ?: "").trim().take(700), emptyList())); return }
        val (fs, e2) = compile(GLES20.GL_FRAGMENT_SHADER, rpWithDefines(w.fs))
        if (fs == 0) { GLES20.glDeleteShader(vs); report(ShaderStatus("Fragment-shader: " + (e2 ?: "").trim().take(700), emptyList())); return }
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, vs)
        GLES20.glAttachShader(p, fs)
        GLES20.glLinkProgram(p)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(p)
            GLES20.glDeleteProgram(p)
            report(ShaderStatus("Összekötés: " + log.trim().take(700), emptyList()))
            return
        }
        program = p
        screenMode = w.vs.contains("gl_VertexID")
        premult = w.premultiplied

        val n = IntArray(1)
        val size = IntArray(1)
        val type = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_ACTIVE_UNIFORMS, n, 0)
        val us = ArrayList<UInfo>()
        for (i in 0 until n[0]) {
            val name = GLES20.glGetActiveUniform(p, i, size, 0, type, 0)
            val loc = GLES20.glGetUniformLocation(p, name)
            if (loc >= 0) us.add(UInfo(name, name.substringBefore('['), type[0], size[0], loc))
        }
        uniforms = us
        GLES20.glGetProgramiv(p, GLES20.GL_ACTIVE_ATTRIBUTES, n, 0)
        val asx = ArrayList<AInfo>()
        for (i in 0 until n[0]) {
            val name = GLES20.glGetActiveAttrib(p, i, size, 0, type, 0)
            val loc = GLES20.glGetAttribLocation(p, name)
            if (loc >= 0) asx.add(AInfo(name, type[0], loc))
        }
        attribs = asx
        val floats = us.filter { it.type == GLES20.GL_FLOAT && it.size == 1 && !isTime(it.base) }
            .map { ShaderFloat(it.base, uniformDefault(it.base)?.getOrNull(0) ?: 0f) }
        report(ShaderStatus(null, floats))
    }

    private fun isTime(base: String): Boolean {
        val n = base.removePrefix("u").lowercase()
        return n == "time" || n == "t"
    }

    // ---- uniformok

    private fun zeros(n: Int) = FloatArray(n)

    private fun setUniform(u: UInfo, now: Double, unit: IntArray) {
        val n = u.base.removePrefix("u").lowercase()
        val aspect = width.toFloat() / height
        val tanHalf = tan(Math.toRadians(20.0)).toFloat()
        when (u.type) {
            GLES20.GL_FLOAT -> {
                if (u.size > 1) { GLES20.glUniform1fv(u.loc, u.size, zeros(u.size), 0); return }
                val v = overrides[u.base] ?: if (isTime(u.base)) now.toFloat() else uniformDefault(u.base)?.getOrNull(0) ?: 0f
                GLES20.glUniform1f(u.loc, v)
            }
            GLES20.GL_FLOAT_VEC2 -> {
                if (u.size > 1) { GLES20.glUniform2fv(u.loc, u.size, zeros(u.size * 2), 0); return }
                val v = when {
                    n.contains("resolution") || n == "res" -> floatArrayOf(width.toFloat(), height.toFloat())
                    n == "camxz" -> floatArrayOf(eye[0], eye[2])
                    n == "texel" -> floatArrayOf(1f / width, 1f / height)
                    n == "tanaspect" -> floatArrayOf(tanHalf * aspect, tanHalf)
                    else -> uniformDefault(u.base) ?: zeros(2)
                }
                GLES20.glUniform2f(u.loc, v.getOrElse(0) { 0f }, v.getOrElse(1) { 0f })
            }
            GLES20.GL_FLOAT_VEC3 -> {
                if (u.size > 1) { GLES20.glUniform3fv(u.loc, u.size, zeros(u.size * 3), 0); return }
                val v = when (n) {
                    "eye", "cam", "campos", "camera", "camerapos" -> eye
                    "right" -> floatArrayOf(view[0], view[4], view[8])
                    "up" -> floatArrayOf(view[1], view[5], view[9])
                    "fwd", "forward" -> floatArrayOf(-view[2], -view[6], -view[10])
                    else -> uniformDefault(u.base) ?: floatArrayOf(0.5f, 0.5f, 0.5f)
                }
                GLES20.glUniform3f(u.loc, v.getOrElse(0) { 0f }, v.getOrElse(1) { 0f }, v.getOrElse(2) { 0f })
            }
            GLES20.GL_FLOAT_VEC4 -> {
                if (u.size > 1) { GLES20.glUniform4fv(u.loc, u.size, zeros(u.size * 4), 0); return }
                val v = uniformDefault(u.base) ?: zeros(4)
                GLES20.glUniform4f(u.loc, v.getOrElse(0) { 0f }, v.getOrElse(1) { 0f }, v.getOrElse(2) { 0f }, v.getOrElse(3) { 0f })
            }
            GLES20.GL_FLOAT_MAT4 -> {
                val m = when {
                    n.contains("inv") -> invVp
                    n.contains("vp") || n.contains("viewproj") -> vp
                    n == "view" -> view
                    n == "proj" -> proj
                    else -> identity
                }
                GLES20.glUniformMatrix4fv(u.loc, 1, false, m, 0)
            }
            GLES20.GL_FLOAT_MAT3 -> GLES20.glUniformMatrix3fv(u.loc, 1, false, floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f), 0)
            GLES20.GL_INT, GLES20.GL_BOOL -> GLES20.glUniform1i(u.loc, 0)
            GLES20.GL_SAMPLER_2D -> {
                if (u.size > 1) return
                val slot = unit[0]++
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + slot)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (n.contains("tex")) softTex else sceneTex)
                GLES20.glUniform1i(u.loc, slot)
            }
        }
    }

    // ---- attribútumok

    private fun setAttrib(a: AInfo) {
        val n = a.name.removePrefix("a").lowercase()
        if (!screenMode && a.type == GLES20.GL_FLOAT_VEC3 && (n == "pos" || n == "position")) {
            GLES20.glEnableVertexAttribArray(a.loc); GLES20.glVertexAttribPointer(a.loc, 3, GLES20.GL_FLOAT, false, 0, spherePos)
        } else if (!screenMode && a.type == GLES20.GL_FLOAT_VEC3 && (n == "nor" || n == "normal")) {
            GLES20.glEnableVertexAttribArray(a.loc); GLES20.glVertexAttribPointer(a.loc, 3, GLES20.GL_FLOAT, false, 0, sphereNor)
        } else if (!screenMode && a.type == GLES20.GL_FLOAT_VEC2 && (n == "uv" || n == "texcoord")) {
            GLES20.glEnableVertexAttribArray(a.loc); GLES20.glVertexAttribPointer(a.loc, 2, GLES20.GL_FLOAT, false, 0, sphereUv)
        } else {
            // minden más attribútum állandó (a példányonkénti mátrix oszlopai, méret, szín…)
            val c = attribConst(a.name)
            GLES20.glDisableVertexAttribArray(a.loc)
            GLES20.glVertexAttrib4f(a.loc, c[0], c[1], c[2], c[3])
        }
    }

    private fun attribConst(name: String): FloatArray = when (name) {
        "iA" -> floatArrayOf(1f, 0f, 0f, 0f)
        "iB" -> floatArrayOf(0f, 1f, 0f, 0f)
        "iC" -> floatArrayOf(0f, 0f, 1f, 0f)
        "iD" -> floatArrayOf(0f, 0f, 0f, 1f)
        else -> when (name.removePrefix("a").lowercase()) {
            "pos", "position" -> floatArrayOf(0f, 0f, 0f, 1f)
            "size" -> floatArrayOf(3f, 3f, 0f, 1f)
            "col", "color" -> floatArrayOf(1f, 0.85f, 0.5f, 1f)
            "nor", "normal" -> floatArrayOf(0f, 1f, 0f, 0f)
            else -> floatArrayOf(0f, 0f, 0f, 1f)
        }
    }

    // ---- segédanyag: gömb és két próbatextúra

    private fun fb(a: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().also { it.put(a); it.position(0) }

    private fun buildSphere() {
        val seg = 32
        val rings = 20
        val pos = FloatArray((seg + 1) * (rings + 1) * 3)
        val uv = FloatArray((seg + 1) * (rings + 1) * 2)
        var p = 0
        var t = 0
        for (r in 0..rings) {
            val v = r.toFloat() / rings
            val th = (v * PI).toFloat()
            for (s in 0..seg) {
                val u = s.toFloat() / seg
                val ph = (u * 2 * PI).toFloat()
                pos[p++] = sin(th) * cos(ph); pos[p++] = cos(th); pos[p++] = sin(th) * sin(ph)
                uv[t++] = u; uv[t++] = v
            }
        }
        val idx = ShortArray(seg * rings * 6)
        var k = 0
        for (r in 0 until rings) for (s in 0 until seg) {
            val a = (r * (seg + 1) + s).toShort()
            val b = (a + seg + 1).toShort()
            idx[k++] = a; idx[k++] = b; idx[k++] = (a + 1).toShort()
            idx[k++] = (a + 1).toShort(); idx[k++] = b; idx[k++] = (b + 1).toShort()
        }
        spherePos = fb(pos); sphereNor = fb(pos); sphereUv = fb(uv)
        sphereIdx = ByteBuffer.allocateDirect(idx.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer().also { it.put(idx); it.position(0) }
        sphereCount = idx.size
    }

    private fun makeTexture(w: Int, h: Int, px: (Float, Float) -> IntArray): Int {
        val buf = ByteBuffer.allocateDirect(w * h * 4)
        for (y in 0 until h) for (x in 0 until w) {
            val c = px((x + 0.5f) / w, (y + 0.5f) / h)
            for (i in 0 until 4) buf.put(c[i].coerceIn(0, 255).toByte())
        }
        buf.position(0)
        val id = IntArray(1)
        GLES20.glGenTextures(1, id, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id[0])
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        return id[0]
    }

    /** Egy kis "jelenet" az utófeldolgozó shadereknek: ég, talaj, nap, fatörzsek és rács (a torzítások, elmosások látszanak rajta). */
    private fun sceneColor(u: Float, v: Float): IntArray {
        var r: Float
        var g: Float
        var b: Float
        if (v < 0.62f) {
            val k = v / 0.62f
            r = 0.30f + 0.6f * k; g = 0.52f + 0.33f * k; b = 0.90f - 0.2f * k
        } else {
            val k = (v - 0.62f) / 0.38f
            r = 0.16f - 0.06f * k; g = 0.38f - 0.14f * k; b = 0.20f - 0.08f * k
        }
        val sun = hypot(u - 0.72f, v - 0.28f)
        if (sun < 0.07f) { r = 1f; g = 0.96f; b = 0.7f } else if (sun < 0.16f) {
            val k = (0.16f - sun) / 0.09f
            r += 0.5f * k; g += 0.4f * k; b += 0.1f * k
        }
        val trunk = (u * 7f) % 1f
        if (v > 0.35f && trunk in 0.42f..0.58f) { r = 0.10f; g = 0.07f; b = 0.05f }
        if ((u * 8f) % 1f < 0.02f || (v * 8f) % 1f < 0.02f) { r *= 0.55f; g *= 0.55f; b *= 0.55f }
        return intArrayOf((r * 255f).toInt(), (g * 255f).toInt(), (b * 255f).toInt(), 255)
    }
}
