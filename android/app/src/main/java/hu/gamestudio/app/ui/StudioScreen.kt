package hu.gamestudio.app.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import hu.gamestudio.app.AppGraph
import hu.gamestudio.app.CrashLog
import kotlinx.coroutines.delay
import kotlin.math.min
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import hu.gamestudio.app.studio.ShaderProgram
import hu.gamestudio.app.UpdateCheck
import hu.gamestudio.app.UpdateStatus
import hu.gamestudio.app.domain.AppRelease
import hu.gamestudio.app.studio.GameElement
import hu.gamestudio.app.studio.SceneValues
import hu.gamestudio.app.studio.findShaders
import hu.gamestudio.app.studio.findShaderSet
import hu.gamestudio.app.studio.ShaderSet
import hu.gamestudio.app.studio.buildScene
import hu.gamestudio.app.studio.treeChangedCount
import hu.gamestudio.app.live.EmbeddedGame
import hu.gamestudio.app.live.GT
import hu.gamestudio.app.live.GameTarget
import hu.gamestudio.app.live.LiveIndex
import hu.gamestudio.app.live.LiveSession
import hu.gamestudio.app.live.StudioCamera

/**
 * Egyetlen, teljes képernyős felület: a 3D nézet helye kitölti a képernyőt (a rendszersávok alatt is), minden vezérlő az
 * alsó munkaasztalon (dock + felfelé nyíló fiók) van. Az új verzió felugró ablakban jelenik meg.
 */
@Composable
fun StudioScreen(graph: AppGraph) {
    val store = graph.studio
    val repo by store.repo.collectAsState()
    val model by store.model.collectAsState()
    val species by store.species.collectAsState()
    val active by store.activeSpecies.collectAsState()
    val shape by store.shape.collectAsState()
    val edits by store.edits.collectAsState()
    val catalog by store.catalog.collectAsState()
    val busy by store.busy.collectAsState()
    val error by store.error.collectAsState()
    val notice by store.notice.collectAsState()
    val showCrown by store.showCrown.collectAsState()
    val embeddedOn by store.embedded.collectAsState()
    // A beépített játék élő nézete: a játék saját renderelője a stúdió számaival (csak a beépített játék repójával).
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val liveIndex = remember { LiveIndex.load(ctx) }
    val cam = remember { StudioCamera() }
    var session by remember { mutableStateOf<LiveSession?>(null) }
    var rebuildKey by remember { mutableStateOf(0) }
    var useLive by remember { mutableStateOf(true) }
    var targets by remember { mutableStateOf<List<GameTarget>>(emptyList()) }
    var targetId by remember { mutableStateOf("runner") }
    var running by remember { mutableStateOf(false) }
    var timeOfDay by remember { mutableStateOf(0f) }
    var gameMode by remember { mutableStateOf("FREEROAM") }
    // Xmas mód a játék-nézetben (hó, égők a fenyőkön, hideg ég): a felső sáv kapcsolója, megjegyezve (alapból ki)
    val studioPrefs = remember { ctx.getSharedPreferences("studio", 0) }
    var xmas by remember { mutableStateOf(studioPrefs.getBoolean("xmas", false)) }
    val liveOn = EmbeddedGame.available && embeddedOn && useLive
    var open by remember { mutableStateOf<String?>(null) }
    // A látható rétegek: minden / a megnyitott elem rétegei / kézzel választottak (az elemek külön megnézéséhez)
    // alapból a megnyitott elem külön látszik (elem nélkül a teljes játék)
    // alapból a teljes játék látszik (minden réteg), Szabad módban; az "Elem külön" kapcsolóval csak a kiválasztott elem
    var layerMode by remember { mutableStateOf("all") }
    var customLayers by remember { mutableStateOf(setOf<String>()) }
    var layersOpen by remember { mutableStateOf(false) }
    val openElement = open?.takeIf { it.startsWith("el:") }?.removePrefix("el:")
    val variant by store.variant.collectAsState()
    // másik elem megnyitásakor a változat-választás újraindul (mind)
    LaunchedEffect(openElement) { store.variant.value = null }
    // A játék-nézetben a kiválasztott cél (Elemek fül) dönti el, melyik elem látszik külön (a fiók bezárása után is);
    // beépített játék nélkül a megnyitott elem.
    val soloElement = if (liveOn) targetElement(targetId) else openElement
    val soloVariant = if (liveOn) targetId.takeIf { it.startsWith("secret:") }?.substringAfter(':') else variant
    val visibleLayers: Set<String>? = when (layerMode) {
        "element" -> soloElement?.let { id ->
            EmbeddedGame.layers.filter { id in it.elements }.map { it.id }
                // ereklyefajta választva: a másik fajta rejtve
                .filter { l -> !(l.startsWith("relic:") && soloVariant != null && l != "relic:$soloVariant") }
                .toSet().takeIf { it.isNotEmpty() }
                // mint a játék elem-nézőjében (Gallery): a talaj mindig, és az elem körül az erdő (törzsek, lomb, árnyékfoltok) is látszik –
                // a gömbök, a Követő gömb, a kapuk, az ereklyék és a fekete lyuk nem a semmiben lebegnek; a fények, a pollen és a pára nem
                ?.let { own -> own + soloContext(id).filter { c -> EmbeddedGame.layers.any { it.id == c } } }
        }
        "custom" -> customLayers.takeIf { it.isNotEmpty() }
        else -> null
    }
    LaunchedEffect(visibleLayers, session) { session?.setVisible(visibleLayers) }
    var benchH by remember { mutableStateOf(0) }
    // A 3D nézet jelenete a megnyitott elemhez igazodik; elem nélkül marad az utolsó.
    var sceneKind by remember { mutableStateOf("tree") }
    var resetKey by remember { mutableStateOf(0) }
    LaunchedEffect(open, catalog) {
        val id = open?.takeIf { it.startsWith("el:") }?.removePrefix("el:")
        val el = catalog?.firstOrNull { it.id == id }
        if (el != null) {
            sceneKind = el.scene
            // a játék-nézetben a kamerát az Elemek fül célgombjai mozgatják (lent: pick); itt csak beépített játék nélkül
            val s = session
            if (!liveOn && s != null && !s.running && el.id != "orbs" && el.id != "relics") {
                // a követő gömb bemutatója a menüben (a gömbök és ereklyék változat szerint: lent)
                val shown = if (el.id == "follow") s.showcase("follow") else null
                if (shown != null) { targetId = shown.id; s.focus(shown) }
                else {
                    val want = when (el.scene) { "tree" -> "tree"; "relic" -> "secret"; "gate" -> "gate"; "daygate" -> "daygate"; "hole" -> "hole"; else -> null }
                    val t = want?.let { w -> targets.firstOrNull { it.id == w || it.id.startsWith("$w:") } }
                    if (t != null) { targetId = t.id; s.focus(t) }
                }
            }
        }
    }
    // Gömbök és ereklyék a játék-nézetben: a választott változat (vagy mind) – a gömbök a futó elé kerülnek, az ereklyénél a kamera
    // a választott fajtára áll (a másik fajta a rétegeknél rejtve).
    LaunchedEffect(openElement, variant, session) {
        val s = session ?: return@LaunchedEffect
        if (s.running || liveOn) return@LaunchedEffect
        when (openElement) {
            "orbs" -> s.showcase(variant?.let { "orb:$it" } ?: "orbs")?.let { t -> targetId = t.id; s.focus(t) }
            "relics" -> {
                delay(300)
                val list = runCatching { s.targets() }.getOrDefault(emptyList())
                val t = list.firstOrNull { it.id == "secret:${variant ?: ""}" } ?: list.firstOrNull { it.id.startsWith("secret:") }
                if (t != null) { targetId = t.id; s.focus(t) }
            }
        }
    }
    val uiScope = rememberCoroutineScope()
    // Egy cél kiválasztása az Elemek fülön: ugyanaz, mint korábban a felső gombsor (bemutató, kamera), és alatta az elem számai.
    val pick: (GameTarget) -> Unit = { t ->
        val s = session
        targetId = t.id
        if (s != null && !s.running) {
            val showcase = t.id == "orbs" || t.id == "follow" || t.id.startsWith("orb:")
            if (!showcase) s.clearShowcase()   // az előző elem bemutatója (gömbök, követő) ne maradjon a képen
            val species = t.id.removePrefix("tree:").takeIf { t.id.startsWith("tree:") }?.toIntOrNull()
            if (species != null) {
                // fafajta: tiszta terepen, a kiinduló hely körül (háttérszálon megvárja, amíg a világ ott felépül)
                uiScope.launch {
                    val tt = withContext(Dispatchers.Default) { runCatching { s.findTree(species) }.getOrNull() }
                    s.focus(tt ?: t)
                }
            } else {
                val shown = if (showcase) s.showcase(t.id) else null
                s.focus(shown ?: t)
            }
        }
        // fafajta: a fa-szerkesztő is arra a fajra áll
        t.id.removePrefix("tree:").takeIf { t.id.startsWith("tree:") }?.toIntOrNull()?.let { store.setActiveSpecies(it) }
        open = "el:" + (targetElement(t.id) ?: "atmos")
    }
    // Futás leállítása (■ vagy a Vissza gomb): a játék visszatér a menübe (kilépő áttűnés), aztán az előnézet visszaáll – ugyanaz a cél,
    // a bemutatóval (gömbök, Követő gömb) együtt, a fiók nem nyílik ki.
    val stopRun: () -> Unit = {
        val s = session
        if (s != null) {
            s.stopRun()
            running = false
            uiScope.launch {
                // megvárja, amíg a játék tényleg a menüben van (az áttűnés ~0,9 s), legfeljebb 5 s-ig
                var waited = 0
                while (s.running && waited < 5000) { delay(100); waited += 100 }
                delay(150)
                if (s.running) return@launch
                val list = runCatching { s.targets() }.getOrDefault(emptyList())
                targets = list
                val t = list.firstOrNull { it.id == targetId } ?: list.firstOrNull { it.id == "runner" }
                if (t != null) {
                    val showcase = t.id == "orbs" || t.id == "follow" || t.id.startsWith("orb:")
                    val shown = if (showcase) s.showcase(t.id) else null
                    s.focus(shown ?: t)
                }
            }
        }
    }
    // A szerkesztések a játék élő számaiba; ami csak induláskor olvasódik (háló, shader, világ), annál újraépül a játék-nézet.
    LaunchedEffect(edits, species, embeddedOn, liveOn) {
        if (!liveOn) { GT.clear(); return@LaunchedEffect }
        if (GT.apply(store.allEdits(), liveIndex)) { delay(700); rebuildKey++ }
    }
    // a játék-nézet céljai (kapuk, ereklyék, fekete lyukak a futó körül) és a futás állapota
    LaunchedEffect(session) {
        val s = session ?: return@LaunchedEffect
        // az újraépített játék-nézet ugyanazzal a móddal és napszakkal induljon
        if (s.mode != gameMode) s.setMode(gameMode)
        if (s.timeOfDay != timeOfDay) s.setTimeOfDay(timeOfDay)
        if (s.christmas != xmas) s.setChristmas(xmas)
        delay(600)
        var first = true
        while (true) {
            targets = runCatching { s.targets() }.getOrDefault(emptyList())
            running = s.running
            if (first) {
                // újraépítés után ugyanarra a célra (a kamera helyzete megmarad)
                targets.firstOrNull { it.id == targetId }?.let { t -> if (targetId == "runner" && cam.tx == 0.0 && cam.tz == 0.0) s.focus(t) }
                first = false
            }
            delay(1200)
        }
    }
    // Shader-előnézet: a repó shaderei a szerkesztésekkel; a Shader fülön a kiválasztott fut a 3D nézet helyén.
    val shaderSet: ShaderSet = remember(model, edits) { try { model?.let { findShaderSet(it, edits) } ?: ShaderSet(emptyList(), null) } catch (t: Throwable) { CrashLog.record("shader-keresés", t); ShaderSet(emptyList(), null) } }
    val shaders: List<ShaderProgram> = shaderSet.programs
    var shaderId by remember { mutableStateOf<String?>(null) }
    // A shader-nézet – az elemek jeleneteihez hasonlóan – a fiók bezárása után is megmarad, amíg egy elem fülét nem nyitod meg.
    var showShader by remember { mutableStateOf(false) }
    var realShaders by remember { mutableStateOf(true) }
    LaunchedEffect(open) { if (open == "shader") showShader = true else if (open?.startsWith("el:") == true) showShader = false }
    val shaderOv = remember { mutableStateMapOf<String, Float>() }
    var shaderStatus by remember { mutableStateOf<ShaderStatus?>(null) }
    val prefs = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("studio", 0)
    var powerupShader by remember { mutableStateOf(prefs.getString("powerupShader", null)) }
    val sceneIds = remember(shaders, powerupShader) { setOfNotNull(pickLitProgram(shaders)?.id, pickSpriteProgram(shaders)?.id, pickOrbProgram(shaders)?.id, powerupShader) }
    val shaderUi = ShaderUi(
        shaders, shaderId, { shaderId = it; shaderOv.clear(); shaderStatus = null }, shaderStatus, shaderOv,
        powerupId = powerupShader, onPowerup = { powerupShader = it; prefs.edit().putString("powerupShader", it).apply() }, sceneIds = sceneIds,
    )
    LaunchedEffect(open, shaders) { if (open == "shader" && shaders.none { it.id == shaderId }) shaderId = shaders.firstOrNull()?.id }
    val avail by graph.availableUpdate.collectAsState()
    val dismissed by graph.updateDismissed.collectAsState()
    val status by graph.updateStatus.collectAsState()
    val percent by graph.updatePercent.collectAsState()

    LaunchedEffect(Unit) { store.restore() }
    // a tájékoztató üzenet néhány másodperc után eltűnik (ne takarja a képet); a hibák maradnak, amíg rájuk nem koppintasz
    LaunchedEffect(notice) { if (notice != null) { delay(4500); store.notice.value = null } }
    LaunchedEffect(model) { if (model != null) { delay(4000); store.markStable() } }
    val crash by CrashLog.live.collectAsState()
    var prevCrash by remember { mutableStateOf(CrashLog.last()) }
    // Repó nélkül a fiók magától a „Repó” lapra nyílik: innen indul a munka.
    LaunchedEffect(repo, busy) { if (repo == null && busy == null && open == null) open = "repo" }
    BackHandler(enabled = open != null) { open = null }
    // futás közben a Vissza gomb a futást állítja le (vissza az előnézethez), nem az alkalmazásból lép ki
    BackHandler(enabled = open == null && running) { stopRun() }

    Box(Modifier.fillMaxSize().background(Palette.bg)) {
        val tree = model?.tree
        val spec = remember(sceneKind, model, edits, variant) { try { buildScene(sceneKind, SceneValues(model, edits), variant) } catch (t: Throwable) { CrashLog.record("jelenet", t); buildScene("tree", SceneValues(null, emptyMap())) } }
        val shaderProg = if (showShader) shaders.firstOrNull { it.id == shaderId } else null
        if (model != null && shaderProg == null && liveOn) {
            LiveGameView(rebuildKey, cam, onSession = { session = it }, onTap = { open = null }, modifier = Modifier.fillMaxSize())
            session?.let { StudioPowerFrame(it) }   // a felvett gömb kerete, mint a játékban (Easter egg)
        } else if (model != null && shaderProg != null) {
            ShaderView(shaderProg, shaderOv.toMap(), onStatus = { shaderStatus = it }, onTap = { open = null }, modifier = Modifier.fillMaxSize(), bottomInsetPx = benchH, resetKey = resetKey)
        } else if (model != null) {
            SceneView(spec, if (tree != null && tree.found) species[active] else null, active, shape, tree?.soilBottom ?: false, benchH, resetKey, Modifier.fillMaxSize(), onTap = { open = null }, shaders = shaders, realShaders = realShaders, powerup = shaders.firstOrNull { it.id == powerupShader }, groundProgram = shaderSet.ground, crownModel = if (showCrown) model else null, crownEdits = edits, onCrown = { store.crownStats.value = it })
        } else {
            Viewport(Modifier.fillMaxSize(), onTap = { open = null })
        }
        // Felső sáv: cím, a vezérlők (sortöréssel), a célok egy görgethető sorban, a rétegek (ha nyitva); alatta az üzenetek.
        val adjusting by Adjusting.active.collectAsState()
        val barAlpha by androidx.compose.animation.core.animateFloatAsState(if (adjusting) 0.15f else 1f, label = "bar")
        Column(Modifier.align(Alignment.TopStart).fillMaxWidth().statusBarsPadding().padding(top = 4.dp).graphicsLayer { alpha = barAlpha }) {
            val s = session
            val liveHere = liveOn && shaderProg == null && s != null
            // cím egy sorban, alatta a vezérlők sortöréssel (semmi nem lóg ki a képből), alatta a célok
            Row(
                Modifier.padding(horizontal = 10.dp).clip(RoundedCornerShape(50)).background(Palette.panel.copy(alpha = 0.55f))
                    .horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                // a beépített játék elérhető, de most másik repó van nyitva: egy koppintással át lehet váltani (a módosítások átkerülnek)
                if (EmbeddedGame.available && !embeddedOn && busy == null) DockChip("▶ Játék-nézet", selected = true, onClick = { store.openEmbedded(carry = edits, from = model) })
                if (model != null) {
                    // a beépített játéknál az elem külön is a játék renderelőjével látszik (a többi réteg rejtve), nem a saját előnézettel
                    if (EmbeddedGame.available && embeddedOn && shaderProg == null) ToggleChip(
                        "Elem külön", on = layerMode == "element",
                        onClick = { layerMode = if (layerMode == "element") "all" else "element"; customLayers = emptySet() },
                    )
                    if (shaderProg == null && !liveOn) ToggleChip("Valódi shader", on = realShaders, onClick = { realShaders = !realShaders })
                    DockChip("⟲", selected = false, onClick = {
                        resetKey++
                        if (liveHere && !s!!.running) targets.firstOrNull { it.id == targetId }?.let { t -> s.focus(t) }
                    })
                }
                if (liveHere) {
                    DockChip(if (running) "■" else "▶", selected = running, onClick = { if (running || s!!.running) stopRun() else { s.startRun(); running = true } })
                    val tods = listOf(0f to "Éj", .25f to "Hajnal", .5f to "Nappal", .75f to "Alkony")
                    val tod = tods.minByOrNull { kotlin.math.abs(it.first - timeOfDay) } ?: tods[0]
                    DockChip(tod.second, selected = false, onClick = { timeOfDay = tods[(tods.indexOf(tod) + 1) % tods.size].first; s!!.setTimeOfDay(timeOfDay) })
                    ToggleChip("Xmas", on = xmas, onClick = {
                        xmas = !xmas
                        studioPrefs.edit().putBoolean("xmas", xmas).apply()
                        s!!.setChristmas(xmas)
                    })
                }
            }
            // A rétegek: egy elem (vagy több) külön megnézése; a többi rejtve.
            if (liveHere && layersOpen) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DockChip("Minden", selected = layerMode == "all", onClick = { layerMode = "all"; customLayers = emptySet() })
                    DockChip("Megnyitott elem", selected = layerMode == "element", onClick = { layerMode = "element" })
                    for (l in EmbeddedGame.layers.distinctBy { it.id }) {
                        val on = visibleLayers == null || l.id in visibleLayers
                        ToggleChip(l.label, on = on, onClick = {
                            // a mostani láthatóból indul: koppintás = ki/be
                            val now = visibleLayers ?: EmbeddedGame.layers.map { it.id }.toSet()
                            val next = if (l.id in now) now - l.id else now + l.id
                            customLayers = next
                            layerMode = if (next.isEmpty()) "all" else "custom"
                        })
                    }
                }
            }
            Column(Modifier.padding(horizontal = 14.dp)) {
                busy?.let { Text(it, color = Palette.accent, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) }
                crash?.let { Text("Hiba: $it", color = Palette.danger, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp).clickable { CrashLog.live.value = null }) }
                prevCrash?.let { Text("Előző összeomlás:\n${it.take(700)}", color = Palette.danger, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp).clickable { CrashLog.clear(); prevCrash = null }) }
                error?.let { Text(it, color = Palette.danger, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp).clickable { store.clearMessages() }) }
                notice?.let { Text(it, color = Palette.text, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp).clickable { store.clearMessages() }) }
            }
        }
        Workbench(
            open, { open = if (open == it) null else it }, { open = it }, { open = null }, graph, catalog, shaderUi,
            Modifier.align(Alignment.BottomCenter).onSizeChanged { benchH = it.height },
            liveTargets = if (liveOn && session != null && !running) targets else emptyList(), targetId = targetId, onPick = pick,
            live = liveOn, seeThrough = adjusting,
        )
        val release = avail
        if (release != null && !dismissed) {
            UpdateDialog(release, status, percent, onLater = { graph.dismissUpdate() }, onDownload = { graph.startUpdate() })
        }
    }
}

/** A játék-nézet céljához tartozó stúdió-elem (rétegek, számok); az Erdő (futó) mindent mutat. */
private fun targetElement(id: String): String? = when {
    id == "tree" || id.startsWith("tree:") -> "trees"
    id == "orbs" || id.startsWith("orb:") -> "orbs"
    id == "follow" -> "follow"
    id == "gate" -> "gates"
    id == "daygate" -> "daygates"
    id.startsWith("secret") -> "relics"
    id == "hole" -> "holes"
    else -> null
}

/**
 * "Elem külön": ami az elem mellett látszik, mint a játék elem-nézőjében (Gallery.items rétegei: minden elem a fákkal és az árnyékfoltokkal,
 * a talaj mindig). A fák és a hangulat (pollen, pára) elemnél csak a talaj; a fák rétegei: törzsek, lombozat, árnyékfoltok.
 */
private fun soloContext(element: String): Set<String> = when (element) {
    "orbs", "follow", "gates", "daygates", "relics", "holes" -> setOf("ground", "trees", "crowns", "shadows")
    else -> setOf("ground")
}

/** Be/ki kapcsoló gomb: a felirat mellett egy kis kapcsoló mutatja az állapotot (zöld, jobbra = bekapcsolva). */
@Composable
internal fun ToggleChip(text: String, on: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.heightIn(min = 32.dp).clip(shape).background(Palette.bg.copy(alpha = 0.55f)).border(1.dp, if (on) Palette.accent else Palette.border.copy(alpha = 0.7f), shape)
            .clickable(onClick = onClick).padding(start = 12.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = Palette.text, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        Box(
            Modifier.padding(start = 8.dp).width(28.dp).height(16.dp).clip(shape).background(if (on) Palette.accent else Palette.border),
            contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
        ) { Box(Modifier.padding(2.dp).size(12.dp).clip(shape).background(if (on) Palette.bg else Palette.muted)) }
    }
}

/** A játék módjai magyarul (a GameMode nevei). */
private val MODE_LABELS = mapOf("CLASSIC" to "Klasszikus", "SURVIVE" to "Túlélés", "FREEROAM" to "Szabad", "FOLLOW" to "Követés")

/** A megjeleníthető elemek az Elemek fülön, a többi szám a Kód fülön. */
private val DISPLAY_IDS = listOf("trees", "atmos", "orbs", "relics", "gates", "daygates", "holes", "festive")

/** Üres nézet (rács), amíg nincs betöltött repó vagy nincs benne megjeleníthető jelenet. */
@Composable
private fun Viewport(modifier: Modifier, onTap: () -> Unit) {
    Canvas(modifier.pointerInput(Unit) { detectTapGestures { onTap() } }) {
        drawRect(Brush.verticalGradient(listOf(Palette.bgTop, Palette.bg)))
        val step = 48.dp.toPx()
        var x = 0f
        while (x < size.width) { drawLine(Palette.border, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f); x += step }
        var y = 0f
        while (y < size.height) { drawLine(Palette.border, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f); y += step }
    }
}

@Composable
private fun Workbench(
    open: String?, onSelect: (String) -> Unit, onSet: (String) -> Unit, onClose: () -> Unit, graph: AppGraph, catalog: List<GameElement>?, shaderUi: ShaderUi, modifier: Modifier,
    liveTargets: List<GameTarget> = emptyList(), targetId: String = "", onPick: (GameTarget) -> Unit = {},
    live: Boolean = false, seeThrough: Boolean = false,
) {
    val store = graph.studio
    val model by store.model.collectAsState()
    val edits by store.edits.collectAsState()
    val species by store.species.collectAsState()
    val shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    val maxH = (LocalConfiguration.current.screenHeightDp * 0.5f).dp
    // csúszka húzása közben a fiók átlátszó (a felirat és a csúszka marad), hogy a 3D nézetben látsszon a változás
    val bgAlpha by androidx.compose.animation.core.animateFloatAsState(if (seeThrough) 0.12f else 0.94f, label = "bench")
    val density = LocalDensity.current
    val maxHpx = with(density) { maxH.toPx() }
    val closeAt = with(density) { 72.dp.toPx() }
    // A fiók tetejénél megfogva lefelé húzható: a fiók magassága a húzás mértékével csökken, elég messzire (vagy gyorsan) húzva bezárul.
    var drag by remember { mutableStateOf(0f) }
    LaunchedEffect(open) { drag = 0f }
    val dragState = rememberDraggableState { d -> drag = (drag + d).coerceIn(-maxHpx, maxHpx) }
    // Nyitáskor a fiók csak a választósorig nyílik (a csúszkák nem takarják a 3D nézetet); felfelé húzva (vagy a fogantyúra koppintva)
    // nyílik ki teljesen, lefelé húzva vissza a választósorig, majd bezárul.
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(open == null) { if (open == null) expanded = false }
    val peekPx = with(density) { 60.dp.toPx() }
    val expandAt = with(density) { 40.dp.toPx() }
    // Két fül: az Elemek (amit a játékban látsz) és a Kód (minden más szám); mindkettőben belső választósor van.
    val display = remember(catalog) { DISPLAY_IDS.mapNotNull { id -> catalog?.firstOrNull { it.id == id } } }
    // beépített játéknál a Kód fülön minden szám (a fák, gömbök, napkapuk shader-számai is), az Elemek fülön a célok
    val code = remember(catalog, live) { if (live) catalog.orEmpty() else catalog?.filter { it.id !in DISPLAY_IDS }.orEmpty() }
    val elId = open?.takeIf { it.startsWith("el:") }?.removePrefix("el:")
    // a játék-nézetben a követő gömb is az Elemek fül célja
    val onDisplay = elId != null && (elId in DISPLAY_IDS || (liveTargets.isNotEmpty() && elId == "follow"))
    val onCode = open == "search" || (elId != null && elId !in DISPLAY_IDS)
    var lastDisplay by remember { mutableStateOf("trees") }
    var lastCode by remember { mutableStateOf("search") }
    LaunchedEffect(open) {
        if (onDisplay && elId != null) lastDisplay = elId
        if (open == "search") lastCode = "search" else if (onCode && elId != null) lastCode = "el:$elId"
    }
    Column(modifier.fillMaxWidth().clip(shape).background(Palette.panel.copy(alpha = bgAlpha)).border(1.dp, Palette.border.copy(alpha = if (seeThrough) 0.3f else 1f), shape).navigationBarsPadding()) {
        if (open != null) {
            Column(
                Modifier.fillMaxWidth().heightIn(max = maxH).clipToBounds().layout { m, c ->
                    val p = m.measure(c)
                    // választósor nélküli füleknél (Repó, Változások, Frissítés) nincs mit félig mutatni: rögtön teljes
                    val full = expanded || !(onDisplay || onCode)
                    val base = if (full) p.height.toFloat() else min(p.height.toFloat(), peekPx)
                    layout(p.width, (base - drag).coerceIn(0f, p.height.toFloat()).toInt()) { p.place(0, 0) }
                },
            ) {
                Box(
                    Modifier.fillMaxWidth().height(20.dp).draggable(
                        state = dragState,
                        orientation = Orientation.Vertical,
                        onDragStopped = { velocity ->
                            val canPeek = onDisplay || onCode
                            when {
                                // felfelé: teljesen ki
                                drag < -expandAt || velocity < -1200f -> { expanded = true; drag = 0f }
                                // lefelé a teljes fiókból: vissza a választósorig
                                (drag > closeAt || velocity > 1200f) && expanded && canPeek -> { expanded = false; drag = 0f }
                                drag > closeAt || velocity > 1200f -> {
                                    animate(drag, maxHpx, animationSpec = tween(160)) { v, _ -> drag = v }
                                    onClose()
                                }
                                else -> animate(drag, 0f, animationSpec = tween(160)) { v, _ -> drag = v }
                            }
                        },
                    ).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { expanded = !expanded },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.width(36.dp).height(4.dp).clip(RoundedCornerShape(50)).background(Palette.border))
                }
                if (onDisplay || onCode) {
                    // a gombsor görgetése megmarad a fiók becsukása után is
                    Row(Modifier.fillMaxWidth().horizontalScroll(PanelMemory.row(if (onDisplay) "display" else "code")).padding(horizontal = 10.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (onDisplay && liveTargets.isNotEmpty()) {
                            // a játék-nézet céljai (korábban a felső gombsor): a kamera rájuk áll, alattuk az elem számai
                            liveTargets.forEach { t -> DockChip(t.label, selected = t.id == targetId, onClick = { onPick(t) }) }
                        } else if (onDisplay) {
                            display.forEach { el -> DockChip(el.short, selected = elId == el.id, onClick = { onSet("el:${el.id}") }) }
                        } else {
                            DockChip("Keresés", selected = open == "search", onClick = { onSet("search") })
                            code.forEach { el -> DockChip(el.short, selected = elId == el.id, onClick = { onSet("el:${el.id}") }) }
                        }
                    }
                }
                when {
                    open == "repo" -> RepoPanel(graph)
                    open == "update" -> UpdatePanel(graph)
                    open == "changes" -> ChangesPanel(graph)
                    open == "shader" -> {
                        if (model != null) ShaderPanel(model!!, shaderUi, edits, store)
                    }
                    open == "search" -> {
                        if (model != null && catalog != null) SearchPanel(model!!, catalog, edits, store)
                    }
                    open.startsWith("el:") -> {
                        val el = catalog?.firstOrNull { it.id == open.removePrefix("el:") }
                        if (el != null && model != null) ElementPanel(model!!, el, edits, store, showVariants = liveTargets.isEmpty()) else Text("Nincs ilyen elem.", color = Palette.muted, modifier = Modifier.padding(20.dp))
                    }
                }
            }
        }
        // Fülválasztó: lapozás és keret nélkül, egyenlő szélességű fülek; a becsukott fióknál is világít az a fül, amelyikben voltál
        val tab = when { open == null -> null; open == "repo" -> "repo"; onDisplay -> "display"; onCode -> "code"; open == "changes" -> "changes"; open == "shader" -> "shader"; open == "update" -> "update"; else -> null }
        var lastTab by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(tab) { if (tab != null) lastTab = tab }
        val lit = tab ?: lastTab
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
            val n = if (model != null) edits.size + treeChangedCount(model!!.tree, species) else 0
            val tabs = buildList {
                add(Triple("repo", "Repó", "repo"))
                if (display.isNotEmpty()) add(Triple("display", "Elemek", "el:$lastDisplay"))
                if (catalog != null) add(Triple("code", "Kód", lastCode))
                if (model != null) add(Triple("changes", if (n > 0) "Változások $n" else "Változások", "changes"))
                if (!live && shaderUi.programs.isNotEmpty()) add(Triple("shader", "Shader", "shader"))
                add(Triple("update", "Frissítés", "update"))
            }
            for ((key, label, target) in tabs) {
                TabItem(label, lit = lit == key, open = tab == key, modifier = Modifier.weight(if (key == "changes") 1.35f else 1f)) {
                    if (tab == key) onClose() else onSelect(target)
                }
            }
        }
    }
}

/** Keret nélküli fül: a választott (vagy becsukott fióknál az utoljára nyitott) fül világít. */
@Composable
private fun TabItem(text: String, lit: Boolean, open: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(12.dp))
            .then(if (lit) Modifier.background(Palette.accent.copy(alpha = if (open) 0.22f else 0.14f)) else Modifier)
            .clickable(onClick = onClick).padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, color = if (lit) Palette.accent else Palette.muted, fontSize = 12.5.sp, maxLines = 1, softWrap = false,
            fontWeight = if (lit) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
internal fun DockChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.heightIn(min = 32.dp).clip(shape)
            .then(if (selected) Modifier.background(Palette.accent) else Modifier.background(Palette.bg.copy(alpha = 0.55f)).border(1.dp, Palette.border.copy(alpha = 0.7f), shape))
            .clickable(onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (selected) Palette.bg else Palette.text, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun RepoPanel(graph: AppGraph) {
    val store = graph.studio
    val repo by store.repo.collectAsState()
    val model by store.model.collectAsState()
    val edits by store.edits.collectAsState()
    val busy by store.busy.collectAsState()
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) store.openRepo(uri) }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri -> if (uri != null) store.export(uri) }
    val patchLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-diff")) { uri -> if (uri != null) store.exportPatch(uri) }
    val revertLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-diff")) { uri -> if (uri != null) store.exportPatch(uri, revert = true) }
    val embeddedOn by store.embedded.collectAsState()
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Text("Repó", color = Palette.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        if (EmbeddedGame.available) {
            Text(
                "Beépített játék: ${EmbeddedGame.repo}" + (if (EmbeddedGame.version.isNotEmpty()) " ${EmbeddedGame.version}" else "") +
                    (if (EmbeddedGame.sha.isNotEmpty()) " (${EmbeddedGame.sha.take(7)})" else "") +
                    if (embeddedOn) " · betöltve, a 3D nézet maga a játék" else " · nincs betöltve (most egy másik repó van nyitva, a 3D nézet csak előnézet)",
                color = Palette.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp),
            )
        }
        val r = repo
        if (r == null) {
            Text("Nyisd meg a játék repóját ZIP-ként (pl. a GitHubról letöltött woodland-weave-run-main.zip). A stúdió megkeresi a Kotlin kódban a hangolható számokat.", color = Palette.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        } else {
            Text("${r.name} · ${model?.files?.size ?: 0} Kotlin fájl · ${model?.lits?.size ?: 0} szám · ${edits.size} módosított érték", color = Palette.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton(if (r == null) "Repó megnyitása (ZIP)" else "Másik repó megnyitása", enabled = busy == null, outline = r != null, onClick = { openLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) })
            if (r != null) ActionButton("Módosított ZIP mentése", enabled = busy == null, onClick = { saveLauncher.launch("${r.name}-studio.zip") })
        }
        if (r != null) Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton("Patch mentése", enabled = busy == null, onClick = { patchLauncher.launch("${r.name}-studio.patch") })
            ActionButton("Visszaállító patch", outline = true, enabled = busy == null, onClick = { revertLauncher.launch("${r.name}-revert.patch") })
        }
        if (EmbeddedGame.available && !embeddedOn) Row(Modifier.padding(top = 8.dp)) {
            ActionButton("Beépített játék betöltése", outline = true, enabled = busy == null, onClick = { store.openEmbedded() })
        }
    }
}

@Composable
internal fun UpdatePanel(graph: AppGraph) {
    val check by graph.updateCheck.collectAsState()
    val avail by graph.availableUpdate.collectAsState()
    val status by graph.updateStatus.collectAsState()
    val percent by graph.updatePercent.collectAsState()
    val downloading = status == UpdateStatus.DOWNLOADING
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Text("Frissítés", color = Palette.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text("Telepített verzió: ${graph.updater.installedVersionName()}", color = Palette.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        val line = when {
            downloading -> "Letöltés…${percent?.let { " $it%" } ?: ""}"
            status == UpdateStatus.PERMISSION -> "Engedélyezd a telepítést a GameStudio számára, majd koppints újra a Letöltésre."
            avail != null -> "Új verzió érhető el: ${avail?.version}"
            check == UpdateCheck.CHECKING -> "Keresés…"
            check == UpdateCheck.LATEST -> "A legfrissebb verziót használod."
            check == UpdateCheck.ERROR -> "A frissítés keresése nem sikerült."
            else -> "Az app induláskor és előtérbe lépéskor magától keres új verziót."
        }
        Text(line, color = if (check == UpdateCheck.ERROR) Palette.danger else Palette.text, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (avail != null && check != UpdateCheck.CHECKING) {
                ActionButton(if (downloading) "Letöltés…${percent?.let { " $it%" } ?: ""}" else "Letöltés", enabled = !downloading, onClick = { graph.updateDismissed.value = true; graph.startUpdate() })
            } else {
                ActionButton("Keresés", outline = true, enabled = check != UpdateCheck.CHECKING, onClick = { graph.checkForUpdate(true) })
            }
        }
    }
}

@Composable
private fun UpdateDialog(release: AppRelease, status: UpdateStatus, percent: Int?, onLater: () -> Unit, onDownload: () -> Unit) {
    val busy = status == UpdateStatus.DOWNLOADING
    val shape = RoundedCornerShape(20.dp)
    Dialog(onDismissRequest = onLater, properties = DialogProperties(dismissOnBackPress = !busy, dismissOnClickOutside = !busy)) {
        Column(Modifier.clip(shape).background(Color(0xFF101B31)).border(1.dp, Palette.border, shape).padding(20.dp)) {
            Text("Új frissítés elérhető", color = Palette.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text("Verzió: ${release.version}", color = Palette.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            val note = when {
                busy -> "Letöltés…${percent?.let { " $it%" } ?: ""}"
                status == UpdateStatus.PERMISSION -> "Engedélyezd a telepítést a GameStudio számára, majd koppints újra a Letöltésre."
                else -> "A letöltés után a rendszer telepítője kéri a megerősítést."
            }
            Text(note, color = Palette.text, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp))
            Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                ActionButton("Később", outline = true, enabled = !busy, onClick = onLater)
                ActionButton("Letöltés", enabled = !busy, onClick = onDownload)
            }
        }
    }
}

@Composable
internal fun ActionButton(text: String, onClick: () -> Unit, enabled: Boolean = true, outline: Boolean = false) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier.alpha(if (enabled) 1f else 0.5f).heightIn(min = 44.dp).clip(shape)
            .then(if (outline) Modifier.border(1.dp, Palette.border, shape) else Modifier.background(Palette.accent))
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (outline) Palette.text else Palette.bg, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}
