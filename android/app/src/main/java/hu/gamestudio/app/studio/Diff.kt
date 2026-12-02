package hu.gamestudio.app.studio

import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Git-szerű egységes diff (unified diff) a betöltött alap-repóhoz képest: `a/` és `b/` útvonalak a repó gyökeréhez képest,
 * így a repó mappájában `git apply` vagy `patch -p1` alkalmazza. Soronkénti Myers-diff, 3 sor környezettel.
 */
private enum class Op { EQ, DEL, INS }

/** A két sorlista legrövidebb szerkesztési sorozata (Myers, O((N+M)·D)). */
private fun diffOps(a: List<String>, b: List<String>): List<Op> {
    // a közös eleje és vége külön: a számcserék kevés sort érintenek, így a középső rész kicsi
    var pre = 0
    while (pre < a.size && pre < b.size && a[pre] == b[pre]) pre++
    var suf = 0
    while (suf < a.size - pre && suf < b.size - pre && a[a.size - 1 - suf] == b[b.size - 1 - suf]) suf++
    val x = a.subList(pre, a.size - suf)
    val y = b.subList(pre, b.size - suf)
    val n = x.size; val m = y.size
    val max = n + m
    val mid = ArrayList<Op>()
    if (n == 0) repeat(m) { mid += Op.INS }
    else if (m == 0) repeat(n) { mid += Op.DEL }
    else {
        val off = max + 1
        var v = IntArray(2 * max + 3)
        val trace = ArrayList<IntArray>()
        var found = false
        var d = 0
        while (d <= max && !found) {
            trace += v.copyOf()
            var k = -d
            while (k <= d) {
                var xi = if (k == -d || (k != d && v[off + k - 1] < v[off + k + 1])) v[off + k + 1] else v[off + k - 1] + 1
                var yi = xi - k
                while (xi < n && yi < m && x[xi] == y[yi]) { xi++; yi++ }
                v[off + k] = xi
                if (xi >= n && yi >= m) { found = true; break }
                k += 2
            }
            if (!found) d++
        }
        // visszafejtés
        var xi = n; var yi = m
        val rev = ArrayList<Op>()
        for (dd in d downTo 1) {
            val pv = trace[dd]
            val k = xi - yi
            val prevK = if (k == -dd || (k != dd && pv[off + k - 1] < pv[off + k + 1])) k + 1 else k - 1
            val px = pv[off + prevK]; val py = px - prevK
            while (xi > px && yi > py) { rev += Op.EQ; xi--; yi-- }
            if (xi == px) { rev += Op.INS; yi-- } else { rev += Op.DEL; xi-- }
        }
        while (xi > 0 && yi > 0) { rev += Op.EQ; xi--; yi-- }
        mid.addAll(rev.asReversed())
    }
    val out = ArrayList<Op>(pre + mid.size + suf)
    repeat(pre) { out += Op.EQ }
    out.addAll(mid)
    repeat(suf) { out += Op.EQ }
    return out
}

/** Egy fájl egységes diffje (üres, ha nincs különbség). */
fun unifiedDiff(path: String, old: String, new: String, context: Int = 3): String {
    if (old == new) return ""
    fun lines(t: String): List<String> = if (t.isEmpty()) emptyList() else (if (t.endsWith("\n")) t.dropLast(1) else t).split("\n")
    val a = lines(old); val b = lines(new)
    val aNoEol = old.isNotEmpty() && !old.endsWith("\n")
    val bNoEol = new.isNotEmpty() && !new.endsWith("\n")
    val marker = "\\ No newline at end of file\n"
    val ops = diffOps(a, b)
    // a változások helyei, környezettel hunkokba fogva
    val sb = StringBuilder()
    sb.append("diff --git a/").append(path).append(" b/").append(path).append('\n')
    sb.append("--- a/").append(path).append('\n').append("+++ b/").append(path).append('\n')
    var i = 0
    while (i < ops.size) {
        if (ops[i] == Op.EQ) { i++; continue }
        var start = (i - context).coerceAtLeast(0)
        var end = i
        // a hunk vége: az utolsó változás után `context` sor, ha közben nincs 2·context-nél hosszabb egyezés
        var j = i
        var lastChange = i
        while (j < ops.size) {
            if (ops[j] != Op.EQ) lastChange = j
            else if (j - lastChange > 2 * context) break
            j++
        }
        end = (lastChange + context + 1).coerceAtMost(ops.size)
        // a hunk kezdő sorszámai
        var ai = 0; var bi = 0
        for (k in 0 until start) { if (ops[k] != Op.INS) ai++; if (ops[k] != Op.DEL) bi++ }
        var aCount = 0; var bCount = 0
        val body = StringBuilder()
        var ak = ai; var bk = bi
        for (k in start until end) {
            when (ops[k]) {
                Op.EQ -> {
                    // ha csak az egyik oldalon hiányzik a záró újsor, a sor törlés + beszúrás
                    if (ak == a.size - 1 && bk == b.size - 1 && aNoEol != bNoEol) {
                        body.append('-').append(a[ak]).append('\n'); if (aNoEol) body.append(marker)
                        body.append('+').append(b[bk]).append('\n'); if (bNoEol) body.append(marker)
                    } else {
                        body.append(' ').append(a[ak]).append('\n'); if (ak == a.size - 1 && aNoEol) body.append(marker)
                    }
                    ak++; bk++; aCount++; bCount++
                }
                Op.DEL -> { body.append('-').append(a[ak]).append('\n'); if (ak == a.size - 1 && aNoEol) body.append(marker); ak++; aCount++ }
                Op.INS -> { body.append('+').append(b[bk]).append('\n'); if (bk == b.size - 1 && bNoEol) body.append(marker); bk++; bCount++ }
            }
        }
        sb.append("@@ -").append(if (aCount == 0) ai else ai + 1).append(',').append(aCount)
            .append(" +").append(if (bCount == 0) bi else bi + 1).append(',').append(bCount).append(" @@\n")
        sb.append(body)
        i = end
        start = end
    }
    return sb.toString()
}

/** A repó eredeti (ZIP-beli) szövegei a megadott útvonalakhoz (gyökérmappa nélkül). */
private fun originalTexts(open: () -> InputStream, root: String, paths: Set<String>): Map<String, String> {
    val out = HashMap<String, String>()
    val prefix = if (root.isNotEmpty()) "$root/" else ""
    ZipInputStream(open()).use { z ->
        while (true) {
            val e = z.nextEntry ?: break
            if (e.isDirectory || !e.name.startsWith(prefix)) continue
            val p = e.name.removePrefix(prefix)
            if (p in paths) out[p] = String(z.readBytes(), Charsets.UTF_8)
        }
    }
    return out
}

/** A módosított fájlok: útvonal → (eredeti szöveg a ZIP-ből, módosított szöveg). */
fun changedFiles(open: () -> InputStream, repo: RepoData, model: Model, edits: Map<String, Double>): Map<String, Pair<String, String>> {
    val patched = LinkedHashMap<String, String>()
    for (f in model.files.values) {
        val text = patchSource(f.src, f.byStart.values.toList(), edits)
        if (text != f.src || f.path in repo.upgraded) patched[f.path] = text
    }
    if (patched.isEmpty()) return emptyMap()
    val orig = originalTexts(open, repo.root, patched.keys)
    val out = LinkedHashMap<String, Pair<String, String>>()
    for ((p, t) in patched) {
        val o = orig[p] ?: continue
        if (o != t) out[p] = o to t
    }
    return out
}

/** Az összes módosítás egy patch-ben (a fájlok útvonal szerint rendezve). */
fun repoPatch(open: () -> InputStream, repo: RepoData, model: Model, edits: Map<String, Double>): String =
    changedFiles(open, repo, model, edits).toSortedMap().entries.joinToString("") { (p, ot) -> unifiedDiff(p, ot.first, ot.second) }

/** A visszaállító patch: a módosított állapotból vissza az alapra. */
fun revertPatch(open: () -> InputStream, repo: RepoData, model: Model, edits: Map<String, Double>): String =
    changedFiles(open, repo, model, edits).toSortedMap().entries.joinToString("") { (p, ot) -> unifiedDiff(p, ot.second, ot.first) }
