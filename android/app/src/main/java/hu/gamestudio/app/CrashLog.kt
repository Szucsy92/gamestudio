package hu.gamestudio.app

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Összeomlás-napló: a kezeletlen kivétel (és a elkapott, de súlyos hiba) a fájlba kerül, és a következő indításkor
 * látszik az appban – így kiderül, mi zárta be. A `live` az éppen futó munkamenet utolsó elkapott hibája.
 */
object CrashLog {
    private var dir: File? = null
    val live = MutableStateFlow<String?>(null)

    private fun file(): File? = dir?.let { File(it, "crash.txt") }

    fun install(ctx: Context) {
        dir = ctx.filesDir
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            record(t.name, e)
            previous?.uncaughtException(t, e)
        }
    }

    fun record(where: String, e: Throwable) {
        runCatching {
            val sw = StringWriter()
            e.printStackTrace(PrintWriter(sw))
            file()?.writeText("$where @ ${java.util.Date()}\n$sw")
        }
        live.value = "$where: ${e.javaClass.simpleName}: ${e.message}"
    }

    fun last(): String? = runCatching { file()?.takeIf { it.exists() }?.readText() }.getOrNull()

    fun clear() { runCatching { file()?.delete() } }
}
