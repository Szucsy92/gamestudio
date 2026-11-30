package hu.gamestudio.app.studio

import kotlin.math.floor

/**
 * A fa hangolható értékei (src/tree/params.ts portja): minden paraméter egy fajonkénti Kotlin tömbnek (`kt`) felel meg
 * a játék Meshes.kt-jában. A táblázatok a generált TreeData.kt-ban vannak.
 */
class TreeParams(val v: DoubleArray) {
    operator fun get(k: PK): Double = v[k.ordinal]

    fun with(vararg changes: Pair<PK, Double>): TreeParams {
        val c = v.clone()
        for ((k, x) in changes) c[k.ordinal] = x
        return TreeParams(c)
    }

    override fun equals(other: Any?) = other is TreeParams && v.contentEquals(other.v)
    override fun hashCode() = v.contentHashCode()
}

data class ParamSpec(
    val key: PK,
    val kt: String,
    val label: String,
    val hint: String?,
    val group: String,
    val min: Double,
    val max: Double,
    val step: Double,
    val int: Boolean,
    /** Kapcsoló (0 = ki, 1 = be) csúszka helyett. */
    val toggle: Boolean,
    val unit: String?,
    val def: DoubleArray,
)

/** A Meshes_Reference_Tree.kt értékei egy fajhoz. */
fun fileDefaults(sp: Int): TreeParams {
    val d = DoubleArray(PK.entries.size)
    for (s in PARAM_SPECS) d[s.key.ordinal] = s.def.getOrElse(sp) { s.def[0] }
    return TreeParams(d)
}

/** A referencia-erdőképhez hangolt kiindulás (magas, egyenes, vastag oszlopok, magas gyökér-kiszélesedés). */
fun referencePreset(sp: Int): TreeParams {
    val d = fileDefaults(sp).v.clone()
    for ((k, x) in REFERENCE_PRESET) d[k.ordinal] = x
    return TreeParams(d)
}

/** A kiinduló értékek a játék Meshes_Reference_Tree.kt-jából (nincs hozzáhangolt előbeállítás). */
fun initialSpecies(): List<TreeParams> = List(4) { fileDefaults(it) }

/** Mentett értékek a csúszkák tartományába szorítva. */
fun clampParams(saved: Map<String, Double>, base: TreeParams): TreeParams {
    val d = base.v.clone()
    for (s in PARAM_SPECS) {
        val x = saved[s.key.name] ?: continue
        if (x.isNaN() || x.isInfinite()) continue
        val c = x.coerceIn(s.min, s.max)
        d[s.key.ordinal] = if (s.int) floor(c + 0.5) else c
    }
    return TreeParams(d)
}

// ---- a repó fa-szakasza

/** A fa-szerkesztő alapja egy betöltött repóból: melyik tömbök vannak meg, és mik az értékeik. */
class TreeBase(
    val found: Boolean,
    val species: List<TreeParams>,
    val count: Int,
    val available: Set<PK>,
    val ids: Map<PK, List<String>>,
    val soilBottom: Boolean,
)

private val SOIL_BOTTOM_RE = Regex("val\\s+bottom\\s*=\\s*TREE_GROUND\\b")

fun treeBaseFrom(files: Map<String, FileIndex>): TreeBase {
    val f = findFile(files, "gl/Meshes.kt")
    val species = Array(4) { fileDefaults(it) }
    val available = LinkedHashSet<PK>()
    val ids = LinkedHashMap<PK, List<String>>()
    var count = 4
    if (f != null) {
        for (s in PARAM_SPECS) {
            val lits = f.byDecl[s.kt]
            if (lits.isNullOrEmpty()) continue
            available.add(s.key)
            ids[s.key] = lits.map { it.id }
            count = minOf(count, lits.size)
            lits.forEachIndexed { i, l -> if (i < 4) species[i] = species[i].with(s.key to l.value) }
        }
    }
    return TreeBase(
        found = available.isNotEmpty(),
        species = species.toList(),
        count = if (available.isNotEmpty()) maxOf(1, count) else 4,
        available = available,
        ids = ids,
        soilBottom = f != null && SOIL_BOTTOM_RE.containsMatchIn(f.src),
    )
}

/** Azok a literál-szerkesztések, amelyek a fa-szerkesztő értékeit a Meshes.kt TREE_* tömbjeibe írják. */
fun treeEdits(base: TreeBase, species: List<TreeParams>, lits: Map<String, Literal>): Map<String, Double> {
    val out = LinkedHashMap<String, Double>()
    for (s in PARAM_SPECS) {
        val ids = base.ids[s.key] ?: continue
        for (i in 0 until minOf(base.count, ids.size)) {
            val lit = lits[ids[i]] ?: continue
            val raw = species[i][s.key]
            val v = if (s.int) floor(raw + 0.5) else raw
            if (kotlin.math.abs(lit.value - v) > 1e-12) out[lit.id] = v
        }
    }
    return out
}

fun treeChangedCount(base: TreeBase, species: List<TreeParams>): Int {
    var n = 0
    for (i in 0 until base.count) for (s in PARAM_SPECS) if (kotlin.math.abs(base.species[i][s.key] - species[i][s.key]) > 1e-9) n++
    return n
}

// ---- régi Meshes.kt frissítése (src/tree/kotlin.ts upgradeTreeKotlin)

private val N_LINE = Regex("^([ \\t]*val n = if \\(shadow\\) 2 \\* ridges else if \\(lifelike\\) )maxOf\\(12, ([^)]*)\\)( else )maxOf\\(12, 2 \\* ridges\\)$", RegexOption.MULTILINE)
private val FLARE_FOR = Regex("^([ \\t]*)for \\(y in doubleArrayOf\\((\\.5, \\.8, 1\\.1, 1\\.25, 1\\.45, 1\\.7, 2\\.05, 2\\.45, 2\\.95, 3\\.55, 4\\.2, 5\\.0)\\)\\) \\{$", RegexOption.MULTILINE)
private val FLARE_TOP_LINE = Regex("^([ \\t]*)private val TREE_FLARE_TOP = .*$", RegexOption.MULTILINE)

private fun arrayLine(s: ParamSpec, indent: String): String {
    val text = s.def.joinToString(", ") { Math.round(it).toString() }
    return "${indent}private val ${s.kt} = intArrayOf($text)".padEnd(86) + " // ${s.label}"
}

private fun spliceFirst(src: String, m: MatchResult, replacement: String) = src.substring(0, m.range.first) + replacement + src.substring(m.range.last + 1)

/**
 * Egy régebbi Meshes.kt fa-szakaszát a mostani kódra hozza: a keményen beégetett legkisebb oldalszám (12) és a törzstő
 * 12 sora a fajonkénti TREE_MIN_SIDES és TREE_FLARE_ROWS tömb lesz, az eredeti viselkedéssel. Null, ha nincs teendő
 * (már frissített, nincs fa-szakasz) vagy a kód nem úgy néz ki, ahogy a stúdió írja (ilyenkor semmi sem változik).
 */
fun upgradeTreeKotlin(src: String): String? {
    if (src.contains("TREE_MIN_SIDES") || src.contains("TREE_FLARE_ROWS")) return null
    val nLine = N_LINE.find(src) ?: return null
    val flareFor = FLARE_FOR.find(src) ?: return null
    val flareTop = FLARE_TOP_LINE.find(src) ?: return null
    val spec = { key: PK -> PARAM_SPECS.first { it.key == key } }
    val indentTop = flareTop.groupValues[1]
    val arrays = listOf(spec(PK.radialMin), spec(PK.flareRows)).joinToString("\n") { arrayLine(it, indentTop) }
    val ind = flareFor.groupValues[1]
    val keep = listOf(
        "$ind// TREE_FLARE_ROWS of the 12 flare rows stay, spread evenly (the lowest and the highest always).",
        "${ind}val flareRows = TREE_FLARE_ROWS[sp].coerceIn(3, 12)",
        "${ind}val keep = BooleanArray(12)",
        "${ind}for (i in 0 until flareRows) keep[(i * 22 + (flareRows - 1)) / (2 * (flareRows - 1))] = true",
        "${ind}for ((fi, y) in doubleArrayOf(${flareFor.groupValues[2]}).withIndex()) {",
        "$ind    if (!keep[fi]) continue",
    ).joinToString("\n")
    // a három cserét hátulról előre végezzük, hogy az előbbi találatok helye ne tolódjon el
    val edits = listOf(
        Triple(nLine.range.first, nLine, "${nLine.groupValues[1]}maxOf(TREE_MIN_SIDES[sp], ${nLine.groupValues[2]})${nLine.groupValues[3]}maxOf(TREE_MIN_SIDES[sp], 2 * ridges)"),
        Triple(flareFor.range.first, flareFor, keep),
        Triple(flareTop.range.first, flareTop, "${flareTop.value}\n$arrays"),
    ).sortedByDescending { it.first }
    var out = src
    for ((_, m, rep) in edits) out = spliceFirst(out, m, rep)
    return out
}
