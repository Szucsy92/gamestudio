package gamegen

import hu.gamestudio.app.studio.LitKind
import hu.gamestudio.app.studio.Literal
import hu.gamestudio.app.studio.buildModel
import hu.gamestudio.app.studio.callContext
import hu.gamestudio.app.studio.parseRepoZip
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * A játék beépítése a stúdióba (build közben fut, a `:app` előtt).
 *
 * Bemenet: a játék repójának mappája (CI: a Szucsy92/woodland-weave-run kicsekkolva). Kimenet (`app/build/generated/game`):
 *  - `assets/game/repo.zip`: a repó pillanatképe; a stúdió ezt tölti be alap-repóként (a csúszkák, a Változások, a ZIP és a patch
 *    mind ehhez képest számolnak);
 *  - `java/`: a játék forrásai átírva: minden hangolható szám helyén `GT.f(sorszám, eredeti)` hívás, így a stúdió futás közben
 *    állíthatja (a GLSL-ben `${'$'}{GT.g(…)}` sablon); az objektum- és fájlszintű értékek getterré válnak, hogy minden olvasáskor
 *    az aktuális értéket adják; a `const` kikerül; a GameEngine.frame() a kamera után meghívja a stúdió kampóját;
 *  - `res/raw`, `assets/`: a játék hangjai és textúrái; a `java/hu/gamestudio/app/live/` alatt a játékhoz illesztő kód;
 *  - `assets/game/literals.tsv`: sorszám → literál-azonosító (ugyanaz, amit a stúdió motorja a repó ZIP-jéből számol);
 *  - `lines.tsv`: a generált fájlok sorai → literálok (a CI ebből zárja ki a fordítási hibát okozó számokat, `exclude.txt`).
 *
 * Ha nincs játék-mappa, csonk készül (a stúdió beépített játék nélkül fordul).
 */
fun main(args: Array<String>) {
    val gameDir = File(args[0])
    val out = File(args[1])
    val excludeFile = args.getOrNull(2)?.let(::File)
    out.deleteRecursively()
    val javaOut = File(out, "java").apply { mkdirs() }
    File(out, "assets").mkdirs(); File(out, "res").mkdirs()
    val repoSlug = System.getenv("GAME_REPO")?.takeIf { it.isNotBlank() } ?: "Szucsy92/woodland-weave-run"
    if (!File(gameDir, "app/src/main/java").isDirectory) {
        println("gamegen: nincs játék-mappa (${gameDir.absolutePath}) – beépített játék nélkül")
        writeLive(javaOut, 0, null)
        return
    }
    val exclude = excludeFile?.takeIf { it.exists() }?.readLines()?.map { it.trim() }?.filter { it.isNotEmpty() && !it.startsWith("#") }?.toSet() ?: emptySet()
    val repoName = repoSlug.substringAfter('/')

    // 1. a repó pillanatképe (ugyanúgy, ahogy a GitHubról letöltött ZIP: egy gyökérmappa)
    val zipFile = File(out, "assets/game/repo.zip").apply { parentFile.mkdirs() }
    zipRepo(gameDir, "$repoName-main", zipFile)
    val data = zipFile.inputStream().buffered().use { parseRepoZip(it, repoName, zipFile.length()) }
    val model = buildModel(data.texts)

    // 2. a lefordítandó játékfájlok
    val skip = (System.getenv("GAME_SKIP")?.takeIf { it.isNotBlank() } ?: "MainActivity.kt,/ui/,/update/").split(',').map { it.trim() }.filter { it.isNotEmpty() }
    val sources = data.texts.keys.filter { it.startsWith("app/src/main/java/") && it.endsWith(".kt") && skip.none { s -> it.contains(s) } }.sorted()

    // A hang fájljai (a keverés mintánként fut): ezek számai nem élők – egy élő szám mintánkénti kikeresése a hangsávot szaggatottá, recsegővé
    // tette. Átírásuk újrafordítással (a rétegek cseréi ezekben is működnek).
    val plain = (System.getenv("GAME_PLAIN")?.takeIf { it.isNotBlank() } ?: "/audio/").split(',').map { it.trim() }.filter { it.isNotEmpty() }
    val narrow = NarrowTypes(sources.map { data.texts.getValue(it) })
    var index = 0
    val table = StringBuilder()
    val lines = StringBuilder()
    var hooked = false
    var skipped = 0
    val layerDefs = readLayers()
    val foundLayers = LinkedHashMap<String, LayerDef>()
    for (path in sources) {
        val src = data.texts.getValue(path)
        val fi = model.files[path]
        val lits = fi?.byStart?.values?.sortedBy { it.start } ?: emptyList()
        val chosen = ArrayList<Pair<Literal, Int>>()
        for (l in lits) {
            if (plain.any { path.contains(it) } || !instrumentable(src, l, narrow) || l.id in exclude) { skipped++; continue }
            chosen += l to index
            table.append(index).append('\t').append(l.id).append('\n')
            index++
        }
        val result = instrument(path, src, chosen)
        var text = result.text
        if (path.endsWith("/GameEngine.kt")) {
            val hook = hookFrame(text)
            if (hook != null) { text = hook; hooked = true } else println("gamegen: FIGYELEM – a GameEngine.frame() kampó helye nem található, a stúdió kamerája nem vezérelhető")
        }
        // a rétegek kapcsolói (az elemek külön megnézéséhez)
        for (d in layerDefs.filter { path.endsWith(it.file) }) {
            val next = applyLayer(text, d)
            if (next == null) println("gamegen: FIGYELEM – a(z) '${d.id}' réteg helye nem található ($path: ${d.pattern})")
            else { text = next; if (d.kind !in setOf("force", "before", "replace")) foundLayers.putIfAbsent(d.id, d) }
        }
        text = text.replace("import com.woodlandweave.run.R\n", "import hu.gamestudio.app.R\n")
        if (Regex("\\bR\\.(raw|string|drawable|mipmap)\\.").containsMatchIn(text) && !text.contains("import hu.gamestudio.app.R\n")) {
            text = text.replaceFirst(Regex("(?m)^(package [\\w.]+\\s*\\n)"), "$1import hu.gamestudio.app.R\n")
        }
        val rel = path.removePrefix("app/src/main/java/")
        File(javaOut, rel).apply { parentFile.mkdirs() }.writeText(text)
        // a generált sorok → literálok (az átírás után, a beszúrt import-sorral együtt)
        for ((line, ids) in result.lineIds(text)) lines.append("java/").append(rel).append('\t').append(line).append('\t').append(ids.joinToString(",")).append('\n')
    }
    File(out, "assets/game/literals.tsv").writeText(table.toString())
    File(out, "lines.tsv").writeText(lines.toString())

    // 3. hangok, textúrák
    File(gameDir, "app/src/main/res/raw").takeIf { it.isDirectory }?.copyRecursively(File(out, "res/raw"), overwrite = true)
    File(gameDir, "app/src/main/assets").takeIf { it.isDirectory }?.copyRecursively(File(out, "assets"), overwrite = true)

    val version = File(gameDir, "VERSION").takeIf { it.exists() }?.readText()?.trim().orEmpty()
    val sha = System.getenv("GAME_SHA").orEmpty()
    File(out, "assets/game/info.properties").writeText("repo=$repoSlug\nname=$repoName\nversion=$version\nsha=$sha\nliterals=$index\nhooked=$hooked\nzipSize=${zipFile.length()}\n")
    writeLive(javaOut, index, GameInfo(repoSlug, version, sha, hooked, zipFile.length(), foundLayers.values.toList()))
    println("gamegen: ${sources.size} fájl, $index élő szám, $skipped kihagyva (kizárva: ${exclude.size}), kampó: $hooked, rétegek: ${foundLayers.size}/${layerDefs.filter { it.kind !in setOf("force", "before", "replace") }.map { it.id }.distinct().size}")
}

class GameInfo(val repo: String, val version: String, val sha: String, val hooked: Boolean, val zipSize: Long, val layers: List<LayerDef> = emptyList())

/** A játék-nézet egy rétege (glue/layers.txt): hol kerül a kódba a kapcsolója. */
class LayerDef(val id: String, val label: String, val elements: List<String>, val file: String, val kind: String, val pattern: String, val ret: String = "", val codeId: String = "")

private fun readLayers(): List<LayerDef> =
    (object {}.javaClass.getResource("/glue/layers.txt")?.readText() ?: "").lines()
        .filter { it.isNotBlank() && !it.startsWith("#") }
        .mapNotNull { line ->
            val t = line.split('|')
            if (t.size < 6) null else LayerDef(
                t[0].trim(), t[1].trim(), t[2].split(',').map { it.trim() }.filter { it.isNotEmpty() }, t[3].trim(), t[4].trim(), t[5],
                t.getOrNull(6)?.trim().orEmpty(), t.getOrNull(7)?.trim().orEmpty(),
            )
        }

private const val SHOW = "hu.gamestudio.app.live.StudioHook.show"

/** Egy réteg kapcsolójának beillesztése; null, ha a minta nem található. */
private fun applyLayer(text: String, d: LayerDef): String? = when (d.kind) {
    "fun" -> {
        val re = Regex("(?m)^([ \\t]*)(?:(?:private|internal|public|inline)\\s+)*fun\\s+${Regex.escape(d.pattern)}\\s*\\([^)]*\\)\\s*(?::\\s*[\\w<>?, ]+)?\\s*\\{[ \\t]*$")
        val m = re.find(text)
        val guard = "if (!$SHOW(\"${d.codeId.ifEmpty { d.id }}\")) return" + (if (d.ret.isNotEmpty()) " ${d.ret}" else "")
        when {
            m == null -> null
            text.contains(guard) -> text   // ugyanaz a kapcsoló már bent van (pl. a típusonkénti rétegek egy közös szűrője)
            else -> text.substring(0, m.range.last + 1) + "\n${m.groupValues[1]}    $guard" + text.substring(m.range.last + 1)
        }
    }
    "stmt" -> {
        var hit = false
        val out = text.split("\n").joinToString("\n") { line ->
            if (!line.contains(d.pattern) || line.contains("$SHOW(\"${d.id}\")")) line
            else { hit = true; val ind = line.takeWhile { it == ' ' || it == '\t' }; "$ind if ($SHOW(\"${d.id}\")) ${line.substring(ind.length)}".replaceFirst("$ind if", "${ind}if") }
        }
        if (hit) out else null
    }
    "sprite" -> {
        // a fénycsoport neve a GameRenderer spriteBatches tömbjében; a rajzoló ciklus(ok) név szerint kérdeznek rá
        val name = d.id.substringAfter(':')
        val names = Regex("spriteBatches\\s*=\\s*arrayOf\\(([^)]*)\\)").find(text)?.groupValues?.get(1)?.split(',')?.map { it.trim() }.orEmpty()
        val cls = Regex("(?m)^class GameRenderer\\b[^{]*\\{").find(text)
        when {
            name !in names -> null
            text.contains("fun studioSpriteNames(") -> text
            !text.contains(d.pattern) || cls == null -> null
            else -> {
                val cases = names.joinToString("; ") { "$it -> \"sprite:$it\"" }
                val withFun = text.substring(0, cls.range.last + 1) +
                    "\n    /** A stúdió réteg-azonosítója egy fénycsoporthoz (gamegen). */\n    private fun studioSpriteNames(b: Any): String = when (b) { $cases; else -> \"sprites\" }\n" +
                    text.substring(cls.range.last + 1)
                withFun.replace(d.pattern, "for (b in spriteBatches) if ($SHOW(studioSpriteNames(b))) drawSprites(b)")
            }
        }
    }
    "before" -> if (!text.contains(d.pattern) || text.contains(d.ret)) (if (text.contains(d.ret)) text else null) else
        text.split("\n").joinToString("\n") { line -> if (!line.contains(d.pattern)) line else line.takeWhile { it == ' ' || it == '\t' } + d.ret + "\n" + line }
    "replace" -> if (!text.contains(d.pattern)) (if (text.contains(d.ret)) text else null) else text.replace(d.pattern, d.ret)
    "force" -> if (!text.contains(d.pattern)) null else text.replace(d.pattern, d.pattern + " hu.gamestudio.app.live.StudioHook.force(\"${d.id}\") ||")
    else -> null
}

private val ZIP_SKIP = Regex("(^|/)(\\.git|\\.gradle|build|\\.idea|captures)(/|$)|(^|/)local\\.properties$|\\.(keystore|jks)$")

private fun zipRepo(dir: File, root: String, target: File) {
    val files = dir.walkTopDown().filter { it.isFile }.map { it to it.relativeTo(dir).invariantSeparatorsPath }
        .filter { (_, rel) -> !ZIP_SKIP.containsMatchIn(rel) }.sortedBy { it.second }.toList()
    ZipOutputStream(target.outputStream().buffered()).use { z ->
        for ((f, rel) in files) {
            z.putNextEntry(ZipEntry("$root/$rel").apply { time = 0L })
            f.inputStream().use { it.copyTo(z) }
            z.closeEntry()
        }
    }
}

private val NARROW_INT = Regex(":\\s*(Long|Short|Byte|UByte|UShort|UInt|ULong|Char)\\b")
private val NARROW_CALLS = setOf("shortArrayOf", "byteArrayOf", "longArrayOf", "ubyteArrayOf", "ushortArrayOf", "uintArrayOf", "ulongArrayOf", "charArrayOf", "toChar", "Char")

/** Az Android/Kotlin ismert függvényei, amelyek Long-ot várnak (egész literál ott Long-gá válik, a GT.i() nem). */
private val LONG_CALLS = setOf("delay", "postDelayed", "sendEmptyMessageDelayed", "withTimeout", "withTimeoutOrNull", "createOneShot", "setDuration", "setStartDelay", "sleep", "vibrate", "nanos", "millis")

/**
 * A játék saját függvényeinek és változóinak szűkebb egész típusai (Long/Short/Byte): ezekbe egész literál a Kotlinban
 * automatikusan beleillik, a GT.i() Int-je viszont nem, ezért ott a szám a forrásban marad.
 */
private class NarrowTypes(sources: List<String>) {
    /** függvény/osztály neve → a Long/Short/Byte paraméterek sorszáma (1-től); vararg esetén onnantól mind (-k). */
    val params = HashMap<String, MutableSet<Int>>()
    val vars = HashSet<String>()

    init {
        val decl = Regex("(?:fun\\s+(?:<[^>]*>\\s*)?(?:[\\w.]+\\.)?|class\\s+)(\\w+)\\s*(?:<[^>]*>)?\\s*(?:private\\s+|internal\\s+)?(?:constructor\\s*)?\\(")
        for (src in sources) {
            val clean = CodeText.clean(src)
            for (m in decl.findAll(clean)) {
                val open = m.range.last
                var depth = 0; var j = open; val parts = ArrayList<String>(); var segStart = open + 1
                while (j < clean.length) {
                    val c = clean[j]
                    if (c == '(' || c == '<' || c == '[' || c == '{') depth++
                    else if (c == ')' || c == ']' || c == '}' || (c == '>' && clean[j - 1] != '-')) { depth--; if (depth == 0) { parts += clean.substring(segStart, j); break } }
                    else if (c == ',' && depth == 1) { parts += clean.substring(segStart, j); segStart = j + 1 }
                    j++
                }
                parts.forEachIndexed { k, p ->
                    val t = Regex(":\\s*(Long|Short|Byte)\\b").find(p) ?: return@forEachIndexed
                    val set = params.getOrPut(m.groupValues[1]) { HashSet() }
                    if (p.contains("vararg")) set += -(k + 1) else set += k + 1
                    if (t.value.isEmpty()) return@forEachIndexed
                }
            }
            for (m in Regex("\\bva[lr]\\s+(\\w+)\\s*(?::\\s*(?:Long|Short|Byte)\\b|=\\s*-?[\\d_]+[lL]\\b|=\\s*(?:System\\.(?:nanoTime|currentTimeMillis)|SystemClock\\.\\w+)\\(\\))").findAll(clean)) vars += m.groupValues[1]
        }
    }

    fun longArg(fn: String, arg: Int): Boolean {
        if (fn in LONG_CALLS) return true
        val set = params[fn] ?: return false
        return arg in set || set.any { it < 0 && arg >= -it }
    }
}

/** Átírható-e a szám élő értékké (különben marad a forrásban). */
private fun instrumentable(src: String, l: Literal, narrow: NarrowTypes): Boolean {
    if (l.kind == LitKind.BOOL) return false
    if (l.glsl) return true
    val lineStart = src.lastIndexOf('\n', l.start - 1) + 1
    val lineHead = src.substring(lineStart, l.start)
    // Android API-szint vizsgálata: nem megjelenés, és a lint csak literállal ismeri fel
    if (lineHead.contains("SDK_INT")) return false
    // egész szám ott, ahol a Kotlin Long/Short/Byte típust vár: a GT.i() Int-et adna
    val intLike = l.kind == LitKind.INT || l.kind == LitKind.HEX
    if (intLike) {
        if (NARROW_INT.containsMatchIn(lineHead)) return false
        val ctx = callContext(src, l.start, 3)
        if (ctx.any { it.fn in NARROW_CALLS }) return false
        if (ctx.firstOrNull()?.let { narrow.longArg(it.fn, it.arg) } == true) return false
        val assigned = Regex("(?:^|[;{(]\\s*)(?:\\w+\\.)*(\\w+)\\s*[-+*/]?=\\s*[^=]*$").find(lineHead)?.groupValues?.get(1)
        if (assigned != null && assigned in narrow.vars) return false
    }
    // annotáció argumentuma
    if (Regex("@\\w+\\([^)]*$").containsMatchIn(lineHead)) return false
    return true
}

private class Edit(val start: Int, val end: Int, val text: String, val litId: String?)

private class Instrumented(val text: String, private val litAt: List<Pair<Int, String>>) {
    /** A szöveg soraihoz tartozó literálok (1-től számolt sor). */
    fun lineIds(finalText: String): Map<Int, List<String>> {
        // a kampó/import utólagos beszúrása eltolhatja a sorokat: a literálokat a hívásuk szövegéről keressük meg a végső szövegben
        val out = LinkedHashMap<Int, MutableList<String>>()
        var from = 0
        for ((_, id) in litAt) {
            val marker = "/*$id*/"
            val at = finalText.indexOf(marker, from).let { if (it < 0) finalText.indexOf(marker) else it }
            if (at < 0) continue
            from = at
            var line = 1
            for (k in 0 until at) if (finalText[k] == '\n') line++
            out.getOrPut(line) { ArrayList() }.add(id)
        }
        return out
    }
}

/** A számok cseréje, a `const` törlése, az objektum-/fájlszintű `val`-ok getterré alakítása. */
private fun instrument(path: String, src: String, chosen: List<Pair<Literal, Int>>): Instrumented {
    if (chosen.isEmpty()) return Instrumented(src.replace(Regex("\\bconst\\s+val\\b"), "val"), emptyList())
    val edits = ArrayList<Edit>()
    for ((l, i) in chosen) {
        // a sorszám mellé a literál azonosítója megjegyzésben: a CI hibakeresője és a sor-térkép ebből tudja, melyik szám az
        val tag = "/*${l.id}*/"
        val call = if (l.glsl) "\${GT.g($i$tag, \"${l.raw}\")}" else when (l.kind) {
            LitKind.FLOAT -> "GT.f($i$tag, ${l.raw})"
            LitKind.DOUBLE -> "GT.d($i$tag, ${l.raw})"
            LitKind.LONG -> "GT.l($i$tag, ${l.raw})"
            LitKind.HEX -> if (l.raw.endsWith("L") || l.raw.endsWith("l") || kotlin.math.abs(l.value) > Int.MAX_VALUE) "GT.l($i$tag, ${l.raw})" else "GT.i($i$tag, ${l.raw})"
            else -> "GT.i($i$tag, ${l.raw})"
        }
        edits += Edit(l.start, l.end, call, l.id)
    }
    // const → val (egy átírt érték már nem fordítási idejű állandó, és ami rá hivatkozik, az sem)
    for (m in Regex("\\bconst\\s+val\\b").findAll(CodeText.clean(src))) edits += Edit(m.range.first, m.range.last + 1, "val", null)
    // objektum- és fájlszintű értékek: getter, hogy a stúdió változtatása olvasáskor látszódjon (egyébként egyszer, a betöltéskor számolódnának)
    val clean = CodeText.clean(src)
    val scopes = CodeText.scopes(clean)
    val starts = chosen.map { it.first.start }.sorted()
    for (d in CodeText.topLevelVals(clean, scopes)) {
        val from = if (d.eq >= 0) d.eq else d.lazyAt
        val hit = starts.any { it in from until d.initEnd }
        if (!hit) continue
        if (d.eq >= 0) edits += Edit(d.eq, d.eq + 1, "get() =", null)
        else {
            val m = Regex("^by\\s+lazy\\s*\\{").find(src.substring(d.lazyAt))!!
            edits += Edit(d.lazyAt, d.lazyAt + m.value.length, "get() = run {", null)
        }
        val mods = src.substring(d.modifiers.first, d.modifiers.last + 1)
        val at = mods.indexOf("@JvmField")
        if (at >= 0) edits += Edit(d.modifiers.first + at, d.modifiers.first + at + "@JvmField".length, "", null)
    }
    edits.sortBy { it.start }
    // átfedés nem lehet (a const és a getter a literálokon kívül esik); biztonság kedvéért a későbbi átfedőt eldobjuk
    val sb = StringBuilder()
    var pos = 0
    val litAt = ArrayList<Pair<Int, String>>()
    for (e in edits) {
        if (e.start < pos) continue
        sb.append(src, pos, e.start)
        if (e.litId != null) litAt += sb.length to e.litId
        sb.append(e.text)
        pos = e.end
    }
    sb.append(src, pos, src.length)
    var text = sb.toString()
    text = text.replaceFirst(Regex("(?m)^(package [\\w.]+[ \\t]*\\n)"), "$1import hu.gamestudio.app.live.GT\n")
    return Instrumented(text, litAt)
}

/** A GameEngine.frame()-ben a kamera számolása után a stúdió kampója (szabad kamera a stúdió nézetében). */
private fun hookFrame(text: String): String? {
    val f = text.indexOf("fun frame(")
    if (f < 0) return null
    val m = Regex("(?m)^([ \\t]*)updateCamera\\([^)]*\\)[ \\t]*$").find(text, f) ?: return null
    val indent = m.groups[1]!!.value
    return text.substring(0, m.range.last + 1) + "\n${indent}hu.gamestudio.app.live.StudioHook.afterFrame(this)" + text.substring(m.range.last + 1)
}

/** A `live` csomag generált része: a számok darabszáma és a játékhoz illesztő kód (vagy csonk). */
private fun writeLive(javaOut: File, count: Int, game: GameInfo?) {
    val dir = File(javaOut, "hu/gamestudio/app/live").apply { mkdirs() }
    File(dir, "GtCount.kt").writeText("package hu.gamestudio.app.live\n\n/** A beépített játék élő számainak darabszáma (gamegen). */\nconst val GT_COUNT: Int = $count\n")
    val template = if (game == null) "/glue/Stub.kt.txt" else "/glue/EmbeddedGame.kt.txt"
    val glue = object {}.javaClass.getResource(template)!!.readText()
        .replace("@@REPO@@", game?.repo ?: "").replace("@@VERSION@@", game?.version ?: "").replace("@@SHA@@", game?.sha ?: "")
        .replace("@@HOOKED@@", (game?.hooked ?: false).toString()).replace("@@ZIPSIZE@@", (game?.zipSize ?: 0L).toString())
        .replace("@@LAYERS@@", (game?.layers ?: emptyList()).joinToString(",\n        ") { l ->
            "GameLayer(\"${l.id}\", \"${l.label}\", listOf(${l.elements.joinToString(", ") { "\"$it\"" }}))"
        })
    File(dir, "EmbeddedGame.kt").writeText(glue)
}
