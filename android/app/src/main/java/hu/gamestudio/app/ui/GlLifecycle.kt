package hu.gamestudio.app.ui

import android.opengl.GLSurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/** Az AndroidView-ba tett GLSurfaceView helye: a factory tölti ki, a [GlLifecycle] olvassa. */
internal class GlHolder { var view: GLSurfaceView? = null }

@Composable
internal fun rememberGlHolder(): GlHolder = remember { GlHolder() }

/**
 * A GLSurfaceView-nak az Activity életciklusát követnie kell: háttérbe lépéskor `onPause()` (leáll a rajzoló szál, a
 * GL-környezet felszabadul), visszatéréskor `onResume()` (új felület, a renderer újraépíti a GL-objektumait).
 * Enélkül a folyamatos rajzolás (animált jelenet, power-up shader) a háttérben is futna, és visszatéréskor fekete vagy
 * elveszett nézetet adhat.
 */
@Suppress("DEPRECATION")
@Composable
internal fun GlLifecycle(holder: GlHolder, onActive: (Boolean) -> Unit = {}) {
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, holder) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> { holder.view?.onPause(); onActive(false) }
                Lifecycle.Event.ON_RESUME -> { holder.view?.onResume(); onActive(true) }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}
