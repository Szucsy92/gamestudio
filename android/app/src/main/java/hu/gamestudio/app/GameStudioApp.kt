package hu.gamestudio.app

import android.app.Application

/** Az alkalmazás-szintű állapot (OTA-frissítés) itt él, nem az Activity életciklusához kötve. */
class GameStudioApp : Application() {
    override fun onCreate() { super.onCreate(); CrashLog.install(this) }

    val graph: AppGraph by lazy { AppGraph(this) }
}
