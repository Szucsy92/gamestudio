// GENERÁLT FÁJL – ne szerkeszd kézzel. Forrás: android/tools/gen-studio-data.ts (src/tree/params.ts).
package hu.gamestudio.app.studio

/** A fa minden hangolható értéke; a sorrend a TS PARAM_KEYS sorrendje. */
enum class PK { height, heightRand, trunkScale, trunkRadius, trunkTaper, footHeight, footFlare, lean, sway, rootCount, rootLength, rootLenMin, rootLenRand, rootStubChance, rootStubScale, rootHMin, rootHRand, rootSteepMin, rootSteepRand, rootWidth, rootAngle, rootSpread, rootDepth, cutDepth, bottomCap, limbCount, limbsPerLevel, limbStart, limbSpacing, limbJitter, levelJitter, limbLength, limbLenBase, limbLenSlope, limbLenRand, limbThick, limbRiseMin, limbRiseRange, limbBend, limbCurl, limbHole, limbRings, forkCount, forkStart, forkSpread, forkLength, forkThick, forkAngle, forkRise, fluting, swell, burl, radialMult, flareTop, radialMin, flareRows }

val TreeParams.height: Double get() = v[0]
val TreeParams.heightRand: Double get() = v[1]
val TreeParams.trunkScale: Double get() = v[2]
val TreeParams.trunkRadius: Double get() = v[3]
val TreeParams.trunkTaper: Double get() = v[4]
val TreeParams.footHeight: Double get() = v[5]
val TreeParams.footFlare: Double get() = v[6]
val TreeParams.lean: Double get() = v[7]
val TreeParams.sway: Double get() = v[8]
val TreeParams.rootCount: Double get() = v[9]
val TreeParams.rootLength: Double get() = v[10]
val TreeParams.rootLenMin: Double get() = v[11]
val TreeParams.rootLenRand: Double get() = v[12]
val TreeParams.rootStubChance: Double get() = v[13]
val TreeParams.rootStubScale: Double get() = v[14]
val TreeParams.rootHMin: Double get() = v[15]
val TreeParams.rootHRand: Double get() = v[16]
val TreeParams.rootSteepMin: Double get() = v[17]
val TreeParams.rootSteepRand: Double get() = v[18]
val TreeParams.rootWidth: Double get() = v[19]
val TreeParams.rootAngle: Double get() = v[20]
val TreeParams.rootSpread: Double get() = v[21]
val TreeParams.rootDepth: Double get() = v[22]
val TreeParams.cutDepth: Double get() = v[23]
val TreeParams.bottomCap: Double get() = v[24]
val TreeParams.limbCount: Double get() = v[25]
val TreeParams.limbsPerLevel: Double get() = v[26]
val TreeParams.limbStart: Double get() = v[27]
val TreeParams.limbSpacing: Double get() = v[28]
val TreeParams.limbJitter: Double get() = v[29]
val TreeParams.levelJitter: Double get() = v[30]
val TreeParams.limbLength: Double get() = v[31]
val TreeParams.limbLenBase: Double get() = v[32]
val TreeParams.limbLenSlope: Double get() = v[33]
val TreeParams.limbLenRand: Double get() = v[34]
val TreeParams.limbThick: Double get() = v[35]
val TreeParams.limbRiseMin: Double get() = v[36]
val TreeParams.limbRiseRange: Double get() = v[37]
val TreeParams.limbBend: Double get() = v[38]
val TreeParams.limbCurl: Double get() = v[39]
val TreeParams.limbHole: Double get() = v[40]
val TreeParams.limbRings: Double get() = v[41]
val TreeParams.forkCount: Double get() = v[42]
val TreeParams.forkStart: Double get() = v[43]
val TreeParams.forkSpread: Double get() = v[44]
val TreeParams.forkLength: Double get() = v[45]
val TreeParams.forkThick: Double get() = v[46]
val TreeParams.forkAngle: Double get() = v[47]
val TreeParams.forkRise: Double get() = v[48]
val TreeParams.fluting: Double get() = v[49]
val TreeParams.swell: Double get() = v[50]
val TreeParams.burl: Double get() = v[51]
val TreeParams.radialMult: Double get() = v[52]
val TreeParams.flareTop: Double get() = v[53]
val TreeParams.radialMin: Double get() = v[54]
val TreeParams.flareRows: Double get() = v[55]

val PARAM_SPECS: List<ParamSpec> = listOf(
    ParamSpec(PK.height, "TREE_HEIGHT", "Magasság", "A törzs tetejének legkisebb magassága", "trunk", 6.0, 40.0, 0.1, false, false, "m", doubleArrayOf(20.5, 20.5, 20.5, 20.5)),
    ParamSpec(PK.heightRand, "TREE_HEIGHT_RAND", "Magasság szórása", null, "trunk", 0.0, 8.0, 0.1, false, false, "m", doubleArrayOf(3.0, 3.0, 3.0, 3.0)),
    ParamSpec(PK.trunkScale, "TREE_TRUNK_SCALE", "Törzs vastagsága", null, "trunk", 0.3, 4.0, 0.01, false, false, "×", doubleArrayOf(1.45, 0.85, 2.15, 0.75)),
    ParamSpec(PK.trunkRadius, "TREE_TRUNK_RADIUS", "Csúcs sugara", "A törzs sugara a fa tetején (szorzó előtt)", "trunk", 0.08, 0.8, 0.005, false, false, "m", doubleArrayOf(0.27, 0.27, 0.27, 0.27)),
    ParamSpec(PK.trunkTaper, "TREE_TRUNK_TAPER", "Elvékonyodás felfelé", null, "trunk", 0.0, 0.6, 0.005, false, false, "m", doubleArrayOf(0.13, 0.13, 0.13, 0.13)),
    ParamSpec(PK.footHeight, "TREE_FOOT_H", "Tő kiszélesedés magassága", null, "trunk", 0.3, 6.0, 0.05, false, false, "m", doubleArrayOf(1.7, 1.7, 2.4, 1.7)),
    ParamSpec(PK.footFlare, "TREE_FOOT_FLARE", "Tő kiszélesedés mértéke", null, "trunk", 0.0, 2.0, 0.01, false, false, "×", doubleArrayOf(0.38, 0.38, 0.48, 0.38)),
    ParamSpec(PK.lean, "TREE_LEAN", "Dőlés", null, "trunk", 0.0, 0.15, 0.001, false, false, "rad", doubleArrayOf(0.008, 0.014, 0.03, 0.01)),
    ParamSpec(PK.sway, "TREE_SWAY_AMT", "Középvonal hullámzása", null, "trunk", 0.0, 4.0, 0.05, false, false, "×", doubleArrayOf(1.0, 1.0, 1.0, 1.0)),
    ParamSpec(PK.rootCount, "TREE_RIDGES", "Gyökerek száma", "Hány gyökér indul a törzsből", "join", 2.0, 14.0, 1.0, true, false, "db", doubleArrayOf(7.0, 5.0, 8.0, 4.0)),
    ParamSpec(PK.rootWidth, "TREE_ROOT_SIGMA", "Gyökerek vastagsága", "A gyökér keresztmetszete: kisebb = vékonyabb, élesebb gerinc", "join", 0.1, 1.5, 0.01, false, false, null, doubleArrayOf(0.42, 0.42, 0.46, 0.42)),
    ParamSpec(PK.rootHMin, "TREE_ROOT_H", "Csatlakozás magassága", "Milyen magasan fut bele a gyökér a törzsbe", "join", 0.05, 8.0, 0.05, false, false, "m", doubleArrayOf(1.5, 0.6, 2.5, 0.35)),
    ParamSpec(PK.rootAngle, "TREE_ROOT_ANGLE", "Csatlakozási szög", "A gyökér gerince legfeljebb ekkora szögben fut be a törzs függőlegesébe. Kisebb = lankásabb, simább átmenet; 90° = nincs korlátozás", "join", 5.0, 90.0, 1.0, false, false, "°", doubleArrayOf(90.0, 90.0, 90.0, 90.0)),
    ParamSpec(PK.rootLength, "TREE_ROOT_LEN", "Gyökerek hossza", null, "roots", 0.1, 5.0, 0.01, false, false, "×", doubleArrayOf(1.65, 0.9, 2.45, 0.85)),
    ParamSpec(PK.rootLenMin, "TREE_ROOT_LEN_MIN", "Legrövidebb gyökér", "A hossz alsó határa (szorzó)", "roots", 0.0, 2.0, 0.01, false, false, null, doubleArrayOf(0.65, 0.65, 0.65, 0.65)),
    ParamSpec(PK.rootLenRand, "TREE_ROOT_LEN_RAND", "Hossz szórása", null, "roots", 0.0, 2.0, 0.01, false, false, null, doubleArrayOf(0.9, 0.9, 0.9, 0.9)),
    ParamSpec(PK.rootStubChance, "TREE_ROOT_STUB", "Csonka gyökerek esélye", null, "roots", 0.0, 1.0, 0.01, false, false, null, doubleArrayOf(0.1, 0.1, 0.1, 0.1)),
    ParamSpec(PK.rootStubScale, "TREE_ROOT_STUB_SCALE", "Csonka gyökér hossza", null, "roots", 0.0, 1.0, 0.01, false, false, "×", doubleArrayOf(0.4, 0.4, 0.4, 0.4)),
    ParamSpec(PK.rootHRand, "TREE_ROOT_H_RAND", "Csatlakozási magasság szórása", null, "roots", 0.0, 4.0, 0.05, false, false, "m", doubleArrayOf(0.6, 0.4, 0.9, 0.35)),
    ParamSpec(PK.rootSteepMin, "TREE_ROOT_STEEP", "Csúcsosság", "A borda profiljának íve: nagyobb = homorúbb, csúcsosabb", "roots", 0.2, 6.0, 0.05, false, false, null, doubleArrayOf(1.2, 1.2, 1.8, 1.2)),
    ParamSpec(PK.rootSteepRand, "TREE_ROOT_STEEP_RAND", "Csúcsosság szórása", null, "roots", 0.0, 3.0, 0.05, false, false, null, doubleArrayOf(0.5, 0.5, 0.4, 0.5)),
    ParamSpec(PK.rootSpread, "TREE_ROOT_SPREAD", "Elhelyezés szabálytalansága", null, "roots", 0.0, 1.5, 0.01, false, false, null, doubleArrayOf(0.7, 0.7, 0.7, 0.7)),
    ParamSpec(PK.rootDepth, "TREE_ROOT_DEPTH", "Talaj alatti kiszélesedés", null, "roots", 0.0, 1.0, 0.01, false, false, null, doubleArrayOf(0.12, 0.12, 0.12, 0.12)),
    ParamSpec(PK.cutDepth, "TREE_CUT_DEPTH", "Vágás mélysége a talaj alatt", "Ilyen mélyen van vízszintesen elvágva a törzs és a gyökerek a talajszint alatt. 0 = pont a talajszinten", "base", 0.0, 3.0, 0.05, false, false, "m", doubleArrayOf(0.6, 0.6, 0.6, 0.6)),
    ParamSpec(PK.bottomCap, "TREE_BOTTOM_CAP", "Zárt alj", "Bekapcsolva egy lap zárja le a vágást, alulról nem lehet belelátni a fába", "base", 0.0, 1.0, 1.0, true, true, null, doubleArrayOf(0.0, 0.0, 0.0, 0.0)),
    ParamSpec(PK.limbCount, "TREE_LIMB_COUNT", "Ágak száma", null, "limbs", 0.0, 24.0, 1.0, true, false, "db", doubleArrayOf(9.0, 9.0, 11.0, 6.0)),
    ParamSpec(PK.limbsPerLevel, "TREE_LIMBS_PER_LEVEL", "Ágak szintenként", null, "limbs", 1.0, 4.0, 1.0, true, false, "db", doubleArrayOf(2.0, 3.0, 3.0, 2.0)),
    ParamSpec(PK.limbStart, "TREE_LIMB_START", "Első ág magassága", null, "limbs", 1.0, 35.0, 0.1, false, false, "m", doubleArrayOf(7.2, 5.0, 6.8, 10.0)),
    ParamSpec(PK.limbSpacing, "TREE_LIMB_SPACING", "Ágak távolsága", null, "limbs", 0.0, 5.0, 0.01, false, false, "m", doubleArrayOf(1.42, 1.4, 1.32, 1.55)),
    ParamSpec(PK.limbJitter, "TREE_LIMB_JITTER", "Ágmagasság szórása", null, "limbs", 0.0, 3.0, 0.01, false, false, "m", doubleArrayOf(0.45, 0.42, 0.5, 0.45)),
    ParamSpec(PK.levelJitter, "TREE_LEVEL_JITTER", "Szintek szórása", null, "limbs", 0.0, 5.0, 0.05, false, false, "m", doubleArrayOf(1.4, 1.4, 1.4, 1.4)),
    ParamSpec(PK.limbLength, "TREE_LIMB_LEN", "Ágak hossza", null, "limbs", 0.1, 4.0, 0.01, false, false, "×", doubleArrayOf(1.2, 0.95, 1.45, 0.95)),
    ParamSpec(PK.limbLenBase, "TREE_LIMB_LEN_BASE", "Alap ághossz", null, "limbs", 0.0, 10.0, 0.05, false, false, "m", doubleArrayOf(3.0, 4.1, 3.1, 2.0)),
    ParamSpec(PK.limbLenSlope, "TREE_LIMB_LEN_SLOPE", "Hossz változása felfelé", "Ágonként; negatív = felfelé rövidül (fenyőforma)", "limbs", -1.0, 1.0, 0.01, false, false, "m", doubleArrayOf(0.0, -0.26, 0.0, 0.0)),
    ParamSpec(PK.limbLenRand, "TREE_LIMB_LEN_RAND", "Ághossz szórása", null, "limbs", 0.0, 4.0, 0.05, false, false, "m", doubleArrayOf(1.25, 0.0, 1.15, 0.9)),
    ParamSpec(PK.limbThick, "TREE_LIMB_THICK", "Ágak vastagsága", null, "limbs", 0.1, 4.0, 0.01, false, false, "×", doubleArrayOf(1.4, 0.85, 1.95, 0.75)),
    ParamSpec(PK.limbRiseMin, "TREE_LIMB_RISE", "Emelkedés (legkisebb)", "Negatív = lehajló ág", "limbs", -4.0, 4.0, 0.05, false, false, "m", doubleArrayOf(-0.6, -0.6, -0.6, -0.6)),
    ParamSpec(PK.limbRiseRange, "TREE_LIMB_RISE_RAND", "Emelkedés szórása", null, "limbs", 0.0, 6.0, 0.05, false, false, "m", doubleArrayOf(2.4, 2.4, 2.4, 2.4)),
    ParamSpec(PK.limbBend, "TREE_LIMB_BEND", "Oldalirányú hajlás", null, "limbs", 0.0, 5.0, 0.05, false, false, null, doubleArrayOf(1.8, 1.8, 1.8, 1.8)),
    ParamSpec(PK.limbCurl, "TREE_LIMB_CURL", "Kanyargás", null, "limbs", 0.0, 4.0, 0.05, false, false, null, doubleArrayOf(1.1, 1.1, 1.1, 1.1)),
    ParamSpec(PK.limbHole, "TREE_LIMB_HOLE", "Ágtő magassága", "Az ágcsatlakozás fél magassága a törzsön", "limbs", 0.1, 1.0, 0.01, false, false, "m", doubleArrayOf(0.3, 0.3, 0.3, 0.3)),
    ParamSpec(PK.limbRings, "TREE_LIMB_RINGS", "Ág gyűrűi (simaság)", null, "limbs", 1.0, 6.0, 1.0, true, false, "db", doubleArrayOf(2.0, 2.0, 2.0, 2.0)),
    ParamSpec(PK.forkCount, "TREE_FORK_COUNT", "Mellékágak ágonként", null, "forks", 0.0, 4.0, 1.0, true, false, "db", doubleArrayOf(0.0, 0.0, 0.0, 0.0)),
    ParamSpec(PK.forkStart, "TREE_FORK_START", "Elágazás helye", "Az ág hosszának hányadánál", "forks", 0.1, 0.95, 0.01, false, false, null, doubleArrayOf(0.5, 0.5, 0.5, 0.5)),
    ParamSpec(PK.forkSpread, "TREE_FORK_SPREAD", "Elágazások szórása", null, "forks", 0.0, 0.8, 0.01, false, false, null, doubleArrayOf(0.35, 0.35, 0.35, 0.35)),
    ParamSpec(PK.forkLength, "TREE_FORK_LEN", "Mellékág hossza", null, "forks", 0.1, 1.2, 0.01, false, false, "×", doubleArrayOf(0.45, 0.45, 0.45, 0.45)),
    ParamSpec(PK.forkThick, "TREE_FORK_THICK", "Mellékág vastagsága", null, "forks", 0.2, 1.0, 0.01, false, false, "×", doubleArrayOf(0.6, 0.6, 0.6, 0.6)),
    ParamSpec(PK.forkAngle, "TREE_FORK_ANGLE", "Elágazási szög", null, "forks", 0.0, 3.0, 0.05, false, false, null, doubleArrayOf(0.9, 0.9, 0.9, 0.9)),
    ParamSpec(PK.forkRise, "TREE_FORK_RISE", "Mellékág emelkedése", null, "forks", -1.5, 2.0, 0.05, false, false, null, doubleArrayOf(0.5, 0.5, 0.5, 0.5)),
    ParamSpec(PK.fluting, "TREE_FLUTE", "Hosszanti barázdák", null, "bark", 0.0, 0.4, 0.005, false, false, "m", doubleArrayOf(0.04, 0.04, 0.1, 0.04)),
    ParamSpec(PK.swell, "TREE_SWELL", "Kéreg duzzanata", null, "bark", 0.0, 4.0, 0.05, false, false, "×", doubleArrayOf(1.0, 1.0, 1.0, 1.0)),
    ParamSpec(PK.burl, "TREE_BURL", "Göcs mérete", null, "bark", 0.0, 5.0, 0.05, false, false, "×", doubleArrayOf(1.0, 1.0, 1.0, 1.0)),
    ParamSpec(PK.radialMult, "TREE_RADIAL", "Körbeosztás (gyökerenként)", "Oldalak száma = max(12, ez × gyökerek)", "quality", 2.0, 6.0, 1.0, true, false, null, doubleArrayOf(3.0, 3.0, 3.0, 3.0)),
    ParamSpec(PK.flareTop, "TREE_FLARE_TOP", "Sűrű gyűrűk magassága", "Eddig a magasságig sűrű a rács a tőnél", "quality", 2.0, 12.0, 0.1, false, false, "m", doubleArrayOf(5.0, 5.0, 5.0, 5.0)),
    ParamSpec(PK.radialMin, "TREE_MIN_SIDES", "Legkevesebb oldal", "A törzs körbeosztásának alsó határa. Háromszögszám ≈ oldalak × sorok × 2: kevesebb oldal = kevesebb háromszög", "quality", 6.0, 24.0, 1.0, true, false, "db", doubleArrayOf(12.0, 12.0, 12.0, 12.0)),
    ParamSpec(PK.flareRows, "TREE_FLARE_ROWS", "Törzstő sorai", "Hány gyűrűsor építi a gyökér-kiszélesedést (12 = az eredeti). A sorok egyenletesen maradnak meg, az alsó és a felső mindig", "quality", 3.0, 12.0, 1.0, true, false, "db", doubleArrayOf(12.0, 12.0, 12.0, 12.0)),
)

val PARAM_GROUPS: List<Pair<String, String>> = listOf(
    "join" to "Gyökércsatlakozás",
    "trunk" to "Magasság és törzs",
    "roots" to "Gyökerek",
    "base" to "Talaj alatti rész",
    "limbs" to "Ágak",
    "forks" to "Mellékágak",
    "bark" to "Kéreg és forma",
    "quality" to "Felbontás",
)

data class SpeciesDef(val id: Int, val label: String, val kt: String)
val SPECIES: List<SpeciesDef> = listOf(
    SpeciesDef(0, "Tölgy", "oak"),
    SpeciesDef(1, "Fenyő", "pine"),
    SpeciesDef(2, "Ősi fa", "ancient"),
    SpeciesDef(3, "Nyír", "birch"),
)

/** Az „ősi fa” kiinduló értékei a referencia-erdőképhez (src/tree/params.ts referencePreset). */
val REFERENCE_PRESET: Map<PK, Double> = mapOf(
    PK.height to 24.0,
    PK.heightRand to 2.0,
    PK.trunkScale to 2.1,
    PK.trunkRadius to 0.28,
    PK.trunkTaper to 0.12,
    PK.footHeight to 3.0,
    PK.footFlare to 0.55,
    PK.lean to 0.012,
    PK.sway to 0.45,
    PK.rootLength to 1.9,
    PK.rootLenMin to 0.7,
    PK.rootLenRand to 0.8,
    PK.rootStubChance to 0.18,
    PK.rootStubScale to 0.45,
    PK.rootHMin to 2.4,
    PK.rootHRand to 1.0,
    PK.rootSteepMin to 1.7,
    PK.rootWidth to 0.62,
    PK.rootAngle to 30.0,
    PK.rootSpread to 0.75,
    PK.rootDepth to 0.2,
    PK.bottomCap to 1.0,
    PK.limbCount to 7.0,
    PK.limbStart to 12.0,
    PK.limbSpacing to 1.5,
    PK.limbJitter to 0.5,
    PK.levelJitter to 1.0,
    PK.limbLength to 1.35,
    PK.limbLenBase to 3.4,
    PK.limbLenSlope to -0.08,
    PK.limbLenRand to 1.0,
    PK.limbThick to 1.9,
    PK.limbRiseMin to 0.4,
    PK.limbRiseRange to 2.2,
    PK.limbBend to 1.2,
    PK.limbCurl to 0.8,
    PK.limbHole to 0.45,
    PK.limbRings to 5.0,
    PK.forkCount to 2.0,
    PK.forkLength to 0.6,
    PK.forkThick to 0.8,
    PK.forkAngle to 0.7,
    PK.forkRise to 0.35,
    PK.fluting to 0.05,
    PK.swell to 0.9,
    PK.burl to 0.8,
    PK.radialMult to 4.0,
    PK.flareTop to 6.0,
    PK.rootCount to 7.0,
    PK.limbsPerLevel to 2.0,
    PK.rootSteepRand to 0.5,
)
