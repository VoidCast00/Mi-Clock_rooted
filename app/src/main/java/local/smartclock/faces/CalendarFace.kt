package local.smartclock.faces

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.layout
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import java.time.DayOfWeek
import java.time.LocalDate
import local.smartclock.calendar.SlovakCalendar
import local.smartclock.faces.common.BebasNeue
import local.smartclock.faces.common.FaceColors
import local.smartclock.faces.common.Outfit
import local.smartclock.faces.common.RollingText
import local.smartclock.faces.common.displayStyle

private val MONTHS = listOf(
    "január", "február", "marec", "apríl", "máj", "jún",
    "júl", "august", "september", "október", "november", "december",
)
private val WEEKDAYS = listOf("Pondelok", "Utorok", "Streda", "Štvrtok", "Piatok", "Sobota", "Nedeľa")

/** Colours of the paper page; day and night variants are blended by [blend]. */
private class PageColors(
    val edge1: Color, val edge2: Color, val fill: Color, val band: Color, val bandText: Color,
    val ring: Color, val ink: Color, val red: Color, val divider: Color, val label: Color, val names: Color,
)

private val DayPage = PageColors(
    edge1 = Color(0xFFD9D2C6), edge2 = Color(0xFFBDB5A8), fill = Color(0xFFF4EFE6),
    band = Color(0xFFC8342B), bandText = Color(0xFFFFFFFF), ring = Color(0xFF2A2A2A),
    ink = Color(0xFF1F1D1A), red = Color(0xFFC8342B), divider = Color(0xFFD9CFBF),
    label = Color(0xFF8A8174), names = Color(0xFF3B3732),
)

private val NightPage = PageColors(
    edge1 = Color(0xFF151413), edge2 = Color(0xFF100F0E), fill = Color(0xFF1C1A18),
    band = Color(0xFF4A1C19), bandText = Color(0xFFB8A89A), ring = Color(0xFF0A0A0A),
    ink = Color(0xFFCFC6B8), red = Color(0xFFC0605A), divider = Color(0xFF3A3633),
    label = Color(0xFF6E675E), names = Color(0xFFA69E92),
)

private fun blend(t: Float) = if (t <= 0f) DayPage else if (t >= 1f) NightPage else PageColors(
    lerp(DayPage.edge1, NightPage.edge1, t), lerp(DayPage.edge2, NightPage.edge2, t),
    lerp(DayPage.fill, NightPage.fill, t), lerp(DayPage.band, NightPage.band, t),
    lerp(DayPage.bandText, NightPage.bandText, t), lerp(DayPage.ring, NightPage.ring, t),
    lerp(DayPage.ink, NightPage.ink, t), lerp(DayPage.red, NightPage.red, t),
    lerp(DayPage.divider, NightPage.divider, t), lerp(DayPage.label, NightPage.label, t),
    lerp(DayPage.names, NightPage.names, t),
)

/** "Zajtra má meniny Štefan", "Zajtra majú meniny Adam a Eva", or null when nobody has a name day. */
internal fun tomorrowNamesText(names: String): String? {
    val list = names.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    return when (list.size) {
        0 -> null
        1 -> "Zajtra má meniny ${list[0]}"
        else -> "Zajtra majú meniny ${list.dropLast(1).joinToString(", ")} a ${list.last()}"
    }
}

/** A page of a Slovak tear-off wall calendar with today's name day, and a calm digital time. */
val CalendarFace = ClockFace(
    id = "calendar", name = "Kalendár", tick = Tick.Minute,
    weatherAlignment = Alignment.BottomEnd, // under the time, right of the page
) { state ->
    val date = state.now.toLocalDate()
    var shown by remember { mutableStateOf(date) }
    var torn by remember { mutableStateOf<LocalDate?>(null) }
    val tear = remember { Animatable(0f) }
    LaunchedEffect(date) {
        if (date != shown) {
            if (state.animated) {
                torn = shown
                shown = date
                try {
                    tear.snapTo(0f)
                    tear.animateTo(1f, tween(900, easing = FastOutLinearInEasing))
                } finally {
                    torn = null
                }
            } else {
                shown = date
            }
        }
    }
    val nightAmount by animateFloatAsState(if (state.night) 1f else 0f, state.motion(tween(1500)), label = "page-night")
    val colors = blend(nightAmount)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Laid out for 533×320dp (Mi Smart Clock); scaled on other screens.
        val k = minOf(maxWidth / 533.dp, maxHeight / 320.dp)
        val density = LocalDensity.current
        fun u(v: Float): Dp = (v * k).dp
        fun s(v: Float): TextUnit = with(density) { (v * k).dp.toSp() }

        // Calendar pad, left: two page edges peeking out below, today's page, the torn page on top.
        Box(Modifier.offset(u(20f), u(62f)).size(u(180f), u(240f))) {
            val corner = RoundedCornerShape(u(6f))
            Box(Modifier.matchParentSize().offset(y = u(6f)).background(colors.edge2, corner))
            Box(Modifier.matchParentSize().offset(y = u(3f)).background(colors.edge1, corner))
            Page(shown, colors, ::u, ::s, Modifier.matchParentSize())
            torn?.let { old ->
                Page(
                    old, colors, ::u, ::s,
                    Modifier.matchParentSize().graphicsLayer {
                        val p = tear.value
                        transformOrigin = TransformOrigin(1f, 0f)
                        rotationZ = 14f * p
                        translationY = p * p * u(320f).toPx()
                        alpha = (1f - p * p).coerceIn(0f, 1f)
                    },
                )
            }
        }

        // Time and tomorrow's name day, right. The bottom 48dp is left for the weather bar.
        val areaWidth = u(305f)
        val measurer = rememberTextMeasurer()
        val timeStyle = remember(areaWidth, density) {
            val target = minOf(areaWidth / 2.75f, u(118f))
            val base = displayStyle(Outfit, with(density) { target.toSp() }, FontWeight.Normal)
            // RollingText puts every digit in a cell as wide as the widest digit.
            val digit = (0..9).maxOf { measurer.measure("$it", base).size.width }
            val width = with(density) { (4 * digit + measurer.measure(":", base).size.width).toDp() }
            val size = if (width > areaWidth) target * (areaWidth / width) * 0.98f else target
            displayStyle(Outfit, with(density) { size.toSp() }, FontWeight.Normal)
        }
        val tomorrow = tomorrowNamesText(SlovakCalendar.names(date.plusDays(1)))
        Box(
            Modifier.offset(u(216f), u(60f)).size(areaWidth, u(212f)),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RollingText(state.hours, timeStyle, animated = state.animated)
                    Text(":", style = timeStyle)
                    RollingText(state.minutes, timeStyle, animated = state.animated)
                }
                if (tomorrow != null) {
                    Text(
                        tomorrow,
                        style = TextStyle(
                            fontFamily = Outfit, fontWeight = FontWeight.Light, fontSize = s(16f),
                            color = FaceColors.secondary, textAlign = TextAlign.Center,
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = u(10f)),
                    )
                }
            }
        }
    }
}

/** One calendar page for [date]: red band with the month, big day number, weekday, name day or holiday. */
@Composable
private fun Page(
    date: LocalDate,
    c: PageColors,
    u: (Float) -> Dp,
    s: (Float) -> TextUnit,
    modifier: Modifier,
) {
    val holiday = SlovakCalendar.holiday(date)?.takeIf { it.isNotBlank() }
    val names = SlovakCalendar.names(date).trim()
    val ink = if (date.dayOfWeek == DayOfWeek.SUNDAY || holiday != null) c.red else c.ink
    val bandHeight = u(40f)
    val radius = u(6f)
    val ringRadius = u(4f)

    Box(
        modifier.drawBehind {
            val r = radius.toPx()
            drawRoundRect(c.fill, cornerRadius = CornerRadius(r))
            val band = Path().apply {
                addRoundRect(
                    RoundRect(
                        left = 0f, top = 0f, right = size.width, bottom = bandHeight.toPx(),
                        topLeftCornerRadius = CornerRadius(r), topRightCornerRadius = CornerRadius(r),
                    ),
                )
            }
            drawPath(band, c.band)
            for (x in floatArrayOf(0.28f, 0.72f)) {
                drawCircle(c.ring, ringRadius.toPx(), Offset(size.width * x, 0f))
            }
        },
    ) {
        Column(Modifier.matchParentSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(bandHeight), contentAlignment = Alignment.Center) {
                Text(
                    MONTHS[date.monthValue - 1].uppercase(),
                    style = TextStyle(fontFamily = BebasNeue, fontSize = s(24f), letterSpacing = 0.1.em, color = c.bandText),
                    maxLines = 1,
                )
            }
            Column(
                Modifier.fillMaxWidth().weight(1f).padding(start = u(10f), end = u(10f), top = u(6f)).clipToBounds(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Bebas digits are ~0.7 em tall; a tight line box leaves room for the name day below.
                Text(
                    "${date.dayOfMonth}",
                    style = displayStyle(BebasNeue, s(96f), color = ink).copy(lineHeight = s(70f)),
                    maxLines = 1,
                    // The font leaves empty room under the digits: give it back to the text below.
                    modifier = Modifier.padding(top = u(6f)).layout { m, c ->
                        val p = m.measure(c)
                        layout(p.width, (p.height - u(22f).roundToPx()).coerceAtLeast(0)) { p.place(0, 0) }
                    },
                )
                Text(
                    WEEKDAYS[date.dayOfWeek.value - 1],
                    style = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = s(19f), color = ink),
                    maxLines = 1,
                    modifier = Modifier.padding(top = u(2f)),
                )
                // A holiday needs up to three lines below, so the divider gives up a little room then.
                Box(
                    Modifier.padding(vertical = u(5f))
                        .width(u(180f * 0.6f)).height(u(1f)).background(c.divider),
                )
                val centered = TextAlign.Center
                if (holiday != null) {
                    Text(
                        holiday,
                        style = TextStyle(
                            fontFamily = Outfit, fontSize = s(13f), lineHeight = s(15f),
                            color = c.red, textAlign = centered,
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (names.isNotEmpty()) {
                        Text(
                            names,
                            style = TextStyle(fontFamily = Outfit, fontSize = s(16f), color = c.names, textAlign = centered),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else if (names.isNotEmpty()) {
                    Text(
                        "MENINY",
                        style = TextStyle(fontFamily = Outfit, fontSize = s(11f), letterSpacing = 0.15.em, color = c.label),
                        maxLines = 1,
                    )
                    Text(
                        names,
                        style = TextStyle(
                            fontFamily = Outfit, fontSize = s(17f), lineHeight = s(20f),
                            color = c.names, textAlign = centered,
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
