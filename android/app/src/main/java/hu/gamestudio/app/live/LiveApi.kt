package hu.gamestudio.app.live

/** A stúdió kamerája a játék-nézetben: a cél körül kering (`yaw`, `pitch` radiánban, `dist` méterben). */
class StudioCamera {
    @Volatile var yaw = 0.6
    @Volatile var pitch = 0.18
    @Volatile var dist = 16.0
    @Volatile var tx = 0.0
    @Volatile var ty = 1.6
    @Volatile var tz = 0.0
    /** Az elem a kép közepe fölé emelve (a félképernyő ennyiszerese): nyitott fióknál a látható, felső részre kerül. */
    @Volatile var lift = 0.0
    /** A kamera és a cél közötti fák elrejtése (takarás nélküli nézet); az egész erdőnél ki. */
    @Volatile var unblock = false
    /** Ekkora tisztás a cél körül (m): az ott álló fák is elrejtve. */
    @Volatile var clearing = 0.0
    /** Hamis futás közben: ilyenkor a játék saját kamerája látszik. */
    @Volatile var free = true
}

/** A játék-nézet egy rétege (pl. lombozat, kapuk): külön megjeleníthető; `elements`: a stúdió elemei, amelyekhez tartozik. */
class GameLayer(val id: String, val label: String, val elements: List<String>)

/** Egy játékelem, amelyre a kamera ráállhat. */
/** `radius`: a kamera távolsága, `pitch`: a nézés emelkedése (rad) – hogy az elem egészében, jól látsszon. */
class GameTarget(val id: String, val label: String, val x: Double, val y: Double, val z: Double, val radius: Double, val pitch: Double = 0.18)

/** A beépített játék egy futó példánya a stúdió nézetében (a generált EmbeddedGame hozza létre). */
interface LiveSession {
    val view: android.view.View
    val mode: String
    val timeOfDay: Float
    val running: Boolean
    fun setMode(name: String)
    fun setTimeOfDay(v: Float)
    /** Xmas mód (a játék karácsonyi kinézete: hó, égők a fenyőkön, hideg köd és ég): a stúdió kapcsolója kényszeríti be/ki, a dátumtól függetlenül. */
    val christmas: Boolean
    fun setChristmas(on: Boolean)
    fun targets(): List<GameTarget>
    fun focus(t: GameTarget)
    /** Egy fafajta bemutatása tiszta terepen (a kiinduló hely körül); háttérszálon hívandó. */
    fun findTree(species: Int): GameTarget?
    fun startRun()
    fun stopRun()
    fun touch(v: Double)
    /** Az app előtérben van-e (háttérben a hangsáv bezárul). */
    fun foreground(on: Boolean)
    /** Easter egg: koppintás a képen (0..1, y lefelé); igaz, ha egy gömböt talált (felvétel, ill. a Követő gömb menekülése). */
    fun tapAt(nx: Float, ny: Float, aspect: Float): Boolean
    /** A játék power-up állapota (a keret rajzolásához): az éppen hatásos és az épp elmúló power-up neve. */
    val power: String?
    val leavingPower: String?
    /** Bemutató a menüben (gömbök, követő gömb): a csak futás közben látható elemek a futó elé; a cél, amire a kamera álljon. */
    fun showcase(what: String): GameTarget?
    fun clearShowcase()
    /** Csak ezek a rétegek látszanak (null = minden). */
    fun setVisible(layers: Set<String>?)
    fun release()
}

/** A beépített játék literál-azonosító → élő sorszám táblája (assets/game/literals.tsv). */
object LiveIndex {
    @Volatile private var cache: Map<String, Int>? = null

    fun load(ctx: android.content.Context): Map<String, Int> = cache ?: runCatching {
        ctx.assets.open("game/literals.tsv").bufferedReader().useLines { lines ->
            lines.mapNotNull { line -> val t = line.split('\t'); if (t.size >= 2) t[1] to t[0].toInt() else null }.toMap()
        }
    }.getOrDefault(emptyMap()).also { cache = it }
}
