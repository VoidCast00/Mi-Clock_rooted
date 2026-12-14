package local.smartclock.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.smartclock.faces.common.MaterialSymbols
import local.smartclock.faces.common.Outfit

/** The app's colours outside the clock faces: near-black panels, one warm accent. */
object Palette {
    val accent = Color(0xFFFF9F0A)
    val panel = Color(0xFF0C0C0E)
    val card = Color(0xFF1C1C1E)
    val cardHigh = Color(0xFF2C2C2E)
    val text = Color(0xFFF2F2F2)
    val muted = Color(0xFF8E8E93)
    val danger = Color(0xFFFF6961)

    // Tile tints in the menu.
    val blue = Color(0xFF7EA6FF)
    val teal = Color(0xFF5AC8B8)
    val green = Color(0xFF7BD88F)
}

private val colors = darkColorScheme(
    primary = Palette.accent,
    onPrimary = Color.Black,
    primaryContainer = Palette.accent,
    onPrimaryContainer = Color.Black,
    secondaryContainer = Palette.cardHigh,
    onSecondaryContainer = Palette.text,
    background = Color.Black,
    onBackground = Palette.text,
    surface = Palette.card,
    onSurface = Palette.text,
    surfaceVariant = Palette.cardHigh,
    onSurfaceVariant = Palette.muted,
    outline = Color(0xFF48484A),
)

private fun Typography.withFont(font: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = font), displayMedium = displayMedium.copy(fontFamily = font),
    displaySmall = displaySmall.copy(fontFamily = font), headlineLarge = headlineLarge.copy(fontFamily = font),
    headlineMedium = headlineMedium.copy(fontFamily = font), headlineSmall = headlineSmall.copy(fontFamily = font),
    titleLarge = titleLarge.copy(fontFamily = font), titleMedium = titleMedium.copy(fontFamily = font),
    titleSmall = titleSmall.copy(fontFamily = font), bodyLarge = bodyLarge.copy(fontFamily = font),
    bodyMedium = bodyMedium.copy(fontFamily = font), bodySmall = bodySmall.copy(fontFamily = font),
    labelLarge = labelLarge.copy(fontFamily = font), labelMedium = labelMedium.copy(fontFamily = font),
    labelSmall = labelSmall.copy(fontFamily = font),
)

private val typography = Typography().withFont(Outfit)

@Composable
fun ClockTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = colors, typography = typography, content = content)

/** A Material Symbols icon by name, e.g. Symbol("alarm"). */
@Composable
fun Symbol(name: String, size: Dp = 24.dp, color: Color = Palette.text, modifier: Modifier = Modifier) =
    Text(name, fontFamily = MaterialSymbols, fontSize = size.value.sp, color = color, modifier = modifier)

/** Round icon button, e.g. the back arrow. */
@Composable
fun RoundIconButton(icon: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 44.dp) {
    Box(
        modifier.size(size).background(Palette.cardHigh, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Symbol(icon, size = size * 0.55f) }
}

/** Header of every full screen: back arrow, title, optional controls on the right. */
@Composable
fun ScreenHeader(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIconButton("arrow_back", onBack)
        Spacer(Modifier.width(14.dp))
        if (title.isNotEmpty()) Text(title, fontFamily = Outfit, fontWeight = FontWeight.Normal, fontSize = 22.sp, color = Palette.text)
        Spacer(Modifier.weight(1f))
        actions()
    }
}

/** Space under a [ScreenHeader]. */
val HeaderGap = Modifier.padding(top = 8.dp)
