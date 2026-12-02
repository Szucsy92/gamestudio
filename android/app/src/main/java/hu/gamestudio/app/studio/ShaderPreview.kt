package hu.gamestudio.app.studio

import java.util.Locale

/**
 * Shader-előnézet: a repó GLSL-jének felismerése és összeállítása, hogy a telefon GPU-ja a játék VALÓDI shaderét fordítsa le.
 *
 * Semmi sincs a konkrét játék neveire hangolva: a repó forrásaiban megkeresi a `#version`-ös nyers szövegeket (`val X = """…"""`
 * és a szöveget visszaadó függvényeket), behelyettesíti a beléjük szőtt részleteket (`$WIND_FN`, `${f(gap)}`), a szerkesztett
 * számokat beírja, a csúcs- és a töredék-shadert név szerint párosítja (`PORTAL_SKY_VS` ↔ `PORTAL_SKY_FS`). Ami új shader kerül a
 * repóba, magától megjelenik; az uniformokat és attribútumokat a nézet a lefordított programból olvassa ki, nem innen.
 */
class ShaderProgram(
    val id: String,
    val label: String,
    val fsName: String,
    /** null: a repóban nincs hozzá csúcs-shader, az általános teljes képernyős (GENERIC_VS) kerül mellé. */
    val vsName: String?,
    val vs: String,
    val fs: String,
    /** A kód szerint előszorzott alfát ad (a keverés ehhez igazodik). */
    val premultiplied: Boolean,
    /** A shaderhez és a beleszőtt részletekhez tartozó szakaszok nevei: ezek számai szerkeszthetők hozzá. */
    val names: Set<String>,
)

/** Teljes képernyős négyzet a `gl_VertexID`-ből, a leggyakoribb kimenetekkel (vUv, vP). */
const val GENERIC_VS: String = "#version 300 es\n" +
    "out vec2 vUv;\nout vec2 vP;\n" +
    "void main() {\n" +
    "  vec2 c = vec2(float(gl_VertexID & 1), float(gl_VertexID >> 1));\n" +
    "  vUv = c;\n  vP = c * 2.0 - 1.0;\n" +
    "  gl_Position = vec4(vP, 0.0, 1.0);\n}\n"

private class RawShader(val name: String, val params: Map<String, String>, val text: String)

private const val TQ = "\"\"\""
private val VAL_RE = Regex("(?:(?:private|internal|public)\\s+)?(?:const\\s+)?val\\s+(\\w+)\\s*(?::\\s*String\\s*)?=\\s*\"\"\"")
private val FUN_RE = Regex("fun\\s+(\\w+)\\s*\\(([^)]*)\\)\\s*(?::\\s*String\\s*)?(=|\\{)")
private val VAL_DECL_RE = Regex("\\bval\\s+\\w+")
private val CALL_RE = Regex("^(\\w+)\\((\\w+)\\)$")
// A záró kapcsos zárójel escape-elve: az Android (ICU) regex-motorja a magányos `}`-t elutasítja (a JVM nem), ez okozta az induláskori összeomlást.
private val INTERP_RE = Regex("""\$\{([^}]*)\}|\$(\w+)""")

/** A függvény paramétereinek alapértéke az előnézethez: szám 3 / 1.0, szöveg üres. */
private fun paramDefaults(list: String): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    for (part in list.split(',')) {
        val m = Regex("^\\s*(\\w+)\\s*:\\s*(\\w+)").find(part) ?: continue
        out[m.groupValues[1]] = when (m.groupValues[2]) {
            "Int", "Long" -> "3"
            "Double", "Float" -> "1.0"
            "Boolean" -> "false"
            else -> ""
        }
    }
    return out
}

private fun extractRaws(src: String): List<RawShader> {
    val out = ArrayList<RawShader>()
    for (m in VAL_RE.findAll(src)) {
        val s = m.range.last + 1
        val e = src.indexOf(TQ, s)
        if (e < 0) continue
        out.add(RawShader(m.groupValues[1], emptyMap(), src.substring(s, e)))
    }
    // függvény, amely a nyers szöveget adja vissza (`fun f(..): String { …; return """…""" }` vagy `fun f(..) = """…"""`)
    for (m in FUN_RE.findAll(src)) {
        val he = m.range.last + 1
        val q = src.indexOf(TQ, he)
        if (q < 0 || q - he > 800) continue
        val pre = src.substring(he, q)
        val ok = if (m.groupValues[3] == "=") pre.isBlank() else pre.trimEnd().endsWith("return") && !VAL_DECL_RE.containsMatchIn(pre)
        if (!ok) continue
        val e = src.indexOf(TQ, q + 3)
        if (e < 0) continue
        out.add(RawShader(m.groupValues[1], paramDefaults(m.groupValues[2]), src.substring(q + 3, e)))
    }
    return out
}

private fun resolve(r: RawShader, env: Map<String, RawShader>, deps: MutableSet<String>, depth: Int = 0): String =
    INTERP_RE.replace(r.text) { m ->
        val expr = (m.groups[1]?.value ?: m.groups[2]?.value ?: "").trim()
        val call = CALL_RE.find(expr)
        val dep = env[expr]
        when {
            call != null -> r.params[call.groupValues[2]]?.toDoubleOrNull()?.let { String.format(Locale.US, "%.3f", it) } ?: ""
            r.params.containsKey(expr) -> r.params.getValue(expr)
            dep != null && dep !== r && depth < 8 -> { deps.add(expr); resolve(dep, env, deps, depth + 1) }
            else -> ""
        }
    }

/** "PORTAL_SKY_VS" és "portalSkyFs" közös törzse a párosításhoz. */
private fun stem(name: String): String {
    var s = name.lowercase().replace("_", "")
    if (s.endsWith("vs") || s.endsWith("fs")) s = s.dropLast(2)
    return s
}

private fun labelOf(name: String): String {
    val base = name.replace(Regex("(?i)_?(fs|vs)$"), "").replace('_', ' ').trim()
    val spaced = base.replace(Regex("([a-z0-9])([A-Z])"), "\$1 \$2").lowercase()
    return spaced.replaceFirstChar { it.uppercase() }
}

/** A repó összes előnézhető fragment-shadere (a szerkesztésekkel), mindegyik a párjával. Új shader a repóban magától bekerül. */
fun findShaders(model: Model, edits: Map<String, Double>): List<ShaderProgram> = findShaderSet(model, edits).programs

/** A repó előnézhető shaderei és a játék talaj-programja (GROUND_VS + a lit fragment-shader), egyetlen elemzésből. */
class ShaderSet(val programs: List<ShaderProgram>, val ground: ShaderProgram?)

fun findShaderSet(model: Model, edits: Map<String, Double>): ShaderSet {
    val raws = ArrayList<RawShader>()
    for (f in model.files.values) {
        if (!f.src.contains("#version") && !f.src.contains("void main")) continue
        raws.addAll(extractRaws(patchSource(f.src, f.byStart.values.toList(), edits)))
    }
    val env = LinkedHashMap<String, RawShader>()
    for (r in raws) env[r.name] = r
    class Resolved(val raw: RawShader, val text: String, val deps: Set<String>)
    val resolved = raws.map { r ->
        val deps = LinkedHashSet<String>()
        Resolved(r, resolve(r, env, deps), deps)
    }.filter { it.text.contains("#version") && it.text.contains("void main") }
    val vertex = resolved.filter { it.text.contains("gl_Position") }
    val fragment = resolved.filter { !it.text.contains("gl_Position") }
    // A talaj: a GROUND_VS a játékban a lit fragment-shaderrel fut (3-as mód), ezért külön párosítjuk.
    val gVs = vertex.firstOrNull { it.raw.name == "GROUND_VS" }
    val gFs = fragment.firstOrNull { it.raw.name == "LIT_FS" }
    val ground = if (gVs != null && gFs != null) ShaderProgram(
        id = "GROUND", label = "Talaj", fsName = gFs.raw.name, vsName = gVs.raw.name,
        vs = gVs.text, fs = gFs.text, premultiplied = false, names = LinkedHashSet<String>().also { it.add(gFs.raw.name); it.addAll(gFs.deps); it.add(gVs.raw.name); it.addAll(gVs.deps) },
    ) else null
    val programs = fragment.map { fs ->
        val vs = vertex.firstOrNull { stem(it.raw.name) == stem(fs.raw.name) }
        val names = LinkedHashSet<String>()
        names.add(fs.raw.name); names.addAll(fs.deps)
        if (vs != null) { names.add(vs.raw.name); names.addAll(vs.deps) }
        ShaderProgram(
            id = fs.raw.name, label = labelOf(fs.raw.name), fsName = fs.raw.name, vsName = vs?.raw?.name,
            vs = vs?.text ?: GENERIC_VS, fs = fs.text, premultiplied = fs.text.contains("premultiplied", ignoreCase = true), names = names,
        )
    }
    return ShaderSet(programs, ground)
}

/** A shader (és a beleszőtt részletei) szerkeszthető számai a kódban, forrássorrendben. */
fun shaderLiterals(model: Model, p: ShaderProgram): List<Literal> =
    model.files.values.flatMap { f -> f.byStart.values.filter { it.glsl && it.section.substringAfterLast('.') in p.names } }
        .sortedWith(compareBy({ it.file }, { it.start }))

// ---- uniformok alapértékei

private val DEFAULTS: Map<String, FloatArray> = mapOf(
    "fognear" to floatArrayOf(6f), "fogfar" to floatArrayOf(90f), "fogon" to floatArrayOf(1f),
    "fog" to floatArrayOf(0.56f, 0.66f, 0.55f),
    "horizon" to floatArrayOf(0.78f, 0.88f, 0.82f), "zenith" to floatArrayOf(0.22f, 0.45f, 0.85f),
    "light" to floatArrayOf(0.45f, 0.8f, 0.35f), "lightcol" to floatArrayOf(1f, 0.92f, 0.75f), "night" to floatArrayOf(0.6f),
    "color" to floatArrayOf(0.17f, 0.42f, 1f),
    "alpha" to floatArrayOf(0.6f), "glow" to floatArrayOf(1f), "fade" to floatArrayOf(1f), "steps" to floatArrayOf(6f),
    "encode" to floatArrayOf(1f), "gatesx" to floatArrayOf(1f), "radius" to floatArrayOf(0.5f),
    "sway" to floatArrayOf(0.6f, 0f, 0f), "nf" to floatArrayOf(0.2f, 600f),
)

/** A névből sejthető alapérték (az `u` előtag és a kis-/nagybetű nem számít); null, ha a név ismeretlen. */
fun uniformDefault(name: String): FloatArray? = DEFAULTS[name.removePrefix("u").lowercase()]

/** Csúszkatartomány egy float uniformhoz az előnézetben. */
fun uniformRange(name: String, def: Float): ClosedFloatingPointRange<Float> {
    val n = name.removePrefix("u").lowercase()
    return when {
        n == "steps" -> 0f..8f
        n == "hue" -> 0f..6.2832f
        def > 0f -> 0f..(def * 3f)
        else -> 0f..1f
    }
}
