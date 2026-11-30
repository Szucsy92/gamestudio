package hu.gamestudio.app

import hu.gamestudio.app.studio.Anim
import hu.gamestudio.app.studio.GameElement
import hu.gamestudio.app.studio.MESH_SPHERE
import hu.gamestudio.app.studio.MODE_LIT
import hu.gamestudio.app.studio.Model
import hu.gamestudio.app.studio.Orbit
import hu.gamestudio.app.studio.SceneItem
import hu.gamestudio.app.studio.SceneValues
import hu.gamestudio.app.studio.buildGameCatalog
import hu.gamestudio.app.studio.buildModel
import hu.gamestudio.app.studio.buildScene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A játékelem-katalógus és a 3D jelenetek ellenőrzése egy kis, a valódi repó szerkezetét követő mintán. */
class GameCatalogTest {
    private val visuals = """
        package x.gl
        object Visuals {
            object OrbSphere {
                const val ON = true
                const val SIZE = .462
                const val ALPHA = .5f
                const val EMISSIVE = 1.6f
                const val HEIGHT = 1.15
            }
            object GateRing {
                const val ON = true
                const val RADIUS = 4.5
                const val GAP = 0.05
                const val TORUS_R = 2.4
                const val TORUS_TUBE = .056
                const val GLOW_COUNT = 22
                const val GLOW_SIZE = 3.2
                const val GLOW_ALPHA = .5
            }
        }
    """.trimIndent()

    private val simulation = """
        package x.sim
        object Simulation {
            const val FOLLOW_START = 3.0
            const val GATE_HALF = 4.5
            const val HOLE_RADIUS = 1.6
            const val HOLE_HEIGHT = 1.4
            const val BASE_SPEED = 9.0
        }
    """.trimIndent()

    private val palette = """
        package x.gl
        object Palette {
            val fog = lin(0x081030); val freezer = lin(0x2b6cff)
        }
    """.trimIndent()

    private val renderer = """
        package x.gl
        class GameRenderer {
            private fun prim(mesh: Int, sx: Double, sy: Double) {
            }
            private fun draw() {
                prim(1, 2.5, 3.5)
            }
        }
    """.trimIndent()

    private val texts = mapOf(
        "app/src/main/java/x/gl/Visuals.kt" to visuals,
        "app/src/main/java/x/sim/Simulation.kt" to simulation,
        "app/src/main/java/x/gl/Palette.kt" to palette,
        "app/src/main/java/x/gl/GameRenderer.kt" to renderer,
    )
    private val model: Model = buildModel(texts)
    private val catalog: List<GameElement> = buildGameCatalog(model)

    private fun element(id: String) = catalog.firstOrNull { it.id == id }

    private fun elementOfDecl(section: String, decl: String): String? {
        val lit = model.declIndex["$section|$decl"] ?: return null
        return catalog.firstOrNull { el -> el.groups.any { g -> g.rows.any { lit.id in it.ids } } }?.id
    }

    @Test fun everyNumberLandsUnderItsGameElement() {
        assertEquals("orbs", elementOfDecl("Visuals.OrbSphere", "SIZE"))
        assertEquals("gates", elementOfDecl("Visuals.GateRing", "RADIUS"))
        assertEquals("follow", elementOfDecl("Simulation", "FOLLOW_START"))
        assertEquals("gates", elementOfDecl("Simulation", "GATE_HALF"))
        assertEquals("holes", elementOfDecl("Simulation", "HOLE_RADIUS"))
        assertEquals("runner", elementOfDecl("Simulation", "BASE_SPEED"))
        assertEquals("sky", elementOfDecl("Palette", "fog"))
        assertEquals("orbs", elementOfDecl("Palette", "freezer"))
        val all = catalog.sumOf { it.rowCount }
        assertEquals("minden szám egy elem alatt van", model.lits.size, all)
    }

    @Test fun rowsAreNamedAfterTheCode() {
        val gates = element("gates")!!
        val labels = gates.groups.flatMap { g -> g.rows.map { it.label } }
        assertTrue("a kapu sugara név szerint megvan: $labels", labels.any { it.contains("adius", ignoreCase = true) || it.contains("sugár", ignoreCase = true) })
        // a függvényen belüli szám a hívott függvény paraméterének nevét kapja
        val render = element("render")!!
        val inline = render.groups.flatMap { it.rows }.map { it.label }
        assertTrue("prim(…, sx, …): $inline", inline.any { it == "méret x · prim" })
        assertTrue(inline.any { it == "méret y · prim" })
    }

    @Test fun scenesBuildFromTheCodeValuesAndFollowEdits() {
        for (kind in listOf("orb", "relic", "gate", "daygate", "hole", "lights", "atmos", "tree", "world")) {
            val spec = buildScene(kind, SceneValues(model, emptyMap()))
            for (i in spec.items) {
                assertTrue("$kind: véges értékek", i.pos.all { it.isFinite() } && i.scale.all { it.isFinite() } && i.alpha.isFinite())
            }
            if (kind != "tree" && kind != "world") assertTrue("$kind jelenet nem üres", spec.items.isNotEmpty())
        }
        // a kapu sugarának módosítása a jelenetben is látszik
        val radius = model.declIndex.getValue("Visuals.GateRing|RADIUS")
        val before = buildScene("gate", SceneValues(model, emptyMap())).items.first { it.ratio > 0f }
        val after = buildScene("gate", SceneValues(model, mapOf(radius.id to 9.0))).items.first { it.ratio > 0f }
        assertEquals(4.5, before.scale[0], 1e-9)
        assertEquals(9.0, after.scale[0], 1e-9)
        assertNotNull(buildScene("orb", SceneValues(null, emptyMap())))
    }

    private fun item(anim: Anim?) = SceneItem(
        MESH_SPHERE, doubleArrayOf(1.0, 2.0, 3.0), doubleArrayOf(0.0, 0.0, 0.0), doubleArrayOf(0.5, 0.5, 0.5),
        floatArrayOf(1f, 1f, 1f), 1f, MODE_LIT, anim = anim,
    )

    @Test fun motionFollowsTheGameFormulas() {
        // lebegés: y + sin(t · sebesség + fázis) · mérték
        val bob = item(Anim(bobSpeed = 2.0, bobAmp = 0.3)).at(Math.PI / 4)
        assertEquals(2.3, bob.pos[1], 1e-9)
        assertEquals(1.0, bob.pos[0], 1e-9)
        // pulzálás: a méret a mérték arányában változik
        val pulse = item(Anim(pulseSpeed = 1.0, pulseAmp = 0.2)).at(Math.PI / 2)
        assertEquals(0.6, pulse.scale[0], 1e-9)
        // keringés a függőleges körön
        val orbit = item(Anim(orbit = Orbit(0.0, 5.0, 0.0, 2.0, 0.0, 1.0))).at(Math.PI / 2)
        assertEquals(0.0, orbit.pos[0], 1e-9)
        assertEquals(7.0, orbit.pos[1], 1e-9)
        // animáció nélkül az elem áll
        val still = item(null)
        assertTrue(still.at(12.0) === still)
    }

    @Test fun scenesStandStillWhenTheCodeHasNoMotionValues() {
        for (kind in listOf("orb", "gate", "hole")) {
            val spec = buildScene(kind, SceneValues(model, emptyMap()))
            assertTrue("$kind: nincs mozgás-érték a kódban, a jelenet áll", !spec.animated)
        }
    }
}
