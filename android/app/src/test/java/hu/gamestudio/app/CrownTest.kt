package hu.gamestudio.app

import hu.gamestudio.app.studio.CROWN_SPECS
import hu.gamestudio.app.studio.Model
import hu.gamestudio.app.studio.buildCrown
import hu.gamestudio.app.studio.buildModel
import hu.gamestudio.app.studio.crownControls
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A lombozat: minden hangolható szám megtalálható a játék kódjában, átírt értékkel is, és mind a 4 faj koronája felépül. */
class CrownTest {
    private fun repo(meshes: String = File("../../src/kotlin/Meshes_Original.kt").readText()): Model = buildModel(
        mapOf(
            "app/src/main/java/x/gl/GameRenderer.kt" to File("../../src/kotlin/GameRenderer.kt").readText(),
            "app/src/main/java/x/gl/Meshes.kt" to meshes,
        ),
    )

    @Test fun everyCrownValueIsFoundAtItsStockValue() {
        val m = repo()
        val controls = crownControls(m, emptyMap()).associateBy { it.spec.key }
        val missing = CROWN_SPECS.filter { it.key !in controls }.map { it.key }
        assertTrue("hiányzó lombozat-értékek: $missing", missing.isEmpty())
        for (c in controls.values) assertEquals(c.spec.key, c.spec.stock, c.base, 1e-9)
        // a lapítás a crown() és az insideLobe() kódjában is szerepel: mindkettő együtt íródik
        assertEquals(2, controls.getValue("squashLow").ids.size)
        assertEquals(2, controls.getValue("bLobes").ids.size)
    }

    @Test fun changedGameValuesAreFoundByPosition() {
        val src = File("../../src/kotlin/Meshes_Original.kt").readText()
            .replace("val radius = 4.45 - tier * .70", "val radius = 5.25 - tier * .55")
            .replace("val leanAmt = doubleArrayOf(.018, .045, .012, .030)", "val leanAmt = doubleArrayOf(.02, .05, .01, .04)")
        val c = crownControls(repo(src), emptyMap()).associateBy { it.spec.key }
        assertEquals(5.25, c.getValue("pRad").base, 1e-9)
        assertEquals(.55, c.getValue("pRadStep").base, 1e-9)
        assertEquals(.04, c.getValue("lean3").base, 1e-9)
    }

    @Test fun allFourSpeciesBuildTheirOwnCrown() {
        val m = repo()
        val tris = (0 until 4).map { sp ->
            val r = buildCrown(m, emptyMap(), sp)
            assertNotNull(r?.mesh)
            assertEquals(CROWN_SPECS.size, r!!.stats.found)
            r.stats.nearTriangles
        }
        // a nyír (3) saját, 6 lebenyes koronát kap, nem az ősi fáét (8 lebeny)
        assertEquals(6, buildCrown(m, emptyMap(), 3)!!.stats.lobes)
        assertEquals(8, buildCrown(m, emptyMap(), 2)!!.stats.lobes)
        assertTrue(tris.toSet().size >= 3)
    }

    @Test fun editsReachTheCrown() {
        val m = repo()
        val c = crownControls(m, emptyMap()).associateBy { it.spec.key }
        val lobes = c.getValue("bLobes")
        val edits = lobes.ids.associateWith { 8.0 }
        assertEquals(9, buildCrown(m, edits, 3)!!.stats.lobes)
        val top = c.getValue("bTopY")
        val hi = buildCrown(m, mapOf(top.ids.first() to 24.0), 3)!!.mesh!!
        val lo = buildCrown(m, emptyMap(), 3)!!.mesh!!
        assertTrue(abs(hi.topY - lo.topY) > 3.0)
    }
}
