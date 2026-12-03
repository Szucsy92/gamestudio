package hu.gamestudio.app.studio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

/**
 * A 3D nézet jelenetei: minden játékelemhez a kódban lévő értékekből épül (méret, sugár, darabszám, áttetszőség, szín),
 * így egy csúszka mozgatása azonnal látszik. Tiszta Kotlin, GL nélkül (a rajzolás a SceneView-ban van).
 * A jelenet a játék elemeit egyszerűsítve mutatja (gömb, gyűrű, fénypont-sprite-ok), a méretek és arányok a kód szerintiek.
 */
const val MESH_SPHERE = 0
const val MESH_QUAD = 1
const val MESH_TORUS = 2
const val MESH_DISC = 3

const val MODE_LIT = 0
const val MODE_GLOW = 1
const val MODE_RING = 2

class SceneItem(
    val mesh: Int,
    val pos: DoubleArray,
    val rot: DoubleArray,
    val scale: DoubleArray,
    val color: FloatArray,
    val alpha: Float,
    val mode: Int,
    val additive: Boolean = false,
    /** Mindig a kamera felé néz (fénypontok). */
    val billboard: Boolean = false,
    val emissive: Float = 0f,
    /** Csőarány a gyűrűnél (cső sugara / gyűrű sugara). */
    val ratio: Float = 0f,
    /** Mozgás az idő függvényében (lebegés, pulzálás, keringés); null = áll. */
    val anim: Anim? = null,
    /** Szerepjelölő (pl. "powerup"): a valódi shader-hozzárendeléshez. */
    val tag: String = "",
) {
    /** Az elem helyzete a `t` másodpercben: a statikus mezők és az animáció összege. Animáció nélkül önmaga. */
    fun at(t: Double): SceneItem {
        val a = anim ?: return this
        var p = pos
        var sc = scale
        a.orbit?.let { o ->
            val ang = o.a0 + t * o.speed
            p = doubleArrayOf(o.cx + cos(ang) * o.r, o.cy + sin(ang) * o.r, o.cz)
        }
        a.turn?.let { tr ->
            val ang = tr.a0 + t * tr.speed
            p = doubleArrayOf(tr.cx + cos(ang) * tr.r, p[1], tr.cz + sin(ang) * tr.r)
        }
        if (a.bobAmp != 0.0) p = doubleArrayOf(p[0], p[1] + sin(t * a.bobSpeed + a.bobPhase) * a.bobAmp, p[2])
        if (a.pulseAmp != 0.0) {
            val k = 1 + sin(t * a.pulseSpeed + a.pulsePhase) * a.pulseAmp
            sc = doubleArrayOf(scale[0] * k, scale[1] * k, scale[2] * k)
        }
        val al = if (a.alphaAmp != 0.0) (alpha * (1 + sin(t * a.alphaSpeed + a.alphaPhase) * a.alphaAmp)).toFloat() else alpha
        val r = if (a.spinZ != 0.0) doubleArrayOf(rot[0], rot[1], rot[2] + t * a.spinZ) else rot
        return SceneItem(mesh, p, r, sc, color, al, mode, additive, billboard, emissive, ratio, null, tag)
    }
}

/** Keringés egy vízszintes (XZ) síkú körön a talaj fölött: a közép, a sugár, a kezdőszög és a szögsebesség (rad/s). */
class Turn(val cx: Double, val cz: Double, val r: Double, val a0: Double, val speed: Double)

/** Keringés egy függőleges (XY) síkú körön: a közép, a sugár, a kezdőszög és a szögsebesség (rad/s). */
class Orbit(val cx: Double, val cy: Double, val cz: Double, val r: Double, val a0: Double, val speed: Double)

/**
 * A játék kódjában lévő mozgások: `y + sin(t · sebesség + fázis) · mérték` (lebegés), a méret ugyanígy (pulzálás,
 * a mérték a méret arányában), és a körön keringés. A sebességek és mértékek a repó értékeiből jönnek.
 */
class Anim(
    val bobSpeed: Double = 0.0, val bobAmp: Double = 0.0, val bobPhase: Double = 0.0,
    val pulseSpeed: Double = 0.0, val pulseAmp: Double = 0.0, val pulsePhase: Double = 0.0,
    val orbit: Orbit? = null,
    /** Az átlátszóság lüktetése: alfa · (1 + sin(t · sebesség + fázis) · mérték). */
    val alphaSpeed: Double = 0.0, val alphaAmp: Double = 0.0, val alphaPhase: Double = 0.0,
    /** Forgás a helyi Z tengely körül (rad/s), pl. a fekete lyuk fátylai. */
    val spinZ: Double = 0.0,
    /** Keringés vízszintes körön (a hold-gömbök, a spóraspirál). */
    val turn: Turn? = null,
) {
    val active: Boolean get() = bobAmp != 0.0 || pulseAmp != 0.0 || orbit != null && orbit.speed != 0.0 ||
        alphaAmp != 0.0 || spinZ != 0.0 || turn != null && turn.speed != 0.0
}

private fun SceneItem.moving(a: Anim?): SceneItem =
    if (a == null || !a.active) this
    else SceneItem(mesh, pos, rot, scale, color, alpha, mode, additive, billboard, emissive, ratio, a, tag)

class SceneSpec(
    val kind: String,
    val items: List<SceneItem>,
    /** A kamera alapértelmezett célpontja (magasság) és távolsága ehhez a jelenethez. */
    val targetY: Float,
    val dist: Float,
    /** Köd- és háttérszín: a paletta ködszínének sötétített változata. */
    val fog: FloatArray,
    /** A talaj színe (a paletta `ground` értéke): a játék talaj-shaderének `uColor`-ja. */
    val ground: FloatArray = floatArrayOf(0.60f, 0.66f, 0.59f),
) {
    /** Van-e benne mozgó elem: ilyenkor a nézet folyamatosan rajzol. */
    val animated: Boolean = items.any { it.anim?.active == true }
}

/** Az értékek forrása: a repó névvel adott értékei a szerkesztésekkel; modell nélkül a kód szerinti alapértékek. */
class SceneValues(private val model: Model?, private val edits: Map<String, Double>) {
    fun num(section: String, decl: String, def: Double): Double {
        val m = model ?: return def
        val l = m.declIndex["$section|$decl"] ?: return def
        return valueOf(m, edits, l.id)
    }

    /** A játék kódjában szám szerint adott érték (pl. `orb.bobS`) a szerkesztésekkel; null, ha a repóban nincs ilyen. */
    fun cur(key: String): Double? {
        val m = model ?: return null
        val id = m.curated[key]?.firstOrNull() ?: return null
        return valueOf(m, edits, id)
    }

    fun int(section: String, decl: String, def: Int): Int = floor(num(section, decl, def.toDouble()) + 0.5).toInt()

    /** Paletta-szín (0xRRGGBB a Palette.kt-ból), megjelenítési térben. */
    fun color(decl: String, def: Int): FloatArray {
        val v = num("Palette", decl, def.toDouble()).toInt().coerceIn(0, 0xFFFFFF)
        return floatArrayOf(((v shr 16) and 255) / 255f, ((v shr 8) and 255) / 255f, (v and 255) / 255f)
    }
}

private fun rnd(i: Double, k: Double): Double {
    val v = sin(i * 127.1 + k * 311.7) * 43758.5453
    return v - floor(v)
}

private fun sphere(x: Double, y: Double, z: Double, r: Double, color: FloatArray, alpha: Float = 1f, emissive: Float = 0f, tag: String = "") =
    SceneItem(MESH_SPHERE, doubleArrayOf(x, y, z), doubleArrayOf(0.0, 0.0, 0.0), doubleArrayOf(r, r, r), color, alpha, MODE_LIT, emissive = emissive, tag = tag)

private fun glow(x: Double, y: Double, z: Double, size: Double, color: FloatArray, alpha: Float, additive: Boolean = true) =
    SceneItem(MESH_QUAD, doubleArrayOf(x, y, z), doubleArrayOf(0.0, 0.0, 0.0), doubleArrayOf(size, size, 1.0), color, alpha, MODE_GLOW, additive = additive, billboard = true)

private fun ring(x: Double, y: Double, z: Double, rx: Double, radius: Double, ratio: Double, color: FloatArray, emissive: Float = 0.6f, tag: String = "") =
    SceneItem(MESH_TORUS, doubleArrayOf(x, y, z), doubleArrayOf(rx, 0.0, 0.0), doubleArrayOf(radius, radius, radius), color, 1f, MODE_LIT, emissive = emissive, ratio = ratio.toFloat(), tag = tag)

private fun dim(c: FloatArray, k: Float) = floatArrayOf(c[0] * k, c[1] * k, c[2] * k)

/** A `kind` elemhez tartozó jelenet (tree, orb, relic, gate, daygate, hole, lights, atmos, world). */
/** `variant`: az elem egy változata (gömbtípus: FREEZER/GHOST/SHOCKWAVE/BOOST, ereklye: SPIRAL/RING); null = mind. */
fun buildScene(kind: String, v: SceneValues, variant: String? = null): SceneSpec {
    // sötét, erdei hátterű jelenet: a nappali ködszín erősen sötétítve (a fények és a gömbök így élesen kiemelkednek)
    val fog = v.color("dayFog", 0x2f8f6e).let { floatArrayOf(it[0] * 0.26f, it[1] * 0.30f, it[2] * 0.27f) }
        .map { it.coerceIn(0f, 1f) }.toFloatArray()
    val items = ArrayList<SceneItem>()
    var targetY = 3f
    var dist = 30f
    when (kind) {
        "orb" -> {
            val size = v.num("Visuals.OrbSphere", "SIZE", .462)
            val h = v.num("Visuals.OrbSphere", "HEIGHT", 1.15)
            val alpha = v.num("Visuals.OrbSphere", "ALPHA", .5).toFloat()
            val emi = (v.num("Visuals.OrbSphere", "EMISSIVE", 1.6) / 3).toFloat()
            val haloSize = v.num("Visuals.OrbHalo", "SIZE", 3.08)
            val haloAlpha = v.num("Visuals.OrbHalo", "ALPHA", .6).toFloat()
            val haloH = v.num("Visuals.OrbHalo", "HEIGHT", 1.15)
            val colors = listOf(v.color("freezer", 0x2b6cff), v.color("ghost", 0x2ee88a), v.color("shock", 0xb04dff), v.color("boost", 0xffe81a))
            // a játék: y = alap + sin(t · sebesség + i · lépés) · mérték, méret = alap + sin(t · sebesség + i) · mérték
            val bobS = v.cur("orb.bobS") ?: 0.0
            val bobA = v.cur("orb.bobA") ?: 0.0
            val pulS = v.cur("orb.pulseS") ?: 0.0
            val pulA = v.cur("orb.pulseA") ?: 0.0
            val types = listOf("FREEZER", "GHOST", "SHOCKWAVE", "BOOST")
            val shown = colors.indices.filter { variant == null || types[it] == variant }.ifEmpty { colors.indices.toList() }
            for ((slot, i) in shown.withIndex()) {
                val c = colors[i]
                val x = (slot - (shown.size - 1) / 2.0) * 2.4
                val a = Anim(bobS, bobA, i * 1.3, pulS, if (size > 0) pulA / size else 0.0, i.toDouble())
                items.add(glow(x, haloH, 0.0, haloSize, c, haloAlpha).moving(a))
                items.add(sphere(x, h, 0.0, size, c, alpha, emi, "powerup").moving(a))
            }
            targetY = 1.2f; dist = if (shown.size == 1) 4.5f else 9.5f
        }
        "relic" -> {
            val sec = "Visuals.Relic"
            val secret = v.color("secret", 0x7fe8d8)
            val n = v.int(sec, "SPIRAL_COUNT", 36)
            val turns = v.num(sec, "SPIRAL_TURNS", 1.25)
            val rad = v.num(sec, "SPIRAL_RADIUS", 3.2)
            val size = v.num(sec, "SPIRAL_SIZE", .46)
            val alpha = v.num(sec, "SPIRAL_ALPHA", .8).toFloat()
            val half = max(1, n / 2)
            val spin = v.num(sec, "SPIRAL_SPIN", .35)
            // változat: csak a spórás spirál (SPIRAL) vagy csak a tündérgyűrű (RING) – egyedül a középen
            val showSpiral = variant != "RING"
            val showRing = variant != "SPIRAL"
            val sx = if (showRing) -6.0 else 0.0
            val rx = if (showSpiral) 6.0 else 0.0
            if (showSpiral) for (arm in 0..1) for (i in 0 until half) {
                val t = (i + 1.0) / half
                val a = arm * PI + t * turns * 2 * PI
                // a spirálkarok lassan forognak a középpont körül (SPIRAL_SPIN rad/s)
                items.add(glow(sx + cos(a) * rad * t, 1.2, sin(a) * rad * t, size, secret, alpha).moving(Anim(turn = Turn(sx, 0.0, rad * t, a, spin))))
            }
            val trio = listOf(v.color("spiralTrio[0]", 0xff6bd6), v.color("spiralTrio[1]", 0x6bffe1), v.color("spiralTrio[2]", 0xffd36b))
            val trioSize = v.num(sec, "TRIO_SIZE", .7)
            val trioAlpha = v.num(sec, "TRIO_ALPHA", .95).toFloat()
            if (showSpiral) for ((i, c) in trio.withIndex()) {
                val t = .35 + i * .25
                val a = i * 2.1 + t * turns * 2 * PI
                items.add(glow(sx + cos(a) * rad * t, 1.4, sin(a) * rad * t, trioSize, c, trioAlpha).moving(Anim(turn = Turn(sx, 0.0, rad * t, a, spin))))
            }
            val fc = v.int(sec, "FAIRY_COUNT", 6)
            val fr = v.num(sec, "FAIRY_RADIUS", 2.3)
            val fh = v.num(sec, "FAIRY_HEIGHT", 1.0)
            val fs = v.num(sec, "FAIRY_SPHERE", .3)
            val fg = v.num(sec, "FAIRY_GLOW_SIZE", 2.2)
            val fa = v.num(sec, "FAIRY_GLOW_ALPHA", .55).toFloat()
            val fspin = v.num(sec, "FAIRY_SPIN", .28)
            val ballAlpha = v.num("Visuals.OrbSphere", "ALPHA", .5).toFloat()
            val ballEmi = (v.num("Visuals.OrbSphere", "EMISSIVE", 1.6) / 3).toFloat()
            val fairy = intArrayOf(0x2b6cff, 0x2ee88a, 0xb04dff, 0xff7a3d, 0xf6ff4f, 0xff6bd6)
            if (showRing) for (i in 0 until fc) {
                val a = (i.toDouble() / max(1, fc)) * 2 * PI
                val c = v.color("fairy[${i % 6}]", fairy[i % 6])
                // a játék: szög = t · FAIRY_SPIN + k · 2π / db, y = magasság + sin(t · 1,1 + k · 1,3) · 0,12; az üveggömb az OrbSphere anyagával
                val fan = Anim(bobSpeed = 1.1, bobAmp = .12, bobPhase = i * 1.3, turn = Turn(rx, 0.0, fr, a, fspin))
                items.add(glow(rx + cos(a) * fr, fh, sin(a) * fr, fg, c, fa).moving(fan))
                items.add(sphere(rx + cos(a) * fr, fh, sin(a) * fr, fs, c, ballAlpha, ballEmi, "fairy").moving(fan))
            }
            val cc = v.int(sec, "CLUSTER_COUNT", 34)
            val cr = v.num(sec, "CLUSTER_RADIUS", 7.5)
            val ch = v.num(sec, "CLUSTER_HEIGHT", 2.2)
            val cs = v.num(sec, "CLUSTER_SIZE", .42)
            val ca = v.num(sec, "CLUSTER_ALPHA", .65).toFloat()
            for (i in 0 until cc) {
                val a = rnd(i.toDouble(), 1.0) * 2 * PI
                val d = Math.sqrt(rnd(i.toDouble(), 2.0)) * cr
                items.add(glow(cos(a) * d, .3 + rnd(i.toDouble(), 3.0) * ch, sin(a) * d - 3, cs, secret, ca))
            }
            targetY = 1.5f; dist = if (variant == null) 22f else 14f
        }
        "gate" -> {
            val sec = "Visuals.GateRing"
            val rad = v.num(sec, "RADIUS", 4.5)
            val gap = v.num(sec, "GAP", .05)
            val ratio = v.num(sec, "TORUS_TUBE", .056) / max(1e-6, v.num(sec, "TORUS_R", 2.4))
            val tube = ratio * rad
            val cy = gap + rad + tube
            val c = v.color("ember", 0xff2a1a)   // a játékban a kapugyűrű és a fénygyűrű is ember színű
            items.add(ring(0.0, cy, 0.0, 0.0, rad, ratio, c, tag = "basic"))
            val n = v.int(sec, "GLOW_COUNT", 22)
            val size = v.num(sec, "GLOW_SIZE", 3.2)
            val alpha = v.num(sec, "GLOW_ALPHA", .5).toFloat()
            // a játék: alfa · (1 + sin(t · 1,3 + n · 1,9) · GLOW_PULSE): lassan lélegzik
            val pa = Anim(
                alphaSpeed = v.cur("gate.veilSpeed") ?: 0.0,
                alphaAmp = v.cur("gate.veilAmt") ?: 0.0,
            )
            for (i in 0 until n) {
                val a = (i.toDouble() / max(1, n)) * 2 * PI
                items.add(glow(cos(a) * rad, cy + sin(a) * rad, 0.0, size, c, alpha).moving(pa))
            }
            targetY = cy.toFloat(); dist = (rad * 3.2).toFloat()
        }
        "daygate" -> {
            val sec = "Visuals.DayGate"
            val rad = v.num("Visuals.GateRing", "RADIUS", 4.5)
            val ratio = v.num("Visuals.GateRing", "TORUS_TUBE", .056) / max(1e-6, v.num("Visuals.GateRing", "TORUS_R", 2.4))
            val tube = ratio * rad
            val portal = v.color("portal", 0xa58cff)
            val rim = v.num(sec, "HOLE_RIM", .6)
            val holeR = rad - rim * tube
            items.add(SceneItem(MESH_DISC, doubleArrayOf(0.0, .03, 0.0), doubleArrayOf(0.0, 0.0, 0.0), doubleArrayOf(holeR, 1.0, holeR), dim(portal, .25f), .95f, MODE_LIT))
            items.add(ring(0.0, tube, 0.0, PI / 2, rad, ratio, portal, tag = "basic"))
            val pa = Anim(
                alphaSpeed = v.cur("gate.veilSpeed") ?: 0.0,
                alphaAmp = v.cur("gate.veilAmt") ?: 0.0,
            )
            val n = v.int(sec, "GLOW_COUNT", 22)
            val size = v.num(sec, "GLOW_SIZE", 3.2)
            val alpha = v.num(sec, "GLOW_ALPHA", .5).toFloat()
            for (i in 0 until n) {
                val a = (i.toDouble() / max(1, n)) * 2 * PI
                items.add(glow(cos(a) * rad, tube + .3, sin(a) * rad, size, portal, alpha).moving(pa))
            }
            targetY = 0.5f; dist = (rad * 4.0).toFloat()
        }
        "hole" -> {
            val br = v.num("Simulation", "HOLE_RADIUS", 1.6)
            val bh = v.num("Simulation", "HOLE_HEIGHT", 1.4)
            // a játék: y = talaj + HOLE_HEIGHT + sin(t · sebesség + i) · mérték (a gyűrűk a testtel együtt lebegnek)
            val bob = Anim(bobSpeed = v.cur("hole.bobS") ?: 0.0, bobAmp = v.cur("hole.bobA") ?: 0.0)
            items.add(sphere(0.0, bh, 0.0, br, floatArrayOf(0f, 0f, 0f), 1f, 0f, "basic").moving(bob))
            val cols = listOf(v.color("pursuer", 0xff1e10), v.color("ember", 0xff2a1a), v.color("purple", 0x883cdb))
            val spin = v.cur("hole.spin") ?: 0.0
            val spinFall = v.cur("hole.spinFall") ?: 0.0
            var biggest = 6.0
            for (i in 0..2) {
                val size = v.num("Visuals.BlackHole", "RING_SIZE[$i]", doubleArrayOf(10.0, 13.0, 17.0)[i])
                val alpha = v.num("Visuals.BlackHole", "RING_ALPHA[$i]", doubleArrayOf(.16, .11, .07)[i]).toFloat()
                biggest = max(biggest, size)
                val ringSpin = spin - size * spinFall
                items.add(SceneItem(MESH_QUAD, doubleArrayOf(0.0, bh, 0.0), doubleArrayOf(1.2, 0.0, .35), doubleArrayOf(size, size, 1.0), cols[i], alpha, MODE_RING, additive = true).moving(Anim(bob.bobSpeed, bob.bobAmp, bob.bobPhase, spinZ = ringSpin)))
            }
            targetY = bh.toFloat(); dist = (biggest * 2.4).toFloat()
        }
        "lights" -> {
            val sec = "Visuals.ForestLights"
            val h = v.num(sec, "HEIGHT", 4.2)
            val lowA = v.num(sec, "ALPHA_LOW", .66).toFloat()
            val highA = v.num(sec, "ALPHA_HIGH", .14).toFloat()
            items.add(glow(-16.0, h, -34.0, v.num(sec, "SIZE_FIRST", 24.0), v.color("green", 0x24d975), lowA))
            items.add(glow(18.0, h, -42.0, v.num(sec, "SIZE_SIDE", 20.0), v.color("purple", 0x883cdb), lowA))
            items.add(glow(0.0, h + 14, -52.0, v.num(sec, "SIZE_HIGH", 30.0), v.color("lavender", 0xc8b8e0), highA))
            targetY = (h + 4).toFloat(); dist = 46f
        }
        "atmos" -> {
            val pol = "Visuals.Pollen"
            val mist = "Visuals.Mist"
            val pollen = v.color("pollen", 0xd3d5a0)
            val base = v.num(pol, "GLOW_SIZE_BASE", .34)
            val gain = v.num(pol, "GLOW_SIZE_GAIN", .22)
            val ga = v.num(pol, "GLOW_ALPHA", .7).toFloat()
            val cb = v.num(pol, "CORE_SIZE_BASE", .11)
            val cg = v.num(pol, "CORE_SIZE_GAIN", .07)
            val ca = v.num(pol, "CORE_ALPHA_NIGHT", .45).toFloat()
            for (i in 0 until 140) {
                val x = (rnd(i.toDouble(), 1.0) - .5) * 22
                val y = .3 + rnd(i.toDouble(), 2.0) * 7
                val z = (rnd(i.toDouble(), 3.0) - .5) * 22 - 4
                val k = rnd(i.toDouble(), 4.0)
                items.add(glow(x, y, z, base + gain * k, pollen, ga * .6f))
                items.add(glow(x, y, z, cb + cg * k, v.color("pollenWarm", 0xd9bd88), ca, additive = false))
            }
            val cnt = v.int(mist, "COUNT", 4)
            val mc = v.color("dayFogLight", 0x58bd8c)
            for (i in 0 until cnt) {
                val w = v.num(mist, "WIDTH_BASE", 14.0) + i * v.num(mist, "WIDTH_STEP", 3.0)
                val d = v.num(mist, "DISTANCE_FIRST", 10.0) + i * v.num(mist, "DISTANCE_STEP", 6.0)
                val lift = v.num(mist, "LIFT", .7) + i * v.num(mist, "LIFT_STEP", .15)
                items.add(SceneItem(MESH_QUAD, doubleArrayOf(0.0, lift + v.num(mist, "HEIGHT", 3.2) / 2, -d), doubleArrayOf(0.0, 0.0, 0.0), doubleArrayOf(w, v.num(mist, "HEIGHT", 3.2), 1.0), mc, (v.num(mist, "ALPHA", .07) * 4).toFloat(), MODE_GLOW, additive = false, billboard = true))
            }
            targetY = 2.5f; dist = 24f
        }
        "tree" -> { targetY = 10f; dist = 38f }
        else -> { targetY = 3f; dist = 30f }
    }
    return SceneSpec(kind, items, targetY, dist, fog, v.color("ground", 0x9aa896))
}
