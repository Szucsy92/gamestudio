package hu.gamestudio.app.ui

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import hu.gamestudio.app.CrashLog
import hu.gamestudio.app.studio.BuildOptions
import hu.gamestudio.app.studio.MAX_VERTICES
import hu.gamestudio.app.studio.MESH_DISC
import hu.gamestudio.app.studio.MESH_QUAD
import hu.gamestudio.app.studio.MESH_SPHERE
import hu.gamestudio.app.studio.MESH_TORUS
import hu.gamestudio.app.studio.CrownResult
import hu.gamestudio.app.studio.CrownStats
import hu.gamestudio.app.studio.Model
import hu.gamestudio.app.studio.buildCrown
import hu.gamestudio.app.studio.MODE_GLOW
import hu.gamestudio.app.studio.MODE_LIT
import hu.gamestudio.app.studio.ShaderProgram
import hu.gamestudio.app.studio.MODE_RING
import hu.gamestudio.app.studio.SceneItem
import hu.gamestudio.app.studio.SceneSpec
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
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A 3D nézet: OpenGL ES 2 felület, amely a teljes képernyőt kitölti (a rendszersávok alatt is). Egy ujj forgat (a talaj
 * alá is: lentről is látszik a jelenet), két ujj közelít és eltol. A munkaasztal által takart sáv fölé tolja a képet.
 * `tree`: a Fák jelenetéhez épített fa; `spec`: a többi elem jelenete (fénypontok, gyűrűk, gömbök).
 */
@Composable
fun SceneView(spec: SceneSpec, params: TreeParams?, species: Int, shape: Int, soilBottom: Boolean, bottomInsetPx: Int, resetKey: Int, modifier: Modifier = Modifier, onTap: () -> Unit = {}, shaders: List<ShaderProgram> = emptyList(), realShaders: Boolean = true, powerup: ShaderProgram? = null, groundProgram: ShaderProgram? = null,
    crownModel: Model? = null, crownEdits: Map<String, Double> = emptyMap(), onCrown: (CrownStats?) -> Unit = {}) {
    // A fa építése háttérszálon fut; csúszka mozgatásakor az előző, még futó számítás eredménye eldobódik.
    val mesh by produceState<TreeMesh?>(null, params, species, shape, soilBottom, spec.kind) {
        value = if (params == null || spec.kind != "tree") null else try {
            withContext(Dispatchers.Default) { buildTree(params, species, shape, BuildOptions(soilBottom = soilBottom)) }
        } catch (c: kotlinx.coroutines.CancellationException) { throw c } catch (t: Throwable) { CrashLog.record("fa-építés", t); null }
    }
    // A lombozat (korona) a repó értékeiből, szintén háttérszálon; a Fák jelenetében a törzzsel együtt látszik.
    val crown by produceState<CrownResult?>(null, crownModel, crownEdits, species, spec.kind) {
        value = if (crownModel == null || spec.kind != "tree") null else try {
            withContext(Dispatchers.Default) { buildCrown(crownModel, crownEdits, species) }
        } catch (c: kotlinx.coroutines.CancellationException) { throw c } catch (t: Throwable) { CrashLog.record("lombozat", t); null }
    }
    val crownResult = crown
    LaunchedEffect(crownResult) { onCrown(crownResult?.stats) }
    val current = mesh
    val gl = rememberGlHolder()
    GlLifecycle(gl)
    AndroidView(
        modifier = modifier,
        factory = { ctx -> GlView(ctx).also { gl.view = it } },
        update = { v ->
            v.setScene(spec, current)
            v.setCrown(crownResult?.mesh, crownResult?.color)
            v.setInset(bottomInsetPx)
            v.resetIfChanged(resetKey)
            v.onTap = onTap
            v.setShaders(shaders, realShaders, powerup, groundProgram)
        },
    )
}

private class Buf(val pos: FloatBuffer, val nor: FloatBuffer, val uv: FloatBuffer, val idx: ShortBuffer, val count: Int)

private fun floats(a: FloatArray): FloatBuffer = ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(a); position(0) }

private fun buf(pos: FloatArray, nor: FloatArray, uv: FloatArray, idx: ShortArray): Buf {
    val ib = ByteBuffer.allocateDirect(idx.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
    ib.put(idx); ib.position(0)
    return Buf(floats(pos), floats(nor), floats(uv), ib, idx.size)
}

private class GlView(ctx: Context) : GLSurfaceView(ctx) {
    private val renderer = SceneRenderer()
    private val scale = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            renderer.dist = (renderer.dist / d.scaleFactor).coerceIn(1.5f, 220f)
            requestRender()
            return true
        }
    })
    private var lastX = 0f
    private var lastY = 0f
    private var lastMidX = 0f
    private var lastMidY = 0f
    private var resetSeen = 0

    /** Egy rövid, egyujjas koppintás (nem húzás, nem csippentés) – a munkaasztal fiókjának bezárásához. */
    var onTap: () -> Unit = {}
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop.toFloat()
    private var downX = 0f
    private var downY = 0f
    private var tapOk = false

    init {
        setEGLContextClientVersion(3)
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    /** A repó valódi shaderei (a játékbeli kinézethez); `real = false` esetén az egyszerű beépített rajzolás. */
    fun setShaders(list: List<ShaderProgram>, real: Boolean, powerup: ShaderProgram?, groundProgram: ShaderProgram?) {
        if (renderer.shaders === list && renderer.realOn == real && renderer.powerup === powerup && renderer.groundSrcWanted === groundProgram) return
        renderer.shaders = list
        renderer.realOn = real
        renderer.powerup = powerup
        renderer.groundSrcWanted = groundProgram
        updateMode()
        requestRender()
    }

    /** Mozgó elemnél vagy idő-animált (power-up) shadernél folyamatosan rajzol, különben csak változáskor. */
    private fun updateMode() {
        val s = renderer.spec ?: return
        val timed = renderer.realOn && s.items.any { it.tag == "powerup" || it.tag == "follow" }
        val want = if (s.animated || timed) RENDERMODE_CONTINUOUSLY else RENDERMODE_WHEN_DIRTY
        if (renderMode != want) renderMode = want
    }

    fun setScene(spec: SceneSpec, m: TreeMesh?) {
        val first = renderer.spec == null
        val kindChanged = renderer.spec?.kind != spec.kind
        renderer.spec = spec
        // mozgó elemnél folyamatosan rajzol (a felület elveszte után magától leáll), különben csak változáskor
        updateMode()
        if (renderer.sourceMesh !== m) {
            renderer.sourceMesh = m
            // a fa a talajszinttől (TREE_GROUND) épül: a talaj legyen y = 0
            renderer.tree = if (m == null || m.vertexCount > MAX_VERTICES || m.nor.size != m.pos.size || m.uv.size < m.vertexCount * 2 || m.idx.any { it < 0 || it >= m.vertexCount }) null else try {
                val pos = m.pos.copyOf()
                for (i in 0 until pos.size / 3) pos[i * 3 + 1] = pos[i * 3 + 1] - TREE_GROUND.toFloat()
                buf(pos, m.nor, m.uv, ShortArray(m.idx.size) { m.idx[it].toShort() })
            } catch (t: Throwable) { CrashLog.record("fa-puffer", t); null }
            if (m != null && kindChanged.not()) renderer.treeTop = (m.topY - TREE_GROUND).toFloat()
        }
        if (first || kindChanged) renderer.frame(spec, m)
        requestRender()
    }

    /** A lombozat háló (a törzzsel azonos koordinátákban, TREE_GROUND-ra igazítva). */
    fun setCrown(m: TreeMesh?, color: FloatArray?) {
        if (color != null && !color.contentEquals(renderer.crownColor)) { renderer.crownColor = color.copyOf(); requestRender() }
        if (renderer.crownSource === m) return
        renderer.crownSource = m
        renderer.crown = if (m == null || m.vertexCount > MAX_VERTICES || m.nor.size != m.pos.size || m.uv.size < m.vertexCount * 2 || m.idx.any { it < 0 || it >= m.vertexCount }) null else try {
            val pos = m.pos.copyOf()
            for (i in 0 until pos.size / 3) pos[i * 3 + 1] = pos[i * 3 + 1] - TREE_GROUND.toFloat()
            buf(pos, m.nor, m.uv, ShortArray(m.idx.size) { m.idx[it].toShort() })
        } catch (t: Throwable) { CrashLog.record("korona-puffer", t); null }
        requestRender()
    }

    fun setInset(px: Int) {
        if (renderer.insetPx == px) return
        renderer.insetPx = px
        requestRender()
    }

    fun resetIfChanged(key: Int) {
        if (key == resetSeen) return
        resetSeen = key
        renderer.spec?.let { renderer.frame(it, renderer.sourceMesh) }
        requestRender()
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
                requestRender()
            } else if (e.pointerCount >= 2) {
                val mx = (e.getX(0) + e.getX(1)) / 2
                val my = (e.getY(0) + e.getY(1)) / 2
                renderer.pan(mx - lastMidX, my - lastMidY, height)
                lastMidX = mx; lastMidY = my
                requestRender()
            }
            MotionEvent.ACTION_UP -> {
                lastX = e.x; lastY = e.y
                if (tapOk) onTap()
                tapOk = false
            }
            MotionEvent.ACTION_POINTER_UP -> { lastX = e.x; lastY = e.y }
        }
        return true
    }
}

private class SceneRenderer : GLSurfaceView.Renderer {
    @Volatile var spec: SceneSpec? = null
    @Volatile var tree: Buf? = null
    @Volatile var crown: Buf? = null
    @Volatile var crownSource: TreeMesh? = null
    /** A repó Palette.crown színe (megjelenítési térben). */
    @Volatile var crownColor: FloatArray = CROWN
    @Volatile var sourceMesh: TreeMesh? = null
    @Volatile var treeTop = 20f
    @Volatile var insetPx = 0
    @Volatile var yaw = 25f
    @Volatile var pitch = 12f
    @Volatile var dist = 38f
    @Volatile var tx = 0f
    @Volatile var ty = 10f
    @Volatile var tz = 0f

    private val t0 = SystemClock.uptimeMillis()
    private var width = 1
    private var height = 1
    private var program = 0
    private var aPos = 0
    private var aNor = 0
    private var aUv = 0
    private var uVp = 0
    private var uModel = 0
    private var uColor = 0
    private var uAlpha = 0
    private var uMode = 0
    private var uEmis = 0
    private var uEye = 0
    private var uFog = 0
    private var sphere: Buf? = null
    private var quad: Buf? = null
    private var ground: Buf? = null
    private val tori = HashMap<Int, Buf>()
    @Volatile var shaders: List<ShaderProgram> = emptyList()
    @Volatile var realOn = true
    @Volatile var powerup: ShaderProgram? = null
    @Volatile var groundSrcWanted: ShaderProgram? = null
    private var groundProg: RepoProgram? = null
    private var groundSrc: ShaderProgram? = null
    private var groundXz: FloatBuffer? = null
    private var groundIdx: ShortBuffer? = null
    private var groundCount = 0
    private var orb: RepoProgram? = null
    private var orbSrc: ShaderProgram? = null
    private var lastPowerup: ShaderProgram? = null
    private var lit: RepoProgram? = null
    private var sprite: RepoProgram? = null
    private var litSrc: ShaderProgram? = null
    private var spriteSrc: ShaderProgram? = null
    private var lastList: List<ShaderProgram>? = null
    private var lastReal = true
    private var softTex = 0
    private var ringTex = 0
    private val invVp = FloatArray(16)
    private val rpMat = RpMaterial()
    private val proj = FloatArray(16)
    private val view = FloatArray(16)
    private val shift = FloatArray(16)
    private val pv = FloatArray(16)
    private val vp = FloatArray(16)
    private val model = FloatArray(16)
    private val tmp = FloatArray(16)
    private val camOffset = floatArrayOf(0f, 0f, 0f)

    /** Alapnézet a jelenethez: a kamera a jelenet közepére néz, a távolság a jelenet méretéhez igazodik. */
    fun frame(s: SceneSpec, m: TreeMesh?) {
        tx = 0f; tz = 0f
        if (s.kind == "tree" && m != null) {
            treeTop = (m.topY - TREE_GROUND).toFloat()
            ty = treeTop * 0.45f; dist = max(20f, treeTop * 1.7f)
        } else { ty = s.targetY; dist = s.dist }
    }

    /** Két ujjas eltolás: a kamera síkjában viszi a célpontot. */
    fun pan(dx: Float, dy: Float, viewH: Int) {
        val k = dist * 1.1f / max(1, viewH)
        val yawR = Math.toRadians(yaw.toDouble())
        tx -= (cos(yawR) * dx * k).toFloat()
        tz += (sin(yawR) * dx * k).toFloat()
        ty = (ty + dy * k).coerceAtLeast(-5f)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // új felület = a régi GL-objektumok elvesztek: a valódi shaderek újraépülnek
        lit = null; sprite = null; orb = null; groundProg = null; litSrc = null; spriteSrc = null; orbSrc = null; groundSrc = null; lastList = null; softTex = 0; ringTex = 0
        program = link(VERTEX, FRAGMENT)
        aPos = GLES20.glGetAttribLocation(program, "aPos")
        aNor = GLES20.glGetAttribLocation(program, "aNor")
        aUv = GLES20.glGetAttribLocation(program, "aUv")
        uVp = GLES20.glGetUniformLocation(program, "uVp")
        uModel = GLES20.glGetUniformLocation(program, "uModel")
        uColor = GLES20.glGetUniformLocation(program, "uColor")
        uAlpha = GLES20.glGetUniformLocation(program, "uAlpha")
        uMode = GLES20.glGetUniformLocation(program, "uMode")
        uEmis = GLES20.glGetUniformLocation(program, "uEmis")
        uEye = GLES20.glGetUniformLocation(program, "uEye")
        uFog = GLES20.glGetUniformLocation(program, "uFog")
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        sphere = makeSphere(24, 16)
        quad = makeQuad()
        ground = makeDisc(90f, 64)
        tori.clear()
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = max(1, w); height = max(1, h)
        GLES20.glViewport(0, 0, w, h)
    }

    @Volatile private var failed = false

    override fun onDrawFrame(gl: GL10?) {
        if (failed) return
        try { draw() } catch (t: Throwable) { failed = true; CrashLog.record("3D rajzolás", t) }
    }

    private fun draw() {
        val s = spec
        val fog = s?.fog ?: floatArrayOf(0.56f, 0.66f, 0.55f)
        GLES20.glClearColor(fog[0], fog[1], fog[2], 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val yawR = Math.toRadians(yaw.toDouble()); val pitchR = Math.toRadians(pitch.toDouble())
        val ex = tx + (dist * cos(pitchR) * sin(yawR)).toFloat()
        val ey = ty + (dist * sin(pitchR)).toFloat()
        val ez = tz + (dist * cos(pitchR) * cos(yawR)).toFloat()
        Matrix.perspectiveM(proj, 0, 40f, width.toFloat() / height, 0.2f, 600f)
        // a munkaasztal által takart sáv fölé tolja a képet (NDC-ben felfelé)
        Matrix.setIdentityM(shift, 0)
        Matrix.translateM(shift, 0, 0f, insetPx.toFloat() / height, 0f)
        Matrix.multiplyMM(pv, 0, shift, 0, proj, 0)
        Matrix.setLookAtM(view, 0, ex, ey, ez, tx, ty, tz, 0f, 1f, 0f)
        Matrix.multiplyMM(vp, 0, pv, 0, view, 0)

        try { prepareRepo(fog, ex, ey, ez) } catch (t: Throwable) { lit = null; sprite = null; orb = null; groundProg = null; litSrc = null; spriteSrc = null; orbSrc = null; groundSrc = null; CrashLog.record("valódi shader", t) }
        GLES20.glUseProgram(program)
        GLES20.glUniformMatrix4fv(uVp, 1, false, vp, 0)
        GLES20.glUniform3f(uEye, ex, ey, ez)
        GLES20.glUniform3f(uFog, fog[0], fog[1], fog[2])
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glDepthMask(true)

        // talaj: csak felülről látszik, így a talaj alá is be lehet nézni
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        Matrix.setIdentityM(model, 0)
        if (!drawGroundReal()) drawBuf(ground, model, SOIL, 1f, 0, 0f)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        val t = tree
        if (t != null) drawBuf(t, model, BARK, 1f, 3, 0f)
        val cr = crown
        if (cr != null) drawCrown(cr)

        if (s == null) return
        val now = (SystemClock.uptimeMillis() - t0) / 1000.0
        val items = if (s.animated) s.items.map { it.at(now) } else s.items
        // átlátszatlanok először, utána a áttetszők messzebbről közelebb
        val opaque = items.filter { !it.additive && it.alpha >= 0.99f && it.mode != MODE_GLOW && it.mode != MODE_RING }
        for (it in opaque) drawItem(it, ex, ey, ez)
        val translucent = items.filter { it !in opaque }.sortedByDescending { d2(it, ex, ey, ez) }
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glDepthMask(false)
        for (it in translucent) {
            if (it.additive) GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE) else GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            drawItem(it, ex, ey, ez)
        }
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun d2(i: SceneItem, ex: Float, ey: Float, ez: Float): Double {
        val dx = i.pos[0] - ex; val dy = i.pos[1] - ey; val dz = i.pos[2] - ez
        return dx * dx + dy * dy + dz * dz
    }

    private fun drawItem(i: SceneItem, ex: Float, ey: Float, ez: Float) {
        val b = when (i.mesh) {
            MESH_SPHERE -> sphere
            MESH_QUAD -> quad
            MESH_DISC -> unitDisc()
            MESH_TORUS -> torusFor(i.ratio)
            else -> null
        } ?: return
        if (i.billboard) {
            // a kamera jobb és felfelé vektora a nézeti mátrix soraiból
            Matrix.setIdentityM(model, 0)
            val sx = i.scale[0].toFloat(); val sy = i.scale[1].toFloat()
            model[0] = view[0] * sx; model[1] = view[4] * sx; model[2] = view[8] * sx
            model[4] = view[1] * sy; model[5] = view[5] * sy; model[6] = view[9] * sy
            model[8] = view[2]; model[9] = view[6]; model[10] = view[10]
            model[12] = i.pos[0].toFloat(); model[13] = i.pos[1].toFloat(); model[14] = i.pos[2].toFloat()
        } else {
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, i.pos[0].toFloat(), i.pos[1].toFloat(), i.pos[2].toFloat())
            Matrix.rotateM(model, 0, Math.toDegrees(i.rot[0]).toFloat(), 1f, 0f, 0f)
            Matrix.rotateM(model, 0, Math.toDegrees(i.rot[1]).toFloat(), 0f, 1f, 0f)
            Matrix.rotateM(model, 0, Math.toDegrees(i.rot[2]).toFloat(), 0f, 0f, 1f)
            Matrix.scaleM(model, 0, i.scale[0].toFloat(), i.scale[1].toFloat(), i.scale[2].toFloat())
        }
        if (drawReal(i, b, model)) return
        val mode = when (i.mode) { MODE_GLOW -> 1; MODE_RING -> 2; else -> 0 }
        drawBuf(b, model, i.color, if (i.mode == MODE_RING) i.alpha * 3f else i.alpha, mode, i.emissive)
    }

    // ---- a repó valódi shaderei

    /** A lombkorona: a játékban a lit shader 5-ös módja (lombozat), a Palette.crown színnel, hátlap-eldobással (zárt lebenyek). */
    private fun drawCrown(b: Buf) {
        Matrix.setIdentityM(model, 0)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)
        val p = lit
        if (realOn && p != null) {
            val m = rpMat
            m.extra.clear()
            setLin(crownColor)
            m.color = linCol
            m.emissive = 0f; m.alpha = 1f; m.rough = 0.9f; m.mode = 5; m.fogOn = 1f
            GLES20.glUseProgram(p.id)
            p.setMaterial(m)
            b.pos.position(0); b.nor.position(0); b.uv.position(0); b.idx.position(0)
            p.drawLit(b.pos, b.nor, b.uv, b.idx, b.count, model)
            GLES20.glUseProgram(program)
        } else {
            drawBuf(b, model, brighten(crownColor), 1f, 0, 0f)
        }
        GLES20.glDisable(GLES20.GL_CULL_FACE)
    }

    /** A játék talaja: 113 × 113 csúcsú, 200 m-es rács (Geo.groundGrid), amit a GROUND_VS a domborzat magasságára emel. */
    private fun drawGroundReal(): Boolean {
        val p = groundProg ?: return false
        if (groundXz == null) {
            val n = 112
            val xz = FloatArray((n + 1) * (n + 1) * 2)
            for (j in 0..n) for (i in 0..n) {
                xz[(j * (n + 1) + i) * 2] = -100f + i * (200f / n)
                xz[(j * (n + 1) + i) * 2 + 1] = -100f + j * (200f / n)
            }
            val idx = ShortArray(n * n * 6)
            var k = 0
            for (j in 0 until n) for (i in 0 until n) {
                val a = j * (n + 1) + i; val b = a + 1; val c = a + n + 1; val d = c + 1
                idx[k++] = a.toShort(); idx[k++] = c.toShort(); idx[k++] = b.toShort()
                idx[k++] = b.toShort(); idx[k++] = c.toShort(); idx[k++] = d.toShort()
            }
            groundXz = ByteBuffer.allocateDirect(xz.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().also { it.put(xz); it.position(0) }
            groundIdx = ByteBuffer.allocateDirect(idx.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer().also { it.put(idx); it.position(0) }
            groundCount = idx.size
        }
        val gx = groundXz ?: return false
        val gi = groundIdx ?: return false
        val m = rpMat
        m.extra.clear()
        setLin(spec?.ground ?: floatArrayOf(0.6f, 0.66f, 0.59f))
        m.color = linCol
        m.emissive = 0f; m.alpha = 1f; m.rough = 0.95f; m.mode = 3; m.fogOn = 1f
        gx.position(0); gi.position(0)
        GLES20.glUseProgram(p.id)
        p.setMaterial(m)
        p.drawGround(gx, gi, groundCount)
        GLES20.glUseProgram(program)
        return true
    }

    private val linCol = FloatArray(3)

    private fun lin(c: Float): Float = if (c <= 0.04045f) c / 12.92f else Math.pow(((c + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()

    private fun setLin(c: FloatArray) { for (k in 0 until 3) linCol[k] = lin(c[k]) }

    private fun sameSrc(a: ShaderProgram?, b: ShaderProgram?): Boolean = a != null && b != null && (a === b || (a.vs == b.vs && a.fs == b.fs))

    /** A "lit" (hálós, példány-mátrixos) és a "sprite" (kamera felé néző fénypont) shader kiválasztása a repó shaderei közül. */
    private fun pickLit(list: List<ShaderProgram>): ShaderProgram? = pickLitProgram(list)

    private fun pickSprite(list: List<ShaderProgram>): ShaderProgram? = pickSpriteProgram(list)

    private fun buildRepo(src: ShaderProgram, unitBase: Int): RepoProgram? {
        val p = RepoProgram(src, unitBase)
        if (p.build()) return p
        CrashLog.live.value = "Valódi shader (" + src.id + "): " + (p.error ?: "nem fordítható")
        return null
    }

    private fun ensureRepo() {
        val list = shaders
        val on = realOn
        val pu = powerup
        val gw = groundSrcWanted
        if (list === lastList && on == lastReal && pu === lastPowerup && gw === groundSrc) return
        lastList = list; lastReal = on; lastPowerup = pu
        val wantGround = if (on) gw else null
        if (!sameSrc(wantGround, groundSrc)) {
            groundProg?.release(); groundProg = null; groundSrc = wantGround
            if (wantGround != null) groundProg = buildRepo(wantGround, 0)
        }
        val wantLit = if (on) pickLit(list) else null
        val wantSprite = if (on) pickSprite(list) else null
        if (!sameSrc(wantLit, litSrc)) {
            lit?.release(); lit = null; litSrc = wantLit
            if (wantLit != null) lit = buildRepo(wantLit, 0)
        }
        if (!sameSrc(wantSprite, spriteSrc)) {
            sprite?.release(); sprite = null; spriteSrc = wantSprite
            if (wantSprite != null) sprite = buildRepo(wantSprite, 8)
        }
        val wantOrb = if (on) (pu ?: pickOrbProgram(list)) else null
        if (!sameSrc(wantOrb, orbSrc)) {
            orb?.release(); orb = null; orbSrc = wantOrb
            if (wantOrb != null) orb = buildRepo(wantOrb, 4)
        }
    }

    private fun prepareRepo(fog: FloatArray, ex: Float, ey: Float, ez: Float) {
        ensureRepo()
        val lp = lit
        val sp = sprite
        val op = orb
        val gp = groundProg
        if (lp == null && sp == null && op == null && gp == null) return
        if (softTex == 0) softTex = rpSoftTexture()
        if (ringTex == 0) ringTex = rpRingTexture()
        if (!Matrix.invertM(invVp, 0, vp, 0)) Matrix.setIdentityM(invVp, 0)
        // a játék a színeit lineáris térben számolja és a végén kódolja sRGB-be: a hex-színeket lineárissá váltjuk
        val fogLin = floatArrayOf(lin(fog[0]), lin(fog[1]), lin(fog[2]))
        val frame = RpFrame(vp, view, proj, invVp, floatArrayOf(ex, ey, ez), fogLin, (SystemClock.uptimeMillis() - t0) / 1000.0, width, height)
        lp?.beginFrame(frame, softTex)
        sp?.beginFrame(frame, softTex)
        op?.beginFrame(frame, softTex)
        gp?.beginFrame(frame, softTex)
    }

    /** Igaz, ha az elemet a repó valódi shadere rajzolta ki (gömb/gyűrű/korong: lit; fénypont: sprite). */
    private fun drawReal(i: SceneItem, b: Buf, model: FloatArray): Boolean {
        if (!realOn) return false
        val m = rpMat
        m.extra.clear()
        // a power-upokhoz a Shader fülön hozzárendelt shader (pl. a plazma-orb), a saját csúcs-shaderével
        if ((i.tag == "powerup" || i.tag == "follow") && i.mesh == MESH_SPHERE) {
            val p = orb
            if (p != null) {
                setLin(i.color)
                m.color = linCol
                m.emissive = i.emissive * 3f
                m.alpha = i.alpha
                m.rough = 0.2f
                m.mode = 0
                m.fogOn = 1f
                // a játék: uGlow = EMISSIVE · 0.8, uFade = 1, uSteps = 6 (magas minőség)
                m.extra["glow"] = i.emissive * 3f * 0.8f
                m.extra["fade"] = 1f
                m.extra["steps"] = 6f
                GLES20.glUseProgram(p.id)
                p.setMaterial(m)
                GLES20.glEnable(GLES20.GL_CULL_FACE); GLES20.glCullFace(GLES20.GL_FRONT)
                if (p.premultiplied) GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
                b.pos.position(0); b.nor.position(0); b.uv.position(0); b.idx.position(0)
                p.drawLit(b.pos, b.nor, b.uv, b.idx, b.count, model)
                if (p.premultiplied) GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
                GLES20.glDisable(GLES20.GL_CULL_FACE); GLES20.glCullFace(GLES20.GL_BACK)
                GLES20.glUseProgram(program)
                return true
            }
        }
        if (i.mode == MODE_LIT && (i.mesh == MESH_SPHERE || i.mesh == MESH_TORUS || i.mesh == MESH_DISC)) {
            val p = lit ?: return false
            setLin(i.color)
            m.color = linCol
            m.emissive = i.emissive * 3f
            m.alpha = i.alpha
            m.rough = if (i.alpha < 0.99f) 0.2f else 0.6f
            // "basic": a játék `material(mode = 2, fogOn = 0)` hívása (kapugyűrű, fekete lyuk teste): lapos szín, köd nélkül
            val basic = i.tag == "basic"
            m.mode = if (i.additive || basic) 2 else 0
            m.fogOn = if (basic) 0f else 1f
            val cull = i.alpha < 0.99f && i.mesh == MESH_SPHERE
            GLES20.glUseProgram(p.id)
            p.setMaterial(m)
            // a beépített gömb-háló körüljárása fordított, ezért a külső (hozzánk eső) lapok megtartásához az "elülsőt" vágjuk
            if (cull) { GLES20.glEnable(GLES20.GL_CULL_FACE); GLES20.glCullFace(GLES20.GL_FRONT) }
            b.pos.position(0); b.nor.position(0); b.uv.position(0); b.idx.position(0)
            p.drawLit(b.pos, b.nor, b.uv, b.idx, b.count, model)
            if (cull) { GLES20.glDisable(GLES20.GL_CULL_FACE); GLES20.glCullFace(GLES20.GL_BACK) }
            GLES20.glUseProgram(program)
            return true
        }
        if (i.mode == MODE_RING && i.mesh == MESH_QUAD && ringTex != 0) {
            // a fekete lyuk fátylai: a lit shader 1-es módja (a `uTex` alfája · uAlpha) a fátyol-textúrával, additívan, köd nélkül
            val p = lit ?: return false
            setLin(i.color)
            m.color = linCol
            m.emissive = 0f
            m.alpha = i.alpha
            m.rough = 0.9f
            m.mode = 1
            m.fogOn = 0f
            GLES20.glUseProgram(p.id)
            p.setMaterial(m)
            p.bindSampler("tex", ringTex)
            b.pos.position(0); b.nor.position(0); b.uv.position(0); b.idx.position(0)
            p.drawLit(b.pos, b.nor, b.uv, b.idx, b.count, model)
            p.bindSampler("tex", softTex)
            GLES20.glUseProgram(program)
            return true
        }
        if (i.mode == MODE_GLOW && i.mesh == MESH_QUAD && i.billboard) {
            val p = sprite ?: return false
            m.fogOn = 0f
            GLES20.glUseProgram(p.id)
            p.setMaterial(m)
            p.drawSprite(
                i.pos[0].toFloat(), i.pos[1].toFloat(), i.pos[2].toFloat(), i.scale[0].toFloat(), i.scale[1].toFloat(),
                lin(i.color[0]), lin(i.color[1]), lin(i.color[2]), i.alpha,
            )
            GLES20.glUseProgram(program)
            return true
        }
        return false
    }

    private fun drawBuf(b: Buf?, m: FloatArray, color: FloatArray, alpha: Float, mode: Int, emissive: Float) {
        if (b == null) return
        GLES20.glUniformMatrix4fv(uModel, 1, false, m, 0)
        GLES20.glUniform3f(uColor, color[0], color[1], color[2])
        GLES20.glUniform1f(uAlpha, alpha)
        GLES20.glUniform1f(uMode, mode.toFloat())
        GLES20.glUniform1f(uEmis, emissive)
        GLES20.glEnableVertexAttribArray(aPos); GLES20.glEnableVertexAttribArray(aNor); GLES20.glEnableVertexAttribArray(aUv)
        b.pos.position(0); b.nor.position(0); b.uv.position(0); b.idx.position(0)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 12, b.pos)
        GLES20.glVertexAttribPointer(aNor, 3, GLES20.GL_FLOAT, false, 12, b.nor)
        GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, 8, b.uv)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, b.count, GLES20.GL_UNSIGNED_SHORT, b.idx)
        GLES20.glDisableVertexAttribArray(aPos); GLES20.glDisableVertexAttribArray(aNor); GLES20.glDisableVertexAttribArray(aUv)
    }

    private var unit: Buf? = null
    private fun unitDisc(): Buf = unit ?: makeDisc(1f, 48).also { unit = it }

    private fun torusFor(ratio: Float): Buf {
        val key = (ratio * 100000).toInt()
        return tori.getOrPut(key) { makeTorus(1f, max(0.002f, ratio), 48, 12) }
    }

    // ---- alakzatok

    private fun makeSphere(seg: Int, rings: Int): Buf {
        val pos = FloatArray((seg + 1) * (rings + 1) * 3)
        val uv = FloatArray((seg + 1) * (rings + 1) * 2)
        var n = 0
        for (r in 0..rings) for (s in 0..seg) {
            val th = Math.PI * r / rings; val ph = 2 * Math.PI * s / seg
            pos[n * 3] = (sin(th) * cos(ph)).toFloat(); pos[n * 3 + 1] = cos(th).toFloat(); pos[n * 3 + 2] = (sin(th) * sin(ph)).toFloat()
            uv[n * 2] = s.toFloat() / seg; uv[n * 2 + 1] = r.toFloat() / rings
            n++
        }
        val idx = ShortArray(seg * rings * 6)
        var k = 0
        for (r in 0 until rings) for (s in 0 until seg) {
            val a = r * (seg + 1) + s; val b = a + seg + 1
            idx[k++] = a.toShort(); idx[k++] = b.toShort(); idx[k++] = (a + 1).toShort()
            idx[k++] = (a + 1).toShort(); idx[k++] = b.toShort(); idx[k++] = (b + 1).toShort()
        }
        return buf(pos, pos.copyOf(), uv, idx)
    }

    /** Egységnyi négyzet az XY síkban (a fénypontok és gyűrűk alapja). */
    private fun makeQuad(): Buf {
        val pos = floatArrayOf(-.5f, -.5f, 0f, .5f, -.5f, 0f, .5f, .5f, 0f, -.5f, .5f, 0f)
        val nor = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f)
        val uv = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)
        return buf(pos, nor, uv, shortArrayOf(0, 1, 2, 0, 2, 3))
    }

    /** Korong az XZ síkban, felfelé néző (CCW felülről). */
    private fun makeDisc(radius: Float, segments: Int): Buf {
        val pos = FloatArray((segments + 2) * 3)
        val nor = FloatArray((segments + 2) * 3)
        val uv = FloatArray((segments + 2) * 2)
        for (i in 0..segments) {
            val a = (i.toDouble() / segments) * 2 * Math.PI
            pos[(i + 1) * 3] = (cos(a) * radius).toFloat(); pos[(i + 1) * 3 + 2] = (sin(a) * radius).toFloat()
        }
        for (i in 0 until segments + 2) nor[i * 3 + 1] = 1f
        val idx = ShortArray(segments * 3)
        for (i in 0 until segments) { idx[i * 3] = 0; idx[i * 3 + 1] = (i + 2).toShort(); idx[i * 3 + 2] = (i + 1).toShort() }
        return buf(pos, nor, uv, idx)
    }

    /** Gyűrű az XY síkban: R a gyűrű, r a cső sugara. */
    private fun makeTorus(R: Float, r: Float, seg: Int, tube: Int): Buf {
        val n = (seg + 1) * (tube + 1)
        val pos = FloatArray(n * 3); val nor = FloatArray(n * 3); val uv = FloatArray(n * 2)
        var k = 0
        for (i in 0..seg) for (j in 0..tube) {
            val u = 2 * Math.PI * i / seg; val v = 2 * Math.PI * j / tube
            val cx = cos(u).toFloat(); val cy = sin(u).toFloat()
            val cv = cos(v).toFloat(); val sv = sin(v).toFloat()
            pos[k * 3] = (R + r * cv) * cx; pos[k * 3 + 1] = (R + r * cv) * cy; pos[k * 3 + 2] = r * sv
            nor[k * 3] = cv * cx; nor[k * 3 + 1] = cv * cy; nor[k * 3 + 2] = sv
            uv[k * 2] = i.toFloat() / seg; uv[k * 2 + 1] = j.toFloat() / tube
            k++
        }
        val idx = ShortArray(seg * tube * 6)
        var m = 0
        for (i in 0 until seg) for (j in 0 until tube) {
            val a = i * (tube + 1) + j; val b = a + tube + 1
            idx[m++] = a.toShort(); idx[m++] = b.toShort(); idx[m++] = (a + 1).toShort()
            idx[m++] = (a + 1).toShort(); idx[m++] = b.toShort(); idx[m++] = (b + 1).toShort()
        }
        return buf(pos, nor, uv, idx)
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
        val BARK = floatArrayOf(0.42f, 0.30f, 0.20f)
        /** A játék Palette.crown alapszíne (0x17251c); a repóból olvasott szín ezt váltja. */
        val CROWN = floatArrayOf(0.090f, 0.145f, 0.110f)
        /** Az egyszerű rajzoláshoz világosított lombszín (az alapszínből ugyanazt adja, mint korábban a 0.13/0.30/0.17). */
        fun brighten(c: FloatArray) = floatArrayOf((c[0] * 1.45f).coerceAtMost(1f), (c[1] * 2.05f).coerceAtMost(1f), (c[2] * 1.55f).coerceAtMost(1f))
        val SOIL = floatArrayOf(0.20f, 0.17f, 0.13f)

        const val VERTEX = """
            uniform mat4 uVp;
            uniform mat4 uModel;
            attribute vec3 aPos;
            attribute vec3 aNor;
            attribute vec2 aUv;
            varying vec3 vN;
            varying vec3 vW;
            varying vec2 vUv;
            void main() {
                vec4 w = uModel * vec4(aPos, 1.0);
                vW = w.xyz;
                vN = (uModel * vec4(aNor, 0.0)).xyz;
                vUv = aUv;
                gl_Position = uVp * w;
            }
        """

        const val FRAGMENT = """
            precision mediump float;
            uniform vec3 uColor;
            uniform vec3 uEye;
            uniform vec3 uFog;
            uniform float uAlpha;
            uniform float uMode;
            uniform float uEmis;
            varying vec3 vN;
            varying vec3 vW;
            varying vec2 vUv;
            void main() {
                if (uMode > 0.5 && uMode < 1.5) {
                    float d = length(vUv * 2.0 - 1.0);
                    float a = pow(max(1.0 - d, 0.0), 2.0);
                    gl_FragColor = vec4(uColor, a * uAlpha);
                    return;
                }
                if (uMode > 1.5 && uMode < 2.5) {
                    float d = length(vUv * 2.0 - 1.0);
                    float a = smoothstep(0.5, 0.72, d) * (1.0 - smoothstep(0.8, 1.0, d));
                    gl_FragColor = vec4(uColor, a * uAlpha);
                    return;
                }
                vec3 n = normalize(vN);
                vec3 sunDir = normalize(vec3(0.45, 0.8, 0.35));
                float ndl = max(dot(n, sunDir), 0.0);
                vec3 amb = mix(vec3(0.16, 0.14, 0.12), vec3(0.42, 0.50, 0.46), n.y * 0.5 + 0.5);
                float streak = 1.0;
                if (uMode > 2.5) streak = 0.86 + 0.14 * sin(vUv.x * 190.0) * sin(vUv.y * 46.0 + vUv.x * 22.0);
                vec3 col = uColor * streak * (amb + vec3(1.0, 0.92, 0.78) * ndl * 0.85) + uColor * uEmis;
                float dd = length(vW - uEye);
                float f = 1.0 - exp(-dd * 0.008);
                gl_FragColor = vec4(mix(col, uFog, f), uAlpha);
            }
        """
    }
}
