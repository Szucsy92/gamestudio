package hu.gamestudio.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hu.gamestudio.app.studio.Model
import hu.gamestudio.app.studio.ShaderProgram
import hu.gamestudio.app.studio.StudioStore
import hu.gamestudio.app.studio.rowFor
import hu.gamestudio.app.studio.shaderLiterals
import hu.gamestudio.app.studio.uniformRange
import java.util.Locale

/** A Shader fül állapota: a repóból felismert programok, a kiválasztott, a fordítás eredménye és az uniform-csúszkák értékei. */
class ShaderUi(
    val programs: List<ShaderProgram>,
    val selected: String?,
    val onSelect: (String) -> Unit,
    val status: ShaderStatus?,
    val overrides: SnapshotStateMap<String, Float>,
    /** A power-up gömbökhöz hozzárendelt shader, és azok a shaderek, amelyek már a jelenetben látszanak. */
    val powerupId: String? = null,
    val onPowerup: (String?) -> Unit = {},
    val sceneIds: Set<String> = emptySet(),
)

/** 0 = tárgy / fény (ezt kell megjeleníteni), 1 = teljes képernyős hatás, 2 = csak kód (nincs önálló kinézete). */
internal fun shaderGroup(p: ShaderProgram): Int {
    val body = p.fs.substringAfter("void main", "")
    if (body.length < 60) return 2
    val screen = p.vs.contains("gl_VertexID") && !p.vs.contains("aSize")
    return if (screen) 1 else 0
}

private const val MAX_ROWS = 200

@Composable
internal fun ShaderPanel(model: Model, ui: ShaderUi, edits: Map<String, Double>, store: StudioStore) {
    val prog = ui.programs.firstOrNull { it.id == ui.selected }
    val rows = remember(prog?.id, model) {
        if (prog == null) emptyList()
        else shaderLiterals(model, prog).map { l -> rowFor(l, l.section.substringAfterLast('.') + " · " + l.line + ". sor") }
    }
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
        item(key = "title") {
            Column {
                Text("Shader", color = Palette.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "A játék valódi shader-kódja fut a telefonon; a lenti számokat átírva újrafordul. Forgatás: egy ujj, nagyítás: két ujj.",
                    color = Palette.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
                )
            }
        }
        item(key = "groups") {
            val scrolls = List(3) { rememberScrollState() }
            val titles = listOf("Tárgyak és fények – ezeket kell megjeleníteni", "Teljes képernyős hatások", "Csak kód – nincs önálló kinézete")
            val total = ui.programs.count { shaderGroup(it) == 0 }
            val done = ui.programs.count { shaderGroup(it) == 0 && it.id in ui.sceneIds }
            Column(Modifier.padding(bottom = 8.dp)) {
                Text("● = már a jelenetben látszik a valódi shaderrel ($done / $total tárgy-shader)", color = Palette.muted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 4.dp))
                for (g in 0..2) {
                    val list = ui.programs.filter { shaderGroup(it) == g }
                    if (list.isEmpty()) continue
                    Text(titles[g], color = Palette.text, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp, bottom = 4.dp))
                    Row(Modifier.fillMaxWidth().horizontalScroll(scrolls[g]), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (p in list) DockChip((if (p.id in ui.sceneIds) "● " else "") + p.label, selected = p.id == ui.selected, onClick = { ui.onSelect(p.id) })
                    }
                }
            }
        }
        if (prog != null) {
            item(key = "assign") {
                val g = shaderGroup(prog)
                val isPower = ui.powerupId == prog.id
                Column(Modifier.padding(bottom = 6.dp)) {
                    if (prog.id in ui.sceneIds && !isPower) {
                        Text("Ez a shader magától a jelenetben van (gömbök, gyűrűk, fénypontok).", color = Palette.muted, fontSize = 12.sp)
                    } else if (g == 0) {
                        DockChip(if (isPower) "A power-up gömbökön ✓ (levétel)" else "Power-up gömbökhöz rendel", selected = isPower, onClick = { ui.onPowerup(if (isPower) null else prog.id) })
                    }
                }
            }
            item(key = "status") {
                val st = ui.status
                val err = st?.error
                Column(Modifier.padding(bottom = 6.dp)) {
                    if (err != null) {
                        Text("Nem fordul le", color = Palette.danger, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text(err, color = Palette.danger, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    } else {
                        Text(
                            (if (st == null) "Fordítás…" else "Lefordult") + " · " + prog.fsName + " + " + (prog.vsName ?: "általános teljes képernyős csúcs-shader"),
                            color = Palette.muted, fontSize = 12.sp,
                        )
                    }
                }
            }
            val floats = ui.status?.floats ?: emptyList()
            if (floats.isNotEmpty()) {
                item(key = "uhead") {
                    Text("Uniformok (csak az előnézetet érintik, nem kerülnek a kódba)", color = Palette.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
                }
                items(floats, key = { "u:" + it.name }) { f ->
                    val v = ui.overrides[f.name] ?: f.default
                    Column(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(f.name, color = Palette.text, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                            Text(String.format(Locale.US, "%.2f", v), color = Palette.muted, fontSize = 12.sp)
                        }
                        val range = uniformRange(f.name, f.default)
                        Slider(value = v.coerceIn(range.start, maxOf(range.endInclusive, v)), onValueChange = { ui.overrides[f.name] = it }, valueRange = range.start..maxOf(range.endInclusive, v))
                    }
                }
            }
            item(key = "lhead") {
                Text(
                    if (rows.isEmpty()) "Ebben a shaderben nincs szerkeszthető szám." else "Számok a kódban · ${rows.size}" + (if (rows.size > MAX_ROWS) " (az első $MAX_ROWS)" else ""),
                    color = Palette.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 10.dp),
                )
            }
            items(rows.take(MAX_ROWS), key = { it.key }) { row -> RowView(model, row, edits, store) }
        }
    }
}
