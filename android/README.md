# GameStudio – natív Android (Kotlin + Jetpack Compose)

Nincs WebView, nincs Capacitor, nincs Node: az `android/` mappa egy önálló Gradle projekt (Kotlin DSL). A TypeScript/React stúdió (`src/`) a motor és a felület **forrása az átíráshoz**, a natív app ebből veszi át lépésenként a működést.

```
android/app/src/main/java/hu/gamestudio/app/
  GameStudioApp.kt   Application: az alkalmazás-szintű állapot (AppGraph)
  AppGraph.kt        OTA-frissítés állapota: keresés, letöltés, telepítés
  data/Updater.kt    GitHub Releases lekérdezés, APK letöltés, telepítés FileProvider-en át
  domain/Update.kt   tiszta, tesztelt kiadás-választás (címke → versionCode, URL-ellenőrzés)
  ui/MainActivity.kt egyetlen Activity, edge-to-edge, átlátszó sávok
  ui/StudioScreen.kt teljes képernyős felület + alsó munkaasztal + frissítés-ablak
```

## Célok és hol vannak megoldva

| Cél | Megoldás |
|---|---|
| Natív app | Kotlin + Compose, `hu.gamestudio.app`; a `build.gradle.kts`-ben nincs WebView/Capacitor függőség |
| APK építése Actionnel | `.github/workflows/app-build.yml` (minden `main`-re érkező commit után, vagy Actions → *GameStudio build* → Run workflow): aláírt release APK → aláírás-ellenőrzés → GitHub Release |
| OTA frissítés felugró ablakkal | induláskor és előtérbe lépéskor (legfeljebb 10 percenként) az app lekéri a legújabb kiadást; ha újabb, **„Új frissítés elérhető”** ablak jön *Később* / *Letöltés* gombbal; a letöltés után a rendszer telepítője kéri a megerősítést. Kézi keresés: *Frissítés* fül |
| Egy teljes képernyős app | egyetlen `MainActivity`; `enableEdgeToEdge` átlátszó állapot- és navigációs sávval (scrim nélkül, `isNavigationBarContrastEnforced = false`), kivágásos kijelzőn is (`shortEdges`). A 3D nézet a rendszersávok alá is kiterjed, minden vezérlő az alsó munkaasztalon van (`navigationBarsPadding`) |

## A beépített játék (a 3D nézet maga a játék)

A stúdió buildje a játék repóját (`Szucsy92/woodland-weave-run`, alapból a `main` ág) is beépíti, így a 3D nézetben a játék
saját renderelője fut (GameRenderer, Meshes, Shaders, PostFx, Simulation – pontosan a játék kinézete), és minden szám élőben állítható.

- **gamegen** (`android/gamegen`, minden build előtt fut): a játék forrásában minden hangolható számot `GT.f(sorszám, eredeti)`-re
  cserél (GLSL-ben `${GT.g(…)}`), az objektum- és fájlszintű értékeket getterré alakítja, a `const`-ot elhagyja, és a
  `GameEngine.frame()` végére beteszi a stúdió kamerájának kampóját. Mellé teszi a repó pillanatképét (`assets/game/repo.zip`) – ez
  lesz a stúdió alap-repója –, a hangokat és a textúrákat. Amíg a stúdió nem állít egy számon, a játék eredeti értéke fut.
- A csúszkák literál-azonosítói a beépített pillanatképhez tartoznak: a játék-nézet csak a **beépített játékkal** élő (a *Repó* lapon
  betölthető, ha közben másik ZIP van nyitva). Egy szám változása azonnal látszik, ha a játék minden képkockában olvassa; ha csak
  induláskor (háló, shader, világ), a játék-nézet magától újraépül (~1–2 s).
- **Nézet**: egy ujj forgat, két ujj közelít és eltol; fent a célok (Erdő, Fa, Kapu, Napkapu, Ereklye, Fekete lyuk) – egy elem
  megnyitásakor a kamera magától rááll. *▶ Futás*: valódi futás a játék kamerájával (a húzás kormányoz); napszak és játékmód választható.
- **Felső sáv** (egy sor, oldalra görgethető): Játék/Előnézet, ⟲ nézet, ▶/■ futás, napszak, mód, **◐ rétegek**, majd a célok.
  A ◐ alatt az elemek külön is megnézhetők: *Minden*, *Megnyitott elem* (a fiókban nyitott elem rétegei, pl. Kapuk → csak a kapuk és a
  ragyogásuk), vagy kézzel választott rétegek (Talaj, Törzsek, Lombozat, Árnyékfoltok, Power-up gömbök, Kapuk, Ereklyék, Napkapuk,
  Fekete lyukak, Spórák, és a fénycsoportok egyenként). A rétegek helyét a játék kódjában a `gamegen/src/main/resources/glue/layers.txt`
  adja meg; a gamegen oda tesz egy-egy `StudioHook.show("…")` kapcsolót (ha egy minta nem található, a build naplója jelzi).
- **Elem külön / Teljes játék** (felső sáv): alapból a megnyitott elem egyedül látszik – a játék saját renderelőjével (a lomb, a
  fekete lyuk stb. a játék shadereivel), a többi réteg rejtve. A gömböknél és az ereklyéknél a panel tetején változat választható
  (Mind / Fagyasztó / Szellem / Lökéshullám, ill. Mind / Spórás spirál / Tündérgyűrű); az ereklyefajtát a gamegen a `relicShown()`
  elejére tett szűrővel rejti. A követő gömb a Kód fülön van. A saját (kézzel rajzolt) előnézet csak beépített játék nélkül fut.
  Az elem körül az, ami a játék elem-nézőjében (galéria) is: a talaj mindig, a gömbök, a Követő gömb, a kapuk, a napkapu, az ereklyék és
  a fekete lyuk mellett az erdő is (törzsek, lombozat, árnyékfoltok) – nem lebegnek a semmiben; a fények, a pollen és a pára nem
  (`soloContext` a `ui/StudioScreen.kt`-ben).
- **Éles kép**: a játék menüje elmosást, glitch-et és mélységélességet tesz a képre; a stúdió kamerájával ezek ki vannak kapcsolva
  (a gamegen `StudioHook.force("sharp")` kapcsolót tesz az Effects és a PostFx kódjába). Futás közben (▶) a játék saját effektjei látszanak.
- **Futás leállítása**: a ■ gomb vagy a telefon Vissza gombja bármikor visszavisz a menübe – futás, esés vagy elesés után is (a játék kilépő
  áttűnésével, ~0,9 s) –, utána az előnézet visszaáll ugyanarra a célra, a bemutatóval (gömbök, Követő gömb) együtt. A játék saját
  `exitToMenu`-ja csak szünetből lép ki, ezért a stúdió a kilépést közvetlenül indítja (`stopRun` a `glue/EmbeddedGame.kt.txt`-ben).
- **Kamera**: egy célra (vagy egy elem megnyitásakor) a kamera úgy áll be, hogy az elem egészében látsszon (a fa a törzse
  magasságából, a napkapu felülről), és abból az irányból, ahonnan a legkevesebb fa takarja.
- **Elemek fül** (beépített játéknál): a játék céljai (Erdő, Fa, Gömbök, Gömb: …, Követő gömb, Kapu, Napkapu, Ereklye …, Fekete lyuk)
  – egy koppintás a kamerát az elemre állítja (a gömböket a futó elé, a követőt a galéria ligetébe teszi), alatta az elem számai. *Elem külön*
  bekapcsolva csak a kiválasztott elem látszik. Nyitott fióknál az elem a kép felső, látható részére kerül.
- **Xmas mód** (felső sáv, a napszak mellett): a játék karácsonyi kinézete – hó a talajon és a lombok tetején, hulló hópelyhek, égők a
  fenyőkön, fényfoltok a havon, hidegebb köd és ég. A stúdió a játék beállítását kényszeríti (`ChristmasMode.ON` / `OFF`, nem a dátum
  szerinti *Auto*), így bármikor megnézhető és hangolható (Elemek → *Erdei fények és karácsony*); az állása megmarad, alapból ki.
- **Gömbök színe és fodrozódása**: minden gömbnek két színe van, mindkettő színsorként állítható: az üveg (Gömbök fül: Fagyasztó, Szellem, Lökéshullám, Gyorsító gömb színe; Követő fül: Követő gömb színe) és a belsejében
  áramló fodrozódás (Gömbök fül: „… gömb fodrozódásának színe”; Követő fül: Követő gömb fodrozódásának színe). A kódban `Palette.freezer/ghost/shock/boost/followOrb` és `Palette.freezerVeil/ghostVeil/shockVeil/boostVeil/followVeil`;
  az `ORB_FS` shader a fodrozódást az `uVeil` színnel rajzolja (ahol sűrű, fehérbe megy). Az alapértékek a régi kinézetet adják (citromsárga fodrozódás).
- **Kapcsolók**: a be/ki gombok mellett kis kapcsoló mutatja az állapotot (zöld, jobbra = bekapcsolva).
- **Takarás nélkül**: egy elem kiválasztásakor (és forgatás közben is) a kamera és az elem közötti fák eltűnnek – a játék saját
  mechanizmusával, amellyel a lökéshullám viszi el a fákat (`Simulation.cleared`); az *Erdő* áttekintésnél és futás közben nem.
  A fáknál fajtánként külön cél van (Tölgy, Fenyő, Ősi fa): a közelben a legnyitottabb helyen álló fa az adott fajból.
- **Alapállapot**: Szabad mód, minden réteg (teljes játék); az *Elem külön* kapcsolóval csak a kiválasztott elem látszik.
- **Kód fül**: beépített játéknál minden szám itt van (a shaderek számai is); a *Shader* fül csak beépített játék nélkül jelenik meg.
- **Csúszka húzása közben** a fiók és a felső sáv átlátszóvá válik, hogy a 3D nézetben látsszon a változás.
- **Bemutató a menüben**: a csak futás közben látható elemek is megnézhetők futás nélkül. A *Gömbök* cél (vagy az Elemek → gömbök)
  mindhárom power-up gömböt a futó elé teszi, a *Gömb: …* célok egyenként; a *Követő gömb* a Követés mód piros gömbjét mutatja
  (a gamegen a `followOrbShown()` elejére egy `StudioHook.force("follow")` kapcsolót tesz).
- Ha korábban kézzel megnyitott játék-ZIP van betöltve, a stúdió induláskor magától átvált a beépített játékra (a módosítások
  átkerülnek, ahol a szám ugyanaz); más repónál a felső sávban a *▶ Játék-nézet* vált át.
- **Kimenet**: *Módosított ZIP mentése* (a teljes repó + `GameStudio/CHANGES.md`, `changes.patch`, `revert.patch`), *Patch mentése*
  (git-szerű diff, a játék repójában `git apply`), *Visszaállító patch*.
- **CI**: az alap a stúdió repójában lévő játék: a `game/` mappa (most a woodland-weave-run 2.0.0 – a 2026-12-06-i változat: Követő gömb javításai (átfutás a törzseken csak a kéregben, menekülő mód), a Szellem gömbbel átfutás a törzseken, karácsonyi égők az elem-nézőben is, és minden gömbnek külön állítható színe és belső fodrozódásának színe; a VERSION fájl szerint); ezt az
  ágra/commitra feltöltve a következő build már azzal épül. Más változathoz Run workflow → *game_ref* (ág/címke/commit a
  Szucsy92/woodland-weave-run repóban), vagy a játék repójából `repository_dispatch` (`game-updated`, `client_payload.ref`): ilyenkor
  az a változat épül be a GitHubról. Ha a Kotlin fordító egy cserélt számot nem fogad el (pl. Long paraméter), a
  `tools/build-with-game.sh` a hibából kizárja (`gamegen/exclude.txt`, a futás naplójában listázva) és újrafordít.
- Helyben: a repó `game/` mappája az alap (vagy `GAME_DIR=<mappa>`).

## Első beüzemelés (egyszer)

1. **Aláírókulcs**: Actions → *Aláírókulcs készítése* → Run workflow. A futás végén az `signing-key` artifactban van a `keystore.base64` és a `secrets.txt`.
2. Settings → Secrets and variables → Actions → **Secrets**: `ANDROID_KEYSTORE_BASE64` (a `keystore.base64` tartalma), `ANDROID_KEYSTORE_PASSWORD` (a jelszó a `secrets.txt`-ből). Utána töröld az artifactot. A kulcsot ne veszítsd el: ugyanezzel kell aláírni minden kiadást, különben az OTA-frissítés nem települ.
   - Ha már van kulcsod a Private Place-hez, használhatod ugyanazokat a titkokat; ilyenkor a Variables között add meg `ANDROID_KEY_ALIAS = privateplace`.
3. Commit a `main`-re (vagy Actions → *GameStudio build* → Run workflow). A kiadás a *Releases* oldalon jelenik meg `game-studio-<dátum>.apk` néven.
4. Az első APK-t kézzel telepítsd (ismeretlen forrás engedélyezése). Innentől minden új kiadást az app maga ajánl fel.

A `versionCode` a futás sorszáma (+ az opcionális `VERSION_CODE_OFFSET` változó), a kiadás címkéje ezzel végződik (`build-2026-11-27_1530-42`): az app ebből ismeri fel az újabb verziót.

## Használat

1. *Repó* → **Repó megnyitása (ZIP)**: válaszd ki a játék repóját (pl. a GitHubról letöltött `woodland-weave-run-main.zip`). A stúdió megkeresi a Kotlin kódban a hangolható számokat (a repó ZIP-je az app saját mappájában marad, újraindítás után folytatódik).
2. A dock elemei játékelemek (Fák, Talaj, Ég, Fények, Pollen, Gömbök, Követő, Ereklyék, Kapuk, Nap kapu, Fekete lyuk, Erdei fények, Futó, Rajzolás, Utófeldolgozás, Sprite-ok, Alakzatok, Hang, Felület). Mindegyik alatt a kódban hozzá tartozó ÖSSZES szám van, kódszakaszonként lenyíló csoportokban, soronként egy csúszkával (a sor alatt a kódsor, benne a szám kiemelve). A *Keresés* minden számban keres (név, kód, megjegyzés).
3. *Változások*: a módosított értékek listája egyenkénti és együttes visszavonással, és **Módosított ZIP mentése**: az eredeti repó minden fájlja változatlanul, a módosított Kotlin források átírva, mellé `GameStudio/CHANGES.md`.

## Állapot

**3D nézet:** OpenGL ES 2 felület (`ui/SceneView.kt`), teljes képernyős, a rendszersávok alatt is. Egy ujj forgat (a talaj alá is, lentről is látszik), két ujj közelít és eltol, a *Nézet ⟲* gomb visszaáll az alapnézetre. A jelenet a megnyitott elemhez igazodik és a kódbeli értékekből épül (`studio/Scene.kt`): gömbök és fénypontjuk (Gömbök), ereklye-spirál, tündérkör és spóra-halmaz (Ereklyék), kapu-gyűrű és izzása (Kapuk), a földre fektetett nap kapu portállal (Nap kapu), fekete lyuk a gyűrűivel, erdei fények, pollen és pára, a fa (Fák). Egy csúszka mozgatása azonnal látszik.

**Fa-szerkesztő** (*Fák*): faj- és alakválasztó, háromszögszám (átlag / fa az eredetihez képest), a Meshes.kt TREE_* értékei csoportonként csúszkákkal, és a **Háromszögek csökkentése**: cél-csúszka (25–100%) és gomb fajonként vagy mind a négy fajra. A kereső az oldalszám, körbeosztás, törzstő-sorok és ágak-gyűrűi kombinációi közül azt választja, ami eléri a célt és a legközelebb marad az eredeti fához (távolság a valódi hálón, cm-ben kiírva). Egy régebbi `Meshes.kt` betöltéskor megkapja a `TREE_MIN_SIDES` és `TREE_FLARE_ROWS` tömböt (az alapérték az eredeti viselkedés); ez a kiírt ZIP-ben is benne van.

**Lombozat** (*Fák → Lombozat*): a korona a játék `Geo.treeCanopy` kódja szerint épül mind a 4 fajnál (tölgy, fenyő, ősi fa, nyír), a `Palette.crown` színnel. A kártyán a háromszögszám és egy kapcsoló (lomb a nézetben / csak törzs és ágak); alatta csoportonként minden lombozat-szám magyar névvel: részletesség, felület (dudorok, hullámok), lapítás és dőlés, és az aktív faj csoportjai. A számokat a `studio/CrownParams.kt` keresi meg: a sort számot nem tartalmazó kódrészlet azonosítja, a soron belül a hely dönt, így a játékban átírt értékek is megtalálhatók. Ami nem található, az kimarad, és a kártya kiírja. A csúszkák a repó kódját írják át, így a mentett ZIP-be is bekerülnek.

Átvitt motor (a TS portja, `android/app/src/main/java/hu/gamestudio/app/studio/`):

| Kotlin | TS forrás | Tartalom |
|---|---|---|
| `GameCatalog.kt` | (új, a valódi repóhoz) | játékelemek: szakasz → elem szabályok, sorcímkék a kódból (függvény-paraméternevek) |
| `Scene.kt` | (új) | a 3D jelenetek a kód értékeiből |
| `Scan.kt` | `studio/scan.ts` | számkereső (Kotlin + GLSL), kiírás, visszaírás, csúszkatartomány, megjegyzések |
| `Catalog.kt`, `StudioData.kt` | `studio/catalog.ts`, `curated.ts` | elemek → csoportok → sorok, kurált magyar sorok, kódnevek |
| `Repo.kt`, `StudioStore.kt` | `studio/repo.ts` | ZIP olvasás/írás, állapot, mentés |
| `Tree.kt`, `TreeData.kt` | `tree/params.ts`, `catalog.ts` (treeBase), `kotlin.ts` (upgrade) | fa-paraméterek, a repó fa-szakasza, régi kód frissítése |
| `TreeMesh.kt` | `tree/mesh.ts` | a fa hálója (pontosan a játék Kotlin kódja szerint) |
| `Lod.kt` | `tree/lod.ts` | háromszög-optimalizáló |

**Generált adatok:** ha a TS motor címketáblái szándékosan változnak, a `StudioData.kt`/`TreeData.kt` újragenerálása: `tsx --tsconfig tsconfig.json android/tools/gen-studio-data.ts`.

Ezt a kódot **nem fordítottam le** (nem volt Android SDK / Kotlin-fordító); az első CI-futásnál számíts apró hibákra: a hiba a `tests` vagy az `android` lépés naplójában lesz.

**Még nincs átvive** (ebben a sorrendben):

1. A többi elem jelenete (kapuk, fekete lyuk, power-up, világ), `src/studio/scene.ts`, `look.ts`
2. Elemző és törlőmotor (`src/studio/code/*`, `removals.ts`), törlő gombok és visszavonás
3. Keresés, patch-import, a további TS funkciók

A web változat addig a referencia marad; ha a natív változat eléri a paritást, a `src/` törölhető.

## Követő gömb a stúdióban
Ugyanaz a jelenet, mint a játék elem-nézőjében (fejlesztői beállítások → Elemek → *Follow orb*): a gömb a kiinduló helyhez (`Gallery.locate`)
legközelebbi sűrű liget nyitott pontján lebeg (`Gallery.groveCentre`: a legtöbb törzs 14 m-en belül, egy sem 4 m-en belül), a fák körülötte
állnak (6,5 m-es tisztás), a kamera a galéria irányából (0,6 rad) 4,2 m-ről nézi. A futó – és vele a lámpa – 6 m-re áll a gömbtől a kamera
felőli oldalon, ahogy a galéria lámpája. A zúgása végig szól (a kamera a fül, a távolság 0,6-szorosa), koppintáskor és a lencse-rándulásnál
felerősödik; a lencse-rándulás képernyő-glitche is látszik, mint a galériában (`StudioHook.followShow`, `hoverDrone`, `groveSpot` a
`glue/EmbeddedGame.kt.txt`-ben).
A helyén lebeg. Koppintásra szétcsúszik és összeáll, mint elkapáskor, a lencse rándul (a hangjával), és a kamerától elfelé egy látható fához szalad,
gyorsan, közel a kéreghez megkerüli, és visszajön a helyére (a játék elem-nézőjének útja: `Gallery.fleePath`, `Gallery.Flee`). Közben szól a zúgása.
Mindig egy fát kerül meg: a fát a rálátás miatt elrejtett fák közül is választhatja, és az a fa a futás alatt látszik (`Flee.round`, a stúdió nem rejti el).

## Power-up gömbök hatása a fákon
Koppintásra a gömb hatása a körülötte álló fákon is látszik, mint a játékban: a lökéshullám a gömbtől a kamerától elfelé söpri el a fákat, a kép
mélységébe (a játék `sweepShockwave`-je, a hullám helye és iránya a gömbé: `StudioHook.waveView`, a `wave` sor a `glue/layers.txt`-ben); a hatás
végén a fák visszaállnak. A szellem az egész erdőt áttetszővé teszi (a játék saját `ghostK`-ja).
A stúdió hangsávja előtérben végig nyitva van, néma zenével: így a rövid hangok nem egy alvó hangkimenetet ébresztenek (ez pattogott).
Ehhez a játéknak a `Gallery.fleePath`-ot tartalmazó változata kell (a repó `game/` mappájában ez van).

## Hang
A játék hangfájljainak (`audio/`) számai nem élők (`GAME_PLAIN`, alapból `/audio/`): a keverés mintánként fut, és egy élő szám mintánkénti kikeresése
a hangsávot szaggatottá, recsegővé tette. Ezek átírása (pl. a Követő gömb zúgásának számai) újrafordítással érvényes.
A gömbök körül a stúdió ugyanúgy rejt el fákat, mint a játék elem-nézője (galéria): egy kis tisztás (Gömb 4 m, Követő gömb 6,5 m, a Gömbök két sora
6 m), és a kamera mellett, illetve a rálátás útjában állók – alacsony kameránál csak a törzs (és a fenyő alsó ágai) számít útban lévőnek, mert a széles
lombok alá látunk; magasról (egy egész fa, az erdő) a teljes lomb.
