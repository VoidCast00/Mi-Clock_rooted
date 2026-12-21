package local.smartclock.faces

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import local.smartclock.faces.common.Outfit
import local.smartclock.faces.common.displayStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Background follows the sky through the day; the sun or moon travels along an arc. */
val SkyFace = ClockFace(id = "sky", name = "Obloha") { state ->
    val hour = state.now.hour + state.now.minute / 60f
    val (top, bottom) = skyColors(hour)
    val topColor by animateColorAsState(top, state.motion(tween(3000)), label = "sky-top")
    val bottomColor by animateColorAsState(bottom, state.motion(tween(3000)), label = "sky-bottom")

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(topColor, bottomColor)))) {
        Canvas(Modifier.fillMaxSize()) { drawCelestialArc(hour) }

        BoxWithConstraints(Modifier.fillMaxSize().padding(top = 24.dp), contentAlignment = Alignment.Center) {
            val size = with(LocalDensity.current) { minOf(maxHeight * 0.45f, maxWidth / 2.6f).toSp() }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row {
                    Text(state.hours, style = displayStyle(Outfit, size, FontWeight.SemiBold, Color.White))
                    Text(state.minutes, style = displayStyle(Outfit, size, FontWeight.Normal, Color.White))
                }
                Text(
                    text = "${greeting(state.now.hour)}  ·  ${state.format("EEEE d. MMMM")}",
                    style = TextStyle(
                        fontFamily = Outfit,
                        fontWeight = FontWeight.Light,
                        fontSize = size * 0.12f,
                        color = Color.White.copy(alpha = 0.8f),
                    ),
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

private fun greeting(hour: Int) = when (hour) {
    in 4..10 -> "Dobré ráno" // same hours as the morning screen
    in 11..17 -> "Dobrý deň"
    in 18..22 -> "Dobrý večer"
    else -> "Dobrú noc"
}

/** (hour of day, top color, bottom color), interpolated between neighbours. */
private val SKY = listOf(
    Triple(0f, Color(0xFF070B1F), Color(0xFF161A36)),
    Triple(5f, Color(0xFF141838), Color(0xFF3A2C5C)),
    Triple(6.5f, Color(0xFF5B4B8A), Color(0xFFF2A065)),
    Triple(9f, Color(0xFF3F7FCF), Color(0xFF9CC8EE)),
    Triple(13f, Color(0xFF2A6FD6), Color(0xFF7DB8F0)),
    Triple(17f, Color(0xFF3A5594), Color(0xFFEFA45C)),
    Triple(19f, Color(0xFF4B2F6E), Color(0xFFE8744F)),
    Triple(20.5f, Color(0xFF181540), Color(0xFF3A2D60)),
    Triple(24f, Color(0xFF070B1F), Color(0xFF161A36)),
)

private fun skyColors(hour: Float): Pair<Color, Color> {
    val (a, b) = SKY.zipWithNext().first { (_, next) -> hour <= next.first }
    val f = (hour - a.first) / (b.first - a.first)
    return lerp(a.second, b.second, f) to lerp(a.third, b.third, f)
}

private const val SUNRISE = 6f
private const val SUNSET = 20f

/** Dotted arc across the sky with the sun (day) or a crescent moon (night) on it. */
private fun DrawScope.drawCelestialArc(hour: Float) {
    val isDay = hour in SUNRISE..SUNSET
    val fraction = if (isDay) {
        (hour - SUNRISE) / (SUNSET - SUNRISE)
    } else {
        ((hour - SUNSET + 24f) % 24f) / (24f - SUNSET + SUNRISE)
    }
    val rx = size.width * 0.42f
    val ry = size.height * 0.78f
    val base = Offset(size.width / 2, size.height * 0.96f)

    drawArc(
        color = Color.White.copy(alpha = 0.18f),
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(base.x - rx, base.y - ry),
        size = Size(rx * 2, ry * 2),
        style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 10f))),
    )

    val angle = PI * fraction
    val body = Offset(base.x - rx * cos(angle).toFloat(), base.y - ry * sin(angle).toFloat())
    val r = 12.dp.toPx()
    if (isDay) {
        drawCircle(
            Brush.radialGradient(listOf(Color(0x66FFE08A), Color.Transparent), center = body, radius = r * 3),
            radius = r * 3,
            center = body,
        )
        drawCircle(Color(0xFFFFE08A), radius = r, center = body)
    } else {
        val moon = Path().apply {
            op(
                Path().apply { addOval(Rect(body, r)) },
                Path().apply { addOval(Rect(body + Offset(r * 0.55f, -r * 0.3f), r)) },
                PathOperation.Difference,
            )
        }
        drawPath(moon, Color(0xFFE8E6F0))
    }
}
