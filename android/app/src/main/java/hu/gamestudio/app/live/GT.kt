package hu.gamestudio.app.live

import java.math.BigDecimal
import kotlin.math.roundToLong

/**
 * A beépített játék élő számai. A gamegen a játék forrásában minden hangolható számot `GT.f(sorszám, eredeti)`-re cserél:
 * amíg a stúdió nem állít rajta, az eredeti érték jön vissza (így a játék pontosan úgy fut, mint önállóan), beállítva a stúdió
 * értéke. A GLSL-ben `GT.g(…)` szövegként adja vissza.
 *
 * Minden olvasás feljegyzi a képkocka sorszámát: ha egy szám az utolsó néhány képkockában olvasva volt, a változtatása azonnal
 * látszik ("élő"); ha nem (hálóépítés, shader-fordítás, világgenerálás), a stúdió újraindítja a játék-nézetet.
 */
object GT {
    private val on = BooleanArray(GT_COUNT)
    private val values = DoubleArray(GT_COUNT)
    private val reads = IntArray(GT_COUNT)
    @Volatile var frame: Int = 1
        private set

    val count: Int get() = GT_COUNT

    fun tick() { frame++ }

    @JvmStatic fun f(i: Int, d: Float): Float { reads[i] = frame; return if (on[i]) values[i].toFloat() else d }
    @JvmStatic fun d(i: Int, d: Double): Double { reads[i] = frame; return if (on[i]) values[i] else d }
    @JvmStatic fun i(i: Int, d: Int): Int { reads[i] = frame; return if (on[i]) values[i].roundToLong().toInt() else d }
    @JvmStatic fun l(i: Int, d: Long): Long { reads[i] = frame; return if (on[i]) values[i].roundToLong() else d }

    /** GLSL-szám szövegként, az eredeti alakjához igazítva (lebegőpontos marad lebegőpontosnak). */
    @JvmStatic fun g(i: Int, d: String): String {
        reads[i] = frame
        if (!on[i]) return d
        val v = values[i]
        val float = d.contains('.') || d.contains('e') || d.contains('E')
        if (!float) return v.roundToLong().toString()
        val s = BigDecimal(v).round(java.math.MathContext(9)).stripTrailingZeros().toPlainString()
        return if (s.contains('.') || s.contains('E')) s else "$s.0"
    }

    /** Volt-e olvasva az utolsó `frames` képkockában (azaz a változtatás azonnal látszik-e). */
    fun live(i: Int, frames: Int = 6): Boolean = i in 0 until GT_COUNT && reads[i] > 0 && frame - reads[i] <= frames

    /**
     * A stúdió szerkesztései (literál-azonosító → érték) a játékba. Igaz, ha valamelyik változás nem élő, azaz a játék-nézetet
     * újra kell építeni ahhoz, hogy látszódjon.
     */
    fun apply(edits: Map<String, Double>, index: Map<String, Int>): Boolean {
        var rebuild = false
        val want = HashMap<Int, Double>()
        for ((id, v) in edits) { val i = index[id] ?: continue; if (v.isFinite()) want[i] = v }
        for (i in 0 until GT_COUNT) {
            val w = want[i]
            val changed = if (w == null) on[i] else (!on[i] || values[i] != w)
            if (!changed) continue
            if (w == null) on[i] = false else { values[i] = w; on[i] = true }
            if (!live(i)) rebuild = true
        }
        return rebuild
    }

    fun clear() { java.util.Arrays.fill(on, false) }
}
