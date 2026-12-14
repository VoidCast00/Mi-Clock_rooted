package local.smartclock.faces

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import local.smartclock.faces.common.FaceColors
import local.smartclock.faces.common.Outfit
import local.smartclock.faces.common.RollingText
import local.smartclock.faces.common.displayStyle

/** Large thin digits that roll when they change, a softly blinking colon, and the date. */
val ClassicFace = ClockFace(id = "classic", name = "Klasické", tick = Tick.Second) { state ->
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val digitSize = with(LocalDensity.current) { minOf(maxHeight * 0.5f, maxWidth / 2.7f).toSp() }
        val digits = displayStyle(Outfit, digitSize, FontWeight.ExtraLight)
        val colonAlpha by animateFloatAsState(
            targetValue = if (state.animated && state.now.second % 2 == 1) 0.25f else 1f,
            animationSpec = state.motion(tween(500)),
            label = "colon",
        )

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = state.format("EEEE  ·  d. MMMM").uppercase(),
                style = TextStyle(
                    fontFamily = Outfit,
                    fontWeight = FontWeight.Light,
                    fontSize = digitSize * 0.11f,
                    letterSpacing = 0.25.em,
                    color = FaceColors.secondary,
                ),
                modifier = Modifier.padding(bottom = 12.dp),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                RollingText(state.hours, digits, animated = state.animated)
                Text(":", style = digits, modifier = Modifier.alpha(colonAlpha))
                RollingText(state.minutes, digits, animated = state.animated)
            }
        }
    }
}
