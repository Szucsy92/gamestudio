package hu.gamestudio.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import hu.gamestudio.app.live.LiveSession
import kotlinx.coroutines.delay

/**
 * A felvett power-up kerete a játék-nézet szélén, mint a játékban (a játék saját kerete a játék felületén van, ami a stúdióban nincs):
 * a gömb színében felvillan, lüktet, amíg hat, és lassan elhalványul, amikor elmúlik. A játék állapotát kérdezi le.
 */
@Composable
fun StudioPowerFrame(session: LiveSession) {
    var power by remember(session) { mutableStateOf<String?>(null) }
    var leaving by remember(session) { mutableStateOf<String?>(null) }
    LaunchedEffect(session) {
        while (true) {
            power = runCatching { session.power }.getOrNull()
            leaving = runCatching { session.leavingPower }.getOrNull()
            delay(80)
        }
    }
    val type = power ?: leaving ?: return
    val active = power != null
    val c = when (type) {
        "FREEZER" -> Color(0xFF2B6CFF); "GHOST" -> Color(0xFF2EE88A); "SHOCKWAVE" -> Color(0xFFB04DFF); "BOOST" -> Color(0xFFFFE81A)
        else -> Color.White
    }
    val entry = remember(type) { Animatable(0f) }
    val pulse = remember(type) { Animatable(.55f) }
    LaunchedEffect(active, type) {
        if (active) {
            entry.snapTo(0f)
            entry.animateTo(1f, tween(700, easing = LinearOutSlowInEasing))
            while (true) {
                pulse.animateTo(1f, tween(1700, easing = FastOutSlowInEasing))
                pulse.animateTo(.55f, tween(1700, easing = FastOutSlowInEasing))
            }
        }
    }
    val fade by animateFloatAsState(if (active) 1f else 0f, tween(if (active) 0 else 1100, easing = FastOutSlowInEasing), label = "powerFade")
    val edge = with(LocalDensity.current) { 34f * density }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = fade }.background(c.copy(alpha = .10f)))
        Canvas(
            Modifier.fillMaxSize().graphicsLayer {
                val e = entry.value
                val a = if (e < 1f) (if (e < .3f) e / .3f else 1f - (e - .3f) / .7f * .45f) else pulse.value
                alpha = a * fade
                val sc = if (e < .3f) 1.14f - .14f * (e / .3f) else 1f
                scaleX = sc; scaleY = sc
            },
        ) {
            val w = size.width; val h = size.height
            val glow = c.copy(alpha = .85f); val none = c.copy(alpha = 0f)
            drawRect(Brush.verticalGradient(listOf(glow, none), 0f, edge), Offset(0f, 0f), Size(w, edge))
            drawRect(Brush.verticalGradient(listOf(none, glow), h - edge, h), Offset(0f, h - edge), Size(w, edge))
            drawRect(Brush.horizontalGradient(listOf(glow, none), 0f, edge), Offset(0f, 0f), Size(edge, h))
            drawRect(Brush.horizontalGradient(listOf(none, glow), w - edge, w), Offset(w - edge, 0f), Size(edge, h))
        }
    }
}
