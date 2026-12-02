package hu.gamestudio.app.studio

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A lombozat (a fák lombkoronája): a játék `Geo.treeCanopy` / `crown` / `crownRadius` generátorának portja. A játék ezeket
 * a számokat a függvények törzsébe írja, ezért itt a repó forrásából olvassuk őket (a szerkesztéseket is beleértve),
 * így a Lombkorona sorok átírása azonnal látszik a fán. Ami nem található meg a forrásban, az a játék alapértéke marad.
 */
class CrownStats(
    val lobes: Int,
    val nearSubdivisions: Int,
    val farSubdivisions: Int,
    val nearTriangles: Int,
    val farTriangles: Int,
    val nearVertices: Int,
    /** Hány háromszöget hagyott el a rendszer, mert egy másik lebeny belsejében volt (nem látszanak). */
    val buriedTriangles: Int,
    /** A korona mérete túl nagy a rajzoláshoz (65 535 csúcs fölött). */
    val tooBig: Boolean,
    /** Hány lombozat-érték található meg a repó kódjában (a többi a játék alapértéke). */
    val found: Int = 0,
    val total: Int = CROWN_SPECS.size,
)

/** `color`: a repó Palette.crown színe (megjelenítési térben), a szerkesztésekkel. */
class CrownResult(val mesh: TreeMesh?, val stats: CrownStats, val color: FloatArray = floatArrayOf(0.090f, 0.145f, 0.110f))

private class Md(val pos: FloatArray, val uv: FloatArray, val idx: IntArray) {
    var nor: FloatArray = FloatArray(pos.size)
    val vertexCount: Int get() = pos.size / 3

    fun computeNormals() {
        nor = FloatArray(pos.size)
        var i = 0
        while (i + 2 < idx.size) {
            val a = idx[i]; val b = idx[i + 1]; val c = idx[i + 2]
            val ux = pos[b * 3] - pos[a * 3]; val uy = pos[b * 3 + 1] - pos[a * 3 + 1]; val uz = pos[b * 3 + 2] - pos[a * 3 + 2]
            val vx = pos[c * 3] - pos[a * 3]; val vy = pos[c * 3 + 1] - pos[a * 3 + 1]; val vz = pos[c * 3 + 2] - pos[a * 3 + 2]
            val nx = uy * vz - uz * vy; val ny = uz * vx - ux * vz; val nz = ux * vy - uy * vx
            for (k in intArrayOf(a, b, c)) { nor[k * 3] += nx; nor[k * 3 + 1] += ny; nor[k * 3 + 2] += nz }
            i += 3
        }
        for (k in 0 until vertexCount) {
            val l = sqrt(nor[k * 3] * nor[k * 3] + nor[k * 3 + 1] * nor[k * 3 + 1] + nor[k * 3 + 2] * nor[k * 3 + 2])
            if (l > 1e-8f) { nor[k * 3] /= l; nor[k * 3 + 1] /= l; nor[k * 3 + 2] /= l }
        }
    }
}

private fun icosphere(subdivisions: Int): Md {
    val t = (1f + sqrt(5f)) / 2f
    val v = arrayListOf(
        floatArrayOf(-1f, t, 0f), floatArrayOf(1f, t, 0f), floatArrayOf(-1f, -t, 0f), floatArrayOf(1f, -t, 0f),
        floatArrayOf(0f, -1f, t), floatArrayOf(0f, 1f, t), floatArrayOf(0f, -1f, -t), floatArrayOf(0f, 1f, -t),
        floatArrayOf(t, 0f, -1f), floatArrayOf(t, 0f, 1f), floatArrayOf(-t, 0f, -1f), floatArrayOf(-t, 0f, 1f),
    )
    for (p in v) { val l = sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]); p[0] /= l; p[1] /= l; p[2] /= l }
    var f = arrayListOf(
        intArrayOf(0, 11, 5), intArrayOf(0, 5, 1), intArrayOf(0, 1, 7), intArrayOf(0, 7, 10), intArrayOf(0, 10, 11),
        intArrayOf(1, 5, 9), intArrayOf(5, 11, 4), intArrayOf(11, 10, 2), intArrayOf(10, 7, 6), intArrayOf(7, 1, 8),
        intArrayOf(3, 9, 4), intArrayOf(3, 4, 2), intArrayOf(3, 2, 6), intArrayOf(3, 6, 8), intArrayOf(3, 8, 9),
        intArrayOf(4, 9, 5), intArrayOf(2, 4, 11), intArrayOf(6, 2, 10), intArrayOf(8, 6, 7), intArrayOf(9, 8, 1),
    )
    repeat(subdivisions) {
        val cache = HashMap<Long, Int>()
        fun mid(a: Int, b: Int): Int {
            val key = (minOf(a, b).toLong() shl 32) or maxOf(a, b).toLong()
            return cache.getOrPut(key) {
                val p = floatArrayOf((v[a][0] + v[b][0]) / 2, (v[a][1] + v[b][1]) / 2, (v[a][2] + v[b][2]) / 2)
                val l = sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]); p[0] /= l; p[1] /= l; p[2] /= l
                v += p; v.size - 1
            }
        }
        val next = ArrayList<IntArray>()
        for (tri in f) {
            val a = mid(tri[0], tri[1]); val b = mid(tri[1], tri[2]); val c = mid(tri[2], tri[0])
            next += intArrayOf(tri[0], a, c); next += intArrayOf(tri[1], b, a); next += intArrayOf(tri[2], c, b); next += intArrayOf(a, b, c)
        }
        f = next
    }
    val pos = FloatArray(v.size * 3); val uv = FloatArray(v.size * 2)
    for (i in v.indices) {
        pos[i * 3] = v[i][0]; pos[i * 3 + 1] = v[i][1]; pos[i * 3 + 2] = v[i][2]
        uv[i * 2] = 0.5f + atan2(v[i][2], v[i][0]) / (2f * PI.toFloat()); uv[i * 2 + 1] = 0.5f - v[i][1] / 2f
    }
    val idx = IntArray(f.size * 3) { f[it / 3][it % 3] }
    return Md(pos, uv, idx).also { it.computeNormals() }
}

/** A játék `hash(x, z, salt)` függvénye (az Int-túlcsordulás ugyanúgy forog, mint a JS `| 0`). */
private fun crownHash(x: Int, z: Int, salt: Int): Double {
    var h = x * 374761393 + z * 668265263 + salt * 982451653
    h = (h xor (h ushr 13)) * 1274126177
    return ((h xor (h ushr 16)).toLong() and 0xFFFFFFFFL).toDouble() / 4294967295.0
}

// ---- a háló

private fun crownRadius(t: CrownTune, x: Float, y: Float, z: Float): Float {
    val n = sin(x * t.f("n0") + y * t.f("n1")) * sin(z * t.f("n2") - y * t.f("n3")) * t.f("n4") + sin(x * t.f("n5") + z * t.f("n6")) * t.f("n7")
    val lump = sin(x * t.f("l0") + t.f("l1")) * sin(z * t.f("l2") + y * t.f("l3")) * t.f("l4") +
        sin(y * t.f("l5") + x * t.f("l6")) * cos(z * t.f("l7")) * t.f("l8")
    return max(t.f("floor"), 1 + n + lump)
}

private fun crownMd(t: CrownTune, subdivisions: Int): Md {
    val g = icosphere(subdivisions)
    for (i in 0 until g.vertexCount) {
        val x = g.pos[i * 3]; val y = g.pos[i * 3 + 1]; val z = g.pos[i * 3 + 2]
        val k = crownRadius(t, x, y, z)
        g.pos[i * 3] = x * k; g.pos[i * 3 + 1] = y * k * (if (y * k < 0) t.f("squashLow") else t.f("squashHigh")); g.pos[i * 3 + 2] = z * k
    }
    g.computeNormals()
    return g
}

private fun crownLodMd(t: CrownTune, near: Int, far: Int): Md {
    val hi = crownMd(t, near)
    if (far >= near) return hi
    val lo = icosphere(far)
    val n = lo.vertexCount
    val m = Md(hi.pos.copyOf(n * 3), hi.uv.copyOf(n * 2), lo.idx)
    m.nor = hi.nor.copyOf(n * 3)
    return m
}

private fun composeYXZ(out: FloatArray, px: Double, py: Double, pz: Double, ex: Double, ey: Double, ez: Double, sx: Double, sy: Double, sz: Double) {
    fun rx(a: Double) = doubleArrayOf(1.0, 0.0, 0.0, 0.0, cos(a), -sin(a), 0.0, sin(a), cos(a))
    fun ry(a: Double) = doubleArrayOf(cos(a), 0.0, sin(a), 0.0, 1.0, 0.0, -sin(a), 0.0, cos(a))
    fun rz(a: Double) = doubleArrayOf(cos(a), -sin(a), 0.0, sin(a), cos(a), 0.0, 0.0, 0.0, 1.0)
    fun mul(a: DoubleArray, b: DoubleArray): DoubleArray {
        val o = DoubleArray(9)
        for (r in 0..2) for (c in 0..2) o[r * 3 + c] = a[r * 3] * b[c] + a[r * 3 + 1] * b[3 + c] + a[r * 3 + 2] * b[6 + c]
        return o
    }
    val r = mul(mul(ry(ey), rx(ex)), rz(ez))
    out[0] = (r[0] * sx).toFloat(); out[1] = (r[3] * sx).toFloat(); out[2] = (r[6] * sx).toFloat(); out[3] = 0f
    out[4] = (r[1] * sy).toFloat(); out[5] = (r[4] * sy).toFloat(); out[6] = (r[7] * sy).toFloat(); out[7] = 0f
    out[8] = (r[2] * sz).toFloat(); out[9] = (r[5] * sz).toFloat(); out[10] = (r[8] * sz).toFloat(); out[11] = 0f
    out[12] = px.toFloat(); out[13] = py.toFloat(); out[14] = pz.toFloat(); out[15] = 1f
}

private fun insideLobe(t: CrownTune, m: FloatArray, x: Float, y: Float, z: Float): Boolean {
    val dx = x - m[12]; val dy = y - m[13]; val dz = z - m[14]
    val lx = (m[0] * dx + m[1] * dy + m[2] * dz) / (m[0] * m[0] + m[1] * m[1] + m[2] * m[2])
    val ly0 = (m[4] * dx + m[5] * dy + m[6] * dz) / (m[4] * m[4] + m[5] * m[5] + m[6] * m[6])
    val lz = (m[8] * dx + m[9] * dy + m[10] * dz) / (m[8] * m[8] + m[9] * m[9] + m[10] * m[10])
    val ly = ly0 / (if (ly0 < 0f) t.f("squashLow") else t.f("squashHigh"))
    val rho = sqrt(lx * lx + ly * ly + lz * lz)
    if (rho < 1e-6f) return true
    if (rho > 1.7f) return false
    return rho < crownRadius(t, lx / rho, ly / rho, lz / rho) * .9f
}

private class Merged(val md: Md, val buried: Int)

private fun merge(parts: List<Pair<Md, FloatArray>>): Md {
    val vertices = parts.sumOf { it.first.vertexCount }
    val indexTotal = parts.sumOf { it.first.idx.size }
    val pos = FloatArray(vertices * 3); val uv = FloatArray(vertices * 2); val nor = FloatArray(vertices * 3); val idx = IntArray(indexTotal)
    var vb = 0; var ib = 0
    for ((data, m) in parts) {
        val sx = sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2]).coerceAtLeast(1e-8f)
        val sy = sqrt(m[4] * m[4] + m[5] * m[5] + m[6] * m[6]).coerceAtLeast(1e-8f)
        val sz = sqrt(m[8] * m[8] + m[9] * m[9] + m[10] * m[10]).coerceAtLeast(1e-8f)
        for (v in 0 until data.vertexCount) {
            val x = data.pos[v * 3]; val y = data.pos[v * 3 + 1]; val z = data.pos[v * 3 + 2]
            val d = (vb + v) * 3
            pos[d] = m[0] * x + m[4] * y + m[8] * z + m[12]
            pos[d + 1] = m[1] * x + m[5] * y + m[9] * z + m[13]
            pos[d + 2] = m[2] * x + m[6] * y + m[10] * z + m[14]
            uv[(vb + v) * 2] = data.uv[v * 2]; uv[(vb + v) * 2 + 1] = data.uv[v * 2 + 1]
            val nx = data.nor[v * 3] / sx; val ny = data.nor[v * 3 + 1] / sy; val nz = data.nor[v * 3 + 2] / sz
            var tx = m[0] / sx * nx + m[4] / sy * ny + m[8] / sz * nz
            var ty = m[1] / sx * nx + m[5] / sy * ny + m[9] / sz * nz
            var tz = m[2] / sx * nx + m[6] / sy * ny + m[10] / sz * nz
            val nl = sqrt(tx * tx + ty * ty + tz * tz).coerceAtLeast(1e-8f)
            tx /= nl; ty /= nl; tz /= nl
            nor[d] = tx; nor[d + 1] = ty; nor[d + 2] = tz
        }
        for (j in data.idx.indices) idx[ib + j] = data.idx[j] + vb
        vb += data.vertexCount; ib += data.idx.size
    }
    return Md(pos, uv, idx).also { it.nor = nor }
}

/** Az egymás belsejébe ágyazott háromszögek elhagyása: csak a lebenyek uniójának külső héja marad. */
private fun prune(t: CrownTune, merged: Md, parts: List<Pair<Md, FloatArray>>): Merged {
    if (parts.size < 2) return Merged(merged, 0)
    val base = IntArray(parts.size)
    var ib = 0
    for (p in parts.indices) { base[p] = ib; ib += parts[p].first.idx.size }
    fun buried(p: Int, x: Float, y: Float, z: Float): Boolean {
        for (q in parts.indices) if (q != p && insideLobe(t, parts[q].second, x, y, z)) return true
        return false
    }
    val keep = IntArray(merged.idx.size)
    var kept = 0
    for (p in parts.indices) {
        var j = 0
        val count = parts[p].first.idx.size
        while (j < count) {
            val a = merged.idx[base[p] + j]; val b = merged.idx[base[p] + j + 1]; val c = merged.idx[base[p] + j + 2]
            val ax = merged.pos[a * 3]; val ay = merged.pos[a * 3 + 1]; val az = merged.pos[a * 3 + 2]
            val bx = merged.pos[b * 3]; val by = merged.pos[b * 3 + 1]; val bz = merged.pos[b * 3 + 2]
            val cx = merged.pos[c * 3]; val cy = merged.pos[c * 3 + 1]; val cz = merged.pos[c * 3 + 2]
            val hidden = buried(p, ax, ay, az) && buried(p, bx, by, bz) && buried(p, cx, cy, cz) &&
                buried(p, (ax + bx + cx) / 3f, (ay + by + cy) / 3f, (az + bz + cz) / 3f)
            if (!hidden) { keep[kept++] = a; keep[kept++] = b; keep[kept++] = c }
            j += 3
        }
    }
    if (kept == merged.idx.size) return Merged(merged, 0)
    val remap = IntArray(merged.vertexCount) { -1 }
    var used = 0
    for (k in 0 until kept) { val v = keep[k]; if (remap[v] < 0) remap[v] = used++ }
    val pos = FloatArray(used * 3); val uv = FloatArray(used * 2); val nor = FloatArray(used * 3)
    for (v in remap.indices) {
        val r = remap[v]
        if (r < 0) continue
        pos[r * 3] = merged.pos[v * 3]; pos[r * 3 + 1] = merged.pos[v * 3 + 1]; pos[r * 3 + 2] = merged.pos[v * 3 + 2]
        uv[r * 2] = merged.uv[v * 2]; uv[r * 2 + 1] = merged.uv[v * 2 + 1]
        nor[r * 3] = merged.nor[v * 3]; nor[r * 3 + 1] = merged.nor[v * 3 + 1]; nor[r * 3 + 2] = merged.nor[v * 3 + 2]
    }
    val idx = IntArray(kept) { remap[keep[it]] }
    return Merged(Md(pos, uv, idx).also { it.nor = nor }, (merged.idx.size - kept) / 3)
}

private fun canopy(t: CrownTune, variant: Int, crownMesh: Md): Pair<Merged, Int> {
    val parts = ArrayList<Pair<Md, FloatArray>>(8)
    fun h(salt: Int) = crownHash(variant, 0, salt)
    val leanAmt = doubleArrayOf(t["lean0"], t["lean1"], t["lean2"], t["lean3"])[variant.coerceIn(0, 3)]
    val lx = cos(t["leanDir"]) * leanAmt
    val lz = sin(t["leanDir"]) * leanAmt
    fun ox(hh: Double) = -hh * lz
    fun oz(hh: Double) = hh * lx
    fun add(x: Double, y: Double, z: Double, rx: Double, ry: Double, rz: Double, sx: Double, sy: Double, sz: Double) {
        val m = FloatArray(16)
        composeYXZ(m, x, y, z, rx, ry, rz, sx, sy, sz)
        parts += crownMesh to m
    }
    if (variant == 1) {
        val tiers = t.i("tiers").coerceIn(1, 12)
        for (tier in 0 until tiers) {
            val y = t["pBase"] + tier * t["pStep"]
            val radius = t["pRad"] - tier * t["pRadStep"]
            add((h(20 + tier) - .5) * t["pJx"], y, (h(30 + tier) - .5) * t["pJz"],
                t["pTiltX"], h(40 + tier) * PI * 2, t["pTiltZ"], radius, t["pYs"] - tier * t["pYsStep"], radius * t["pZs"])
        }
    } else if (variant == 3) {
        // nyír: magas, keskeny korona, különálló függőleges lebenyekkel
        add(0.0, t["bTopY"], 0.0, .02, h(83) * PI * 2, -.02, t["bTopRx"], t["bTopRy"], t["bTopRz"])
        val lobes = max(1, t.i("bLobes"))
        for (c in 0 until lobes) {
            val a = c / lobes.toDouble() * PI * 2 + h(74 + c) * t["bAngJit"]
            val spread = t["bSp"] + h(81 + c) * t["bSpR"]
            add(cos(a) * spread, t["bY"] + h(71 + c) * t["bYR"], sin(a) * spread,
                t["bRotX"], a, t["bRotZ"], t["bRx"], t["bRy"], t["bRz"])
        }
    } else {
        val ancient = variant == 2
        val lobeCount = max(1, t.i(if (ancient) "lobesAncient" else "lobesOak"))
        add(ox(18.0), t["topY"] + h(71) * t["topRand"], oz(18.0), .12, h(83) * PI * 2, -.08,
            if (ancient) t["topRxA"] else t["topRxO"], if (ancient) t["topRyA"] else t["topRyO"], if (ancient) t["topRzA"] else t["topRzO"])
        for (c in 0 until lobeCount) {
            val angle = c / lobeCount.toDouble() * PI * 2 + h(74 + c) * t["angJit"]
            val spread = (if (ancient) t["spA"] else t["spO"]) + h(81 + c) * (if (ancient) t["spRA"] else t["spRO"])
            val y = (if (ancient) t["yA"] else t["yO"]) + h(71 + c * 3) * t["yRand"]
            val r = (if (ancient) t["rA"] else t["rO"]) + h(73 + c) * (if (ancient) t["rRA"] else t["rRO"])
            add(ox(y) + cos(angle) * spread, y, oz(y) + sin(angle) * spread,
                (h(83 + c) - .5) * t["rotX"], angle, (h(77 + c) - .5) * t["rotZ"],
                r * (t["sx0"] + h(85 + c) * t["sx1"]), r * (t["sy0"] + h(87 + c) * t["sy1"]), r * (t["sz0"] + h(79 + c) * t["sz1"]))
        }
    }
    return prune(t, merge(parts), parts) to parts.size
}

/** A választott faj lombkoronája a repó (szerkesztett) értékeivel, a háromszög-statisztikával együtt. */
fun buildCrown(model: Model, edits: Map<String, Double>, species: Int): CrownResult? {
    val t = readCrownTune(model, edits)
    // a játékban a korona változata a faj sorszáma: 0 tölgy, 1 fenyő, 2 ősi fa, 3 nyír (CROWN_KINDS[species])
    val variant = species.coerceIn(0, 3)
    val color = SceneValues(model, edits).color("crown", 0x17251c)
    val near = t.i("nearSub").coerceIn(0, 5)
    val far = t.i("farSub").coerceIn(0, 5)
    val lobesEstimate = when (variant) {
        1 -> t.i("tiers").coerceIn(1, 12)
        3 -> max(1, t.i("bLobes")) + 1
        else -> max(1, t.i(if (variant == 2) "lobesAncient" else "lobesOak")) + 1
    }
    val vertsPerLobe = 10 * Math.pow(4.0, near.toDouble()).toInt() + 2
    if (lobesEstimate.toLong() * vertsPerLobe > 65535L) {
        val tri = lobesEstimate * 20 * Math.pow(4.0, near.toDouble()).toInt()
        return CrownResult(null, CrownStats(lobesEstimate, near, far, tri, tri, lobesEstimate * vertsPerLobe, 0, true, t.found), color)
    }
    val nearMesh = crownMd(t, near)
    val (nearM, lobes) = canopy(t, variant, nearMesh)
    val farM = if (far < near) canopy(t, variant, crownLodMd(t, near, far)).first else nearM
    val md = nearM.md
    var top = 0.0
    for (i in 0 until md.vertexCount) top = max(top, md.pos[i * 3 + 1].toDouble())
    val mesh = TreeMesh(md.pos, md.nor, md.uv, md.idx, top, 0, 0)
    return CrownResult(
        mesh,
        CrownStats(lobes, near, far, md.idx.size / 3, farM.md.idx.size / 3, md.vertexCount, nearM.buried, false, t.found),
        color,
    )
}
