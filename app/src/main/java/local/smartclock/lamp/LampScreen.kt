package local.smartclock.lamp

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.smartclock.ui.Palette
import local.smartclock.ui.ScreenHeader
import local.smartclock.ui.Symbol
import kotlin.math.roundToInt

/** Light colours offered as big buttons: name, kelvin, swatch. */
private val TONES = listOf(
    Triple("Teplá", 2700, Color(0xFFFFC27A)),
    Triple("Neutrálna", 4000, Color(0xFFFFE6C4)),
    Triple("Studená", 6500, Color(0xFFDDEBFF)),
)

/** Big controls for the desk lamp: power, brightness (drag or tap the bar) and three light colours. */
@Composable
fun LampScreen(lamp: LampState, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Palette.panel).padding(horizontal = 12.dp, vertical = 8.dp)) {
        ScreenHeader("Lampa", onClose) {
            Text(
                if (lamp.connected) "" else "Nedostupná · skúšam znova…",
                fontSize = 17.sp, color = Palette.danger, modifier = Modifier.padding(end = 8.dp),
            )
        }
        // Greyed out until the lamp answers, so nothing looks like it works when it can't.
        Row(
            Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
                .graphicsLayer { alpha = if (lamp.connected) 1f else 0.4f },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Power(lamp)
            Spacer(Modifier.width(28.dp))
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                Text("Jas", fontSize = 16.sp, color = Palette.muted)
                Spacer(Modifier.height(8.dp))
                BrightnessBar(lamp.brightness, lamp.on)
                Spacer(Modifier.height(22.dp))
                Text("Farba svetla", fontSize = 16.sp, color = Palette.muted)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TONES.forEach { (name, kelvin, swatch) ->
                        val selected = lamp.on && kotlin.math.abs(lamp.kelvin - kelvin) < 500
                        Column(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Palette.card)
                                .then(if (selected) Modifier.border(2.dp, Palette.accent, RoundedCornerShape(18.dp)) else Modifier)
                                .clickable { Lamp.setKelvin(kelvin) }
                                .padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(Modifier.size(30.dp).clip(CircleShape).background(swatch))
                            Spacer(Modifier.height(6.dp))
                            Text(name, fontSize = 15.sp, color = Palette.text)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Power(lamp: LampState) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(150.dp)
                .clip(CircleShape)
                .background(
                    if (lamp.on) Brush.radialGradient(listOf(Color(0xFFFFE2B0), Color(0xFFF29A4A)))
                    else Brush.radialGradient(listOf(Palette.cardHigh, Palette.card)),
                )
                .clickable { Lamp.toggle() },
            contentAlignment = Alignment.Center,
        ) {
            Symbol("lightbulb", 72.dp, if (lamp.on) Color(0xFF5A3415) else Palette.muted)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            if (lamp.on) "Zapnutá · ${lamp.brightness} %" else "Vypnutá",
            fontSize = 18.sp, color = Palette.text,
        )
    }
}

/** A thick bar: tap or drag to set 1–100 %. Sends when the finger lifts, so dragging doesn't flood the lamp. */
@Composable
private fun BrightnessBar(value: Int, on: Boolean) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val shown = dragging ?: (value / 100f)
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Palette.card)
            .pointerInput(Unit) {
                detectTapGestures { Lamp.setBrightness(percent(it.x / size.width)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { dragging = (it.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = { dragging?.let { Lamp.setBrightness(percent(it)) }; dragging = null },
                    onDragCancel = { dragging = null },
                ) { change, _ -> dragging = (change.position.x / size.width).coerceIn(0f, 1f) }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(shown.coerceIn(0f, 1f))
                .background(
                    if (on || dragging != null) Brush.horizontalGradient(listOf(Color(0xFF7A4A1E), Palette.accent))
                    else Brush.horizontalGradient(listOf(Palette.cardHigh, Color(0xFF4A4A4E))),
                ),
        )
        // The handle at the end of the fill.
        Box(
            Modifier
                .padding(start = (maxWidth * shown.coerceIn(0f, 1f) - 5.dp).coerceIn(0.dp, maxWidth - 10.dp))
                .width(10.dp).fillMaxHeight().padding(vertical = 6.dp)
                .background(Color.White, RoundedCornerShape(5.dp)),
        )
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Symbol("brightness_low", 24.dp, Palette.text)
            Spacer(Modifier.weight(1f))
            Text("${percent(shown)} %", fontSize = 18.sp, color = Palette.text)
            Spacer(Modifier.width(10.dp))
            Symbol("brightness_high", 24.dp, Palette.text)
        }
    }
}

private fun percent(fraction: Float) = (fraction * 100).roundToInt().coerceIn(1, 100)
