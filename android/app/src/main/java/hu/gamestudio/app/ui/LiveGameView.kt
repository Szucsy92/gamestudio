package hu.gamestudio.app.ui

import android.opengl.GLSurfaceView
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.viewinterop.AndroidView
import hu.gamestudio.app.CrashLog
import hu.gamestudio.app.live.EmbeddedGame
import hu.gamestudio.app.live.LiveSession
import hu.gamestudio.app.live.StudioCamera
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * A beépített játék a stúdió 3D nézetében: a játék saját renderelője (GameView → GameRenderer, a játék shadereivel és
 * effektjeivel), a stúdió élő számaival. A menüben a stúdió kamerája vezérel: egy ujj forgat, két ujj közelít és eltol;
 * futás közben a játék kamerája látszik, és a húzás kormányoz (mint a játékban az érintéses irányítás).
 *
 * `rebuildKey` változásakor a teljes játék-nézet újraépül (új GL-környezet, hálók, shaderek, világ): azoknak a számoknak a
 * változásához kell, amelyeket a játék csak induláskor olvas.
 */
@Composable
fun LiveGameView(rebuildKey: Int, cam: StudioCamera, onSession: (LiveSession?) -> Unit, onTap: () -> Unit, modifier: Modifier = Modifier) {
    key(rebuildKey) {
        val ctx = LocalContext.current
        val session = remember {
            try { EmbeddedGame.create(ctx, cam) } catch (t: Throwable) { CrashLog.record("játék-nézet", t); null }
        }
        DisposableEffect(session) {
            onSession(session)
            onDispose { runCatching { session?.release() }; onSession(null) }
        }
        val gl = rememberGlHolder()
        GlLifecycle(gl) { active -> runCatching { session?.foreground(active) } }   // háttérben a hang is áll
        val slop = LocalViewConfiguration.current.touchSlop
        Box(modifier) {
            if (session != null) {
                AndroidView(modifier = Modifier.fillMaxSize(), factory = { session.view.also { gl.view = it as? GLSurfaceView } })
            }
            Box(
                Modifier.fillMaxSize().pointerInput(session) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        fun steer(x: Float) = session?.touch(((x - w / 2f) / (w / 2f)).toDouble())
                        val running = session?.running == true
                        if (running) steer(down.position.x)
                        var travel = 0f
                        var multi = false
                        var lastSpan = 0f
                        var lastCx = 0f
                        var lastCy = 0f
                        while (true) {
                            val ev = awaitPointerEvent()
                            val pressed = ev.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size >= 2) {
                                multi = true
                                val a = pressed[0].position; val b = pressed[1].position
                                val cx = (a.x + b.x) / 2f; val cy = (a.y + b.y) / 2f
                                val span = hypot(a.x - b.x, a.y - b.y).coerceAtLeast(1f)
                                if (lastSpan > 0f && !running) {
                                    cam.dist = (cam.dist * lastSpan / span).coerceIn(1.5, 400.0)
                                    // eltolás a kamera síkjában
                                    val k = cam.dist * 1.1 / h
                                    val dx = (cx - lastCx) * k; val dy = (cy - lastCy) * k
                                    cam.tx -= cos(cam.yaw) * dx
                                    cam.tz += sin(cam.yaw) * dx
                                    cam.ty += dy
                                }
                                lastSpan = span; lastCx = cx; lastCy = cy
                            } else {
                                lastSpan = 0f
                                val p = pressed[0]
                                val dx = p.position.x - p.previousPosition.x
                                val dy = p.position.y - p.previousPosition.y
                                travel += hypot(dx, dy)
                                if (running) steer(p.position.x)
                                else if (!multi) {
                                    cam.yaw -= dx * 0.006
                                    cam.pitch = (cam.pitch + dy * 0.005).coerceIn(-1.45, 1.45)
                                }
                            }
                            ev.changes.forEach { it.consume() }
                        }
                        if (running) session?.touch(0.0)
                        if (!multi && travel < slop) {
                            // Easter egg: koppintás egy gömbre (felvétel, ill. a Követő gömb menekülése); máshová koppintva a szokásos (fiók bezárása)
                            val hit = !running && session?.tapAt(down.position.x / w, down.position.y / h, w / h) == true
                            if (!hit) onTap()
                        }
                    }
                },
            )
        }
    }
}
