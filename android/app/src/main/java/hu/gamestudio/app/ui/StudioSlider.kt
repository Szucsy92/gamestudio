package hu.gamestudio.app.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.MutableStateFlow

/** Éppen húznak-e egy csúszkát: ilyenkor a fiók és a felső sáv átlátszó, hogy a 3D nézetben látsszon a változás. */
object Adjusting {
    val active = MutableStateFlow(false)
}

/**
 * A stúdió csúszkája (a Material Slider, ugyanazokkal a paraméterekkel): húzás vagy nyomva tartás közben jelzi az [Adjusting]-nak,
 * hogy a panel átlátszóvá váljon.
 */
@Composable
fun StudioSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
) {
    val source = remember { MutableInteractionSource() }
    val dragged by source.collectIsDraggedAsState()
    val pressed by source.collectIsPressedAsState()
    val busy = dragged || pressed
    LaunchedEffect(busy) { Adjusting.active.value = busy }
    DisposableEffect(Unit) { onDispose { Adjusting.active.value = false } }
    Slider(
        value = value, onValueChange = onValueChange, modifier = modifier, valueRange = valueRange, steps = steps,
        interactionSource = source,
        colors = SliderDefaults.colors(thumbColor = Palette.accent, activeTrackColor = Palette.accent, inactiveTrackColor = Palette.border),
        onValueChangeFinished = { Adjusting.active.value = false },
    )
}
