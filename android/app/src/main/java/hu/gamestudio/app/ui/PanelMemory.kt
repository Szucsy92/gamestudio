package hu.gamestudio.app.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState

/**
 * A fiók (Elemek, Kód, …) állapota a fiók becsukása után is megmarad: hol tartott a görgetés, mely csoportok voltak nyitva.
 * Újranyitáskor ugyanott folytatódik, nem az elejéről.
 */
internal object PanelMemory {
    private val lists = HashMap<String, LazyListState>()
    private val rows = HashMap<String, ScrollState>()
    val opened = HashMap<String, Set<String>>()

    fun list(key: String): LazyListState = lists.getOrPut(key) { LazyListState() }
    fun row(key: String): ScrollState = rows.getOrPut(key) { ScrollState(0) }
}
