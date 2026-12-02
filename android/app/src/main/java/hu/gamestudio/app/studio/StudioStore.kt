package hu.gamestudio.app.studio

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * A stúdió állapota: a betöltött repó, a belőle épített modell, a szerkesztések és a fa-szerkesztő értékei.
 * A repó ZIP-je és a szerkesztések az app saját mappájában maradnak, újraindítás után folytatódik a munka.
 */
class StudioStore(private val app: Application, private val scope: CoroutineScope) {
    val busy = MutableStateFlow<String?>(null)
    val error = MutableStateFlow<String?>(null)
    val notice = MutableStateFlow<String?>(null)
    val repo = MutableStateFlow<RepoData?>(null)
    val model = MutableStateFlow<Model?>(null)
    /** A játékelemek katalógusa (elemenként csoportok): a modellből háttérszálon épül. */
    val catalog = MutableStateFlow<List<GameElement>?>(null)
    val edits = MutableStateFlow<Map<String, Double>>(emptyMap())

    /** A fa-szerkesztő értékei fajonként (a Meshes.kt TREE_* tömbjei), az aktív faj és az alak (0…15). */
    val species = MutableStateFlow(initialSpecies())
    val activeSpecies = MutableStateFlow(0)
    val shape = MutableStateFlow(0)
    val lodResults = MutableStateFlow<List<Pair<Int, LodResult>>>(emptyList())

    private val repoFile = File(app.filesDir, "repo.zip")
    private val stateFile = File(app.filesDir, "state.json")
    private val guardFile = File(app.filesDir, "restore.guard")
    /** A kiválasztott fa lombkoronájának háromszög-statisztikája (a 3D nézet számolja, a Fák panel mutatja). */
    val crownStats = MutableStateFlow<CrownStats?>(null)
    private var saveJob: Job? = null
    private var started = false

    /** Induláskor: az utoljára használt repó visszatöltése. */
    fun restore() {
        if (started) return
        started = true
        if (!repoFile.exists()) return
        // Ha az előző indításnál a repó betöltése után összeomlott az app, a mentett repót nem töltjük vissza magától (különben minden indításkor újra összeomlana).
        if (guardFile.exists()) {
            runCatching {
                guardFile.delete()
                repoFile.renameTo(File(app.filesDir, "repo.crashed.zip"))
                stateFile.renameTo(File(app.filesDir, "state.crashed.json"))
            }
            error.value = "Az előző indításkor összeomlott az app a repó betöltése után, ezért a mentett repó nem töltődött be magától. Nyisd meg újra a Repó fülön."
            return
        }
        runCatching { guardFile.writeText("1") }
        scope.launch(Dispatchers.Default) {
            busy.value = "Repó betöltése…"
            try {
                val meta = runCatching { JSONObject(stateFile.readText()) }.getOrNull()
                val name = meta?.optString("name").orEmpty().ifEmpty { "repo" }
                val data = repoFile.inputStream().buffered().use { parseRepoZip(it, name, repoFile.length()) }
                val m = buildModel(data.texts)
                val saved = HashMap<String, Double>()
                val same = meta != null && meta.optLong("size") == data.size
                val obj = if (same) meta?.optJSONObject("edits") else null
                if (obj != null) for (k in obj.keys()) if (m.lits.containsKey(k)) saved[k] = obj.getDouble(k)
                species.value = restoreSpecies(m, if (same) meta?.optJSONArray("species") else null)
                activeSpecies.value = if (same) (meta?.optInt("active") ?: 0).coerceIn(0, m.tree.count - 1) else 0
                shape.value = if (same) (meta?.optInt("shape") ?: 0).coerceIn(0, 15) else 0
                catalog.value = buildGameCatalog(m)
                repo.value = data; model.value = m; edits.value = saved
            } catch (e: Throwable) {
                error.value = "A mentett repó nem tölthető be: ${e.message}"
            } finally { busy.value = null }
        }
    }

    private fun restoreSpecies(m: Model, saved: JSONArray?): List<TreeParams> =
        List(4) { i ->
            val base = m.tree.species[i]
            val o = saved?.optJSONObject(i) ?: return@List base
            val map = HashMap<String, Double>()
            for (k in o.keys()) map[k] = o.optDouble(k, Double.NaN)
            clampParams(map, base)
        }

    /** Új repó megnyitása a rendszer fájlválasztójából kapott címről. */
    fun openRepo(uri: Uri) {
        scope.launch(Dispatchers.Default) {
            busy.value = "Repó beolvasása…"; error.value = null
            try {
                val name = displayName(uri) ?: "repo.zip"
                app.contentResolver.openInputStream(uri)!!.use { inp -> repoFile.outputStream().use { inp.copyTo(it) } }
                val data = repoFile.inputStream().buffered().use { parseRepoZip(it, name.removeSuffix(".zip"), repoFile.length()) }
                busy.value = "Számok keresése…"
                val m = buildModel(data.texts)
                species.value = m.tree.species; activeSpecies.value = 0; shape.value = 0; lodResults.value = emptyList()
                busy.value = "Elemek rendezése…"
                catalog.value = buildGameCatalog(m)
                runCatching { guardFile.writeText("1") }
                repo.value = data; model.value = m; edits.value = emptyMap()
                save()
                notice.value = "${m.lits.size} szám a ${m.files.size} Kotlin fájlban."
            } catch (e: Throwable) {
                error.value = "A repó nem nyitható meg: ${e.message}"
            } finally { busy.value = null }
        }
    }

    private fun displayName(uri: Uri): String? = runCatching {
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

    fun setValues(pairs: List<Pair<String, Double>>) {
        val m = model.value ?: return
        val next = HashMap(edits.value)
        for ((id, v) in pairs) {
            val base = m.lits[id]?.value
            if (base != null && kotlin.math.abs(base - v) <= 1e-12) next.remove(id) else next[id] = v
        }
        edits.value = next
        save()
    }

    fun revert(ids: Collection<String>) {
        val next = HashMap(edits.value)
        ids.forEach { next.remove(it) }
        edits.value = next
        save()
    }

    fun revertAll() { edits.value = emptyMap(); resetTrees(); save() }

    // ---- fa-szerkesztő

    fun setParam(sp: Int, key: PK, value: Double) {
        species.value = species.value.mapIndexed { i, p -> if (i == sp) p.with(key to value) else p }
        save()
    }

    fun setActiveSpecies(sp: Int) { activeSpecies.value = sp; save() }

    fun setShape(s: Int) { shape.value = ((s % 16) + 16) % 16; save() }

    /** A fa értékeinek visszaállítása a repó értékeire (egy fajé, vagy mindegyiké). */
    fun resetTrees(sp: Int? = null) {
        val m = model.value ?: return
        species.value = species.value.mapIndexed { i, p -> if (sp == null || sp == i) m.tree.species[i] else p }
        lodResults.value = emptyList()
        save()
    }

    /** Háromszög-csökkentés: a célhoz legközelebbi, a kinézetet legjobban őrző felbontás-beállítások keresése és alkalmazása. */
    fun optimizeTrees(target: Double, onlyActive: Boolean) {
        val m = model.value ?: return
        val current = species.value
        val list = if (onlyActive) listOf(activeSpecies.value) else (0 until m.tree.count).toList()
        scope.launch(Dispatchers.Default) {
            busy.value = "Háromszögek csökkentése…"
            try {
                val out = ArrayList<Pair<Int, LodResult>>()
                var next = current
                for (sp in list) {
                    val r = reduceTree(m.tree.species[sp], current[sp], sp, LodOptions(target, m.tree.available, m.tree.soilBottom))
                    next = next.mapIndexed { i, p -> if (i == sp) p.with(*r.knobs.map { (k, v) -> k to v }.toTypedArray()) else p }
                    out.add(sp to r)
                }
                species.value = next
                lodResults.value = out
                save()
            } catch (t: Throwable) {
                error.value = "A csökkentés nem sikerült: ${t.message}"
            } finally { busy.value = null }
        }
    }

    /** A kézi szerkesztések és a fa-szerkesztő értékei együtt: ez kerül a kiírt kódba és a Változásokba. */
    fun allEdits(): Map<String, Double> {
        val m = model.value ?: return edits.value
        val out = LinkedHashMap(edits.value)
        out.putAll(treeEdits(m.tree, species.value, m.lits))
        return out
    }

    /** A módosított repó mentése ZIP-ként a rendszer fájlmentőjével kapott címre. */
    fun export(uri: Uri) {
        val r = repo.value ?: return
        val m = model.value ?: return
        val e = allEdits()
        scope.launch(Dispatchers.Default) {
            busy.value = "ZIP írása…"
            try {
                app.contentResolver.openOutputStream(uri)!!.buffered().use { out -> writePatchedZip({ repoFile.inputStream().buffered() }, r, m, e, out) }
                notice.value = "ZIP elmentve (${e.size} módosított érték)."
            } catch (t: Throwable) {
                error.value = "A mentés nem sikerült: ${t.message}"
            } finally { busy.value = null }
        }
    }

    /** A betöltés utáni első másodpercek túlélve: a repó visszatöltése biztonságos. */
    fun markStable() { runCatching { guardFile.delete() } }

    fun clearMessages() { error.value = null; notice.value = null }

    private fun save() {
        saveJob?.cancel()
        val r = repo.value ?: return
        val snapshot = edits.value
        val sp = species.value
        val active = activeSpecies.value
        val sh = shape.value
        saveJob = scope.launch(Dispatchers.IO) {
            delay(300)
            val obj = JSONObject()
            for ((k, v) in snapshot) if (v.isFinite()) obj.put(k, v)
            val arr = JSONArray()
            for (p in sp) {
                val o = JSONObject()
                for (k in PK.entries) if (p[k].isFinite()) o.put(k.name, p[k])
                arr.put(o)
            }
            runCatching {
                stateFile.writeText(JSONObject().put("name", r.name).put("size", r.size).put("edits", obj).put("species", arr).put("active", active).put("shape", sh).toString())
            }
        }
    }
}
