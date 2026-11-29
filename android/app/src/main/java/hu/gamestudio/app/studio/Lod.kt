package hu.gamestudio.app.studio

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Kevesebb háromszög a fáknak úgy, hogy a kinézet a lehető legközelebb maradjon (src/tree/lod.ts portja). A fa
 * költsége főleg a törzs rácsa (oldalak × sorok × 2) és az ágak csövei. Az alakot nem érintő állítók: a legkisebb
 * oldalszám (radialMin), a körbeosztás szorzója (radialMult), a törzstő sorai (flareRows) és az ágak gyűrűi
 * (limbRings). A `reduceTree` ezek kombinációit próbálja, és azt tartja meg, amelyik a célt eléri és a legközelebb
 * van az eredeti fához: a távolságot a valódi hálón méri (a törzs rácsának gyűrűi sok magasságban, mindkét irányban),
 * plusz az ágak középvonalának eltérését.
 */
val LOD_KEYS: List<PK> = listOf(PK.radialMult, PK.radialMin, PK.flareRows, PK.limbRings)

private val COUNT_SHAPES = intArrayOf(0, 5, 10)
private val ERROR_SHAPES = intArrayOf(0, 8)
private val ALL_SHAPES = IntArray(16) { it }

/** Egy faj egy testének átlagos háromszögszáma a megadott alakokon. */
fun avgTriangles(p: TreeParams, sp: Int, opts: BuildOptions = BuildOptions(), shapes: IntArray = ALL_SHAPES): Double {
    var sum = 0.0
    for (s in shapes) sum += buildTree(p, sp, s, opts).triangleCount
    return sum / shapes.size
}

private class Rings(val ys: DoubleArray, val pts: List<FloatArray>)

private fun ringsOf(p: TreeParams, sp: Int, shape: Int, opts: BuildOptions): Rings {
    val m = buildTree(p.with(PK.lean to 0.0), sp, shape, opts)
    val stride = m.ringSides + 1
    // az utolsó sor csak a csúcsba szűkül: kimarad
    val count = max(0, m.rows - 1)
    val ys = DoubleArray(count) { m.pos[it * stride * 3 + 1].toDouble() }
    val pts = ArrayList<FloatArray>()
    for (r in 0 until count) {
        val ring = FloatArray(stride * 2)
        for (c in 0 until stride) {
            ring[c * 2] = m.pos[(r * stride + c) * 3]
            ring[c * 2 + 1] = m.pos[(r * stride + c) * 3 + 2]
        }
        pts.add(ring)
    }
    return Rings(ys, pts)
}

/** A felület keresztmetszete y magasságban: a két körülvevő sor gyűrűje, elkeverve. */
private fun sectionAt(R: Rings, y: Double): FloatArray? {
    val ys = R.ys
    if (ys.isEmpty() || y < ys[0] - 1e-9 || y > ys[ys.size - 1] + 1e-9) return null
    var r = 0
    while (r < ys.size - 2 && y > ys[r + 1]) r++
    val a = R.pts[r]
    val b = R.pts[min(r + 1, ys.size - 1)]
    val t = if (ys[min(r + 1, ys.size - 1)] > ys[r]) min(1.0, max(0.0, (y - ys[r]) / (ys[r + 1] - ys[r]))) else 0.0
    return FloatArray(a.size) { (a[it] + (b[it] - a[it]) * t).toFloat() }
}

private fun distToRing(x: Double, z: Double, ring: FloatArray): Double {
    var best = Double.POSITIVE_INFINITY
    var i = 0
    while (i + 3 < ring.size) {
        val ax = ring[i].toDouble(); val az = ring[i + 1].toDouble(); val bx = ring[i + 2].toDouble(); val bz = ring[i + 3].toDouble()
        val dx = bx - ax; val dz = bz - az
        val l2 = dx * dx + dz * dz
        val t = if (l2 > 1e-12) min(1.0, max(0.0, ((x - ax) * dx + (z - az) * dz) / l2)) else 0.0
        val ex = ax + dx * t - x; val ez = az + dz * t - z
        best = min(best, ex * ex + ez * ez)
        i += 2
    }
    return sqrt(best)
}

/** A `a` gyűrű pontjainak (csúcsok és élfelezők) átlagos távolsága a `b` sokszögtől. */
private fun oneWay(a: FloatArray, b: FloatArray): Double {
    var sum = 0.0
    var n = 0
    var i = 0
    while (i + 3 < a.size) {
        sum += distToRing(a[i].toDouble(), a[i + 1].toDouble(), b)
        sum += distToRing((a[i].toDouble() + a[i + 2]) / 2, (a[i + 1].toDouble() + a[i + 3]) / 2, b)
        n += 2
        i += 2
    }
    return if (n > 0) sum / n else 0.0
}

class TrunkDistance(val mean: Double, val worst: Double)

/** Mennyire tér el a `cand` törzsfelülete a `ref`-étől (méter: átlag és a legrosszabb magasság). */
fun trunkDistance(ref: TreeParams, cand: TreeParams, sp: Int, shape: Int, opts: BuildOptions = BuildOptions()): TrunkDistance {
    val A = ringsOf(ref, sp, shape, opts)
    val B = ringsOf(cand, sp, shape, opts)
    val samples = ArrayList<Double>()
    for (i in A.ys.indices) {
        samples.add(A.ys[i])
        if (i + 1 < A.ys.size) samples.add((A.ys[i] + A.ys[i + 1]) / 2)
    }
    var sum = 0.0
    var worst = 0.0
    var n = 0
    for (y in samples) {
        val a = sectionAt(A, y) ?: continue
        val b = sectionAt(B, y) ?: continue
        val d = (oneWay(a, b) + oneWay(b, a)) / 2
        sum += d
        worst = max(worst, d)
        n++
    }
    return TrunkDistance(if (n > 0) sum / n else 0.0, worst)
}

/** Legnagyobb távolság (m) egy ág görbe középvonala és `rings` gyűrűs, csúcsos törtvonala között. */
fun limbDeviation(p: TreeParams, rings: Int): Double {
    val R = max(1, rings)
    val along = DoubleArray(R + 1)
    for (j in 0 until R) along[j] = 0.14 + (j * 0.82) / R
    along[R] = 1.0
    // tipikus ág: a csúszkák által engedett hajlás és kanyar fele, az emelkedési tartomány közepe
    fun side(s: Double) = (p.limbBend / 2) * s.pow(1.5) + (p.limbCurl / 2) * sin(s * 2.8)
    fun rise(s: Double) = (p.limbRiseMin + p.limbRiseRange / 2) * s.pow(1.8) - 0.15 * (1 - s)
    var worst = 0.0
    var s = 0.14
    while (s <= 1.0) {
        var j = 0
        while (j < along.size - 2 && s > along[j + 1]) j++
        val t = (s - along[j]) / (along[j + 1] - along[j])
        val cs = side(along[j]) + (side(along[j + 1]) - side(along[j])) * t
        val cr = rise(along[j]) + (rise(along[j + 1]) - rise(along[j])) * t
        worst = max(worst, hypot(side(s) - cs, rise(s) - cr))
        s += 0.01
    }
    return worst
}

class LodOptions(
    /** A cél az eredeti felbontású fa háromszögeinek hányada (0.5 = fele). */
    val target: Double,
    /** A repó Meshes.kt-jában meglévő állítók (a többihez nem nyúl). */
    val allowed: Set<PK>,
    val soilBottom: Boolean = false,
)

class LodResult(
    /** Az alkalmazandó értékek (a LOD_KEYS mind a négye). */
    val knobs: Map<PK, Double>,
    val params: TreeParams,
    /** Átlagos háromszög / fa az eredeti felbontáson és az új beállításokkal (mind a 16 alakon). */
    val baseline: Double,
    val triangles: Double,
    /** Eltérés az eredeti fától centiméterben: a törzs átlaga, a legrosszabb magasság, az ágak középvonala. */
    val meanCm: Double,
    val worstCm: Double,
    val limbCm: Double,
    /** Igaz, ha a cél a rendelkezésre álló állítókkal nem érhető el. */
    val short: Boolean,
)

private fun downFrom(from: Int, to: Int): List<Int> = if (from < to) listOf(from) else (from downTo to).toList()

/**
 * Azok az állítók, amelyek a faj fáit a háromszögeik `target` hányadára viszik a legkisebb kinézetbeli változással.
 * Az `original` az érintetlen repó felbontás-állítói, a `current` minden, amit a felhasználó hangolt.
 */
fun reduceTree(original: TreeParams, current: TreeParams, sp: Int, o: LodOptions): LodResult {
    val opts = BuildOptions(soilBottom = o.soilBottom)
    // a mostani fa az eredeti felbontáson: erre mérjük a háromszög-célt és a kinézetet
    val refD = current.v.clone()
    for (k in LOD_KEYS) if (k in o.allowed) refD[k.ordinal] = original[k]
    val ref = TreeParams(refD)
    val limit = max(0.05, min(1.0, o.target))
    val baseCount = avgTriangles(ref, sp, opts, COUNT_SHAPES)

    val mults = if (PK.radialMult in o.allowed) downFrom(ref.radialMult.toInt(), 2) else listOf(ref.radialMult.toInt())
    val mins = if (PK.radialMin in o.allowed) listOf(ref.radialMin.toInt(), 10, 8, 6).filter { it <= ref.radialMin.toInt() }.distinct() else listOf(ref.radialMin.toInt())
    val rowsList = if (PK.flareRows in o.allowed) downFrom(ref.flareRows.toInt(), 3) else listOf(ref.flareRows.toInt())
    val ringsList = if (PK.limbRings in o.allowed) downFrom(ref.limbRings.toInt(), 1) else listOf(ref.limbRings.toInt())

    class Cand(val p: TreeParams, val t: Double)
    val cands = ArrayList<Cand>()
    for (radialMult in mults) for (radialMin in mins) for (flareRows in rowsList) for (limbRings in ringsList) {
        val p = ref.with(PK.radialMult to radialMult.toDouble(), PK.radialMin to radialMin.toDouble(), PK.flareRows to flareRows.toDouble(), PK.limbRings to limbRings.toDouble())
        cands.add(Cand(p, avgTriangles(p, sp, opts, COUNT_SHAPES)))
    }
    val feasible = cands.filter { it.t <= baseCount * limit }.sortedByDescending { it.t }
    val pool = if (feasible.isNotEmpty()) feasible.take(40) else listOf(cands.minByOrNull { it.t }!!)
    val limbBase = limbDeviation(ref, ref.limbRings.toInt())

    var best: Cand? = null
    var bestScore = Double.POSITIVE_INFINITY
    var bestMean = 0.0
    var bestWorst = 0.0
    var bestLimb = 0.0
    for (c in pool) {
        var mean = 0.0
        var worst = 0.0
        for (sh in ERROR_SHAPES) {
            val d = trunkDistance(ref, c.p, sp, sh, opts)
            mean += d.mean / ERROR_SHAPES.size
            worst = max(worst, d.worst)
        }
        val limb = max(0.0, limbDeviation(c.p, c.p.limbRings.toInt()) - limbBase)
        val score = (0.7 * mean + 0.3 * worst) * 100 + 0.5 * limb * 100
        if (best == null || score < bestScore) { best = c; bestScore = score; bestMean = mean; bestWorst = worst; bestLimb = limb }
    }
    val chosen = best!!
    val triangles = avgTriangles(chosen.p, sp, opts)
    val baseline = avgTriangles(ref, sp, opts)
    val knobs = LinkedHashMap<PK, Double>()
    for (k in LOD_KEYS) knobs[k] = chosen.p[k]
    return LodResult(knobs, chosen.p, baseline, triangles, bestMean * 100, bestWorst * 100, bestLimb * 100, triangles > baseline * limit * 1.02)
}
