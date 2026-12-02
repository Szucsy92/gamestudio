package hu.gamestudio.app

import hu.gamestudio.app.studio.unifiedDiff
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A stúdió patch-e: git-szerű egységes diff (a repóban `git apply`-jal alkalmazható; a sandboxban git-tel ellenőrizve). */
class DiffTest {
    @Test fun singleChangedLine() {
        val old = (1..10).joinToString("\n", postfix = "\n") { "line $it" }
        val new = old.replace("line 5\n", "line five\n")
        val d = unifiedDiff("x/A.kt", old, new)
        assertEquals(
            "diff --git a/x/A.kt b/x/A.kt\n--- a/x/A.kt\n+++ b/x/A.kt\n@@ -2,7 +2,7 @@\n line 2\n line 3\n line 4\n-line 5\n+line five\n line 6\n line 7\n line 8\n",
            d,
        )
    }

    @Test fun farApartChangesMakeTwoHunks() {
        val old = (1..40).joinToString("\n", postfix = "\n") { "l$it" }
        val new = old.replace("l3\n", "L3\n").replace("l35\n", "L35\n")
        val d = unifiedDiff("A.kt", old, new)
        assertEquals(2, Regex("(?m)^@@").findAll(d).count())
        assertTrue(d.contains("@@ -1,6 +1,6 @@"))
        assertTrue(d.contains("@@ -32,7 +32,7 @@"))
    }

    @Test fun insertedLinesAndMissingNewline() {
        val old = "a\nb\nc"
        val new = "a\nb\nx\ny\nc"
        val d = unifiedDiff("A.kt", old, new)
        assertTrue(d, d.contains("+x\n+y\n c\n\\ No newline at end of file\n"))
        assertEquals("", unifiedDiff("A.kt", old, old))
    }
}
