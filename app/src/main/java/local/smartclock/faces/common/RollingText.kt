package local.smartclock.faces.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset

/**
 * Text whose characters roll in individually when they change (12:59 → 13:00 rolls three
 * digits). Digits sit in equal-width cells so the layout doesn't shift as numbers change,
 * even with fonts that have proportional digits. With [animated] false it changes instantly.
 */
@Composable
fun RollingText(text: String, style: TextStyle, modifier: Modifier = Modifier, animated: Boolean = true) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val digitWidth = remember(style, density) {
        with(density) { (0..9).maxOf { measurer.measure("$it", style).size.width }.toDp() }
    }
    Row(modifier) {
        text.forEachIndexed { index, char ->
            // Keyed from the end so "9:59" → "10:00" keeps the minute digits in place.
            key(text.length - index) {
                if (!animated) {
                    Cell(char, style, digitWidth)
                } else {
                    AnimatedContent(
                        targetState = char,
                        transitionSpec = {
                            val spec = tween<IntOffset>(500, easing = FastOutSlowInEasing)
                            (slideInVertically(spec) { -it } + fadeIn(tween(400))) togetherWith
                                (slideOutVertically(spec) { it } + fadeOut(tween(300))) using
                                SizeTransform(clip = true)
                        },
                        contentAlignment = Alignment.Center,
                        label = "rolling-char",
                    ) { c -> Cell(c, style, digitWidth) }
                }
            }
        }
    }
}

@Composable
private fun Cell(char: Char, style: TextStyle, digitWidth: Dp) {
    Text(
        text = char.toString(),
        style = style,
        textAlign = TextAlign.Center,
        modifier = if (char.isDigit()) Modifier.width(digitWidth) else Modifier,
    )
}
