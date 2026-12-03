package hu.gamestudio.app.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hu.gamestudio.app.AppGraph
import hu.gamestudio.app.studio.GameElement
import hu.gamestudio.app.studio.Group
import hu.gamestudio.app.studio.Literal
import hu.gamestudio.app.studio.Model
import hu.gamestudio.app.studio.Range
import hu.gamestudio.app.studio.Row as StudioRow
import hu.gamestudio.app.studio.StudioStore
import hu.gamestudio.app.studio.codeRef
import hu.gamestudio.app.studio.countChanged
import hu.gamestudio.app.studio.formatLiteral
import hu.gamestudio.app.studio.labelIndex
import hu.gamestudio.app.studio.rowChanged
import hu.gamestudio.app.studio.snippetFor
import hu.gamestudio.app.studio.treeChangedCount
import hu.gamestudio.app.studio.valueOf
import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

// ---- az elemek fiókja: lenyíló csoportok és csúszkás sorok

internal sealed interface Item {
    val key: String
}

internal class Head(val group: Group, val depth: Int, val isOpen: Boolean, val changed: Int) : Item {
    override val key get() = "h:${group.id}"
}

internal class RowItem(val group: Group, val row: StudioRow) : Item {
    override val key get() = "r:${group.id}:${row.key}"
}

internal fun flatten(model: Model, edits: Map<String, Double>, groups: List<Group>, open: Set<String>, depth: Int, out: MutableList<Item>) {
    for (g in groups) {
        val isOpen = g.id in open
        out.add(Head(g, depth, isOpen, countChanged(model, edits, g)))
        if (!isOpen) continue
        for (r in g.rows) out.add(RowItem(g, r))
        g.sub?.let { flatten(model, edits, it, open, depth + 1, out) }
    }
}

@Composable
internal fun ElementPanel(model: Model, el: GameElement, edits: Map<String, Double>, store: StudioStore, showVariants: Boolean = true) {
    // a játék-nézetben a változatokat (gömbtípus, ereklyefajta) az Elemek fül célgombjai választják
    val variants = ELEMENT_VARIANTS[el.id]?.takeIf { showVariants }
    if (variants != null) {
        // az elem változatai külön-külön vagy mind (a 3D nézet csak a választottat mutatja)
        val variant by store.variant.collectAsState()
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DockChip("Mind", selected = variant == null, onClick = { store.variant.value = null })
            for ((id, label) in variants) DockChip(label, selected = variant == id, onClick = { store.variant.value = id })
        }
    }
    if (el.id == "trees") {
        TreePanel(model, store, el.groups, edits)
        return
    }
    // Elsőre az első csoport nyitva (a Fák és a Kód elemnél nem: ott sok a csoport).
    var open by remember(el.id) { mutableStateOf(PanelMemory.opened[el.id] ?: setOfNotNull(el.groups.firstOrNull()?.id)) }
    LaunchedEffect(el.id, open) { PanelMemory.opened[el.id] = open }
    val items = remember(el.id, open, edits, model) {
        val out = ArrayList<Item>()
        flatten(model, edits, el.groups, open, 0, out)
        out
    }
    LazyColumn(Modifier.fillMaxWidth(), state = PanelMemory.list("el:${el.id}"), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
        item(key = "title") { Text(el.label, color = Palette.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 4.dp)) }
        if (el.groups.isEmpty()) {
            item(key = "empty") {
                Text(
                    if (el.id == "trees") "A fa-szerkesztő (a fák alakja és háromszögszáma) a következő lépésben kerül át a natív változatba."
                    else "Ebben a repóban nincs ide tartozó szám.",
                    color = Palette.muted, fontSize = 13.sp,
                )
            }
        }
        items(items, key = { it.key }) { item ->
            when (item) {
                is Head -> GroupHeader(item) { open = if (item.group.id in open) open - item.group.id else open + item.group.id }
                is RowItem -> RowView(model, item.row, edits, store)
            }
        }
    }
}

@Composable
internal fun GroupHeader(h: Head, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onToggle).padding(start = (h.depth * 12).dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (h.isOpen) "▾" else "▸", color = Palette.muted, fontSize = 14.sp, modifier = Modifier.padding(end = 8.dp))
        Text(h.group.label, color = Palette.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        if (h.changed > 0) {
            Text("${h.changed}", color = Palette.bg, fontSize = 11.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(Palette.accent).padding(horizontal = 7.dp, vertical = 1.dp))
        }
    }
}

@Composable
internal fun RowView(model: Model, row: StudioRow, edits: Map<String, Double>, store: StudioStore) {
    when (row.kind) {
        "bool" -> BoolRow(model, row, edits, store)
        "color" -> HexColorRow(model, row, edits, store)
        "color3" -> Color3Row(model, row, edits, store)
        else -> NumRow(model, row, edits, store)
    }
}

@Composable
private fun RowLabel(model: Model, row: StudioRow, modifier: Modifier) {
    val lit = remember(row.key, model) { model.lits[row.ids[0]] }
    val ref = remember(row.key, model) { if (row.code) null else codeRef(model, row) }
    val snip = remember(row.key, model) {
        if (!row.code || lit == null) null else model.files[lit.file]?.let { snippetFor(it.src, lit, 64) }
    }
    Column(modifier) {
        Text(row.label, color = Palette.text, fontSize = 14.sp)
        if (row.hint != null) Text(row.hint, color = Palette.muted, fontSize = 11.sp, maxLines = 2)
        if (ref != null) Text(ref.where + " · " + ref.name, color = Palette.muted, fontSize = 11.sp, maxLines = 1)
        if (snip != null && lit != null) {
            Text(
                buildAnnotatedString {
                    append(snip.before)
                    pushStyle(SpanStyle(color = Palette.accent, fontWeight = FontWeight.Bold))
                    append(snip.text)
                    pop()
                    append(snip.after)
                },
                color = Palette.muted, fontSize = 10.sp, fontFamily = FontFamily.Monospace, maxLines = 1,
            )
            Text(lit.file.substringAfterLast('/') + ":" + lit.line, color = Palette.muted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun RevertButton(visible: Boolean, onClick: () -> Unit) {
    if (visible) Text("↺", color = Palette.accent, fontSize = 18.sp, modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp))
}

private fun clean(x: Double): Double = BigDecimal(x).round(MathContext(7)).toDouble()

private fun quantize(x: Double, r: Range): Double {
    if (r.int) return x.roundToLong().toDouble()
    if (r.step <= 0.0) return clean(x)
    return clean(((x - r.min) / r.step).roundToLong() * r.step + r.min)
}

private fun fmt(v: Double, int: Boolean): String =
    if (int) v.roundToLong().toString() else BigDecimal(v).round(MathContext(5)).stripTrailingZeros().toPlainString()

@Composable
private fun NumRow(model: Model, row: StudioRow, edits: Map<String, Double>, store: StudioStore) {
    val v = valueOf(model, edits, row.ids[0])
    val changed = rowChanged(model, edits, row)
    val r = row.range
    val lo = minOf(r.min, v)
    val hi = maxOf(if (r.max > r.min) r.max else r.min + 1.0, v)
    val steps = if (r.int && r.step > 0 && (hi - lo) / r.step <= 200) ((hi - lo) / r.step).toInt() - 1 else 0
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RowLabel(model, row, Modifier.weight(1f))
            Text(fmt(v, r.int) + (row.unit?.let { " $it" } ?: ""), color = if (changed) Palette.accent else Palette.muted, fontSize = 13.sp)
            RevertButton(changed) { store.revert(row.ids) }
        }
        StudioSlider(
            value = v.toFloat().coerceIn(lo.toFloat(), hi.toFloat()),
            onValueChange = { f -> val q = quantize(f.toDouble(), r); store.setValues(row.ids.map { it to q }) },
            valueRange = lo.toFloat()..hi.toFloat(),
            steps = maxOf(0, steps),
        )
    }
}

@Composable
private fun BoolRow(model: Model, row: StudioRow, edits: Map<String, Double>, store: StudioStore) {
    val v = valueOf(model, edits, row.ids[0])
    val changed = rowChanged(model, edits, row)
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        RowLabel(model, row, Modifier.weight(1f))
        RevertButton(changed) { store.revert(row.ids) }
        Switch(checked = v >= 0.5, onCheckedChange = { on -> store.setValues(row.ids.map { it to (if (on) 1.0 else 0.0) }) })
    }
}

@Composable
private fun Swatch(color: Color) {
    Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(color).border(1.dp, Palette.border, RoundedCornerShape(8.dp)))
}

@Composable
private fun ChannelSlider(name: String, value: Float, max: Float, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(name, color = Palette.muted, fontSize = 12.sp, modifier = Modifier.padding(end = 8.dp))
        StudioSlider(value = value.coerceIn(0f, max), onValueChange = onChange, valueRange = 0f..max, modifier = Modifier.weight(1f))
    }
}

/** 0xRRGGBB szín egyetlen literálban: három 0…255 csúszka. */
@Composable
private fun HexColorRow(model: Model, row: StudioRow, edits: Map<String, Double>, store: StudioStore) {
    val rgb = valueOf(model, edits, row.ids[0]).toInt().coerceIn(0, 0xFFFFFF)
    val changed = rowChanged(model, edits, row)
    fun set(c: Int, shift: Int, f: Float) {
        val next = (rgb and (0xFF shl shift).inv()) or (f.toInt().coerceIn(0, 255) shl shift)
        store.setValues(row.ids.map { it to next.toDouble() })
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RowLabel(model, row, Modifier.weight(1f))
            Swatch(Color(0xFF000000.toInt() or rgb))
            RevertButton(changed) { store.revert(row.ids) }
        }
        ChannelSlider("R", ((rgb shr 16) and 255).toFloat(), 255f) { set(rgb, 16, it) }
        ChannelSlider("G", ((rgb shr 8) and 255).toFloat(), 255f) { set(rgb, 8, it) }
        ChannelSlider("B", (rgb and 255).toFloat(), 255f) { set(rgb, 0, it) }
    }
}

private fun lin2srgb(c: Double): Float {
    val x = c.coerceIn(0.0, 1.0)
    return (if (x <= 0.0031308) 12.92 * x else 1.055 * x.pow(1 / 2.4) - 0.055).toFloat()
}

/** Három lineáris 0…1 lebegőpontos szám egy színként. */
@Composable
private fun Color3Row(model: Model, row: StudioRow, edits: Map<String, Double>, store: StudioStore) {
    if (row.ids.size < 3) return NumRow(model, row, edits, store)
    val c = row.ids.take(3).map { valueOf(model, edits, it) }
    val changed = rowChanged(model, edits, row)
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RowLabel(model, row, Modifier.weight(1f))
            Swatch(Color(lin2srgb(c[0]), lin2srgb(c[1]), lin2srgb(c[2])))
            RevertButton(changed) { store.revert(row.ids) }
        }
        val names = listOf("R", "G", "B")
        for (i in 0 until 3) ChannelSlider(names[i], c[i].toFloat(), 1f) { f -> store.setValues(listOf(row.ids[i] to clean((f * 100.0).roundToLong() / 100.0))) }
    }
}

// ---- Változások

@Composable
internal fun ChangesPanel(graph: AppGraph) {
    val store = graph.studio
    val model by store.model.collectAsState()
    val repo by store.repo.collectAsState()
    val edits by store.edits.collectAsState()
    val species by store.species.collectAsState()
    val busy by store.busy.collectAsState()
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri -> if (uri != null) store.export(uri) }
    val m = model
    val treeChanges = if (m != null) treeChangedCount(m.tree, species) else 0
    val labels = remember(m) { if (m != null) labelIndex(m) else emptyMap<String, String>() }
    val changed = remember(edits, m) {
        if (m == null) emptyList<Literal>()
        else edits.keys.mapNotNull { m.lits[it] }.filter { l -> abs((edits[l.id] ?: l.value) - l.value) > 1e-12 }.sortedWith(compareBy({ it.file }, { it.start }))
    }
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
        item(key = "head") {
            Column {
                Text("Változások", color = Palette.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(if (changed.isEmpty() && treeChanges == 0) "Még nincs módosított érték." else "${changed.size} módosított érték" + (if (treeChanges > 0) " · $treeChanges módosított fa-beállítás" else ""), color = Palette.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton("Módosított ZIP mentése", enabled = repo != null && busy == null, onClick = { saveLauncher.launch("${repo?.name ?: "repo"}-studio.zip") })
                    if (changed.isNotEmpty() || treeChanges > 0) ActionButton("Mind vissza", outline = true, onClick = { store.revertAll() })
                }
            }
        }
        items(changed, key = { it.id }) { l ->
            val v = edits[l.id] ?: l.value
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(labels[l.id] ?: l.decl ?: "${l.line}. sor", color = Palette.text, fontSize = 14.sp)
                    Text("${l.file.substringAfterLast('/')}:${l.line} · ${l.raw} → ${formatLiteral(l, v)}", color = Palette.muted, fontSize = 11.sp)
                }
                RevertButton(true) { store.revert(listOf(l.id)) }
            }
        }
    }
}

// ---- Keresés: minden számban, elemtől függetlenül

@Composable
internal fun SearchPanel(model: Model, catalog: List<GameElement>, edits: Map<String, Double>, store: StudioStore) {
    var query by remember { mutableStateOf("") }
    // a keresett szöveg az elem nevében, a csoport (kódszakasz) nevében, a címkében, a megjegyzésben és a kódsorban is lehet
    val results = remember(query, catalog, model) {
        val q = query.trim().lowercase()
        if (q.length < 2) emptyList()
        else {
            val out = ArrayList<Triple<GameElement, Group, StudioRow>>()
            outer@ for (el in catalog) for (g in el.groups) for (r in g.rows) {
                val lit = model.lits[r.ids[0]]
                val line = lit?.let { l -> model.files[l.file]?.let { f -> snippetFor(f.src, l, 80).let { s -> s.before + s.text + s.after } } } ?: ""
                if (el.label.lowercase().contains(q) || g.label.lowercase().contains(q) || r.label.lowercase().contains(q) || (r.hint?.lowercase()?.contains(q) == true) || line.lowercase().contains(q)) {
                    out.add(Triple(el, g, r))
                    if (out.size >= 120) break@outer
                }
            }
            out
        }
    }
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
        item(key = "q") {
            Column {
                Text("Keresés", color = Palette.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Palette.text, fontSize = 15.sp),
                    cursorBrush = SolidColor(Palette.accent),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, Palette.border, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
                    decorationBox = { inner -> if (query.isEmpty()) Text("név, kód vagy megjegyzés (pl. glow, alpha, fog, SPEED)", color = Palette.muted, fontSize = 14.sp); inner() },
                )
                Text(if (query.trim().length < 2) "Írj legalább két betűt." else "${results.size}${if (results.size >= 120) "+" else ""} találat", color = Palette.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp, bottom = 4.dp))
            }
        }
        items(results, key = { "s:${it.third.key}" }) { (el, g, r) ->
            Column(Modifier.padding(vertical = 2.dp)) {
                Text(el.short + " › " + g.label.substringBeforeLast(" · "), color = Palette.accent, fontSize = 10.sp, maxLines = 1)
                RowView(model, r, edits, store)
            }
        }
    }
}

/** Az elemek változatai (a játék típusnevei): ezek külön-külön is megnézhetők. */
internal val ELEMENT_VARIANTS: Map<String, List<Pair<String, String>>> = mapOf(
    "orbs" to listOf("FREEZER" to "Fagyasztó", "GHOST" to "Szellem", "SHOCKWAVE" to "Lökéshullám", "BOOST" to "Gyorsító"),
    "relics" to listOf("SPIRAL" to "Spórás spirál", "RING" to "Tündérgyűrű"),
)
