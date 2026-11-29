package hu.gamestudio.app.ui

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import hu.gamestudio.app.studio.BuildOptions
import hu.gamestudio.app.studio.MAX_VERTICES
import hu.gamestudio.app.studio.TREE_GROUND
import hu.gamestudio.app.studio.TreeMesh
import hu.gamestudio.app.studio.TreeParams
import hu.gamestudio.app.studio.buildTree
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * A 3D nézet: OpenGL ES 2 felület, amely a teljes képernyőt kitölti (a rendszersávok alatt is). Egy ujj forgat,
 * két ujj (csíptetés) közelít. A munkaasztal által takart sáv fölé tolja a képet, hogy a fa a szabad részen maradjon.
 */
@Composable
fun SceneView(params: TreeParams?, species: Int, shape: Int, soilBottom: Boolean, bottomInsetPx: Int, modifier: Modifier = Modifier) {
    // A háló építése háttérszálon fut; csúszka mozgatásakor az előző, még futó számítás eredménye eldobódik.
    val mesh by produceState<TreeMesh?>(null, params, species, shape, soilBottom) {
        value = if (params == null) null else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { buildTree(params, species, shape, BuildOptions(soilBottom = soilBottom)) }
    }
    val current = mesh
    AndroidView(
        modifier = modifier,
        factory = { ctx -> GlView(ctx) },
        update = { v ->
            v.setMesh(current)
            v.setInset(bottomInsetPx)
        },
    )
}

private class Payload(val pos: FloatBuffer, val nor: FloatBuffer, val uv: FloatBuffer, val idx: ShortBuffer, val count: Int, val topY: Float)

private fun floats(a: FloatArray): FloatBuffer = ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(a); position(0) }

private class GlView(ctx: Context) : GLSurfaceView(ctx) {
    private val renderer = SceneRenderer()
    private val scale = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            renderer.dist = (renderer.dist / d.scaleFactor).coerceIn(6f, 140f)
            requestRender()
            return true
        }
    })
    private var lastX = 0f
    private var lastY = 0f

    init {
        setEGLContextClientVersion(2)
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun setMesh(m: TreeMesh?) {
        if (renderer.sourceMesh === m) return
        renderer.sourceMesh = m
        // a fa a talajszinttől (TREE_GROUND) épül: a talaj legyen y = 0
        val payload = if (m == null || m.vertexCount > MAX_VERTICES) null else {
            val pos = m.pos.copyOf()
            for (i in 0 until pos.size / 3) pos[i * 3 + 1] = pos[i * 3 + 1] - TREE_GROUND.toFloat()
            val idx = ByteBuffer.allocateDirect(m.idx.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
            for (v in m.idx) idx.put(v.toShort())
            idx.position(0)
            Payload(floats(pos), floats(m.nor), floats(m.uv), idx, m.idx.size, (m.topY - TREE_GROUND).toFloat())
        }
        renderer.payload = payload
        requestRender()
    }

    fun setInset(px: Int) {
        if (renderer.insetPx == px) return
        renderer.insetPx = px
        requestRender()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        scale.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { lastX = e.x; lastY = e.y }
            MotionEvent.ACTION_MOVE -> if (e.pointerCount == 1 && !scale.isInProgress) {
                renderer.yaw -= (e.x - lastX) * 0.4f
                renderer.pitch = (renderer.pitch + (e.y - lastY) * 0.3f).coerceIn(-10f, 80f)
                lastX = e.x; lastY = e.y
                requestRender()
            }
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> { lastX = e.x; lastY = e.y }
        }
        return true
    }
}

private class SceneRenderer : GLSurfaceView.Renderer {
    @Volatile var payload: Payload? = null
    @Volatile var sourceMesh: TreeMesh? = null
    @Volatile var insetPx = 0
    @Volatile var yaw = 25f
    @Volatile var pitch = 12f
    @Volatile var dist = 38f

    private var width = 1
    private var height = 1
    private var program = 0
    private var aPos = 0
    private var aNor = 0
    private var aUv = 0
    private var uMvp = 0
    private var uColor = 0
    private var uEye = 0
    private var ground: Payload? = null
    private val proj = FloatArray(16)
    private val view = FloatArray(16)
    private val shift = FloatArray(16)
    private val pv = FloatArray(16)
    private val mvp = FloatArray(16)

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        program = link(VERTEX, FRAGMENT)
        aPos = GLES20.glGetAttribLocation(program, "aPos")
        aNor = GLES20.glGetAttribLocation(program, "aNor")
        aUv = GLES20.glGetAttribLocation(program, "aUv")
        uMvp = GLES20.glGetUniformLocation(program, "uMvp")
        uColor = GLES20.glGetUniformLocation(program, "uColor")
        uEye = GLES20.glGetUniformLocation(program, "uEye")
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        ground = disc(60f, 48)
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = max(1, w); height = max(1, h)
        GLES20.glViewport(0, 0, w, h)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClearColor(FOG[0], FOG[1], FOG[2], 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val p = payload
        val topY = p?.topY ?: 20f
        val target = topY * 0.45f
        val yawR = Math.toRadians(yaw.toDouble()); val pitchR = Math.toRadians(pitch.toDouble())
        val ex = (dist * cos(pitchR) * sin(yawR)).toFloat()
        val ey = (target + dist * sin(pitchR)).toFloat()
        val ez = (dist * cos(pitchR) * cos(yawR)).toFloat()
        Matrix.perspectiveM(proj, 0, 40f, width.toFloat() / height, 0.5f, 400f)
        // a munkaasztal által takart sáv fölé tolja a képet (NDC-ben felfelé)
        Matrix.setIdentityM(shift, 0)
        Matrix.translateM(shift, 0, 0f, insetPx.toFloat() / height, 0f)
        Matrix.multiplyMM(pv, 0, shift, 0, proj, 0)
        Matrix.setLookAtM(view, 0, ex, ey, ez, 0f, target, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(mvp, 0, pv, 0, view, 0)

        GLES20.glUseProgram(program)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GLES20.glUniform3f(uEye, ex, ey, ez)
        ground?.let { draw(it, SOIL) }
        if (p != null) draw(p, BARK)
    }

    private fun draw(m: Payload, color: FloatArray) {
        GLES20.glUniform3f(uColor, color[0], color[1], color[2])
        GLES20.glEnableVertexAttribArray(aPos); GLES20.glEnableVertexAttribArray(aNor); GLES20.glEnableVertexAttribArray(aUv)
        m.pos.position(0); m.nor.position(0); m.uv.position(0); m.idx.position(0)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 12, m.pos)
        GLES20.glVertexAttribPointer(aNor, 3, GLES20.GL_FLOAT, false, 12, m.nor)
        GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, 8, m.uv)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, m.count, GLES20.GL_UNSIGNED_SHORT, m.idx)
        GLES20.glDisableVertexAttribArray(aPos); GLES20.glDisableVertexAttribArray(aNor); GLES20.glDisableVertexAttribArray(aUv)
    }

    /** Talajkorong a fa alatt (y = 0). */
    private fun disc(radius: Float, segments: Int): Payload {
        val pos = FloatArray((segments + 2) * 3)
        val nor = FloatArray((segments + 2) * 3)
        val uv = FloatArray((segments + 2) * 2)
        for (i in 0..segments) {
            val a = (i.toDouble() / segments) * 2 * Math.PI
            pos[(i + 1) * 3] = (cos(a) * radius).toFloat(); pos[(i + 1) * 3 + 2] = (sin(a) * radius).toFloat()
        }
        for (i in 0 until segments + 2) nor[i * 3 + 1] = 1f
        val idx = ByteBuffer.allocateDirect(segments * 3 * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        for (i in 0 until segments) { idx.put(0.toShort()); idx.put((i + 2).toShort()); idx.put((i + 1).toShort()) }
        idx.position(0)
        return Payload(floats(pos), floats(nor), floats(uv), idx, segments * 3, 0f)
    }

    private fun link(vs: String, fs: String): Int {
        fun compile(type: Int, src: String): Int {
            val s = GLES20.glCreateShader(type)
            GLES20.glShaderSource(s, src)
            GLES20.glCompileShader(s)
            return s
        }
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, compile(GLES20.GL_VERTEX_SHADER, vs))
        GLES20.glAttachShader(p, compile(GLES20.GL_FRAGMENT_SHADER, fs))
        GLES20.glLinkProgram(p)
        return p
    }

    private companion object {
        val FOG = floatArrayOf(0.56f, 0.66f, 0.55f)
        val BARK = floatArrayOf(0.42f, 0.30f, 0.20f)
        val SOIL = floatArrayOf(0.20f, 0.16f, 0.12f)

        const val VERTEX = """
            uniform mat4 uMvp;
            attribute vec3 aPos;
            attribute vec3 aNor;
            attribute vec2 aUv;
            varying vec3 vN;
            varying vec3 vW;
            varying vec2 vUv;
            void main() {
                vN = aNor;
                vW = aPos;
                vUv = aUv;
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """

        const val FRAGMENT = """
            precision mediump float;
            uniform vec3 uColor;
            uniform vec3 uEye;
            varying vec3 vN;
            varying vec3 vW;
            varying vec2 vUv;
            void main() {
                vec3 n = normalize(vN);
                vec3 sunDir = normalize(vec3(0.45, 0.8, 0.35));
                float ndl = max(dot(n, sunDir), 0.0);
                vec3 amb = mix(vec3(0.16, 0.14, 0.12), vec3(0.42, 0.50, 0.46), n.y * 0.5 + 0.5);
                float streak = 0.86 + 0.14 * sin(vUv.x * 190.0) * sin(vUv.y * 46.0 + vUv.x * 22.0);
                vec3 col = uColor * streak * (amb + vec3(1.0, 0.92, 0.78) * ndl * 0.85);
                float d = length(vW - uEye);
                float f = 1.0 - exp(-d * 0.012);
                gl_FragColor = vec4(mix(col, vec3(0.56, 0.66, 0.55), f), 1.0);
            }
        """
    }
}
