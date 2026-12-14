package local.smartclock.faces

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import local.smartclock.faces.common.FaceColors
import local.smartclock.faces.common.Outfit
import local.smartclock.faces.common.displayStyle

/** Analog dial with a tick-tock second hand, date on the side. */
val AnalogFace = ClockFace(
    id = "analog", name = "Ručičkové", tick = Tick.Second,
    weatherAlignment = androidx.compose.ui.Alignment.BottomEnd, // under the date; the dial fills the bottom centre
) { state ->
    val now = state.now
    val secondAngle = animatedAngle(now.second * 6f, state.motion(spring(dampingRatio = 0.4f, stiffness = 800f)))
    val minuteAngle = animatedAngle(now.minute * 6f + now.second * 0.1f, state.motion(tween(300)))
    val hourAngle = animatedAngle((now.hour % 12) * 30f + now.minute * 0.5f, state.motion(tween(300)))

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val dial = maxHeight * 0.86f
        Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Canvas(Modifier.size(dial)) {
                drawDial()
                drawHand(hourAngle, length = 0.5f, width = 7.dp, color = FaceColors.primary)
                drawHand(minuteAngle, length = 0.78f, width = 4.dp, color = FaceColors.primary)
                drawHand(secondAngle, length = 0.88f, width = 1.5.dp, color = FaceColors.accent, tail = 0.16f)
                drawCircle(FaceColors.accent, radius = 5.dp.toPx())
                drawCircle(Color.Black, radius = 2.dp.toPx())
            }
            DateColumn(state, dial)
        }
    }
}

@Composable
private fun DateColumn(state: FaceState, dial: Dp) {
    val scale = dial.value / 275f // tuned at 275dp dial (Mi Smart Clock)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            state.format("EEEE").uppercase(),
            style = TextStyle(
                fontFamily = Outfit,
                fontWeight = FontWeight.Light,
                fontSize = (16 * scale).sp,
                letterSpacing = 0.3.em,
                color = FaceColors.accent,
            ),
        )
        Text(state.format("d"), style = displayStyle(Outfit, (110 * scale).sp, FontWeight.ExtraLight))
        Text(
            state.format("MMMM"),
            style = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Light, fontSize = (24 * scale).sp, color = FaceColors.primary),
        )
        Text(
            state.time,
            style = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Light, fontSize = (18 * scale).sp, color = FaceColors.secondary),
        )
    }
}

/**
 * Animates a hand toward [target] degrees along the shortest way round, so 59s → 0s ticks
 * forward 6° instead of spinning back a full turn.
 */
@Composable
private fun animatedAngle(target: Float, spec: AnimationSpec<Float>): Float {
    val angle = remember { Animatable(target) }
    LaunchedEffect(target) {
        val delta = ((target - angle.value) % 360f + 540f) % 360f - 180f
        angle.animateTo(angle.value + delta, spec)
    }
    return angle.value
}

private fun DrawScope.drawDial() {
    val radius = size.minDimension / 2
    for (i in 0 until 60) {
        val major = i % 5 == 0
        rotate(i * 6f) {
            drawLine(
                color = if (major) FaceColors.primary else FaceColors.secondary.copy(alpha = 0.5f),
                start = Offset(center.x, center.y - radius),
                end = Offset(center.x, center.y - radius * (if (major) 0.88f else 0.95f)),
                strokeWidth = (if (major) 3.dp else 1.5.dp).toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
}

private fun DrawScope.drawHand(angle: Float, length: Float, width: Dp, color: Color, tail: Float = 0f) {
    val radius = size.minDimension / 2
    rotate(angle) {
        drawLine(
            color = color,
            start = Offset(center.x, center.y + radius * tail),
            end = Offset(center.x, center.y - radius * length),
            strokeWidth = width.toPx(),
            cap = StrokeCap.Round,
        )
    }
}
