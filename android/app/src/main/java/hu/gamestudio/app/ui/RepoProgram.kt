package hu.gamestudio.app.ui

import android.opengl.GLES20
import android.opengl.Matrix
import hu.gamestudio.app.studio.ShaderProgram
import hu.gamestudio.app.studio.uniformDefault
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import kotlin.math.hypot
import kotlin.math.max

internal class RpUniform(val name: String, val base: String, val type: Int, val size: Int, val loc: Int)
internal class RpAttrib(val name: String, val type: Int, val loc: Int)

/** Egy képkocka közös adatai a repó valódi shadereinek. */
internal class RpFrame(
    val vp: FloatArray, val view: FloatArray, val proj: FloatArray, val invVp: FloatArray,
    val eye: FloatArray, val fog: FloatArray, val time: Double, val width: Int, val height: Int,
)

/** Egy elem anyaga (szín, fényesség, átlátszóság…), ahogy a játék `material()` hívása adja. */
internal class RpMaterial {
    var color: FloatArray = floatArrayOf(1f, 1f, 1f)
    var emissive = 0f
    var alpha = 1f
    var rough = 0.9f
    var mode = 0
    var fogOn = 1f
    /** További, név szerinti float uniformok (pl. glow, fade, steps az orb shadernek). */
    val extra = HashMap<String, Float>()
}

/**
 * A játék a shadereihez futásidőben fűz `#define`-okat (minőségi szint). Itt a kötelezően szükségeseket pótoljuk,
 * ha a forrás használja, de nem definiálja őket – különben a fordítás "undeclared identifier"-rel elbukik.
 */
internal fun rpWithDefines(src: String): String {
    val need = StringBuilder()
    if (src.contains("LOCAL_LIGHT_COUNT") && !src.contains("#define LOCAL_LIGHT_COUNT")) need.append("#define LOCAL_LIGHT_COUNT 2\n")
    if (need.isEmpty()) return src
    val v = src.indexOf("#version")
    if (v < 0) return src
    val nl = src.indexOf('\n', v)
    if (nl < 0) return src
    return src.substring(0, nl + 1) + need + src.substring(nl + 1)
}

/** A "lit" (hálós, példány-mátrixos) shader kiválasztása a repó shaderei közül. */
internal fun pickLitProgram(list: List<ShaderProgram>): ShaderProgram? {
    val c = list.filter { it.vs.contains("iA") && it.vs.contains("aNor") && it.fs.contains("uColor") && it.fs.contains("uAlpha") }
    return c.firstOrNull { it.id.contains("lit", ignoreCase = true) } ?: c.firstOrNull()
}

/** Az "orb" (átlátszó gömb, belül hullámzó fátyollal) shader: példány-mátrixos, `uSteps` és `uFade` uniformmal. */
internal fun pickOrbProgram(list: List<ShaderProgram>): ShaderProgram? {
    val c = list.filter { it.vs.contains("iA") && it.fs.contains("uSteps") && it.fs.contains("uFade") && it.fs.contains("uColor") }
    return c.firstOrNull { it.id.contains("orb", ignoreCase = true) } ?: c.firstOrNull()
}

/** A "sprite" (kamera felé néző fénypont) shader kiválasztása. */
internal fun pickSpriteProgram(list: List<ShaderProgram>): ShaderProgram? {
    val c = list.filter { it.vs.contains("gl_VertexID") && it.vs.contains("aSize") && it.vs.contains("aCol") && it.fs.contains("uTex") }
    return c.firstOrNull { it.id.contains("sprite", ignoreCase = true) } ?: c.firstOrNull()
}

private fun rpRnd(i: Double, k: Double): Double {
    val v = kotlin.math.sin(i * 127.1 + k * 311.7) * 43758.5453
    return v - kotlin.math.floor(v)
}

/** A fekete lyuk fátyol-textúrája (a játék `GlUtil.ringTexture()`-je): sugaras gyűrű, sötét ívekkel szaggatva. */
internal fun rpRingTexture(): Int {
    val size = 256
    val c = size / 2f
    val stops = floatArrayOf(0f, .4f, .66f, .8f, 1f)
    val al = floatArrayOf(0f, 0f, .55f, .22f, 0f)
    val a = FloatArray(size * size)
    for (y in 0 until size) for (x in 0 until size) {
        val d = hypot(x + 0.5f - c, y + 0.5f - c) / c
        var v = 0f
        if (d < 1f) {
            var k = 0
            while (k < 3 && d > stops[k + 1]) k++
            val t = (d - stops[k]) / (stops[k + 1] - stops[k])
            v = al[k] + (al[k + 1] - al[k]) * t
        }
        a[y * size + x] = v
    }
    val twoPi = 2 * Math.PI
    for (k in 0 until 14) {
        val a0 = rpRnd(k.toDouble(), 61.0) * twoPi
        val len = .3 + rpRnd(k.toDouble(), 62.0) * .9
        val sa = (.12 + rpRnd(k.toDouble(), 63.0) * .2).toFloat()
        val w = (14 + rpRnd(k.toDouble(), 64.0) * 30).toFloat()
        val r = c * (.55f + rpRnd(k.toDouble(), 65.0).toFloat() * .3f)
        for (y in 0 until size) for (x in 0 until size) {
            val dx = x + 0.5f - c
            val dy = y + 0.5f - c
            if (kotlin.math.abs(hypot(dx, dy) - r) >= w / 2) continue
            var rel = (kotlin.math.atan2(dy.toDouble(), dx.toDouble()) - a0) % twoPi
            if (rel < 0) rel += twoPi
            if (rel < len) a[y * size + x] *= (1f - sa)
        }
    }
    val buf = ByteBuffer.allocateDirect(size * size * 4)
    for (i in a.indices) {
        buf.put(255.toByte()); buf.put(255.toByte()); buf.put(255.toByte()); buf.put((a[i] * 255f).toInt().coerceIn(0, 255).toByte())
    }
    buf.position(0)
    val id = IntArray(1)
    GLES20.glGenTextures(1, id, 0)
    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id[0])
    GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, size, size, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    return id[0]
}

/** Puha, kör alakú fényfolt-textúra (az alfa csatornában), a fénypont-shaderek `uTex`-éhez. */
internal fun rpSoftTexture(): Int {
    val w = 128
    val h = 128
    val buf = ByteBuffer.allocateDirect(w * h * 4)
    for (y in 0 until h) for (x in 0 until w) {
        val d = hypot((x + 0.5f) / w - 0.5f, (y + 0.5f) / h - 0.5f) * 2f
        val a = max(1f - d, 0f)
        buf.put(255.toByte()); buf.put(255.toByte()); buf.put(255.toByte()); buf.put((a * a * 255f).toInt().coerceIn(0, 255).toByte())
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

/**
 * A repó egy valódi shader-párja (csúcs + fragment), amellyel a jelenet elemei a játékbeli módon rajzolódnak.
 * A közös uniformok képkockánként egyszer, az anyag (szín, alfa…) elemenként kerül be.
 */
internal class RepoProgram(val source: ShaderProgram, private val unitBase: Int) {
    var id = 0
        private set
    var error: String? = null
        private set
    private var uniforms: List<RpUniform> = emptyList()
    private var attribs: List<RpAttrib> = emptyList()
    private var locColor = -1
    private var locEmis = -1
    private var locAlpha = -1
    private var locRough = -1
    private var locMode = -1
    private var locFogOn = -1
    private var locModel = -1
    private val floatLocs = HashMap<String, Int>()
    private val samplerSlot = HashMap<String, Int>()
    private var locVp = -1
    private var hasInstance = false
    private val frameVp = FloatArray(16)
    private val mvp = FloatArray(16)
    val premultiplied: Boolean get() = source.premultiplied
    private val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }

    fun build(): Boolean {
        val vs = compile(GLES20.GL_VERTEX_SHADER, rpWithDefines(source.vs), "Csúcs-shader") ?: return false
        val fs = compile(GLES20.GL_FRAGMENT_SHADER, rpWithDefines(source.fs), "Fragment-shader")
        if (fs == null) { GLES20.glDeleteShader(vs); return false }
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, vs)
        GLES20.glAttachShader(p, fs)
        GLES20.glLinkProgram(p)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) {
            error = "Összekötés: " + GLES20.glGetProgramInfoLog(p).trim().take(300)
            GLES20.glDeleteProgram(p)
            return false
        }
        id = p
        val n = IntArray(1)
        val size = IntArray(1)
        val type = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_ACTIVE_UNIFORMS, n, 0)
        val us = ArrayList<RpUniform>()
        for (i in 0 until n[0]) {
            val name = GLES20.glGetActiveUniform(p, i, size, 0, type, 0)
            val loc = GLES20.glGetUniformLocation(p, name)
            if (loc < 0) continue
            val base = name.substringBefore('[')
            us.add(RpUniform(name, base, type[0], size[0], loc))
            val k = base.removePrefix("u").lowercase()
            val single = size[0] == 1
            if (type[0] == GLES20.GL_FLOAT && single) floatLocs[k] = loc
            when {
                type[0] == GLES20.GL_FLOAT_MAT4 && single && (k == "model" || k == "m" || k == "world" || k == "modelmatrix") -> locModel = loc
                type[0] == GLES20.GL_FLOAT_MAT4 && single && k.contains("vp") && !k.contains("inv") && !k.contains("light") && locVp < 0 -> locVp = loc
                k == "color" && type[0] == GLES20.GL_FLOAT_VEC3 && single -> locColor = loc
                (k == "emissive" || k == "emis") && type[0] == GLES20.GL_FLOAT_VEC3 && single -> locEmis = loc
                k == "alpha" && type[0] == GLES20.GL_FLOAT && single -> locAlpha = loc
                k == "rough" && type[0] == GLES20.GL_FLOAT && single -> locRough = loc
                k == "mode" && type[0] == GLES20.GL_INT && single -> locMode = loc
                k == "fogon" && type[0] == GLES20.GL_FLOAT && single -> locFogOn = loc
            }
        }
        uniforms = us
        GLES20.glGetProgramiv(p, GLES20.GL_ACTIVE_ATTRIBUTES, n, 0)
        val asx = ArrayList<RpAttrib>()
        for (i in 0 until n[0]) {
            val name = GLES20.glGetActiveAttrib(p, i, size, 0, type, 0)
            val loc = GLES20.glGetAttribLocation(p, name)
            if (loc >= 0) asx.add(RpAttrib(name, type[0], loc))
        }
        attribs = asx
        hasInstance = asx.any { it.name == "iA" }
        return true
    }

    fun release() {
        if (id != 0) GLES20.glDeleteProgram(id)
        id = 0
    }

    private fun compile(type: Int, src: String, label: String): Int? {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            error = label + ": " + GLES20.glGetShaderInfoLog(s).trim().take(300)
            GLES20.glDeleteShader(s)
            return null
        }
        return s
    }

    // ---- képkockánként egyszer: a közös uniformok

    fun beginFrame(f: RpFrame, tex: Int) {
        if (id == 0) return
        GLES20.glUseProgram(id)
        System.arraycopy(f.vp, 0, frameVp, 0, 16)
        val unit = intArrayOf(0)
        for (u in uniforms) setUniform(u, f, unit, tex)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
    }

    private fun setUniform(u: RpUniform, f: RpFrame, unit: IntArray, tex: Int) {
        val n = u.base.removePrefix("u").lowercase()
        when (u.type) {
            GLES20.GL_FLOAT -> {
                if (u.size > 1) { GLES20.glUniform1fv(u.loc, u.size, FloatArray(u.size), 0); return }
                val v = if (n == "time" || n == "t") (f.time % 1000.0).toFloat() else uniformDefault(u.base)?.getOrNull(0) ?: 0f
                GLES20.glUniform1f(u.loc, v)
            }
            GLES20.GL_FLOAT_VEC2 -> {
                if (u.size > 1) { GLES20.glUniform2fv(u.loc, u.size, FloatArray(u.size * 2), 0); return }
                val v = when (n) {
                    "res", "resolution", "size", "viewport", "screen" -> floatArrayOf(f.width.toFloat(), f.height.toFloat())
                    else -> uniformDefault(u.base) ?: floatArrayOf(0f, 0f)
                }
                GLES20.glUniform2f(u.loc, v.getOrElse(0) { 0f }, v.getOrElse(1) { 0f })
            }
            GLES20.GL_FLOAT_VEC3 -> {
                if (u.size > 1) { GLES20.glUniform3fv(u.loc, u.size, FloatArray(u.size * 3), 0); return }
                val v: FloatArray = when (n) {
                    "cam", "eye", "campos" -> f.eye
                    "fog" -> f.fog
                    "right" -> floatArrayOf(f.view[0], f.view[4], f.view[8])
                    "up" -> floatArrayOf(f.view[1], f.view[5], f.view[9])
                    "fwd", "forward" -> floatArrayOf(-f.view[2], -f.view[6], -f.view[10])
                    else -> uniformDefault(u.base) ?: floatArrayOf(0.5f, 0.5f, 0.5f)
                }
                GLES20.glUniform3f(u.loc, v.getOrElse(0) { 0f }, v.getOrElse(1) { 0f }, v.getOrElse(2) { 0f })
            }
            GLES20.GL_FLOAT_VEC4 -> GLES20.glUniform4fv(u.loc, u.size, FloatArray(u.size * 4), 0)
            GLES20.GL_FLOAT_MAT4 -> {
                if (u.size > 1) return
                val m = when {
                    n.contains("inv") -> f.invVp
                    n.contains("vp") || n.contains("viewproj") -> f.vp
                    n == "view" -> f.view
                    n == "proj" -> f.proj
                    else -> identity
                }
                GLES20.glUniformMatrix4fv(u.loc, 1, false, m, 0)
            }
            GLES20.GL_FLOAT_MAT3 -> GLES20.glUniformMatrix3fv(u.loc, 1, false, floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f), 0)
            GLES20.GL_INT, GLES20.GL_BOOL -> GLES20.glUniform1i(u.loc, 0)
            GLES20.GL_SAMPLER_2D -> {
                if (u.size > 1) return
                val slot = unitBase + unit[0]++
                samplerSlot[n] = slot
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + slot)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
                GLES20.glUniform1i(u.loc, slot)
            }
            // árnyéktérkép-mintavételező: üres egységre mutat, hogy ne ütközzön a sima textúrákkal
            0x8B62 -> GLES20.glUniform1i(u.loc, 15)
        }
    }

    /** Egy sampler átmeneti átkötése másik textúrára (pl. a fátyol-textúra a `uTex`-re), a következő képkockáig vagy visszakötésig. */
    fun bindSampler(name: String, tex: Int) {
        val s = samplerSlot[name] ?: return
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + s)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
    }

    // ---- elemenként: az anyag

    fun setMaterial(m: RpMaterial) {
        val c = m.color
        if (locColor >= 0) GLES20.glUniform3f(locColor, c[0], c[1], c[2])
        if (locEmis >= 0) GLES20.glUniform3f(locEmis, c[0] * m.emissive, c[1] * m.emissive, c[2] * m.emissive)
        if (locAlpha >= 0) GLES20.glUniform1f(locAlpha, m.alpha)
        if (locRough >= 0) GLES20.glUniform1f(locRough, m.rough)
        if (locMode >= 0) GLES20.glUniform1i(locMode, m.mode)
        if (locFogOn >= 0) GLES20.glUniform1f(locFogOn, m.fogOn)
        for ((k, v) in m.extra) { val l = floatLocs[k]; if (l != null) GLES20.glUniform1f(l, v) }
    }

    private fun const4(loc: Int, a: Float, b: Float, c: Float, d: Float) {
        GLES20.glDisableVertexAttribArray(loc)
        GLES20.glVertexAttrib4f(loc, a, b, c, d)
    }

    /** Hálós elem (gömb, gyűrű…): a csúcsadat a hálóból, a példány-mátrix oszlopai a `model`-ből. */
    fun drawLit(pos: FloatBuffer, nor: FloatBuffer, uv: FloatBuffer, idx: ShortBuffer, count: Int, model: FloatArray) {
        // az elem elhelyezése: példány-attribútumok (lent), model-uniform, vagy a model beleszorzása a VP-be
        if (locModel >= 0) {
            GLES20.glUniformMatrix4fv(locModel, 1, false, model, 0)
        } else if (!hasInstance && locVp >= 0) {
            Matrix.multiplyMM(mvp, 0, frameVp, 0, model, 0)
            GLES20.glUniformMatrix4fv(locVp, 1, false, mvp, 0)
        }
        for (a in attribs) {
            val k = a.name.removePrefix("a").lowercase()
            when {
                a.name == "iA" -> const4(a.loc, model[0], model[1], model[2], model[3])
                a.name == "iB" -> const4(a.loc, model[4], model[5], model[6], model[7])
                a.name == "iC" -> const4(a.loc, model[8], model[9], model[10], model[11])
                a.name == "iD" -> const4(a.loc, model[12], model[13], model[14], model[15])
                k == "pos" || k == "position" -> { GLES20.glEnableVertexAttribArray(a.loc); GLES20.glVertexAttribPointer(a.loc, 3, GLES20.GL_FLOAT, false, 0, pos) }
                k == "nor" || k == "normal" -> { GLES20.glEnableVertexAttribArray(a.loc); GLES20.glVertexAttribPointer(a.loc, 3, GLES20.GL_FLOAT, false, 0, nor) }
                k == "uv" || k == "texcoord" -> { GLES20.glEnableVertexAttribArray(a.loc); GLES20.glVertexAttribPointer(a.loc, 2, GLES20.GL_FLOAT, false, 0, uv) }
                else -> const4(a.loc, 0f, 0f, 0f, 1f)
            }
        }
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, count, GLES20.GL_UNSIGNED_SHORT, idx)
        for (a in attribs) GLES20.glDisableVertexAttribArray(a.loc)
    }

    /** A játék talaj-rácsa: csak (x, z) csúcsadat, a magasságot és a színt a shader számolja. */
    fun drawGround(xz: FloatBuffer, idx: ShortBuffer, count: Int) {
        for (a in attribs) {
            val k = a.name.removePrefix("a").lowercase()
            if (k == "xz") {
                GLES20.glEnableVertexAttribArray(a.loc)
                GLES20.glVertexAttribPointer(a.loc, 2, GLES20.GL_FLOAT, false, 0, xz)
            } else const4(a.loc, 0f, 0f, 0f, 1f)
        }
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, count, GLES20.GL_UNSIGNED_SHORT, idx)
        for (a in attribs) GLES20.glDisableVertexAttribArray(a.loc)
    }

    /** Kamera felé néző fénypont: a csúcs-shader a sarkokat a `gl_VertexID`-ből számolja, 4 csúcs, háromszögcsík. */
    fun drawSprite(x: Float, y: Float, z: Float, sx: Float, sy: Float, r: Float, g: Float, b: Float, a: Float) {
        for (at in attribs) {
            when (at.name.removePrefix("a").lowercase()) {
                "pos", "position" -> const4(at.loc, x, y, z, 1f)
                "size" -> const4(at.loc, sx, sy, 0f, 1f)
                "col", "color" -> const4(at.loc, r, g, b, a)
                else -> const4(at.loc, 0f, 0f, 0f, 1f)
            }
        }
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        for (at in attribs) GLES20.glDisableVertexAttribArray(at.loc)
    }
}
