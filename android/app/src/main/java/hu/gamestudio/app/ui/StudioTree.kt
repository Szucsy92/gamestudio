package hu.gamestudio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hu.gamestudio.app.studio.BuildOptions
import hu.gamestudio.app.studio.CROWN_GROUPS
import hu.gamestudio.app.studio.CrownControl
import hu.gamestudio.app.studio.CrownStats
import hu.gamestudio.app.studio.crownControls
import hu.gamestudio.app.studio.Group
import hu.gamestudio.app.studio.LOD_KEYS
import hu.gamestudio.app.studio.Model
import hu.gamestudio.app.studio.PARAM_GROUPS
import hu.gamestudio.app.studio.PARAM_SPECS
import hu.gamestudio.app.studio.ParamSpec
import hu.gamestudio.app.studio.SPECIES
import hu.gamestudio.app.studio.StudioStore
import hu.gamestudio.app.studio.avgTriangles
import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private sealed interface TItem {
    val key: String
}

private class TLod : TItem { override val key get() = "lod" }
private class TGroup(val id: String, val label: String, val isOpen: Boolean, val changed: Int) : TItem { override val key get() = "g:$id" }
private class TParam(val spec: ParamSpec) : TItem { override val key get() = "p:${spec.key.name}" }

private fun clean(x: Double): Double = BigDecimal(x).round(MathContext(7)).toDouble()

private fun quantize(x: Double, s: ParamSpec): Double {
    if (s.int) return x.roundToLong().toDouble()
    return clean(((x - s.min) / s.step).roundToLong() * s.step + s.min)
}

private fun fmt(v: Double, int: Boolean): String =
    if (int) v.roundToLong().toString() else BigDecimal(v).round(MathContext(5)).stripTrailingZeros().toPlainString()

private fun fmtInt(n: Double) = n.roundToInt().toString().reversed().chunked(3).joinToString(" ").reversed()

/**
 * A fa-szerkesztő: faj- és alakválasztó, háromszögszám és -csökkentés, a Meshes.kt TREE_* értékei csoportonként.
 * A fa a teljes képernyős 3D nézetben látszik, és minden csúszkára azonnal frissül.
 */
@Composable
internal fun TreePanel(model: Model, store: StudioStore, extraGroups: List<Group>, edits: Map<String, Double>) {
    val tree = model.tree
    val species by store.species.collectAsState()
    val active by store.activeSpecies.collectAsState()
    val shape by store.shape.collectAsState()
    val busy by store.busy.collectAsState()
    val crown by store.crownStats.collectAsState()
    var open by remember { mutableStateOf(PanelMemory.opened["tree"] ?: setOf()) }
    var openExtra by remember { mutableStateOf(PanelMemory.opened["tree.extra"] ?: setOf()) }
    var openCrown by remember { mutableStateOf(PanelMemory.opened["tree.crown"] ?: setOf()) }
    LaunchedEffect(open, openExtra, openCrown) { PanelMemory.opened["tree"] = open; PanelMemory.opened["tree.extra"] = openExtra; PanelMemory.opened["tree.crown"] = openCrown }
    val showCrown by store.showCrown.collectAsState()
    val crownCtl = remember(model, edits) { crownControls(model, edits) }
    val p = species[active]
    val base = tree.species[active]

    if (!tree.found) {
        // fa-szakasz (TREE_* tömbök) nélkül is hangolható a lombozat, ha a repóban megvan a kódja
        LazyColumn(Modifier.fillMaxWidth(), state = PanelMemory.list("tree.nf"), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
            item(key = "head") {
                Column {
                    Text("Fák", color = Palette.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text("Ebben a repóban a Meshes.kt nem tartalmaz hangolható fa-szakaszt (TREE_* tömbök).", color = Palette.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (sp in SPECIES.indices) DockChip(SPECIES[sp].label, selected = sp == active, onClick = { store.setActiveSpecies(sp) })
                    }
                }
            }
            crownItems(crownCtl, crown, active, showCrown, openCrown, { openCrown = if (it in openCrown) openCrown - it else openCrown + it }, store)
        }
        return
    }

    val opts = BuildOptions(soilBottom = tree.soilBottom)
    val stats by produceState(Triple(0.0, 0.0, 0.0), species, active, tree) {
        value = withContext(Dispatchers.Default) {
            val shapes = intArrayOf(0, 4, 8, 12)
            var total = 0.0
            for (i in 0 until tree.count) total += avgTriangles(species[i], i, opts, shapes)
            Triple(avgTriangles(species[active], active, opts), avgTriangles(tree.species[active], active, opts), total / tree.count)
        }
    }
    val items = remember(open, species, active, tree) {
        val out = ArrayList<TItem>()
        out.add(TLod())
        for ((gid, label) in PARAM_GROUPS) {
            val specs = PARAM_SPECS.filter { it.group == gid && it.key in tree.available }
            if (specs.isEmpty()) continue
            val changed = specs.count { abs(species[active][it.key] - tree.species[active][it.key]) > 1e-9 }
            val isOpen = gid in open
            out.add(TGroup(gid, label, isOpen, changed))
            if (isOpen) specs.forEach { out.add(TParam(it)) }
        }
        out
    }

    val extra = remember(openExtra, edits, extraGroups, model) {
        val out = ArrayList<Item>()
        flatten(model, edits, extraGroups, openExtra, 0, out)
        out
    }
    LazyColumn(Modifier.fillMaxWidth(), state = PanelMemory.list("tree"), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
        item(key = "head") {
            Column {
                Text("Fák", color = Palette.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    for (sp in 0 until tree.count) DockChip(SPECIES[sp].label, selected = sp == active, onClick = { store.setActiveSpecies(sp) })
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Alak", color = Palette.muted, fontSize = 13.sp, modifier = Modifier.padding(end = 8.dp))
                    Text("◂", color = Palette.accent, fontSize = 20.sp, modifier = Modifier.clickable { store.setShape(shape - 1) }.padding(horizontal = 14.dp, vertical = 8.dp))
                    Text("${shape + 1} / 16", color = Palette.text, fontSize = 14.sp)
                    Text("▸", color = Palette.accent, fontSize = 20.sp, modifier = Modifier.clickable { store.setShape(shape + 1) }.padding(horizontal = 14.dp, vertical = 8.dp))
                }
                Text(
                    "${SPECIES[active].label}: ${fmtInt(stats.first)} háromszög / fa (eredeti: ${fmtInt(stats.second)}, ${if (stats.second > 0) (100 * stats.first / stats.second).roundToInt() else 100}%) · a ${tree.count} faj átlaga: ${fmtInt(stats.third)}",
                    color = Palette.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        crownItems(crownCtl, crown, active, showCrown, openCrown, { openCrown = if (it in openCrown) openCrown - it else openCrown + it }, store)
        item(key = "trunk-title") { Text("Törzs, gyökerek, ágak", color = Palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)) }
        items(items, key = { it.key }) { item ->
            when (item) {
                is TLod -> LodCard(model, store, busy != null)
                is TGroup -> Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { open = if (item.id in open) open - item.id else open + item.id },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (item.isOpen) "▾" else "▸", color = Palette.muted, fontSize = 14.sp, modifier = Modifier.padding(end = 8.dp))
                    Text(item.label, color = Palette.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    if (item.changed > 0) Text("${item.changed}", color = Palette.bg, fontSize = 11.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(Palette.accent).padding(horizontal = 7.dp, vertical = 1.dp))
                }
                is TParam -> ParamRow(item.spec, p[item.spec.key], base[item.spec.key], onChange = { store.setParam(active, item.spec.key, it) })
            }
        }
        if (extra.isNotEmpty()) {
            item(key = "extra-title") { Text("További számok a fák kódjában – minden szám átírható, a fán azonnal látszik", color = Palette.text, fontSize = 12.sp, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)) }
            items(extra, key = { "x" + it.key }) { item ->
                when (item) {
                    is Head -> GroupHeader(item) { openExtra = if (item.group.id in openExtra) openExtra - item.group.id else openExtra + item.group.id }
                    is RowItem -> RowView(model, item.row, edits, store)
                }
            }
        }
    }
}

/**
 * A Lombozat szakasz: a korona háromszög-statisztikája, ki-/bekapcsolás a nézetben, és a lomb minden hangolható száma
 * csoportonként (a közös csoportok és az aktív faj csoportjai). A csúszkák a repó számait írják át, így a mentett ZIP-be is
 * bekerülnek; a 3D nézet azonnal frissül.
 */
private fun LazyListScope.crownItems(
    controls: List<CrownControl>, stats: CrownStats?, species: Int, show: Boolean, open: Set<String>, onToggle: (String) -> Unit, store: StudioStore,
) {
    item(key = "crown") { CrownCard(stats, show, controls.isNotEmpty(), onShow = { store.showCrown.value = it }) }
    for ((gid, label, only) in CROWN_GROUPS) {
        if (only != null && species !in only) continue
        val list = controls.filter { it.spec.group == gid }
        if (list.isEmpty()) continue
        val isOpen = gid in open
        val changed = list.count { it.changed }
        item(key = "cg:$gid") {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onToggle(gid) }, verticalAlignment = Alignment.CenterVertically) {
                Text(if (isOpen) "▾" else "▸", color = Palette.muted, fontSize = 14.sp, modifier = Modifier.padding(end = 8.dp))
                Text(label, color = Palette.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                if (changed > 0) Text("$changed", color = Palette.bg, fontSize = 11.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(Palette.accent).padding(horizontal = 7.dp, vertical = 1.dp))
            }
        }
        if (isOpen) items(list, key = { "cp:" + it.spec.key }) { c -> CrownRow(c, store) }
    }
}

@Composable
private fun CrownCard(c: CrownStats?, show: Boolean, hasCode: Boolean, onShow: (Boolean) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(12.dp)).background(Palette.bg).border(1.dp, Palette.border, RoundedCornerShape(12.dp)).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Lombozat", color = Palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("a nézetben", color = Palette.muted, fontSize = 12.sp, modifier = Modifier.padding(end = 8.dp))
            Switch(checked = show, onCheckedChange = onShow)
        }
        if (!hasCode) {
            Text("A repóban nem található a lombozat kódja (Geo.treeCanopy), ezért a lomb a játék alapértékeivel látszik, és nem hangolható.", color = Palette.danger, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }
        if (!show) {
            Text("Kikapcsolva: a törzs és az ágak takarás nélkül látszanak.", color = Palette.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        } else if (c == null) {
            Text("A lomb a 3D nézetben a törzs fölött látszik, ha a Fák jelenet nyitva van.", color = Palette.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        } else {
            Text("${c.lobes} lebeny · közel ${c.nearSubdivisions}. finomság: ${fmtInt(c.nearTriangles.toDouble())} háromszög, ${fmtInt(c.nearVertices.toDouble())} csúcs", color = Palette.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            Text("távol ${c.farSubdivisions}. finomság: ${fmtInt(c.farTriangles.toDouble())} háromszög · elrejtett (egymásba ágyazott) háromszög: ${fmtInt(c.buriedTriangles.toDouble())}", color = Palette.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
            if (hasCode && c.found < c.total) Text("${c.total - c.found} lombozat-érték nem található a repó kódjában: ezeknél a játék alapértéke látszik.", color = Palette.muted, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
            if (c.tooBig) Text("Ennyi háromszöggel a korona túl nagy a rajzoláshoz (65 535 csúcs fölött): csökkentsd a finomságot vagy a lebenyek számát.", color = Palette.danger, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

private fun quantizeCrown(x: Double, c: CrownControl): Double {
    if (c.spec.int) return x.roundToLong().toDouble()
    return clean(((x - c.min) / c.spec.step).roundToLong() * c.spec.step + c.min)
}

@Composable
private fun CrownRow(c: CrownControl, store: StudioStore) {
    val s = c.spec
    val steps = if (s.int && (c.max - c.min) / s.step <= 100) ((c.max - c.min) / s.step).toInt() - 1 else 0
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(s.label, color = Palette.text, fontSize = 14.sp)
                if (s.hint != null) Text(s.hint, color = Palette.muted, fontSize = 11.sp)
            }
            Text(fmt(c.value, s.int) + (s.unit?.let { " $it" } ?: ""), color = if (c.changed) Palette.accent else Palette.muted, fontSize = 13.sp)
            if (c.changed) Text("↺", color = Palette.accent, fontSize = 18.sp, modifier = Modifier.clickable { store.revert(c.ids) }.padding(horizontal = 10.dp, vertical = 6.dp))
        }
        StudioSlider(
            value = c.value.toFloat().coerceIn(c.min.toFloat(), c.max.toFloat()),
            onValueChange = { f -> val v = quantizeCrown(f.toDouble(), c); store.setValues(c.ids.map { it to v }) },
            valueRange = c.min.toFloat()..c.max.toFloat(),
            steps = maxOf(0, steps),
        )
    }
}

@Composable
private fun ParamRow(s: ParamSpec, value: Double, base: Double, onChange: (Double) -> Unit) {
    val changed = abs(value - base) > 1e-9
    if (s.toggle) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(s.label, color = Palette.text, fontSize = 14.sp)
                if (s.hint != null) Text(s.hint, color = Palette.muted, fontSize = 11.sp)
            }
            if (changed) Text("↺", color = Palette.accent, fontSize = 18.sp, modifier = Modifier.clickable { onChange(base) }.padding(horizontal = 10.dp, vertical = 6.dp))
            Switch(checked = value >= 0.5, onCheckedChange = { on -> onChange(if (on) 1.0 else 0.0) })
        }
        return
    }
    val steps = if (s.int && s.step > 0 && (s.max - s.min) / s.step <= 100) ((s.max - s.min) / s.step).toInt() - 1 else 0
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(s.label, color = Palette.text, fontSize = 14.sp)
                if (s.hint != null) Text(s.hint, color = Palette.muted, fontSize = 11.sp)
            }
            Text(fmt(value, s.int) + (s.unit?.let { " $it" } ?: ""), color = if (changed) Palette.accent else Palette.muted, fontSize = 13.sp)
            if (changed) Text("↺", color = Palette.accent, fontSize = 18.sp, modifier = Modifier.clickable { onChange(base) }.padding(horizontal = 10.dp, vertical = 6.dp))
        }
        StudioSlider(
            value = value.toFloat().coerceIn(s.min.toFloat(), s.max.toFloat()),
            onValueChange = { f -> onChange(quantize(f.toDouble(), s)) },
            valueRange = s.min.toFloat()..s.max.toFloat(),
            steps = maxOf(0, steps),
        )
    }
}

@Composable
private fun LodCard(model: Model, store: StudioStore, busy: Boolean) {
    val tree = model.tree
    val results by store.lodResults.collectAsState()
    var target by remember { mutableStateOf(50f) }
    val shape = RoundedCornerShape(14.dp)
    val canReduce = LOD_KEYS.any { it in tree.available }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(shape).border(1.dp, Palette.border, shape).padding(14.dp)) {
        Text("Háromszögek csökkentése", color = Palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        if (!canReduce) {
            Text("Ebben a repóban a fa-kód nem tartalmaz háromszög-beállításokat, ezért az optimalizálás nem érhető el.", color = Palette.danger, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            return@Column
        }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Cél: az eredeti háromszögek", color = Palette.muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text("${target.roundToInt()}%", color = Palette.text, fontSize = 13.sp)
        }
        StudioSlider(value = target, onValueChange = { target = it }, valueRange = 25f..100f, steps = 14)
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton("Ennél a fajnál", enabled = !busy, onClick = { store.optimizeTrees(target / 100.0, true) })
            ActionButton("Mind a ${tree.count} fajnál", outline = true, enabled = !busy, onClick = { store.optimizeTrees(target / 100.0, false) })
        }
        for ((sp, r) in results) {
            Column(Modifier.padding(top = 10.dp)) {
                Text(
                    "${SPECIES[sp].label}: ${fmtInt(r.baseline)} → ${fmtInt(r.triangles)} háromszög (${(100 * r.triangles / r.baseline).roundToInt()}%)${if (r.short) " – a cél ennyivel nem érhető el" else ""}",
                    color = Palette.text, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                )
                Text(
                    "oldalak ≥ ${r.knobs.values.elementAt(1).roundToInt()}, körbeosztás ×${r.knobs.values.elementAt(0).roundToInt()}, törzstő ${r.knobs.values.elementAt(2).roundToInt()} sor, ágak ${r.knobs.values.elementAt(3).roundToInt()} gyűrű · eltérés az eredetitől: átlag ${"%.1f".format(r.meanCm)} cm, legnagyobb ${"%.1f".format(r.worstCm)} cm",
                    color = Palette.muted, fontSize = 11.sp,
                )
            }
        }
        Text("Csak a felbontás változik (oldalak, törzstő sorai, ágak gyűrűi), a fa alakja és mérete nem. A csoportokban tovább állíthatod, a ↺ visszahozza az eredetit.", color = Palette.muted, fontSize = 11.sp, modifier = Modifier.padding(top = 10.dp))
        ActionButton("Fák visszaállítása", outline = true, enabled = !busy, onClick = { store.resetTrees() })
    }
}
