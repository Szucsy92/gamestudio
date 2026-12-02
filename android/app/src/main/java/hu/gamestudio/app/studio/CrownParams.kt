package hu.gamestudio.app.studio

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * A lombozat (fák koronája) hangolható számai: a játék `Geo.treeCanopy` / `crown` / `crownRadius` / `insideLobe` kódjában
 * a függvénytörzsekbe írt számok, magyar névvel, csoportosítva.
 *
 * Egy szám helye: a sor (számot nem tartalmazó kódrészletekkel azonosítva) és azon belül a hányadik szám. Ha a sor
 * felépítése azonos a referenciával (ugyanannyi szám van benne), a hely dönt, így a játékban átírt értékek is
 * megtalálhatók; ha a sor változott, a referencia-értékre keres. Ami így sem található, az a csúszkák közül kimarad,
 * az előnézet pedig a játék alapértékét használja (a Lombozat kártya kiírja, hány érték hiányzik).
 */
class CrownLoc(
    /** Ezek mind szerepelnek a sorban … */
    val has: List<String> = emptyList(),
    /** … ezek egyike sem. */
    val not: List<String> = emptyList(),
    /** A szám sorszáma a soron belül (0-tól), és a sor számainak száma a referenciában. */
    val pos: Int = 0,
    val count: Int = 0,
    /** Osztályszintű deklaráció (pl. CROWN_NEAR_SUBDIVISIONS): a sor helyett név szerint. */
    val decl: String? = null,
)

class CrownSpec(
    val key: String,
    val label: String,
    val group: String,
    val stock: Double,
    val min: Double,
    val max: Double,
    val step: Double,
    /** Az első hely adja az értéket; minden helyre ugyanaz az érték íródik (a játékban együtt kell változniuk). */
    val locs: List<CrownLoc>,
    val int: Boolean = false,
    val unit: String? = null,
    val hint: String? = null,
)

/** A lombozat-csoportok (sorrendben) és az, hogy melyik fajnál látszanak (null = mindegyiknél). */
val CROWN_GROUPS: List<Triple<String, String, Set<Int>?>> = listOf(
    Triple("detail", "Részletesség", null),
    Triple("surface", "Felület: dudorok és hullámok", null),
    Triple("shape", "Lebenyek lapítása, dőlés iránya", null),
    Triple("oak", "Tölgy lombja", setOf(0)),
    Triple("ancient", "Ősi fa lombja", setOf(2)),
    Triple("broad", "Tölgy és ősi fa (közös)", setOf(0, 2)),
    Triple("pine", "Fenyő lombja", setOf(1)),
    Triple("birch", "Nyír lombja", setOf(3)),
)

private fun l(vararg has: String, pos: Int, count: Int, not: List<String> = emptyList()) = CrownLoc(has.toList(), not, pos, count)

// a sorok azonosítói (a játék Meshes.kt-jában)
private fun nL(pos: Int) = l("val n = sin(", pos = pos, count = 8)
private fun lumpL(pos: Int) = l("val lump = sin(", pos = pos, count = 9)
private fun leanL(pos: Int) = l("val leanAmt", pos = pos, count = 4)
private fun ptL(pos: Int) = l("h(40 + tier)", pos = pos, count = 6)
private fun btopL(pos: Int) = l("add(", "h(83) * PI", pos = pos, count = 9, not = listOf("ox("))
private fun badd2L(pos: Int) = l(", a, ", pos = pos, count = 5, not = listOf("angle"))
private fun otopL(pos: Int) = l("add(ox(", pos = pos, count = 7)
private fun osizeL(pos: Int) = l("if (ancient)", "else", pos = pos, count = 6, not = listOf("val "))
private fun ospL(pos: Int) = l("val spread =", "ancient", pos = pos, count = 4)
private fun oyL(pos: Int) = l("val y =", "ancient", pos = pos, count = 3)
private fun orL(pos: Int) = l("val r =", "ancient", pos = pos, count = 4)
private fun oscL(pos: Int) = l("h(85 + c)", pos = pos, count = 6)

private fun s(key: String, label: String, group: String, stock: Double, min: Double, max: Double, step: Double, vararg locs: CrownLoc, int: Boolean = false, unit: String? = null, hint: String? = null) =
    CrownSpec(key, label, group, stock, min, max, step, locs.toList(), int, unit, hint)

val CROWN_SPECS: List<CrownSpec> = listOf(
    // részletesség
    s("nearSub", "Részletesség közel", "detail", 2.0, 0.0, 4.0, 1.0, CrownLoc(decl = "CROWN_NEAR_SUBDIVISIONS"), int = true, hint = "a gömb felosztása: minden +1 négyszeres háromszögszám"),
    s("farSub", "Részletesség távol", "detail", 2.0, 0.0, 4.0, 1.0, CrownLoc(decl = "CROWN_FAR_SUBDIVISIONS"), int = true),
    s("lodDist", "Váltási távolság (közel → távol)", "detail", 22.0, 4.0, 80.0, 0.5, CrownLoc(decl = "CROWN_LOD_DISTANCE"), unit = "m", hint = "csak a játékban hat, az előnézet a közeli lombot mutatja"),
    // felület (crownRadius)
    s("n4", "Apró dudorok mélysége", "surface", .16, 0.0, .6, .01, nL(4)),
    s("n0", "Apró dudorok sűrűsége (X)", "surface", 5.1, 0.0, 20.0, .1, nL(0)),
    s("n2", "Apró dudorok sűrűsége (Z)", "surface", 4.7, 0.0, 20.0, .1, nL(2)),
    s("n1", "Apró dudorok csavarodása (Y→X)", "surface", 2.3, -10.0, 10.0, .1, nL(1)),
    s("n3", "Apró dudorok csavarodása (Y→Z)", "surface", 3.1, -10.0, 10.0, .1, nL(3)),
    s("n7", "Finom recék mélysége", "surface", .05, 0.0, .3, .005, nL(7)),
    s("n5", "Finom recék sűrűsége (X)", "surface", 11.0, 0.0, 30.0, 1.0, nL(5)),
    s("n6", "Finom recék sűrűsége (Z)", "surface", 9.0, 0.0, 30.0, 1.0, nL(6)),
    s("l4", "Nagy dudorok mélysége", "surface", .32, 0.0, .8, .01, lumpL(4)),
    s("l0", "Nagy dudorok sűrűsége (X)", "surface", 2.1, 0.0, 10.0, .1, lumpL(0)),
    s("l2", "Nagy dudorok sűrűsége (Z)", "surface", 1.7, 0.0, 10.0, .1, lumpL(2)),
    s("l1", "Nagy dudorok eltolása", "surface", 1.3, -6.3, 6.3, .1, lumpL(1)),
    s("l3", "Nagy dudorok csavarodása (Y)", "surface", 2.6, -10.0, 10.0, .1, lumpL(3)),
    s("l8", "Hullámok mélysége", "surface", .12, 0.0, .5, .01, lumpL(8)),
    s("l5", "Hullámok sűrűsége (Y)", "surface", 7.7, 0.0, 20.0, .1, lumpL(5)),
    s("l6", "Hullámok sűrűsége (X)", "surface", 6.1, 0.0, 20.0, .1, lumpL(6)),
    s("l7", "Hullámok sűrűsége (Z)", "surface", 8.3, 0.0, 20.0, .1, lumpL(7)),
    s("floor", "Legkisebb sugár (horpadás határa)", "surface", .35, .05, 1.0, .01, l("return max(", pos = 0, count = 2)),
    // lapítás, dőlés
    s("squashLow", "Lebeny alja (lapítás)", "shape", .45, .1, 1.5, .01, l("v[1] *= if", pos = 1, count = 3), l("val ly = ly0 /", pos = 1, count = 3), hint = "kisebb = laposabb alj"),
    s("squashHigh", "Lebeny teteje (lapítás)", "shape", .8, .1, 1.5, .01, l("v[1] *= if", pos = 2, count = 3), l("val ly = ly0 /", pos = 2, count = 3)),
    s("leanDir", "Dőlés iránya", "shape", .73, -3.14, 3.14, .01, l("val leanDir", pos = 0, count = 1), unit = "rad"),
    // tölgy
    s("lean0", "Dőlés mértéke", "oak", .018, 0.0, .15, .001, leanL(0)),
    s("lobesOak", "Oldalsó lebenyek száma", "oak", 6.0, 1.0, 12.0, 1.0, l("val lobeCount", pos = 1, count = 2), int = true),
    s("topRxO", "Felső lebeny szélessége", "oak", 3.35, .5, 8.0, .05, osizeL(1), unit = "m"),
    s("topRyO", "Felső lebeny magassága", "oak", 3.0, .5, 8.0, .05, osizeL(3), unit = "m"),
    s("topRzO", "Felső lebeny mélysége", "oak", 3.45, .5, 8.0, .05, osizeL(5), unit = "m"),
    s("spO", "Lebenyek távolsága a törzstől", "oak", 2.7, 0.0, 8.0, .05, ospL(1), unit = "m"),
    s("spRO", "… és ennek szórása", "oak", 1.25, 0.0, 5.0, .05, ospL(3), unit = "m"),
    s("yO", "Oldalsó lebenyek magassága", "oak", 11.5, 3.0, 25.0, .1, oyL(1), unit = "m"),
    s("rO", "Oldalsó lebenyek mérete", "oak", 2.65, .3, 8.0, .05, orL(1), unit = "m"),
    s("rRO", "… és ennek szórása", "oak", .95, 0.0, 4.0, .05, orL(3), unit = "m"),
    // ősi fa
    s("lean2", "Dőlés mértéke", "ancient", .012, 0.0, .15, .001, leanL(2)),
    s("lobesAncient", "Oldalsó lebenyek száma", "ancient", 7.0, 1.0, 12.0, 1.0, l("val lobeCount", pos = 0, count = 2), int = true),
    s("topRxA", "Felső lebeny szélessége", "ancient", 4.0, .5, 8.0, .05, osizeL(0), unit = "m"),
    s("topRyA", "Felső lebeny magassága", "ancient", 2.65, .5, 8.0, .05, osizeL(2), unit = "m"),
    s("topRzA", "Felső lebeny mélysége", "ancient", 4.1, .5, 8.0, .05, osizeL(4), unit = "m"),
    s("spA", "Lebenyek távolsága a törzstől", "ancient", 3.1, 0.0, 8.0, .05, ospL(0), unit = "m"),
    s("spRA", "… és ennek szórása", "ancient", 1.65, 0.0, 5.0, .05, ospL(2), unit = "m"),
    s("yA", "Oldalsó lebenyek magassága", "ancient", 12.0, 3.0, 25.0, .1, oyL(0), unit = "m"),
    s("rA", "Oldalsó lebenyek mérete", "ancient", 3.1, .3, 8.0, .05, orL(0), unit = "m"),
    s("rRA", "… és ennek szórása", "ancient", 1.25, 0.0, 4.0, .05, orL(2), unit = "m"),
    // tölgy és ősi fa közös
    s("topY", "Felső lebeny magassága (talajtól)", "broad", 18.0, 5.0, 30.0, .1, otopL(1), unit = "m"),
    s("topRand", "… és ennek szórása", "broad", 1.2, 0.0, 5.0, .05, otopL(2), unit = "m"),
    s("yRand", "Oldalsó lebenyek magasság-szórása", "broad", 2.5, 0.0, 8.0, .05, oyL(2), unit = "m"),
    s("angJit", "Lebenyek szögének szórása", "broad", .48, 0.0, 1.5, .01, l("val angle =", pos = 1, count = 2), unit = "rad"),
    s("rotX", "Lebenyek billenése (X)", "broad", .75, 0.0, 2.0, .01, l("h(83 + c)", pos = 1, count = 4), unit = "rad"),
    s("rotZ", "Lebenyek billenése (Z)", "broad", .75, 0.0, 2.0, .01, l("h(83 + c)", pos = 3, count = 4), unit = "rad"),
    s("sx0", "Lebeny szélesség-aránya", "broad", .84, .2, 2.0, .01, oscL(0)),
    s("sx1", "… szórása", "broad", .30, 0.0, 1.0, .01, oscL(1)),
    s("sy0", "Lebeny magasság-aránya", "broad", .72, .2, 2.0, .01, oscL(2)),
    s("sy1", "… szórása", "broad", .28, 0.0, 1.0, .01, oscL(3)),
    s("sz0", "Lebeny mélység-aránya", "broad", .84, .2, 2.0, .01, oscL(4)),
    s("sz1", "… szórása", "broad", .30, 0.0, 1.0, .01, oscL(5)),
    // fenyő
    s("lean1", "Dőlés mértéke", "pine", .045, 0.0, .15, .001, leanL(1)),
    s("tiers", "Rétegek száma", "pine", 5.0, 1.0, 10.0, 1.0, l("for (tier in 0 until", pos = 1, count = 2), int = true),
    s("pBase", "Alsó réteg magassága", "pine", 7.8, 1.0, 20.0, .05, l("val y =", "tier", pos = 0, count = 2), unit = "m"),
    s("pStep", "Rétegek távolsága", "pine", 2.75, .3, 6.0, .05, l("val y =", "tier", pos = 1, count = 2), unit = "m"),
    s("pRad", "Alsó réteg sugara", "pine", 4.45, .5, 9.0, .05, l("val radius =", "tier", pos = 0, count = 2), unit = "m"),
    s("pRadStep", "Sugár csökkenése rétegenként", "pine", .70, 0.0, 2.0, .01, l("val radius =", "tier", pos = 1, count = 2), unit = "m"),
    s("pYs", "Réteg vastagsága", "pine", 1.55, .2, 5.0, .01, ptL(3), unit = "m"),
    s("pYsStep", "Vastagság csökkenése rétegenként", "pine", .10, 0.0, 1.0, .01, ptL(4), unit = "m"),
    s("pZs", "Réteg mélység-aránya", "pine", .94, .3, 1.5, .01, ptL(5)),
    s("pJx", "Rétegek elcsúszása (X)", "pine", .28, 0.0, 2.0, .01, l("h(20 + tier)", pos = 1, count = 4), unit = "m"),
    s("pJz", "Rétegek elcsúszása (Z)", "pine", .28, 0.0, 2.0, .01, l("h(20 + tier)", pos = 3, count = 4), unit = "m"),
    s("pTiltX", "Rétegek billenése (X)", "pine", .025, 0.0, .5, .005, ptL(0), unit = "rad"),
    s("pTiltZ", "Rétegek billenése (Z)", "pine", .025, 0.0, .5, .005, ptL(2), unit = "rad"),
    // nyír
    s("lean3", "Dőlés mértéke", "birch", .030, 0.0, .15, .001, leanL(3)),
    s("bLobes", "Oldalsó lebenyek száma", "birch", 5.0, 1.0, 12.0, 1.0,
        l("for (c in 0 until", pos = 1, count = 2, not = listOf("lobeCount")), l("val a = c /", pos = 0, count = 3), int = true),
    s("bTopY", "Felső lebeny magassága (talajtól)", "birch", 18.1, 5.0, 30.0, .1, btopL(1), unit = "m"),
    s("bTopRx", "Felső lebeny szélessége", "birch", 2.45, .3, 8.0, .05, btopL(6), unit = "m"),
    s("bTopRy", "Felső lebeny magassága", "birch", 3.65, .3, 8.0, .05, btopL(7), unit = "m"),
    s("bTopRz", "Felső lebeny mélysége", "birch", 2.55, .3, 8.0, .05, btopL(8), unit = "m"),
    s("bAngJit", "Lebenyek szögének szórása", "birch", .35, 0.0, 1.5, .01, l("val a = c /", pos = 2, count = 3), unit = "rad"),
    s("bSp", "Lebenyek távolsága a törzstől", "birch", 1.35, 0.0, 6.0, .05, l("val spread =", pos = 0, count = 2, not = listOf("ancient")), unit = "m"),
    s("bSpR", "… és ennek szórása", "birch", .75, 0.0, 4.0, .05, l("val spread =", pos = 1, count = 2, not = listOf("ancient")), unit = "m"),
    s("bY", "Oldalsó lebenyek magassága", "birch", 12.0, 3.0, 25.0, .1, l("add(cos(a) * spread", pos = 0, count = 2), unit = "m"),
    s("bYR", "… és ennek szórása", "birch", 2.0, 0.0, 8.0, .05, l("add(cos(a) * spread", pos = 1, count = 2), unit = "m"),
    s("bRotX", "Lebenyek billenése (X)", "birch", .12, -1.0, 1.0, .01, badd2L(0), unit = "rad"),
    s("bRotZ", "Lebenyek billenése (Z)", "birch", -.10, -1.0, 1.0, .01, badd2L(1), unit = "rad"),
    s("bRx", "Oldalsó lebeny szélessége", "birch", 1.75, .3, 6.0, .05, badd2L(2), unit = "m"),
    s("bRy", "Oldalsó lebeny magassága", "birch", 2.65, .3, 6.0, .05, badd2L(3), unit = "m"),
    s("bRz", "Oldalsó lebeny mélysége", "birch", 1.85, .3, 6.0, .05, badd2L(4), unit = "m"),
)

/** A lombozat egy hangolható értéke a betöltött repóban: a hozzá tartozó számok (id-k) és a mostani / eredeti érték. */
class CrownControl(val spec: CrownSpec, val ids: List<String>, val value: Double, val base: Double) {
    val min: Double get() = min(spec.min, min(value, base))
    val max: Double get() = max(spec.max, max(value, base))
    val changed: Boolean get() = abs(value - base) > 1e-9
}

/** A lombozat kódja a repóban: a fájl, a vizsgált szakasz számai soronként. */
private class CrownSource(val lines: List<Pair<String, List<Literal>>>)

private val sourceCache = java.util.WeakHashMap<Model, CrownSource>()

private fun crownSource(model: Model): CrownSource = synchronized(sourceCache) {
    sourceCache.getOrPut(model) {
        val file = model.files.values.firstOrNull { it.src.contains("fun treeCanopy") && it.src.contains("crownRadius") }
            ?: model.files.values.firstOrNull { it.src.contains("fun treeCanopy") }
        if (file == null) return@getOrPut CrownSource(emptyList())
        val src = file.src
        val a = src.indexOf("fun crownRadius").let { if (it < 0) src.indexOf("fun treeCanopy") else it }.coerceAtLeast(0)
        // a szakasz vége: a crown() függvény utáni első függvény (jittered), különben a fájl vége
        val b = src.indexOf("fun jittered", a).let { if (it < 0) src.length else it }
        val byLine = file.byStart.values.filter { !it.glsl && it.start in a until b }.sortedBy { it.start }.groupBy { it.line }
        val textLines = src.split("\n")
        CrownSource(byLine.toSortedMap().map { (ln, ls) -> textLines.getOrElse(ln - 1) { "" } to ls })
    }
}

private fun locate(model: Model, src: CrownSource, loc: CrownLoc, stock: Double): Literal? {
    if (loc.decl != null) return model.lits.values.firstOrNull { it.decl == loc.decl && !it.glsl }
    val line = src.lines.firstOrNull { (text, _) -> loc.has.all { text.contains(it) } && loc.not.none { text.contains(it) } } ?: return null
    val lits = line.second
    // azonos felépítésű sor: a hely dönt (a játékban átírt érték is megtalálható)
    if (lits.size == loc.count && loc.pos < lits.size) return lits[loc.pos]
    // megváltozott sor: a referencia-érték alapján
    return lits.firstOrNull { abs(it.value - stock) < 1e-6 }
}

/** A lombozat csúszkái a repóban megtalált számokhoz (a nem található értékek kimaradnak). */
fun crownControls(model: Model, edits: Map<String, Double>): List<CrownControl> {
    val src = crownSource(model)
    val out = ArrayList<CrownControl>()
    for (spec in CROWN_SPECS) {
        val lits = spec.locs.mapNotNull { locate(model, src, it, spec.stock) }
        if (lits.isEmpty()) continue
        val first = lits.first()
        out += CrownControl(spec, lits.map { it.id }.distinct(), edits[first.id] ?: first.value, first.value)
    }
    return out
}

/** A korona összes hangolható száma: a kulcs a szerepe, az érték a (szerkesztett) kód szerinti érték, különben a játék alapértéke. */
internal class CrownTune(private val m: Map<String, Double>, val found: Int) {
    operator fun get(k: String): Double = m.getValue(k)
    fun f(k: String): Float = m.getValue(k).toFloat()
    fun i(k: String): Int = Math.round(m.getValue(k)).toInt()
}

internal fun readCrownTune(model: Model, edits: Map<String, Double>): CrownTune {
    val values = HashMap<String, Double>()
    for (spec in CROWN_SPECS) values[spec.key] = spec.stock
    val controls = crownControls(model, edits)
    for (c in controls) values[c.spec.key] = c.value
    return CrownTune(values, controls.size)
}
