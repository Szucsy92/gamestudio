package hu.gamestudio.app

import hu.gamestudio.app.studio.buildModel
import hu.gamestudio.app.studio.findShaders
import hu.gamestudio.app.studio.shaderLiterals
import hu.gamestudio.app.studio.uniformDefault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShaderPreviewTest {
    // A beágyazott részletben kell GLSL-jel (vec2): a számkereső csak az ilyen szövegeket tekinti shadernek, mint a valódi repóban.
    // A ''' jelek a nyers szöveg határolói, a @@ a Kotlin-sablon jele (hogy a teszt forrása ne zavarja össze magát).
    private val repo = """
package x.gl
object Shaders {
    private const val WOBBLE = '''
float wob(float t) { vec2 q = vec2(t, 0.0); return sin(q.x * 2.5) * 0.4; }
'''
    val SKY_VS = '''#version 300 es
out vec2 vP;
void main() { vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2)); vP = p * 2.0 - 1.0; gl_Position = vec4(vP, 1.0, 1.0); }
'''
    val SKY_FS = '''#version 300 es
precision highp float;
in vec2 vP;
uniform float uTime;
out vec4 o;
@@WOBBLE
void main() { o = vec4(vec3(0.75 + wob(uTime)), 1.0); }
'''
    const val BLUR_FS = '''#version 300 es
precision highp float;
in vec2 vUv;
uniform sampler2D tDiffuse;
out vec4 o;
void main() { o = texture(tDiffuse, vUv) * 0.5; }
'''
    fun postFs(rings: Int, gap: Double): String {
        fun f(v: Double) = String.format(java.util.Locale.US, "%.3f", v)
        return '''#version 300 es
precision highp float;
#define RINGS @@rings
#define GAP @@{f(gap)}
out vec4 o;
void main() { o = vec4(0.25); }
'''
    }
}
""".replace("'''", "\"\"\"").replace("@@", "$")

    private val model = buildModel(mapOf("app/src/main/java/x/gl/Shaders.kt" to repo))

    @Test fun findsProgramsAndPairsThemByName() {
        val progs = findShaders(model, emptyMap())
        assertEquals(listOf("SKY_FS", "BLUR_FS", "postFs"), progs.map { it.id })
        val sky = progs.first { it.id == "SKY_FS" }
        assertEquals("SKY_VS", sky.vsName)
        // a beleszőtt részlet (WOBBLE) a helyén van, a sablonjel nem maradt benne
        assertTrue(sky.fs.contains("sin(q.x * 2.5)"))
        assertFalse(sky.fs.contains("$"))
        assertTrue(sky.names.contains("WOBBLE"))
        // pár nélküli töredék-shader az általános teljes képernyős csúcs-shadert kapja
        val blur = progs.first { it.id == "BLUR_FS" }
        assertNull(blur.vsName)
        assertTrue(blur.vs.contains("gl_VertexID"))
    }

    @Test fun functionTemplatesGetPreviewDefaults() {
        val post = findShaders(model, emptyMap()).first { it.id == "postFs" }
        assertTrue(post.fs.contains("#define RINGS 3"))
        assertTrue(post.fs.contains("#define GAP 1.000"))
    }

    @Test fun editedNumbersLandInTheCompiledSource() {
        val sky = findShaders(model, emptyMap()).first { it.id == "SKY_FS" }
        val lits = shaderLiterals(model, sky)
        // a shader saját száma és a beleszőtt részlet száma is szerkeszthető hozzá
        assertTrue(lits.any { it.raw == "0.75" })
        val wob = lits.first { it.raw == "2.5" }
        val own = lits.first { it.raw == "0.75" }
        val edited = findShaders(model, mapOf(own.id to 0.9, wob.id to 4.0)).first { it.id == "SKY_FS" }
        assertTrue(edited.fs.contains("0.9 + wob"))
        assertTrue(edited.fs.contains("sin(q.x * 4.0)"))
        assertFalse(edited.fs.contains("0.75"))
    }

    @Test fun uniformDefaultsFollowNames() {
        assertEquals(6f, uniformDefault("uFogNear")!![0], 0f)
        assertNotNull(uniformDefault("uHorizon"))
        assertNull(uniformDefault("uSomethingNew"))
    }
}
