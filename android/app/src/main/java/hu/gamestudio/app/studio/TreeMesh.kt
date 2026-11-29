package hu.gamestudio.app.studio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A generált Kotlin `Geo.treeBody` tükre (src/tree/mesh.ts portja): minden képlet, só és sorrend egyezik a Kotlin
 * forrással, így az előnézet pontosan az a háló, amit a játék épít. A pozíciók ott Float-ra kerekítettek, ahol a Kotlin
 * FloatArray-be tárolja őket.
 */
const val TREE_GROUND = 1.1

/** GLES rövid indexek: a játék Kotlin mergeTreeParts-a ennél nagyobb hálót nem fogad el. */
const val MAX_VERTICES = 65535

class TreeMesh(
    val pos: FloatArray,
    val nor: FloatArray,
    val uv: FloatArray,
    val idx: IntArray,
    val topY: Double,
    /** A törzs rácsának oldalszáma. */
    val ringSides: Int,
    /** A törzs rácsának gyűrűi (az első rows × (ringSides + 1) csúcs a rács, alulról felfelé). */
    val rows: Int,
) {
    val vertexCount: Int get() = pos.size / 3
    val triangleCount: Int get() = idx.size / 3
}

class BuildOptions(
    val lifelike: Boolean = true,
    val shadow: Boolean = false,
    /** Az újabb repók pontosan a talajon kezdik a testet (`val bottom = TREE_GROUND`); a vágásmélység ilyenkor nem számít. */
    val soilBottom: Boolean = false,
)

private class MeshData(val pos: FloatArray, val uv: FloatArray, val idx: IntArray, val nor: FloatArray)

private fun f32(x: Double): Double = x.toFloat().toDouble()

private fun wrapAngle(x: Double): Double = (((x + PI) % (2 * PI)) + 2 * PI) % (2 * PI) - PI

/** hash(x, z, salt) a Simulation.kt-ból, 32 bites Int túlcsordulással: ugyanazt a fát adja, mint a játék. */
fun treeHash(x: Int, z: Int, salt: Int = 0): Double {
    var h = x * 374761393 + z * 668265263 + salt * 982451653
    h = (h xor (h ushr 13)) * 1274126177
    return ((h xor (h ushr 16)).toLong() and 0xFFFFFFFFL).toDouble() / 4294967295.0
}

private class FloatBuf {
    var a = FloatArray(1024)
    var n = 0
    fun add(v: Float) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = v }
    fun toArray(): FloatArray = a.copyOf(n)
}

private class IntBuf {
    var a = IntArray(1024)
    var n = 0
    fun add(v: Int) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = v }
    fun toArray(): IntArray = a.copyOf(n)
}

private class SurfaceBuilder {
    val pos = FloatBuf()
    val uv = FloatBuf()
    val idx = IntBuf()
    var n = 0
    fun vertex(x: Double, y: Double, z: Double, u: Double, v: Double): Int {
        pos.add(x.toFloat()); pos.add(y.toFloat()); pos.add(z.toFloat())
        uv.add(u.toFloat()); uv.add(v.toFloat())
        return n++
    }
    fun tri(a: Int, b: Int, c: Int) { idx.add(a); idx.add(b); idx.add(c) }
    fun x(i: Int): Double = pos.a[i * 3].toDouble()
    fun y(i: Int): Double = pos.a[i * 3 + 1].toDouble()
    fun z(i: Int): Double = pos.a[i * 3 + 2].toDouble()
}

private class TreeShape(private val p: TreeParams, sp: Int, shape: Int, n: Int) {
    val r: (Int) -> Double
    val k: Int = p.rootCount.toInt()
    private val ph = DoubleArray(4)
    private val swayA: Double
    private val swayB: Double
    private val swayZ: Double
    private val swayC: Double
    private val swell: Double
    private val burlA: Double
    private val burlY: Double
    private val burlH: Double
    private val taper: Double
    val topY: Double
    private val rootPhi = DoubleArray(k)
    private val rootReach = DoubleArray(k)
    private val rootHeight = DoubleArray(k)
    private val rootSteep = DoubleArray(k)
    private val rootSigma: Double
    private val rootAngleTan: Double

    init {
        val seed = sp * 16 + shape
        r = { salt -> treeHash(seed, 0, salt) }
        for (i in 0..3) ph[i] = r(300 + i) * 2 * PI
        swayA = (0.03 + r(304) * 0.09) * p.sway
        swayB = (0.02 + r(305) * 0.05) * p.sway
        swayZ = (0.03 + r(306) * 0.08) * p.sway
        swayC = 0.03 * p.sway
        swell = (0.04 + r(307) * 0.07) * p.swell
        burlA = r(308) * 2 * PI
        burlY = 5 + r(309) * 10
        burlH = (0.1 + r(310) * 0.15) * p.burl
        taper = 0.9 + r(311) * 0.25
        topY = p.height + r(312) * p.heightRand
        val used = BooleanArray(n)
        for (i in 0 until k) {
            var c = floor(((i + (r(210 + i) - 0.5) * p.rootSpread) * n) / k + 0.5).toInt() % n
            if (c < 0) c += n
            while (used[c]) c = (c + 1) % n
            used[c] = true
            rootPhi[i] = (c.toDouble() / n) * 2 * PI
        }
        for (i in 0 until k) {
            rootReach[i] = 1.6 * p.rootLength * (p.rootLenMin + r(230 + i) * p.rootLenRand) * (if (r(250 + i) < p.rootStubChance) p.rootStubScale else 1.0)
            rootHeight[i] = max(0.05, p.rootHMin + r(260 + i) * p.rootHRand)
            rootSteep[i] = p.rootSteepMin + r(270 + i) * p.rootSteepRand
        }
        rootSigma = ((2 * PI) / n) * p.rootWidth
        rootAngleTan = sin(p.rootAngle * PI / 180.0) / cos(p.rootAngle * PI / 180.0)
    }

    fun cx(y: Double): Double = sin(y * 0.3 + ph[0]) * swayA + sin(y * 0.71 + ph[1]) * swayB
    fun cz(y: Double): Double = cos(y * 0.26 + ph[2]) * swayZ + sin(y * 0.5 + ph[3]) * swayC

    fun radius(a: Double, y: Double): Double {
        val r0 = (p.trunkRadius + p.trunkTaper * (1.0 - y / 22.0)) * taper
        var sw = 1.0 + sin(a * 3 + y * 0.9 + ph[0]) * swell + sin(a * 2 + y * 0.23 + ph[1]) * swell
        val bd = wrapAngle(a - burlA)
        sw += burlH * exp(-(bd / 0.5) * (bd / 0.5) - ((y - burlY) / 1.6) * ((y - burlY) / 1.6))
        val fluting = (sin(a * 16.0 + y * 0.3) * 0.45 + sin(a * 8.0 - y * 0.15) * 0.55) * p.fluting
        val foot = min(1.0, max(0.0, 1.0 - (y - TREE_GROUND) / p.footHeight))
        val trunk = (r0 * sw + fluting) * (1.0 + foot * foot * p.footFlare) * p.trunkScale
        var ext = 0.0
        for (i in 0 until k) {
            val d = wrapAngle(a - rootPhi[i])
            val h = rootHeight[i]
            val f = max(
                0.0,
                if (y >= TREE_GROUND) {
                    if (y < TREE_GROUND + h) (1.0 - (y - TREE_GROUND) / h).pow(rootSteep[i]) else 0.0
                } else 1.0 + (TREE_GROUND - y) * p.rootDepth,
            )
            var crest = rootReach[i] * f
            if (p.rootAngle < 90.0 && f > 0.0 && y > TREE_GROUND) {
                // Csatlakozási szög: a csatlakozás közelében a gerinc legfeljebb rootAngle fokkal térhet el a függőlegestől.
                val t = (y - TREE_GROUND) / h
                val cap = (rootAngleTan * h * (1.0 - t)) / (t * t)
                val q = crest / cap
                crest /= (1.0 + q * q * q).pow(1.0 / 3.0)
            }
            ext = max(ext, crest * exp(-(d / rootSigma) * (d / rootSigma)))
        }
        return trunk + ext
    }
}

private fun rotateOnto(v: DoubleArray, a: DoubleArray, b: DoubleArray): DoubleArray {
    var ax = a[1] * b[2] - a[2] * b[1]
    var ay = a[2] * b[0] - a[0] * b[2]
    var az = a[0] * b[1] - a[1] * b[0]
    val s = sqrt(ax * ax + ay * ay + az * az)
    if (s < 1e-6) return v
    ax /= s; ay /= s; az /= s
    val c = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
    val d = ax * v[0] + ay * v[1] + az * v[2]
    return doubleArrayOf(
        v[0] * c + (ay * v[2] - az * v[1]) * s + ax * d * (1 - c),
        v[1] * c + (az * v[0] - ax * v[2]) * s + ay * d * (1 - c),
        v[2] * c + (ax * v[1] - ay * v[0]) * s + az * d * (1 - c),
    )
}

/** Terület-súlyozott normálisok (Float-számítás, mint a Kotlin FloatArray); gyűrűrácsnál a varrat összeolvasztható. */
private fun computeNormals(pos: FloatArray, idx: IntArray, weldRows: Int = 0, radial: Int = 0): FloatArray {
    val nor = FloatArray(pos.size)
    var i = 0
    while (i < idx.size) {
        val a = idx[i]; val b = idx[i + 1]; val c = idx[i + 2]
        val ux = pos[b * 3].toDouble() - pos[a * 3]; val uy = pos[b * 3 + 1].toDouble() - pos[a * 3 + 1]; val uz = pos[b * 3 + 2].toDouble() - pos[a * 3 + 2]
        val vx = pos[c * 3].toDouble() - pos[a * 3]; val vy = pos[c * 3 + 1].toDouble() - pos[a * 3 + 1]; val vz = pos[c * 3 + 2].toDouble() - pos[a * 3 + 2]
        val nx = uy * vz - uz * vy; val ny = uz * vx - ux * vz; val nz = ux * vy - uy * vx
        for (k in intArrayOf(a, b, c)) {
            nor[k * 3] = (nor[k * 3] + nx).toFloat()
            nor[k * 3 + 1] = (nor[k * 3 + 1] + ny).toFloat()
            nor[k * 3 + 2] = (nor[k * 3 + 2] + nz).toFloat()
        }
        i += 3
    }
    for (r in 0 until weldRows) {
        val first = r * (radial + 1)
        val last = first + radial
        for (k in 0 until 3) {
            val s = (nor[first * 3 + k].toDouble() + nor[last * 3 + k]).toFloat()
            nor[first * 3 + k] = s
            nor[last * 3 + k] = s
        }
    }
    normalize(nor)
    return nor
}

private fun normalize(nor: FloatArray) {
    for (v in 0 until nor.size / 3) {
        val x = nor[v * 3].toDouble(); val y = nor[v * 3 + 1].toDouble(); val z = nor[v * 3 + 2].toDouble()
        val l = sqrt(x * x + y * y + z * z)
        if (l > 1e-8) {
            nor[v * 3] = (x / l).toFloat()
            nor[v * 3 + 1] = (y / l).toFloat()
            nor[v * 3 + 2] = (z / l).toFloat()
        }
    }
}

/** Geo.finishTube: kifelé néző háromszögek ellenőrzése és varrat-összeolvasztott normálisok. */
private fun finishTube(pos: FloatArray, uv: FloatArray, rows: Int, radial: Int, centers: FloatArray): MeshData {
    val idx = IntArray((rows - 1) * radial * 6)
    var k = 0
    for (iy in 0 until rows - 1) for (ix in 0 until radial) {
        val a = iy * (radial + 1) + ix; val b = (iy + 1) * (radial + 1) + ix
        val c = (iy + 1) * (radial + 1) + ix + 1; val d = iy * (radial + 1) + ix + 1
        idx[k++] = a; idx[k++] = b; idx[k++] = d
        idx[k++] = b; idx[k++] = c; idx[k++] = d
    }
    var nor = computeNormals(pos, idx)
    var outward = 0.0
    for (row in 0 until rows) for (ix in 0 until radial) {
        val v = row * (radial + 1) + ix
        outward += nor[v * 3].toDouble() * (pos[v * 3].toDouble() - centers[row * 3]) +
            nor[v * 3 + 1].toDouble() * (pos[v * 3 + 1].toDouble() - centers[row * 3 + 1]) +
            nor[v * 3 + 2].toDouble() * (pos[v * 3 + 2].toDouble() - centers[row * 3 + 2])
    }
    if (outward < 0) {
        var i = 0
        while (i < idx.size) {
            val t = idx[i + 1]
            idx[i + 1] = idx[i + 2]
            idx[i + 2] = t
            i += 3
        }
        nor = computeNormals(pos, idx)
    }
    for (row in 0 until rows) {
        val a = row * (radial + 1)
        val b = a + radial
        var nx = nor[a * 3].toDouble() + nor[b * 3]; var ny = nor[a * 3 + 1].toDouble() + nor[b * 3 + 1]; var nz = nor[a * 3 + 2].toDouble() + nor[b * 3 + 2]
        val l = max(sqrt(nx * nx + ny * ny + nz * nz), 1e-8)
        nx /= l; ny /= l; nz /= l
        nor[a * 3] = nx.toFloat(); nor[a * 3 + 1] = ny.toFloat(); nor[a * 3 + 2] = nz.toFloat()
        nor[b * 3] = nx.toFloat(); nor[b * 3 + 1] = ny.toFloat(); nor[b * 3 + 2] = nz.toFloat()
    }
    return MeshData(pos, uv, idx, nor)
}

/** Geo.sweptTube: elvékonyodó cső a középvonal mentén. */
private fun sweptTube(points: List<DoubleArray>, radii: DoubleArray, radial: Int): MeshData {
    val rows = points.size
    val pos = FloatArray(rows * (radial + 1) * 3)
    val uv = FloatArray(rows * (radial + 1) * 2)
    val centers = FloatArray(rows * 3)
    var n = 0
    for (row in 0 until rows) {
        val p = points[row]
        val before = points[if (row == 0) 0 else row - 1]
        val after = points[if (row == rows - 1) rows - 1 else row + 1]
        var tx = f32(after[0] - before[0]); var ty = f32(after[1] - before[1]); var tz = f32(after[2] - before[2])
        val tl = max(sqrt(tx * tx + ty * ty + tz * tz), 1e-6)
        tx /= tl; ty /= tl; tz /= tl
        val refX = 0.0
        val refY = if (abs(ty) > 0.88) 0.0 else 1.0
        val refZ = if (abs(ty) > 0.88) 1.0 else 0.0
        var ux = ty * refZ - tz * refY; var uy = tz * refX - tx * refZ; var uz = tx * refY - ty * refX
        val ul = max(sqrt(ux * ux + uy * uy + uz * uz), 1e-6)
        ux /= ul; uy /= ul; uz /= ul
        val vx = ty * uz - tz * uy; val vy = tz * ux - tx * uz; val vz = tx * uy - ty * ux
        centers[row * 3] = p[0].toFloat(); centers[row * 3 + 1] = p[1].toFloat(); centers[row * 3 + 2] = p[2].toFloat()
        for (side in 0..radial) {
            val a = (side.toDouble() / radial) * 2 * PI
            val wobble = 1 + sin(a * 3 + row * 0.73) * 0.035 + sin(a * 5 - row * 0.41) * 0.018
            val r = radii[row] * wobble
            val ca = cos(a); val sa = sin(a)
            pos[n * 3] = (p[0] + (ux * ca + vx * sa) * r).toFloat()
            pos[n * 3 + 1] = (p[1] + (uy * ca + vy * sa) * r).toFloat()
            pos[n * 3 + 2] = (p[2] + (uz * ca + vz * sa) * r).toFloat()
            uv[n * 2] = (side.toDouble() / radial).toFloat()
            uv[n * 2 + 1] = (row.toDouble() / (rows - 1)).toFloat()
            n++
        }
    }
    return finishTube(pos, uv, rows, radial, centers)
}

/** three.js-féle Euler XYZ forgatás, oszlopfolytonos 4x4 (amit a Mat.compose egységskálával épít). */
private fun eulerXYZ(rx: Double, ry: Double, rz: Double): DoubleArray {
    val a = cos(rx); val b = sin(rx); val c = cos(ry); val d = sin(ry); val e = cos(rz); val f = sin(rz)
    val ae = a * e; val af = a * f; val be = b * e; val bf = b * f
    return doubleArrayOf(c * e, af + be * d, bf - ae * d, 0.0, -c * f, ae - bf * d, be + af * d, 0.0, d, -b * c, a * c, 0.0, 0.0, 0.0, 0.0, 1.0)
}

private fun mergeParts(parts: List<MeshData>, m: DoubleArray): MeshData {
    val vcount = parts.sumOf { it.pos.size / 3 }
    val icount = parts.sumOf { it.idx.size }
    val pos = FloatArray(vcount * 3); val nor = FloatArray(vcount * 3); val uv = FloatArray(vcount * 2)
    val idx = IntArray(icount)
    var vb = 0
    var ib = 0
    for (d in parts) {
        val vc = d.pos.size / 3
        for (v in 0 until vc) {
            val x = d.pos[v * 3].toDouble(); val y = d.pos[v * 3 + 1].toDouble(); val z = d.pos[v * 3 + 2].toDouble()
            val o = (vb + v) * 3
            pos[o] = (m[0] * x + m[4] * y + m[8] * z + m[12]).toFloat()
            pos[o + 1] = (m[1] * x + m[5] * y + m[9] * z + m[13]).toFloat()
            pos[o + 2] = (m[2] * x + m[6] * y + m[10] * z + m[14]).toFloat()
            uv[(vb + v) * 2] = d.uv[v * 2]
            uv[(vb + v) * 2 + 1] = d.uv[v * 2 + 1]
            val nx = d.nor[v * 3].toDouble(); val ny = d.nor[v * 3 + 1].toDouble(); val nz = d.nor[v * 3 + 2].toDouble()
            var tx = m[0] * nx + m[4] * ny + m[8] * nz; var ty = m[1] * nx + m[5] * ny + m[9] * nz; var tz = m[2] * nx + m[6] * ny + m[10] * nz
            val l = max(sqrt(tx * tx + ty * ty + tz * tz), 1e-8)
            tx /= l; ty /= l; tz /= l
            nor[o] = tx.toFloat(); nor[o + 1] = ty.toFloat(); nor[o + 2] = tz.toFloat()
        }
        for (j in d.idx.indices) idx[ib + j] = d.idx[j] + vb
        vb += vc
        ib += d.idx.size
    }
    return MeshData(pos, uv, idx, nor)
}

/** A fa teste (törzs, gyökér-kiszélesedés, ágak, mellékágak) egyetlen hálóként. */
fun buildTree(p: TreeParams, sp: Int, shape: Int, opts: BuildOptions = BuildOptions()): TreeMesh {
    val lifelike = opts.lifelike
    val shadow = opts.shadow
    val ridges = p.rootCount.toInt()
    val n = if (shadow) 2 * ridges else if (lifelike) max(p.radialMin.toInt(), (p.radialMult * ridges).toInt()) else max(p.radialMin.toInt(), 2 * ridges)
    val ts = TreeShape(p, sp, shape, n)
    val loopW = if (lifelike) 4 else 3

    val limbCount = if (shadow) 0 else p.limbCount.toInt()
    val per = p.limbsPerLevel.toInt()
    val limbY = DoubleArray(limbCount)
    val limbLen = DoubleArray(limbCount)
    for (b in 0 until limbCount) {
        limbY[b] = p.limbStart + b * p.limbSpacing + ts.r(60 + b) * p.limbJitter
        val raw = p.limbLenBase + b * p.limbLenSlope + ts.r(95 + b) * p.limbLenRand
        limbLen[b] = max(raw, 1.0) * p.limbLength
    }
    val groupFrom = ArrayList<Int>()
    val groupSize = ArrayList<Int>()
    var nextLimb = 0
    while (nextLimb < limbCount) {
        val want = if (ts.r(320 + groupFrom.size) > 0.25) per else max(1, per - 1)
        val cnt = min(want, limbCount - nextLimb)
        groupFrom.add(nextLimb)
        groupSize.add(cnt)
        nextLimb += cnt
    }
    val levels = groupFrom.size

    // A test a talaj alatt cutDepth mélyen lapos vágással végződik (az alap 0.6 a referencia 0.5-ös alsó sorát adja).
    val bottom = if (opts.soilBottom) TREE_GROUND else 0.5 + (0.6 - p.cutDepth)
    val ys = ArrayList<Double>()
    ys.add(bottom)
    if (shadow) {
        for (y in doubleArrayOf(0.5, 1.1, 1.8, 2.8, 4.2, 7.5, 14.0)) if (y > bottom + 0.05) ys.add(y)
        ys.add(ts.topY)
    } else {
        val flareTop = max(p.flareTop, TREE_GROUND + p.rootHMin + p.rootHRand + 0.4)
        val flareRows = min(12, max(3, floor(p.flareRows + 0.5).toInt()))
        val keep = BooleanArray(12)
        for (i in 0 until flareRows) keep[(i * 22 + (flareRows - 1)) / (2 * (flareRows - 1))] = true
        for ((fi, y) in doubleArrayOf(0.5, 0.8, 1.1, 1.25, 1.45, 1.7, 2.05, 2.45, 2.95, 3.55, 4.2, 5.0).withIndex()) {
            if (!keep[fi]) continue
            val v = if (opts.soilBottom) TREE_GROUND + ((y - 0.5) * (flareTop - TREE_GROUND)) / 4.5 else 0.5 + ((y - 0.5) * (flareTop - 0.5)) / 4.5
            if (v > bottom + 0.05) ys.add(v)
        }
    }
    fun last() = ys[ys.size - 1]
    val gap = p.limbHole
    val levelRow = ArrayList<Int>()
    var prevTop = last()
    for (l in 0 until levels) {
        var y = 0.0
        for (b in groupFrom[l] until groupFrom[l] + groupSize[l]) y += limbY[b]
        y = y / groupSize[l] + (ts.r(330 + l) - 0.5) * p.levelJitter
        y = max(y, prevTop + 2 * gap + 0.5 + (if (l == 0) 1.0 else 0.0))
        if (y - gap - last() > 3.2) ys.add((last() + y - gap) / 2)
        levelRow.add(ys.size)
        ys.add(y - gap)
        ys.add(y + gap)
        prevTop = y + gap
    }
    if (!shadow) ys.add(max(ts.topY, last() + 3.0))
    ys.add(last() + 0.7)
    val rows = ys.size
    val stride = n + 1

    val sb = SurfaceBuilder()
    for (r in 0 until rows) {
        val y = ys[r]
        val wx = ts.cx(y); val wz = ts.cz(y)
        for (c in 0..n) {
            val th = (c.toDouble() / n) * 2 * PI
            val rr = ts.radius(th, y) * (if (r == rows - 1) 0.3 else 1.0)
            sb.vertex(sin(th) * rr + wx, y, cos(th) * rr + wz, c.toDouble() / n, y / 22.0)
        }
    }
    val yTop = ys[rows - 1]
    val cap = sb.vertex(ts.cx(yTop), yTop + 0.25, ts.cz(yTop), 0.5, yTop / 22.0)
    for (c in 0 until n) sb.tri((rows - 1) * stride + c, (rows - 1) * stride + c + 1, cap)

    val forks = ArrayList<MeshData>()
    val hole = BooleanArray((rows - 1) * n)
    val rings0 = max(1, p.limbRings.toInt())
    for (l in 0 until levels) {
        val count = groupSize[l]
        val span = n / count
        val we = max(1, min(loopW, span - 1))
        val r0 = levelRow[l]
        for (j in 0 until count) {
            val b = groupFrom[l] + j
            val c0 = min(j * span + (ts.r(380 + b) * (span - we)).toInt(), n - we)
            for (c in c0 until c0 + we) hole[r0 * n + c] = true
            val kb = 2 * (we + 1)
            val loop = IntArray(kb)
            for (i in 0..we) {
                loop[i] = r0 * stride + c0 + i
                loop[we + 1 + i] = (r0 + 1) * stride + c0 + we - i
            }
            var px = 0.0; var py = 0.0; var pz = 0.0
            for (v in loop) { px += sb.x(v); py += sb.y(v); pz += sb.z(v) }
            px /= kb; py /= kb; pz /= kb
            var nx = px - ts.cx(py); var nz = pz - ts.cz(py)
            val nl = max(sqrt(nx * nx + nz * nz), 1e-9)
            nx /= nl; nz /= nl
            val n0 = doubleArrayOf(nx, 0.0, nz)
            val sx = -nz; val sz = nx
            val len = limbLen[b] * (0.9 + ts.r(340 + b) * 0.8)
            val rise = p.limbRiseMin + ts.r(350 + b) * p.limbRiseRange
            val bend = (ts.r(360 + b) - 0.5) * p.limbBend
            val curl = (ts.r(365 + b) - 0.5) * p.limbCurl
            val thick = (0.55 + ts.r(370 + b) * 0.4) * p.limbThick
            val R = rings0
            // Középvonal: R gyűrű és egy csúcs. Oldalra hajlik, kanyarog, emelkedik vagy lehajlik.
            val along = DoubleArray(R + 1)
            for (j2 in 0 until R) along[j2] = 0.14 + (j2 * 0.82) / R
            along[R] = 1.0
            fun lineAt(s: Double): DoubleArray {
                val side = bend * s.pow(1.5) + curl * sin(s * 2.8)
                return doubleArrayOf(px + nx * (s * len) + sx * side, py + rise * s.pow(1.8) - 0.15 * (1.0 - s), pz + nz * (s * len) + sz * side)
            }
            val cxs = DoubleArray(R + 1); val cys = DoubleArray(R + 1); val czs = DoubleArray(R + 1)
            for (j2 in 0..R) {
                val q = lineAt(along[j2])
                cxs[j2] = q[0]; cys[j2] = q[1]; czs[j2] = q[2]
            }
            val tx = DoubleArray(R + 1); val ty = DoubleArray(R + 1); val tz = DoubleArray(R + 1)
            for (j2 in 0..R) {
                val a = min(j2 + 1, R)
                val z = max(j2 - 1, 0)
                var dx = cxs[a] - cxs[z]; var dy = cys[a] - cys[z]; var dz = czs[a] - czs[z]
                val dl = max(sqrt(dx * dx + dy * dy + dz * dz), 1e-9)
                dx /= dl; dy /= dl; dz /= dl
                tx[j2] = dx; ty[j2] = dy; tz[j2] = dz
            }
            var sMin = 1e9; var sMax = -1e9; var yMin = 1e9; var yMax = -1e9
            var holeR = 0.0
            for (v in loop) {
                val sd = (sb.x(v) - px) * sx + (sb.z(v) - pz) * sz
                sMin = min(sMin, sd); sMax = max(sMax, sd)
                yMin = min(yMin, sb.y(v)); yMax = max(yMax, sb.y(v))
                val ex = sb.x(v) - px; val ey = sb.y(v) - py; val ez = sb.z(v) - pz
                holeR += sqrt(ex * ex + ey * ey + ez * ez)
            }
            holeR /= kb
            val round = min(1.0, ((sMax - sMin) * 1.15) / max(1e-6, yMax - yMin))
            val ring = ArrayList<IntArray>()
            var meanU = 0.0
            for (v in loop) meanU += sb.uv.a[v * 2].toDouble()
            meanU /= kb
            for (j2 in 0 until R) {
                val vScale = if (j2 == 0) (1.0 + round) / 2 else round
                val ringScale = (0.8 - (0.76 * j2) / R) * thick
                val rr = IntArray(kb)
                for (i in 0 until kb) {
                    val lv = loop[i]
                    val rv = rotateOnto(
                        doubleArrayOf((sb.x(lv) - px) * ringScale, (sb.y(lv) - py) * vScale * ringScale, (sb.z(lv) - pz) * ringScale),
                        n0,
                        doubleArrayOf(tx[j2], ty[j2], tz[j2]),
                    )
                    val u = sb.uv.a[lv * 2].toDouble(); val vv = sb.uv.a[lv * 2 + 1].toDouble()
                    rr[i] = sb.vertex(cxs[j2] + rv[0], cys[j2] + rv[1], czs[j2] + rv[2], u, vv + (along[j2] * len) / 22.0)
                }
                ring.add(rr)
            }
            val tip = sb.vertex(cxs[R], cys[R], czs[R], meanU, sb.uv.a[loop[0] * 2 + 1].toDouble() + len / 22.0)
            val rings = ArrayList<IntArray>()
            rings.add(loop)
            rings.addAll(ring)
            for (j2 in 0 until R) {
                val lower = rings[j2]; val upper = rings[j2 + 1]
                for (i in 0 until kb) {
                    val i2 = (i + 1) % kb
                    sb.tri(lower[i], lower[i2], upper[i])
                    sb.tri(lower[i2], upper[i2], upper[i])
                }
            }
            val lastRing = ring[R - 1]
            for (i in 0 until kb) sb.tri(lastRing[i], lastRing[(i + 1) % kb], tip)

            // Mellékágak: elvékonyodó csövek, az első gyűrűjük az ág középvonalán ül (az ágba ágyazva).
            val forkCount = p.forkCount.toInt()
            if (!shadow && forkCount > 0) {
                fun limbRadiusAt(s: Double): Double {
                    if (s >= along[R - 1]) {
                        val sl = along[R - 1]
                        return holeR * (0.8 - (0.76 * (R - 1)) / R) * thick * max(0.0, (1 - s) / (1 - sl))
                    }
                    val j2 = max(0, min(R - 2, floor(((s - 0.14) * R) / 0.82).toInt()))
                    val sa = along[j2]; val sbb = along[j2 + 1]
                    val t = max(0.0, min(1.0, (s - sa) / (sbb - sa)))
                    val ra = 0.8 - (0.76 * j2) / R; val rb = 0.8 - (0.76 * (j2 + 1)) / R
                    return holeR * (ra + (rb - ra) * t) * thick
                }
                for (f in 0 until forkCount) {
                    val salt = 400 + b * 8 + f
                    val off = if (forkCount > 1) f.toDouble() / (forkCount - 1) - 0.5 else 0.0
                    val s = min(0.92, max(0.1, p.forkStart + off * p.forkSpread + (ts.r(salt) - 0.5) * 0.08))
                    val base = lineAt(s)
                    val ahead = lineAt(min(1.0, s + 0.02))
                    var dx = ahead[0] - base[0]; var dy = ahead[1] - base[1]; var dz = ahead[2] - base[2]
                    val dl = max(sqrt(dx * dx + dy * dy + dz * dz), 1e-9)
                    dx /= dl; dy /= dl; dz /= dl
                    var qx = -dz; var qz = dx
                    val ql = max(sqrt(qx * qx + qz * qz), 1e-9)
                    qx /= ql; qz /= ql
                    val sign = (if (f % 2 == 0) 1.0 else -1.0) * (if (ts.r(salt + 1) < 0.5) -1.0 else 1.0)
                    var ex = dx + qx * p.forkAngle * sign; var ey = dy + p.forkRise; var ez = dz + qz * p.forkAngle * sign
                    val el = max(sqrt(ex * ex + ey * ey + ez * ez), 1e-9)
                    ex /= el; ey /= el; ez /= el
                    val fl = p.forkLength * len * (1.0 - s * 0.5) * (0.8 + ts.r(salt + 2) * 0.4)
                    val pts = ArrayList<DoubleArray>()
                    for (k2 in doubleArrayOf(0.0, 0.3, 0.65, 1.0)) {
                        pts.add(
                            doubleArrayOf(
                                f32(base[0] + ex * fl * k2 + dx * fl * 0.15 * k2 * k2),
                                f32(base[1] + ey * fl * k2 + dy * fl * 0.15 * k2 * k2),
                                f32(base[2] + ez * fl * k2 + dz * fl * 0.15 * k2 * k2),
                            ),
                        )
                    }
                    val fr = limbRadiusAt(s) * p.forkThick
                    forks.add(sweptTube(pts, doubleArrayOf(f32(fr), f32(fr * 0.72), f32(fr * 0.42), f32(0.012)), if (lifelike) 8 else 5))
                }
            }
        }
    }

    for (r in 0 until rows - 1) for (c in 0 until n) {
        if (hole[r * n + c]) continue
        val a = r * stride + c; val b = (r + 1) * stride + c
        val c2 = (r + 1) * stride + c + 1; val d = r * stride + c + 1
        sb.tri(a, d, b)
        sb.tri(b, d, c2)
    }

    val sPos = sb.pos.toArray()
    val sIdx = sb.idx.toArray()
    val sUv = sb.uv.toArray()
    val surface = MeshData(sPos, sUv, sIdx, computeNormals(sPos, sIdx, rows, n))
    val lean = p.lean * (0.4 + ts.r(313) * 1.8)
    val m = eulerXYZ(lean * (ts.r(314) * 2 - 1), 0.0, -lean * (ts.r(315) * 2 - 1))
    val parts = ArrayList<MeshData>()
    parts.add(surface)
    parts.addAll(forks)
    if (p.bottomCap > 0) {
        // Zárt alj: lapos legyező a legalsó gyűrű másolatán, lefelé néz, így alulról nem lehet belelátni a testbe.
        val cp = FloatArray((n + 2) * 3); val cu = FloatArray((n + 2) * 2); val ci = IntArray(n * 3); val cn = FloatArray((n + 2) * 3)
        for (c in 0..n) {
            cp[c * 3] = sPos[c * 3]; cp[c * 3 + 1] = sPos[c * 3 + 1]; cp[c * 3 + 2] = sPos[c * 3 + 2]
            cu[c * 2] = sUv[c * 2]; cu[c * 2 + 1] = sUv[c * 2 + 1]
        }
        val y0 = ys[0]
        cp[(n + 1) * 3] = ts.cx(y0).toFloat(); cp[(n + 1) * 3 + 1] = y0.toFloat(); cp[(n + 1) * 3 + 2] = ts.cz(y0).toFloat()
        cu[(n + 1) * 2] = 0.5f; cu[(n + 1) * 2 + 1] = (y0 / 22.0).toFloat()
        for (c in 0 until n) {
            ci[c * 3] = c + 1; ci[c * 3 + 1] = c; ci[c * 3 + 2] = n + 1
        }
        for (v in 0 until n + 2) cn[v * 3 + 1] = -1f
        parts.add(MeshData(cp, cu, ci, cn))
    }
    val merged = mergeParts(parts, m)
    return TreeMesh(merged.pos, merged.nor, merged.uv, merged.idx, yTop, n, rows)
}
