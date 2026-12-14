package local.smartclock.faces

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import local.smartclock.faces.common.BebasNeue
import local.smartclock.faces.common.FaceColors
import local.smartclock.faces.common.Outfit
import local.smartclock.faces.common.displayStyle
import kotlin.math.abs
import kotlin.math.sin

/** Split-flap cards: each changing digit flips down like a mechanical flip clock. */
val FlipFace = ClockFace(id = "flip", name = "Preklápacie") { state ->
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val gap = 8.dp
        val groupGap = 28.dp
        val cardWidth = minOf((maxWidth - 64.dp - gap * 2 - groupGap) / 4, maxHeight * 0.62f * 0.7f)
        val cardHeight = cardWidth / 0.7f
        val fontSize = with(LocalDensity.current) { (cardHeight * 0.92f).toSp() }
        val digits = displayStyle(BebasNeue, fontSize)

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(groupGap)) {
                listOf(state.hours.padStart(2, ' '), state.minutes).forEach { group ->
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        group.forEach { FlipCard(it, cardWidth, cardHeight, digits, state.animated) }
                    }
                }
            }
            Text(
                text = state.format("EEEE d. MMMM"),
                style = TextStyle(
                    fontFamily = Outfit,
                    fontWeight = FontWeight.Light,
                    fontSize = fontSize * 0.15f,
                    color = FaceColors.secondary,
                ),
            )
        }
    }
}

/**
 * One split-flap card. On change the old top half falls forward to reveal the new top, then
 * the new bottom half lands over the old bottom; four clipped layers do the trick.
 */
@Composable
private fun FlipCard(char: Char, width: Dp, height: Dp, style: TextStyle, animated: Boolean) {
    var current by remember { mutableStateOf(char) }
    var previous by remember { mutableStateOf(char) }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(char) {
        if (char == current) return@LaunchedEffect
        previous = current
        current = char
        if (!animated) return@LaunchedEffect
        progress.snapTo(0f)
        progress.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
    }

    val p = progress.value
    Box(Modifier.size(width, height)) {
        CardHalf(current, top = true, style = style)
        CardHalf(previous, top = false, style = style)
        if (p < 0.5f) {
            val angle = -180f * p // 0 → -90: old top falls away
            CardHalf(previous, top = true, style = style, rotationX = angle, shade = abs(sin(Math.toRadians(angle.toDouble()))).toFloat())
        } else {
            val angle = 180f * (1f - p) // 90 → 0: new bottom lands
            CardHalf(current, top = false, style = style, rotationX = angle, shade = abs(sin(Math.toRadians(angle.toDouble()))).toFloat())
        }
        // Hinge line between the halves.
        Box(
            Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(2.dp)
                .background(Color.Black)
        )
    }
}

@Composable
private fun CardHalf(char: Char, top: Boolean, style: TextStyle, rotationX: Float = 0f, shade: Float = 0f) {
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                this.rotationX = rotationX
                transformOrigin = TransformOrigin.Center // the hinge is the card's middle
                cameraDistance = 10f * density
            }
            .drawWithContent {
                val half = size.height / 2
                clipRect(top = if (top) 0f else half, bottom = if (top) half else size.height) {
                    this@drawWithContent.drawContent()
                    if (shade > 0f) drawRect(Color.Black.copy(alpha = shade * 0.5f))
                }
            }
            .background(FaceColors.card, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(char.toString(), style = style)
    }
}
