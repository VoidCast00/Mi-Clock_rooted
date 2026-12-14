package local.smartclock.faces.common

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import local.smartclock.R

/**
 * Outfit (SIL OFL): geometric sans. Static instances cut from the variable font, because
 * Compose caches resource fonts by id and would draw every weight of one variable file alike.
 */
val Outfit = FontFamily(
    Font(R.font.outfit_extralight, FontWeight.ExtraLight),
    Font(R.font.outfit_light, FontWeight.Light),
    Font(R.font.outfit_regular, FontWeight.Normal),
    Font(R.font.outfit_semibold, FontWeight.SemiBold),
)

/**
 * Material Symbols (Apache 2.0) icons: write the icon's name as text in this font, e.g.
 * Text("clear_day", fontFamily = MaterialSymbols). Names: fonts.google.com/icons.
 */
val MaterialSymbols = FontFamily(Font(R.font.material_symbols))

/** Bebas Neue (SIL OFL): condensed all-caps display face, one weight. */
val BebasNeue = FontFamily(Font(R.font.bebas_neue))

/** Shared palette so faces look like one family. */
object FaceColors {
    val primary = Color(0xFFF2F2F2)
    val secondary = Color(0xFF8E8E93)
    val accent = Color(0xFFFF9F0A)
    val card = Color(0xFF232327)
}

/**
 * Text style for big display numbers: line box trimmed to the glyphs, so digits center
 * properly in cards and rows instead of carrying the font's built-in top/bottom padding.
 */
fun displayStyle(
    fontFamily: FontFamily,
    fontSize: TextUnit,
    fontWeight: FontWeight = FontWeight.Normal,
    color: Color = FaceColors.primary,
) = TextStyle(
    fontFamily = fontFamily,
    fontWeight = fontWeight,
    fontSize = fontSize,
    color = color,
    lineHeight = fontSize,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)
