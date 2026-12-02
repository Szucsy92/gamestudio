package gamegen

/**
 * Kotlin-forrás vázának elemzése a kód átírásához: a szövegek, megjegyzések és karakterliterálok kitakarása (azonos hosszú
 * "tiszta" szöveg, csak a kóddal), a kapcsos zárójeles hatókörök fajtája (objektum / osztály / egyéb blokk), és az
 * objektum- vagy fájlszintű `val` deklarációk inicializálójának határa.
 */
internal object CodeText {
    /** A forrás másolata, amelyben minden szöveg, megjegyzés és karakterliterál szóközre van cserélve (azonos hosszal). */
    fun clean(src: String): String = Cleaner(src).run()

    private class Cleaner(val src: String) {
        val n = src.length
        val out = StringBuilder(src)

        // a szöveg/megjegyzés újsorai is szóközzé válnak: egy többsoros szöveg így egyetlen kifejezésnek látszik
        fun blank(a: Int, b: Int) { for (k in a until minOf(b, n)) out[k] = ' ' }

        /** Szöveg vége a nyitó idézőjel(ek) után kezdve; a sablonkifejezéseket is átugorja. */
        fun stringEnd(from: Int, raw: Boolean): Int {
            var j = from
            while (j < n) {
                val c = src[j]
                if (raw) {
                    if (src.startsWith("\"\"\"", j)) {
                        var k = j + 3
                        while (k < n && src[k] == '"') k++
                        return k
                    }
                } else {
                    if (c == '\\') { j += 2; continue }
                    if (c == '"') return j + 1
                    if (c == '\n') return j
                }
                if (c == '$' && j + 1 < n && src[j + 1] == '{') { j = templateEnd(j + 2); continue }
                j++
            }
            return n
        }

        fun templateEnd(from: Int): Int {
            var depth = 1
            var j = from
            while (j < n && depth > 0) {
                val c = src[j]
                when {
                    src.startsWith("\"\"\"", j) -> { j = stringEnd(j + 3, true); continue }
                    c == '"' -> { j = stringEnd(j + 1, false); continue }
                    c == '{' -> depth++
                    c == '}' -> depth--
                }
                j++
            }
            return j
        }

        fun commentEnd(from: Int): Int {
            var depth = 1
            var j = from
            while (j < n && depth > 0) {
                if (src.startsWith("/*", j)) { depth++; j += 2; continue }
                if (src.startsWith("*/", j)) { depth--; j += 2; continue }
                j++
            }
            return j
        }

        fun charEnd(from: Int): Int {
            var j = from
            if (j < n && src[j] == '\\') j += 2 else j++
            while (j < n && src[j] != '\'' && src[j] != '\n' && j - from < 8) j++
            return if (j < n && src[j] == '\'') j + 1 else from
        }

        fun run(): String {
            var i = 0
            while (i < n) {
                val c = src[i]
                when {
                    src.startsWith("//", i) -> { val e = src.indexOf('\n', i).let { if (it < 0) n else it }; blank(i, e); i = e }
                    src.startsWith("/*", i) -> { val e = commentEnd(i + 2); blank(i, e); i = e }
                    src.startsWith("\"\"\"", i) -> { val e = stringEnd(i + 3, true); blank(i, e); i = e }
                    c == '"' -> { val e = stringEnd(i + 1, false); blank(i, e); i = e }
                    c == '\'' -> { val e = charEnd(i + 1); if (e > i) { blank(i, e); i = e } else i++ }
                    else -> i++
                }
            }
            return out.toString()
        }
    }

    enum class Kind { OBJECT, CLASS, BLOCK }

    class Scope(val open: Int, var close: Int, val kind: Kind, val parent: Scope?)

    private val OBJECT_TAIL = Regex("(?:^|[\\s(=,])(?:companion\\s+|data\\s+)?object(?:\\s+[A-Za-z_]\\w*)?\\s*(?::[^{};=]*)?$")
    private val CLASS_TAIL = Regex("\\b(?:class|interface)\\b[^{};]*$")

    /** A kapcsos zárójeles hatókörök a tiszta szövegben, a nyitás sorrendjében. */
    fun scopes(clean: String): List<Scope> {
        val all = ArrayList<Scope>()
        val stack = ArrayList<Scope>()
        var lastBoundary = -1
        for (i in clean.indices) {
            val c = clean[i]
            if (c == '{') {
                val header = clean.substring(lastBoundary + 1, i).trimEnd()
                val kind = when {
                    OBJECT_TAIL.containsMatchIn(header) -> Kind.OBJECT
                    CLASS_TAIL.containsMatchIn(header) && !header.contains("fun ") -> Kind.CLASS
                    else -> Kind.BLOCK
                }
                val s = Scope(i, clean.length, kind, stack.lastOrNull())
                all += s; stack += s
                lastBoundary = i
            } else if (c == '}') {
                stack.removeLastOrNull()?.close = i
                lastBoundary = i
            } else if (c == ';') lastBoundary = i
        }
        return all
    }

    fun scopeAt(scopes: List<Scope>, pos: Int): Scope? = scopes.lastOrNull { it.open < pos && pos < it.close }

    /** Egy objektum- vagy fájlszintű `val`: hol az `=` (vagy a `by lazy {`), és meddig tart az inicializáló. */
    class ValDecl(val start: Int, val name: String, val eq: Int, val lazyAt: Int, val initEnd: Int, val modifiers: IntRange)

    private val VAL_RE = Regex("(?m)(?:^|;)([ \\t]*)((?:(?:private|internal|public|protected|override|const|@JvmField|@JvmStatic|@Volatile)\\s+)*)val\\s+([A-Za-z_]\\w*)")
    private val CONTINUE_RE = Regex("^\\s*(?:\\.|\\?\\.|\\?:|\\+|-(?!>)|\\*|/|&&|\\|\\||%|\\bto\\b|\\bshl\\b|\\bshr\\b|\\bor\\b|\\band\\b|\\bxor\\b|\\buntil\\b|\\.\\.)")

    fun topLevelVals(clean: String, scopes: List<Scope>): List<ValDecl> {
        val out = ArrayList<ValDecl>()
        for (m in VAL_RE.findAll(clean)) {
            val at = m.groups[3]!!.range.first
            val sc = scopeAt(scopes, at)
            if (sc != null && sc.kind != Kind.OBJECT) continue
            // konstruktor-paraméter (`class X(val a: Int = 1)`): nyitott zárójelen belül van
            var paren = 0
            for (k in (sc?.open ?: -1) + 1 until at) { val ch = clean[k]; if (ch == '(') paren++ else if (ch == ')') paren-- }
            if (paren > 0) continue
            // az `=` vagy a `by` a név után, ugyanabban a sorban (a típusban lehet `->`, `<…>`)
            var j = m.range.last + 1
            var eq = -1
            var lazyAt = -1
            var depth = 0
            while (j < clean.length && clean[j] != '\n') {
                val c = clean[j]
                if (c == '(' || c == '<' || c == '[') depth++
                else if ((c == ')' || c == ']' || (c == '>' && clean[j - 1] != '-')) && depth > 0) depth--
                else if (depth == 0 && c == '=' && clean.getOrNull(j + 1) != '=' && clean.getOrNull(j - 1) !in setOf('!', '<', '>', '=')) { eq = j; break }
                else if (depth == 0 && clean.startsWith("by", j) && clean.getOrNull(j - 1)?.isWhitespace() == true) {
                    val rest = clean.substring(j)
                    val lz = Regex("^by\\s+lazy\\s*\\{").find(rest)
                    if (lz != null) lazyAt = j
                    break
                }
                j++
            }
            if (eq < 0 && lazyAt < 0) continue
            val from = if (eq >= 0) eq + 1 else lazyAt
            out += ValDecl(m.range.first, m.groups[3]!!.value, eq, lazyAt, initEnd(clean, from), m.groups[2]!!.range)
        }
        return out
    }

    /** Az inicializáló vége: az első olyan sorvég, ahol a zárójelek kiegyenlítettek, és a következő sor nem folytatás. */
    fun initEnd(clean: String, from: Int): Int {
        var depth = 0
        var j = from
        val n = clean.length
        while (j < n) {
            val c = clean[j]
            when (c) {
                '(', '[', '{' -> depth++
                ')', ']', '}' -> { depth--; if (depth < 0) return j }
                ';' -> if (depth == 0) return j
                '\n' -> if (depth == 0) {
                    // üres sorokat átugorva a következő sor
                    var k = j + 1
                    while (k < n && clean[k] == '\n') k++
                    val lineEnd = clean.indexOf('\n', k).let { if (it < 0) n else it }
                    val next = clean.substring(k, lineEnd)
                    val prevLine = clean.substring(clean.lastIndexOf('\n', j - 1) + 1, j).trimEnd()
                    val dangling = prevLine.endsWith("=") || prevLine.endsWith("+") || prevLine.endsWith("-") || prevLine.endsWith("*") ||
                        prevLine.endsWith("/") || prevLine.endsWith("&&") || prevLine.endsWith("||") || prevLine.endsWith(",") || prevLine.endsWith("(") ||
                        prevLine.endsWith("?:") || prevLine.endsWith(".")
                    if (!dangling && !CONTINUE_RE.containsMatchIn(next)) return j
                }
            }
            j++
        }
        return n
    }
}
