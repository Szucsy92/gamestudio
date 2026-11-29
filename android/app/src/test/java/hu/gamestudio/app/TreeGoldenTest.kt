package hu.gamestudio.app

import hu.gamestudio.app.studio.BuildOptions
import hu.gamestudio.app.studio.LodOptions
import hu.gamestudio.app.studio.PK
import hu.gamestudio.app.studio.SPECIES
import hu.gamestudio.app.studio.TreeParams
import hu.gamestudio.app.studio.buildTree
import hu.gamestudio.app.studio.fileDefaults
import hu.gamestudio.app.studio.referencePreset
import hu.gamestudio.app.studio.reduceTree
import hu.gamestudio.app.studio.upgradeTreeKotlin
import kotlin.math.abs
import kotlin.math.max
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A fa-háló és a háromszög-optimalizáló portjának ellenőrzése a TS motor kimenetével (golden/tree.tsv, lod.tsv,
 * upgrade-*.txt; generálja: android/tools/gen-golden.ts).
 */
class TreeGoldenTest {
    private fun lines(name: String): List<List<String>> =
        TreeGoldenTest::class.java.getResourceAsStream("/golden/$name")!!.bufferedReader(Charsets.UTF_8).readLines().filter { it.isNotEmpty() }.map { it.split('\t') }

    private fun text(name: String): String = TreeGoldenTest::class.java.getResourceAsStream("/golden/$name")!!.bufferedReader(Charsets.UTF_8).readText()

    private fun near(a: Double, b: Double, rel: Double) = abs(a - b) <= rel * max(1.0, max(abs(a), abs(b)))

    private class Case(val label: String, val p: TreeParams, val sp: Int, val shape: Int, val o: BuildOptions)

    /** Ugyanaz a sorrend és címke, mint a gen-golden.ts-ben. */
    private fun cases(): List<Case> {
        val out = ArrayList<Case>()
        for (sp in 0..3) {
            for (shape in listOf(0, 5, 15)) {
                out.add(Case("default sp$sp shape$shape", fileDefaults(sp), sp, shape, BuildOptions()))
                out.add(Case("soil sp$sp shape$shape", fileDefaults(sp), sp, shape, BuildOptions(soilBottom = true)))
            }
            out.add(Case("reduced sp$sp", fileDefaults(sp).with(PK.radialMult to 2.0, PK.radialMin to 8.0, PK.flareRows to 6.0, PK.limbRings to 1.0), sp, 0, BuildOptions()))
            out.add(Case("forks sp$sp", fileDefaults(sp).with(PK.forkCount to 2.0, PK.bottomCap to 1.0), sp, 3, BuildOptions()))
            out.add(Case("preset sp$sp", referencePreset(sp), sp, 2, BuildOptions(soilBottom = true)))
        }
        out.add(Case("nolife sp0", fileDefaults(0), 0, 0, BuildOptions(lifelike = false)))
        out.add(Case("shadow sp1", fileDefaults(1), 1, 0, BuildOptions(shadow = true)))
        return out
    }

    @Test fun treeMeshMatchesTs() {
        val g = lines("tree.tsv")
        val cs = cases()
        val bad = ArrayList<String>()
        if (g.size != cs.size) bad.add("esetek száma: Kotlin ${cs.size}, TS ${g.size}")
        for ((i, row) in g.withIndex()) {
            val c = cs.getOrNull(i) ?: break
            if (c.label != row[0]) { bad.add("címke: Kotlin=${c.label} TS=${row[0]}"); continue }
            val m = buildTree(c.p, c.sp, c.shape, c.o)
            fun chkI(name: String, kt: Int, ts: String) { if (kt != ts.toInt()) bad.add("${c.label} $name: Kotlin=$kt TS=$ts") }
            fun chkD(name: String, kt: Double, ts: String, rel: Double) { if (!near(kt, ts.toDouble(), rel)) bad.add("${c.label} $name: Kotlin=$kt TS=$ts") }
            chkI("csúcsok", m.vertexCount, row[1])
            chkI("háromszögek", m.triangleCount, row[2])
            chkI("oldalak", m.ringSides, row[3])
            chkI("sorok", m.rows, row[4])
            chkD("topY", m.topY, row[5], 1e-9)
            chkD("Σpos", m.pos.sumOf { it.toDouble() }, row[6], 1e-4)
            chkD("Σ|nor|", m.nor.sumOf { abs(it.toDouble()) }, row[7], 1e-3)
            chkD("Σuv", m.uv.sumOf { it.toDouble() }, row[8], 1e-4)
            chkD("Σidx", m.idx.sumOf { it.toDouble() }, row[9], 1e-12)
        }
        assertTrue("fa-háló: ${bad.size} eltérés, az első néhány:\n" + bad.take(12).joinToString("\n"), bad.isEmpty())
    }

    @Test fun triangleReductionMatchesTs() {
        val g = lines("lod.tsv")
        val all = PK.entries.toSet()
        val bad = ArrayList<String>()
        for (row in g) {
            val sp = row[0].toInt()
            val o = fileDefaults(sp)
            val r = reduceTree(o, o, sp, LodOptions(0.5, all, soilBottom = true))
            val knobs = listOf(r.knobs.getValue(PK.radialMult), r.knobs.getValue(PK.radialMin), r.knobs.getValue(PK.flareRows), r.knobs.getValue(PK.limbRings)).map { it.toInt().toString() }
            val ts = row.subList(1, 5)
            if (knobs != ts) bad.add("${SPECIES[sp].label} beállítások: Kotlin=$knobs TS=$ts")
            if (!near(r.triangles, row[5].toDouble(), 1e-6)) bad.add("${SPECIES[sp].label} háromszög: Kotlin=${r.triangles} TS=${row[5]}")
            if (!near(r.baseline, row[6].toDouble(), 1e-6)) bad.add("${SPECIES[sp].label} eredeti: Kotlin=${r.baseline} TS=${row[6]}")
            if (abs(r.meanCm - row[7].toDouble()) > 0.01 || abs(r.worstCm - row[8].toDouble()) > 0.01 || abs(r.limbCm - row[9].toDouble()) > 0.01) {
                bad.add("${SPECIES[sp].label} eltérés (cm): Kotlin=${r.meanCm}/${r.worstCm}/${r.limbCm} TS=${row[7]}/${row[8]}/${row[9]}")
            }
            if (r.short != row[10].toBoolean()) bad.add("${SPECIES[sp].label} short: Kotlin=${r.short} TS=${row[10]}")
        }
        assertTrue("háromszög-optimalizáló: ${bad.size} eltérés:\n" + bad.take(12).joinToString("\n"), bad.isEmpty())
    }

    @Test fun treeKotlinUpgradeMatchesTs() {
        val input = text("upgrade-in.txt")
        val expected = text("upgrade-out.txt")
        val up = upgradeTreeKotlin(input)
        assertEquals(expected, up)
        assertNull("már frissített kódhoz nincs teendő", upgradeTreeKotlin(up!!))
        assertNull("ismeretlen kódhoz nincs teendő", upgradeTreeKotlin("class Nothing"))
    }

    @Test fun defaultsReproduceTheReferenceTree() {
        // a Meshes_Reference_Tree.kt tölgye: 1449 háromszög (a TS tesztek is ezt ellenőrzik)
        assertEquals(1449, buildTree(fileDefaults(0), 0, 0).triangleCount)
        for (s in SPECIES) {
            assertEquals(12.0, fileDefaults(s.id)[PK.radialMin], 0.0)
            assertEquals(12.0, fileDefaults(s.id)[PK.flareRows], 0.0)
        }
    }
}
