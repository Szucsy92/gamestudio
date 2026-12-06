package hu.gamestudio.app.studio

/**
 * A játék elemei, ahogy a játékos látja őket (fák, kapuk, gömbök, ég, hang, felület …), mindegyik alatt a kódban hozzá
 * tartozó ÖSSZES szám, kódszakaszonként csoportosítva. A besorolás a repó szakaszaiból (fájl, osztály/függvény, állandó
 * neve) történik, így semmi sem marad ki és semmi sincs egyetlen nagy listában. A sorok címkéi a kódból származnak:
 * a névvel adott állandók magyar neve, a függvényhívás paraméterének neve (a repó saját függvényeinek fejlécéből), a
 * sor szövege mellette látszik.
 */
class GameElement(
    val id: String,
    val label: String,
    val short: String,
    /** A 3D nézet jelenete: tree, orb, relic, gate, daygate, hole, lights, atmos vagy world. */
    val scene: String,
    val groups: List<Group>,
)

private class Def(val id: String, val label: String, val short: String, val scene: String)

private val DEFS = listOf(
    Def("trees", "Fák", "Fák", "tree"),
    Def("ground", "Talaj és világ", "Talaj", "world"),
    Def("sky", "Ég, nap és hold", "Ég", "world"),
    Def("light", "Fények és árnyékok", "Fények", "world"),
    Def("atmos", "Köd, pollen és pára", "Pollen", "atmos"),
    Def("orbs", "Power-up gömbök", "Gömbök", "orb"),
    Def("follow", "Követő gömb", "Követő", "orb"),
    Def("relics", "Ereklyék", "Ereklyék", "relic"),
    Def("gates", "Kapuk", "Kapuk", "gate"),
    Def("daygates", "Nap kapu és portál", "Nap kapu", "daygate"),
    Def("holes", "Fekete lyuk és féreglyuk", "Fekete lyuk", "hole"),
    Def("festive", "Erdei fények és karácsony", "Erdei fények", "lights"),
    Def("runner", "Futó, kamera és irányítás", "Futó", "world"),
    Def("render", "Rajzolás és megjelenítés", "Rajzolás", "world"),
    Def("fx", "Utófeldolgozás és minőség", "Utófeldolgozás", "world"),
    Def("sprites", "Sprite-ok és textúrák", "Sprite-ok", "world"),
    Def("meshes", "Alakzatok (hálók)", "Alakzatok", "world"),
    Def("audio", "Hang és haptika", "Hang", "world"),
    Def("ui", "Felület és beállítások", "Felület", "world"),
    Def("other", "Egyéb", "Egyéb", "world"),
)

private class Rule(val el: String, val file: Regex?, val sec: Regex?, val decl: Regex?)

private fun r(el: String, file: String? = null, sec: String? = null, decl: String? = null) =
    Rule(el, file?.let { Regex("^($it)$") }, sec?.let { Regex("^($it)$") }, decl?.let { Regex("^($it)$") })

/** Elsőként illeszkedő szabály dönt. A szakasz a `l.section` ("GameRenderer.draw", "Shaders.postFs", "Visuals.GateRing"). */
private val RULES: List<Rule> = listOf(
    // a játék saját, elemenkénti blokkjai
    r("orbs", sec = "Visuals\\.(OrbSphere|OrbHalo)"),
    r("relics", sec = "Visuals\\.Relic"),
    r("gates", sec = "Visuals\\.GateRing"),
    r("daygates", sec = "Visuals\\.DayGate"),
    r("holes", sec = "Visuals\\.BlackHole"),
    r("festive", sec = "Visuals\\.ForestLights"),
    r("atmos", sec = "Visuals\\.(Pollen|Mist)"),
    // Simulation: névvel adott állandók előtag szerint
    r("follow", "Simulation.kt", "Simulation", "FOLLOW_.*|SURVIVE_ORB_.*|INTRO_.*|SURVIVE_NUDGE_.*"),
    r("follow", "OrbDrone.kt"),   // a Követő gömb zúgása (hangerő, irány, a lökés)
    r("relics", "Simulation.kt", "Simulation", "SECRET_.*|SPIRAL_SHARE"),
    r("gates", "Simulation.kt", "Simulation", "GATE_.*|SURVIVE_.*|LIGHTS_DIE|DARK_PAUSE"),
    r("daygates", "Simulation.kt", "Simulation", "DAYGATE_.*"),
    r("holes", "Simulation.kt", "Simulation", "HOLE_.*|WARP_.*"),
    r("orbs", "Simulation.kt", "Simulation", "POWERUP_.*|FREEZER_.*|SHOCKWAVE_.*|BOOST_.*"),
    r("trees", "Simulation.kt", "Simulation", "TREE_.*"),
    r("ground", "Simulation.kt", "Simulation", "CELL|RADIUS|FOG_END"),
    r("runner", "Simulation.kt", "Simulation"),
    r("runner", "Simulation.kt", "Tuning"),
    // Simulation: függvények
    r("follow", "Simulation.kt", "Simulation\\.(stepFollowOrb|orbDart|orbFreeRun|orbEscape|orbClearance|keepOrbOutOfTrunks.*|followCurve|introEval|placeIntroOrb|nudgeIntroOrb|restartLoopWindow|orbCatchable|orbCloseness|placeSurviveOrb|nextSurviveSide|introNudgeSpring|introForecastLead)"),
    r("orbs", "Simulation.kt", "Simulation\\.(placePowerUp|collectPowerUp|shockwave.*|inShockwave|sweepShockwave)"),
    r("relics", "Simulation.kt", "Simulation\\.secretsAround"),
    r("gates", "Simulation.kt", "Simulation\\.(gatesAround|passGate|surviveStage)"),
    r("daygates", "Simulation.kt", "Simulation\\.(dayGatesAround|enterDayGate|stepDive)"),
    r("sky", "Simulation.kt", "Simulation\\.(cyclePos|contrastingDay)"),
    r("holes", "Simulation.kt", "Simulation\\.(holesAround|holeExit|enterHole|warpEnvelope|exitWarp)"),
    r("trees", "Simulation.kt", "Simulation\\.treesAround|Simulation\\.treeCollisionRadii"),
    r("festive", "Simulation.kt", "Simulation\\.forestLightsAround"),
    r("ground", "Simulation.kt", "Simulation\\.(groundHeight|levelOf|hash|free|freeSpot)"),
    r("runner", "Simulation.kt"),
    // GameRenderer: állandók
    r("trees", "GameRenderer.kt", "GameRenderer", "CROWN_.*|K_.*|MAX_PROPS|SHAPES|KINDS|TREE_.*"),
    r("light", "GameRenderer.kt", "GameRenderer", "SHADOW_.*"),
    r("festive", "GameRenderer.kt", "GameRenderer", "XMAS_.*|bForestLights"),
    r("ground", "GameRenderer.kt", "GameRenderer", "GROUND_STEP"),
    r("runner", "GameRenderer.kt", "GameRenderer", "FOV"),
    r("gates", "GameRenderer.kt", "GameRenderer", "GATE_MAX|gateBuf|dayGateBuf"),
    r("atmos", "GameRenderer.kt", "GameRenderer", "bPollenGlow|bMist"),
    r("orbs", "GameRenderer.kt", "GameRenderer", "bOrbHalo"),
    r("holes", "GameRenderer.kt", "GameRenderer", "bHoleGlow|bWarpSpores|WORM_COUNTS"),
    r("sprites", "GameRenderer.kt", "GameRenderer", "SHEET_N|RING_N"),
    r("render", "GameRenderer.kt", "GameRenderer"),
    // GameRenderer: függvények
    r("trees", "GameRenderer.kt", "GameRenderer\\.(treeProp|rebuildProps|farCrownKind|fillInstances|forest|rebuildTierMeshes)"),
    r("sky", "GameRenderer.kt", "GameRenderer\\.(computeSky|saturate|clockHours)"),
    r("light", "GameRenderer.kt", "GameRenderer\\.(updateLocalLights|shadowPass|pickOccluders)"),
    r("ground", "GameRenderer.kt", "GameRenderer\\.ground"),
    r("holes", "GameRenderer.kt", "GameRenderer\\.(holeBox|holeScreen|drawBlackHoles|buildBlackHoleGlow|drawWarpSpores)"),
    r("daygates", "GameRenderer.kt", "GameRenderer\\.(drawPortalSky|portalGateFor|drawDayGates|buildDayGateGlow)"),
    r("gates", "GameRenderer.kt", "GameRenderer\\.(drawLandmarks|buildGateGlow|gateScreen)"),
    r("relics", "GameRenderer.kt", "GameRenderer\\.(drawRelics|drawFairyRing|buildRelicSprites|relicAge|relicShown|fairyPos|paintSpores|emitSpores|emit|put)"),
    r("orbs", "GameRenderer.kt", "GameRenderer\\.(drawFlowOrbs|orbMesh|buildOrbHalos|shockMatrix|followShock|pickupK|followOrbY)"),
    r("festive", "GameRenderer.kt", "GameRenderer\\.(buildForestLights|buildXmasLights|buildSnow|snowSpot|christmasOn)"),
    r("atmos", "GameRenderer.kt", "GameRenderer\\.(buildPollen|buildMist)"),
    r("sprites", "GameRenderer.kt", "Sprites.*|GameRenderer\\.(beginSprites|drawSprites|rebuildSpriteTextures)"),
    r("render", "GameRenderer.kt"),
    // GameEngine, Effects, PostFx, Quality
    r("runner", "GameEngine.kt", "GameEngine\\.updateCamera|CameraPose"),
    r("atmos", "GameEngine.kt", "GameEngine\\.refreshForestPollen|GameEngine", "FOREST_POLLEN_COUNT"),
    r("orbs", "GameEngine.kt", "GameEngine\\.(updateOrbs|onPowerUp|onPowerUpEnd)"),
    r("relics", "GameEngine.kt", "GameEngine\\.onSecret"),
    r("ui", "GameEngine.kt", "UiState|GameEngine\\.(applySettings|publish)"),
    r("runner", "GameEngine.kt"),
    r("gates", "Effects.kt", "gateSpring|Effects\\.gateSpring"),
    r("fx", "Effects.kt"),
    r("fx", "PostFx.kt"),
    r("trees", "Quality.kt", "Features", "crownNearDetail|crownFarDetail|lodBias"),
    r("light", "Quality.kt", "Features", "shadowRes|shadowExtent"),
    r("atmos", "Quality.kt", "Features", "fogFarScale|fogDensity|lampSoft"),
    r("fx", "Quality.kt"),
    // Shaderek
    r("sky", "Shaders.kt", "Shaders\\.SUN_GAP_FN"),
    r("trees", "Shaders.kt", "Shaders\\.WIND_FN"),
    r("light", "Shaders.kt", "Shaders\\.(LIT_FS|LIT_VS|SHADOW_VS|GROUND_VS)"),
    r("daygates", "Shaders.kt", "Shaders\\.PORTAL_SKY_.*"),
    r("sprites", "Shaders.kt", "Shaders\\.SPRITE_.*"),
    r("orbs", "Shaders.kt", "Shaders\\.ORB_.*"),
    r("fx", "Shaders.kt"),
    // Meshes
    r("trees", "Meshes.kt", "Geo\\.(tree.*|TreeShape.*|trunk|root|branch|lineAt|limbRadiusAt|crownRadius|insideLobe|pruneBuriedCrowns|crown|sweptTube|finishTube|mergeTreeParts|gridNormals|rotateOnto|SurfaceBuilder.*|add)"),
    r("trees", "Meshes.kt", "Geo", "TREE_.*"),
    r("ground", "Meshes.kt", "Geo\\.groundGrid"),
    r("meshes", "Meshes.kt"),
    // színek: a paletta neve szerint
    r("sky", "Palette.kt", "Palette", "fog|moon|dayFog|daySky|dayFogLight|daySkyLight|dayMoon|sunDawn|sunDay|sunDusk"),
    r("trees", "Palette.kt", "Palette", "trunk|crown"),
    r("ground", "Palette.kt", "Palette", "ground"),
    r("atmos", "Palette.kt", "Palette", "pollen|pollenWarm|pollenDay"),
    r("festive", "Palette.kt", "Palette", "snow|xmasFog|xmasSky|bulbs|lamp|green|purple|lavender|lemon"),
    r("daygates", "Palette.kt", "Palette", "portal"),
    r("holes", "Palette.kt", "Palette", "ember|pursuer|blood"),
    r("orbs", "Palette.kt", "Palette", "freezer|ghost|shock|boost|ghostGlow|freezerVeil|ghostVeil|shockVeil|boostVeil"),
    r("follow", "Palette.kt", "Palette", "followOrb|followVeil"),
    r("relics", "Palette.kt", "Palette", "secret|fairy|spiralTrio|odd"),
    r("sprites", "Palette.kt"),
    // SkyLight, ShadowMap, TiltSensor
    r("sky", "SkyLight.kt"),
    r("light", "ShadowMap.kt"),
    r("runner", "TiltSensor.kt"),
    // hang, haptika, felület
    r("audio", "ForestAudio.kt"),
    r("audio", "Haptics.kt"),
    r("ui", "ForestUi.kt"),
    // a fejlesztői fül „milyen gyakran fordul elő” értékei az elemekhez tartoznak
    r("orbs", "SettingsRepo.kt", "DevTuning", "freezer|ghost|shockwave|boost"),
    r("daygates", "SettingsRepo.kt", "DevTuning", "dayGates"),
    r("gates", "SettingsRepo.kt", "DevTuning", "surviveGates"),
    r("holes", "SettingsRepo.kt", "DevTuning", "blackHoles"),
    r("relics", "SettingsRepo.kt", "DevTuning", "secrets"),
    r("daygates", "SettingsRepo.kt", decl = "DEFAULT_DAY_GATES"),
    r("ui", "SettingsRepo.kt"),
    r("ui", "MainActivity.kt"),
    r("ui", "GameView.kt"),
    r("ui", "GlassState.kt"),
    r("sprites", "GlUtil.kt"),
    r("meshes", "Mat.kt"),
    r("daygates", "PortalTarget.kt"),
    r("other", "Updater.kt"),
)

private fun elementOf(l: Literal): String {
    val leaf = l.file.substringAfterLast('/')
    for (rule in RULES) {
        if (rule.file != null && !rule.file.matches(leaf)) continue
        if (rule.sec != null && !rule.sec.matches(l.section)) continue
        if (rule.decl != null && !rule.decl.matches(l.declBase ?: "")) continue
        return rule.el
    }
    return "other"
}

// ---- nevek

/** "buildRelicSprites" → "Build relic sprites". */
fun humanizeFun(name: String): String {
    val spaced = name.replace(Regex("([a-z0-9])([A-Z])"), "\$1 \$2").replace("_", " ").trim().lowercase()
    return if (spaced.isEmpty()) name else spaced.substring(0, 1).uppercase() + spaced.substring(1)
}

private val PARAM_WORDS = mapOf(
    "px" to "hely x", "py" to "hely y", "pz" to "hely z", "lx" to "hely x", "ly" to "hely y", "lz" to "hely z",
    "tx" to "hely x", "ty" to "hely y", "tz" to "hely z",
    "rx" to "forgatás x", "ry" to "forgatás y", "rz" to "forgatás z", "ex" to "forgatás x", "ey" to "forgatás y", "ez" to "forgatás z",
    "sx" to "méret x", "sy" to "méret y", "sz" to "méret z",
    "alpha" to "áttetszőség", "rough" to "érdesség", "metal" to "fémesség", "emissive" to "fénylés", "ek" to "fénylés erőssége",
    "fogOn" to "köd hatása", "uvx" to "textúra x", "uvy" to "textúra y", "ns" to "textúra-zaj",
)

private val FUN_DEF = Regex("\\bfun\\s+(?:<[^>]*>\\s*)?(?:[\\w.]+\\.)?(\\w+)\\s*\\(")

/** A repó függvényeinek paraméternevei (név → sorrendben), a hívások argumentumainak elnevezéséhez. */
private fun signatures(model: Model): Map<String, List<String>> {
    val out = HashMap<String, List<String>>()
    for (f in model.files.values) {
        for (m in FUN_DEF.findAll(f.src)) {
            val name = m.groupValues[1]
            if (name in out) continue
            var i = m.range.last + 1
            var depth = 1
            val sb = StringBuilder()
            while (i < f.src.length && depth > 0 && sb.length < 600) {
                val c = f.src[i]
                if (c == '(') depth++ else if (c == ')') { depth--; if (depth == 0) break }
                sb.append(c)
                i++
            }
            val names = ArrayList<String>()
            var d = 0
            var cur = StringBuilder()
            fun flush() {
                val part = cur.toString()
                val id = Regex("^\\s*(?:(?:vararg|val|var|noinline|crossinline)\\s+)*(\\w+)\\s*:").find(part)?.groupValues?.get(1)
                if (id != null) names.add(id)
                cur = StringBuilder()
            }
            for (c in sb) {
                if (c == '(' || c == '<' || c == '[' || c == '{') d++
                if (c == ')' || c == '>' || c == ']' || c == '}') d--
                if (c == ',' && d == 0) flush() else cur.append(c)
            }
            flush()
            if (names.isNotEmpty()) out[name] = names
        }
    }
    return out
}

private fun paramLabel(p: String): String = PARAM_WORDS[p] ?: humanizeIdent(p).lowercase()

private val MATH_FNS = setOf("sin", "cos", "tan", "pow", "sqrt", "min", "max", "abs", "coerceIn", "coerceAtLeast", "coerceAtMost", "floor", "ceil", "round", "hypot", "atan2", "exp", "smoothstep", "mix", "toFloat", "toDouble", "toInt")

/** Csak a Simulation szakaszra érvényes nevek: máshol (pl. Visuals.GateRing.RADIUS) az általános név kell. */
private val SIM_ONLY_LABELS = setOf("RADIUS", "CELL", "FOG_END")

private fun labelOf(l: Literal, key: String): Pair<String, String?>? =
    if (key in SIM_ONLY_LABELS && l.section != "Simulation") null else LABELS[key]

private fun declLabel(l: Literal): Pair<String, String?> {
    val decl = l.decl!!
    val lab = labelOf(l, decl) ?: labelOf(l, l.declBase ?: "")
    if (lab != null) {
        val base = l.declBase
        val label = if (base != null && decl != base && labelOf(l, base) != null && labelOf(l, decl) == null) "${lab.first} (${decl.substring(base.length)})" else lab.first
        return Pair(label, lab.second)
    }
    return Pair(humanizeIdent(decl), null)
}

/** Egy függvényen belüli (névtelen) szám címkéje: a hívott függvény paraméterének neve, vagy a kód szerinti hely. */
private fun inlineLabel(model: Model, sigs: Map<String, List<String>>, l: Literal): String {
    val f = model.files[l.file] ?: return "${l.line}. sor"
    val frames = callContext(f.src, l.start)
    val first = frames.firstOrNull()
    if (first != null) {
        if (first.name != null) return paramLabel(first.name) + " · " + first.fn
        val names = sigs[first.fn]
        if (names != null && first.arg - 1 < names.size) return paramLabel(names[first.arg - 1]) + " · " + first.fn
        if (first.fn in MATH_FNS && frames.size > 1) {
            val outer = frames[1]
            val on = sigs[outer.fn]
            if (on != null && outer.arg - 1 < on.size) return paramLabel(on[outer.arg - 1]) + " · " + first.fn + " · " + outer.fn
            return "${first.fn} #${first.arg} · ${outer.fn}"
        }
        return "${first.fn} #${first.arg}"
    }
    val before = f.src.substring(maxOf(0, l.start - 40), l.start).substringAfterLast('\n')
    val assign = Regex("(?:val|var)\\s+(\\w+)\\s*(?::[^=]+)?=").find(before)?.groupValues?.get(1)
    return if (assign != null) humanizeIdent(assign).lowercase() else "${l.line}. sor"
}

private fun sectionGroupLabel(l: Literal): Pair<String, Int> {
    val leaf = l.file.substringAfterLast('/').removeSuffix(".kt")
    val last = l.section.substringAfterLast('.')
    val objectLevel = last.isNotEmpty() && last[0].isUpperCase()
    return when {
        l.glsl -> Pair("Shader · $last", 2)
        objectLevel && l.section.contains('.') -> Pair("$leaf · ${humanizeObject(l.section)}", 0)
        objectLevel -> Pair("$leaf · állandók", 0)
        else -> Pair("$leaf · ${humanizeFun(last)}", 1)
    }
}

/** A katalógus: elemenként csoportok (szakaszonként), soronként egy szám. A fa-szerkesztő tömbjei kimaradnak (azokat a Fák panel adja). */
fun buildGameCatalog(model: Model): List<GameElement> {
    val sigs = signatures(model)
    val treeIds = HashSet<String>()
    model.tree.ids.values.forEach { treeIds.addAll(it) }
    val lines = HashMap<String, List<String>>()
    class Bucket(val label: String, val rank: Int, val rows: MutableList<Row> = ArrayList())
    val byEl = LinkedHashMap<String, LinkedHashMap<String, Bucket>>()
    for (f in model.files.values) {
        val fileLines = lines.getOrPut(f.path) { f.src.split("\n") }
        for (l in f.byStart.values) {
            if (l.id in treeIds) continue
            val el = elementOf(l)
            val (glabel, rank) = sectionGroupLabel(l)
            val bucket = byEl.getOrPut(el) { LinkedHashMap() }.getOrPut("${f.path}::${l.section}::${l.glsl}") { Bucket(glabel, rank) }
            val label: String
            var unit: String? = null
            if (l.decl != null && !l.inFunction) {
                val d = declLabel(l)
                label = d.first; unit = d.second
            } else label = inlineLabel(model, sigs, l)
            val base = rowFor(l, label, unit)
            val hint = hintForLines(fileLines, l.line, l.stmtLine)
            bucket.rows.add(base.copy(hint = hint))
        }
    }
    return DEFS.mapNotNull { d ->
        val buckets = byEl[d.id]
        if (buckets == null || buckets.isEmpty()) {
            if (d.id == "trees" && model.tree.found) GameElement(d.id, d.label, d.short, d.scene, emptyList()) else null
        } else {
            val groups = buckets.entries.withIndex().sortedWith(compareBy({ it.value.value.rank }, { it.index }))
                .map { (_, e) -> Group("gc:${d.id}:${e.key}", "${e.value.label} · ${e.value.rows.size}", e.value.rows) }
            GameElement(d.id, d.label, d.short, d.scene, groups)
        }
    }
}
