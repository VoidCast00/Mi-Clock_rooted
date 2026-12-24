package local.smartclock.faces

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.smartclock.faces.common.FaceColors
import local.smartclock.faces.common.Outfit
import local.smartclock.faces.common.displayStyle

private val NOMINATIVE = listOf(
    "jedna", "dve", "tri", "štyri", "päť", "šesť", "sedem", "osem", "deväť", "desať", "jedenásť", "dvanásť",
)
private val ACCUSATIVE = listOf(
    "jednu", "dve", "tri", "štyri", "päť", "šesť", "sedem", "osem", "deväť", "desať", "jedenásť", "dvanásť",
)
private val ORDINAL = listOf(
    "jednej", "druhej", "tretej", "štvrtej", "piatej", "šiestej",
    "siedmej", "ôsmej", "deviatej", "desiatej", "jedenástej", "dvanástej",
)
private val WEEKDAYS_LOWER = listOf("pondelok", "utorok", "streda", "štvrtok", "piatok", "sobota", "nedeľa")
private val MONTHS_GENITIVE = listOf(
    "januára", "februára", "marca", "apríla", "mája", "júna",
    "júla", "augusta", "septembra", "októbra", "novembra", "decembra",
)

/**
 * The time as a Slovak speaker says it: (lead-in, hour word, time of day), e.g.
 * ("Je skoro štvrť na", "deväť", "ráno"). Always 12-hour based. The time of day is null
 * around midnight and noon, where the hour word already says it.
 */
internal fun phrase(hour24: Int, minute: Int): Triple<String, String, String?> {
    val h = hour24.mod(24)
    val m = minute.mod(60)
    when {
        h == 0 && m == 0 -> return Triple("Je", "polnoc", null)
        h == 0 && m <= 7 -> return Triple("Je po", "polnoci", null)
        h == 23 && m >= 53 -> return Triple("Je skoro", "polnoc", null)
        h == 12 && m == 0 -> return Triple("Je", "poludnie", null)
        h == 12 && m <= 7 -> return Triple("Je po", "poludní", null)
        h == 11 && m >= 53 -> return Triple("Je skoro", "poludnie", null)
    }
    val current = (h % 12).let { if (it == 0) 12 else it } - 1 // index into the word lists
    val next = ((h + 1) % 12).let { if (it == 0) 12 else it } - 1
    val (lead, word) = when (m) {
        0 -> "Je presne" to NOMINATIVE[current]
        in 1..7 -> "Je po" to ORDINAL[current]
        in 8..14 -> "Je skoro štvrť na" to ACCUSATIVE[next]
        15 -> "Je štvrť na" to ACCUSATIVE[next]
        in 16..22 -> "Je po štvrť na" to ACCUSATIVE[next]
        in 23..29 -> "Je skoro pol" to ORDINAL[next]
        30 -> "Je pol" to ORDINAL[next]
        in 31..37 -> "Je po pol" to ORDINAL[next]
        in 38..44 -> "Je skoro tri štvrte na" to ACCUSATIVE[next]
        45 -> "Je tri štvrte na" to ACCUSATIVE[next]
        in 46..52 -> "Je po tri štvrte na" to ACCUSATIVE[next]
        else -> "Je skoro" to NOMINATIVE[next]
    }
    val timeOfDay = when (h) {
        in 0..3 -> "v noci"
        in 4..8 -> "ráno"
        in 9..11 -> "dopoludnia"
        in 12..17 -> "popoludní"
        in 18..22 -> "večer"
        else -> "v noci"
    }
    return Triple(lead, word, timeOfDay)
}

private val LeadColor = Color(0xFFA7A29A)
private val ExactTimeColor = Color(0xFFBDBDC2)
private val NightWordColor = Color(0xFFD6D6D6)

/** The time in Slovak words ("Je skoro štvrť na deväť"), the time of day and date, exact time small. */
val WordsFace = ClockFace(
    id = "words", name = "Slovné", tick = Tick.Minute,
    weatherAlignment = Alignment.BottomEnd, // right of the exact time
) { state ->
    val (lead, word, timeOfDay) = phrase(state.now.hour, state.now.minute)
    val wordColor by animateColorAsState(
        if (state.night) NightWordColor else FaceColors.primary, state.motion(tween(1500)), label = "words-night",
    )
    val date = state.now.toLocalDate()
    val dateText = "${WEEKDAYS_LOWER[date.dayOfWeek.value - 1]} ${date.dayOfMonth}. ${MONTHS_GENITIVE[date.monthValue - 1]}"

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wordMaxWidth = maxWidth - 72.dp
        Column(
            Modifier.fillMaxSize().padding(start = 36.dp, end = 36.dp, top = 60.dp, bottom = 64.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            if (state.animated) {
                AnimatedContent(
                    targetState = lead to word,
                    transitionSpec = {
                        (fadeIn(tween(700)) + slideInVertically { it / 6 }) togetherWith fadeOut(tween(400)) using
                            SizeTransform(clip = false)
                    },
                    contentAlignment = Alignment.CenterStart,
                    label = "words-phrase",
                ) { (l1, l2) -> PhraseLines(l1, l2, wordColor, wordMaxWidth) }
            } else {
                PhraseLines(lead, word, wordColor, wordMaxWidth)
            }
            Text(
                buildAnnotatedString {
                    if (timeOfDay != null) {
                        withStyle(SpanStyle(color = FaceColors.accent)) { append(timeOfDay) }
                        append("  ·  ")
                    }
                    append(dateText)
                },
                style = TextStyle(
                    fontFamily = Outfit, fontWeight = FontWeight.Light, fontSize = 22.sp, color = FaceColors.secondary,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            state.time,
            style = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Normal, fontSize = 40.sp, color = ExactTimeColor),
            maxLines = 1,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 36.dp, bottom = 14.dp),
        )
    }
}

/** Lead-in line and the big hour word, which shrinks (down to 56sp) to fit [maxWidth]. */
@Composable
private fun PhraseLines(lead: String, word: String, wordColor: Color, maxWidth: Dp) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val wordSize = remember(word, maxWidth, density) {
        val width = with(density) { measurer.measure(word, displayStyle(Outfit, 96.sp, FontWeight.SemiBold)).size.width.toDp() }
        if (width <= maxWidth) 96f else (96f * (maxWidth / width)).coerceAtLeast(56f)
    }
    Column {
        Text(
            lead,
            style = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Light, fontSize = 34.sp, color = LeadColor),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box(Modifier.padding(top = 4.dp, bottom = 8.dp)) {
            Text(word, style = displayStyle(Outfit, wordSize.sp, FontWeight.SemiBold, wordColor), maxLines = 1)
        }
    }
}
