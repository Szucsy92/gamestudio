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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import hu.gamestudio.app.live.EmbeddedGame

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
    /** A lombozat látszik-e a 3D nézetben (kikapcsolva a törzs és az ágak takarás nélkül láthatók). */
    val showCrown = MutableStateFlow(true)
    /** Az Elemek fülön megnyitott elem választott változata (pl. egy gömbtípus vagy ereklyefajta); null = mind. */
    val variant = MutableStateFlow<String?>(null)
    /** A betöltött repó a beépített játék pillanatképe-e (csak ekkor élő a játék-nézet hangolása). */
    val embedded = MutableStateFlow(false)
    private var saveJob: Job? = null
    private var started = false

    /** Induláskor: az utoljára használt repó visszatöltése. */
    fun restore() {
        if (started) return
        started = true
        if (!repoFile.exists()) { if (EmbeddedGame.available) openEmbedded(); return }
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
                // A játék repója van megnyitva, de nem a beépített pillanatkép (régebben kézzel megnyitott ZIP), vagy a stúdió
                // azóta a játék újabb verziójával épült: átváltás a beépített játékra, hogy a 3D nézet maga a játék legyen.
                // A módosítások átkerülnek, ahol a szám ugyanaz maradt.
                val wasEmbedded = meta?.optBoolean("embedded") == true
                val isGame = wasEmbedded || data.name.contains(EmbeddedGame.repo.substringAfter('/')) || m.files.keys.any { it.endsWith("/gl/GameRenderer.kt") }
                if (EmbeddedGame.available && isGame && (!wasEmbedded || repoFile.length() != EmbeddedGame.zipSize)) {
                    runCatching { guardFile.delete() }
                    openEmbedded(carry = saved, from = m)
                    return@launch
                }
                species.value = restoreSpecies(m, if (same) meta?.optJSONArray("species") else null)
                activeSpecies.value = if (same) (meta?.optInt("active") ?: 0).coerceIn(0, m.tree.count - 1) else 0
                shape.value = if (same) (meta?.optInt("shape") ?: 0).coerceIn(0, 15) else 0
                catalog.value = buildGameCatalog(m)
                repo.value = data; model.value = m; edits.value = saved
                embedded.value = meta?.optBoolean("embedded") == true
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
        openFrom(embedded = false, name = { displayName(uri) ?: "repo.zip" }) { app.contentResolver.openInputStream(uri) }
    }

    /**
     * A beépített játék repójának betöltése (a stúdió buildjébe a gamegen tette, assets/game/repo.zip). Csak ezzel az alappal
     * működik a játék-nézet élő hangolása: a csúszkák literál-azonosítói ennek a pillanatképnek a számaihoz tartoznak.
     */
    fun openEmbedded(carry: Map<String, Double> = emptyMap(), from: Model? = null) {
        if (!EmbeddedGame.available) return
        openFrom(embedded = true, name = { EmbeddedGame.repo.substringAfter('/') + ".zip" }, carry = carry, from = from) { app.assets.open("game/repo.zip") }
    }

    /**
     * `carry`: az előző repó módosításai (literál-azonosító → érték) – átkerülnek, ha az új kódban ugyanaz az azonosító ugyanazt
     * a számot jelöli (azonos fájl, sorszám és eredeti alak), különben elvesznek.
     */
    private fun openFrom(embedded: Boolean, name: () -> String, carry: Map<String, Double> = emptyMap(), from: Model? = null, open: () -> java.io.InputStream?) {
        scope.launch(Dispatchers.Default) {
            busy.value = "Repó beolvasása…"; error.value = null
            // Az új ZIP előbb egy ideiglenes fájlba kerül: a mentett repó (és a vele épült modell) csak sikeres beolvasás után cserélődik.
            // Különben egy hibás ZIP felülírná a repo.zip-et, miközben a régi modell marad: a mentés rossz ZIP-et írna, és a
            // következő indításkor a szerkesztések is elvesznének.
            val incoming = File(app.filesDir, "repo.incoming.zip")
            try {
                val repoName = name()
                val input = open() ?: throw java.io.IOException("a fájl nem olvasható")
                input.use { inp -> incoming.outputStream().use { inp.copyTo(it) } }
                val data = incoming.inputStream().buffered().use { parseRepoZip(it, repoName.removeSuffix(".zip"), incoming.length()) }
                busy.value = "Számok keresése…"
                val m = buildModel(data.texts)
                busy.value = "Elemek rendezése…"
                val cat = buildGameCatalog(m)
                runCatching { guardFile.writeText("1") }
                if (!incoming.renameTo(repoFile)) {
                    incoming.copyTo(repoFile, overwrite = true)
                    incoming.delete()
                }
                species.value = m.tree.species; activeSpecies.value = 0; shape.value = 0; lodResults.value = emptyList()
                catalog.value = cat
                val kept = carry.filter { (id, _) -> val a = from?.lits?.get(id); val b = m.lits[id]; a != null && b != null && a.raw == b.raw }
                repo.value = data; model.value = m; edits.value = kept; this@StudioStore.embedded.value = embedded
                save()
                notice.value = (if (embedded) "Beépített játék betöltve${if (EmbeddedGame.version.isNotEmpty()) " (" + EmbeddedGame.version + ")" else ""}: a 3D nézet maga a játék. " else "") +
                    "${m.lits.size} szám a ${m.files.size} Kotlin fájlban." +
                    (if (carry.isNotEmpty()) " A korábbi módosításokból ${kept.size}/${carry.size} átvéve." else "")
            } catch (e: Throwable) {
                error.value = "A repó nem nyitható meg: ${e.message}" + if (repo.value != null) " (a korábbi repó maradt betöltve)" else ""
            } finally { incoming.delete(); busy.value = null }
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
        species.update { list -> list.mapIndexed { i, p -> if (i == sp) p.with(key to value) else p } }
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
                for (sp in list) out.add(sp to reduceTree(m.tree.species[sp], current[sp], sp, LodOptions(target, m.tree.available, m.tree.soilBottom)))
                // Az eredmény (csak a felbontás-értékek) a MOSTANI állapotra kerül: a számítás közben mozgatott csúszkák nem vesznek el.
                val bySp = out.toMap()
                species.update { now -> now.mapIndexed { i, p -> bySp[i]?.let { r -> p.with(*r.knobs.map { (k, v) -> k to v }.toTypedArray()) } ?: p } }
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

    /** Az összes módosítás git-patch-ként (vagy a visszaállító patch) a rendszer fájlmentőjével kapott címre. */
    fun exportPatch(uri: Uri, revert: Boolean = false) {
        val r = repo.value ?: return
        val m = model.value ?: return
        val e = allEdits()
        scope.launch(Dispatchers.Default) {
            busy.value = "Patch írása…"
            try {
                val text = if (revert) revertPatch({ repoFile.inputStream().buffered() }, r, m, e) else repoPatch({ repoFile.inputStream().buffered() }, r, m, e)
                if (text.isEmpty()) { notice.value = "Nincs módosítás: üres a patch."; return@launch }
                app.contentResolver.openOutputStream(uri)!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                notice.value = (if (revert) "Visszaállító patch" else "Patch") + " elmentve (${Regex("(?m)^diff --git").findAll(text).count()} fájl). A repó mappájában: git apply <fájl>."
            } catch (t: Throwable) {
                error.value = "A patch mentése nem sikerült: ${t.message}"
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
        val emb = embedded.value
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
                stateFile.writeText(JSONObject().put("name", r.name).put("size", r.size).put("edits", obj).put("species", arr).put("active", active).put("shape", sh).put("embedded", emb).toString())
            }
        }
    }
}
