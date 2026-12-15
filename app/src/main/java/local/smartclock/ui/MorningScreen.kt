package local.smartclock.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import local.smartclock.alarms.Alarm
import local.smartclock.alarms.AlarmKind
import local.smartclock.weather.HourForecast
import local.smartclock.weather.Weather
import local.smartclock.weather.degrees
import local.smartclock.weather.describe
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val SK = Locale.forLanguageTag("sk")
private const val SHOW_MS = 5 * 60_000L

/**
 * After an alarm is switched off ("Vypnúť"): a greeting and the day's weather at a glance.
 * Tap anywhere to go back to the clock; it also goes back by itself after a few minutes.
 */
@Composable
fun MorningScreen(
    now: ZonedDateTime,
    weather: Weather?,
    pending: List<Alarm>,
    is24Hour: Boolean,
    animated: Boolean,
    onClose: () -> Unit,
) {
    val appear = remember { Animatable(if (animated) 0f else 1f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(600)) }
    LaunchedEffect(Unit) {
        delay(SHOW_MS)
        onClose()
    }
    val greeting = when (now.hour) {
        in 4..10 -> "Dobré ráno"
        in 11..17 -> "Dobrý deň"
        else -> "Dobrý večer"
    }
    val date = now.format(DateTimeFormatter.ofPattern("EEEE d. MMMM", SK)).replaceFirstChar { it.titlecase(SK) }
    val nameDay = local.smartclock.calendar.SlovakCalendar.dayText(now.toLocalDate())?.replaceFirstChar { it.titlecase(SK) }
    val time = now.format(DateTimeFormatter.ofPattern(if (is24Hour) "H:mm" else "h:mm", SK))

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF14213D), Color(0xFF2B2440), Color(0xFF4A3426))))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClose)
            .graphicsLayer { alpha = appear.value },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 20.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(greeting, fontSize = 34.sp, fontWeight = FontWeight.Light, color = Palette.text)
                    Text(date, fontSize = 16.sp, color = Color(0xFFBFC3D6))
                    nameDay?.let {
                        Text(it, fontSize = 15.sp, color = Color(0xFFFFD27A), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
                Text(time, fontSize = 40.sp, fontWeight = FontWeight.Light, color = Palette.text)
            }
            Spacer(Modifier.height(16.dp))
            if (weather != null) {
                Today(weather)
                Spacer(Modifier.height(14.dp))
                Hours(weather.hours, now)
            } else {
                Text("Počasie sa nepodarilo načítať.", fontSize = 17.sp, color = Color(0xFFBFC3D6))
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                nextAlarmText(pending, now, is24Hour)?.let {
                    Symbol("alarm", 18.dp, Palette.accent)
                    Spacer(Modifier.width(6.dp))
                    Text(it, fontSize = 15.sp, color = Palette.text)
                }
                Spacer(Modifier.weight(1f))
                Text("Ťuknite kamkoľvek", fontSize = 13.sp, color = Color(0x99FFFFFF))
            }
        }
    }
}

@Composable
private fun Today(w: Weather) {
    val (text, icon) = describe(w.code, w.isDay)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Symbol(icon, 60.dp, Color(0xFFFFD27A))
        Spacer(Modifier.width(14.dp))
        Column {
            Text(degrees(w.temperature), fontSize = 44.sp, color = Palette.text, lineHeight = 46.sp)
            Text(text, fontSize = 16.sp, color = Color(0xFFBFC3D6))
        }
        Spacer(Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("Dnes ${degrees(w.today.max)} / ${degrees(w.today.min)}", fontSize = 17.sp, color = Palette.text)
            w.today.rainChance?.let {
                Text("Zrážky $it %", fontSize = 15.sp, color = if (it >= 40) Color(0xFF8EC5FF) else Color(0xFFBFC3D6))
            }
            val sun = listOfNotNull(w.today.sunrise?.let { "Východ ${clock(it)}" }, w.today.sunset?.let { "západ ${clock(it)}" })
            if (sun.isNotEmpty()) Text(sun.joinToString(" · "), fontSize = 14.sp, color = Color(0xFFBFC3D6))
        }
    }
}

/** The next few 3-hour steps from now, as small cards. */
@Composable
private fun Hours(hours: List<HourForecast>, now: ZonedDateTime) {
    val from = now.truncatedTo(ChronoUnit.HOURS).plusHours(1).toLocalDateTime().toString().take(13) // "2026-12-15T09"
    val upcoming = hours.filter { it.time.take(13) >= from }.filterIndexed { i, _ -> i % 3 == 0 }.take(5)
    if (upcoming.isEmpty()) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        upcoming.forEach { h ->
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x22FFFFFF))
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("${h.hour}:00", fontSize = 13.sp, color = Color(0xFFBFC3D6))
                Symbol(describe(h.code, h.isDay).second, 24.dp, Palette.text)
                Text(degrees(h.temperature), fontSize = 16.sp, color = Palette.text)
                val rain = h.rainChance?.takeIf { it >= 20 }
                Text(if (rain != null) "$rain %" else " ", fontSize = 11.sp, color = Color(0xFF8EC5FF))
            }
        }
    }
}

/** "07:42" → "7:42". */
private fun clock(hhmm: String) = hhmm.removePrefix("0")

private fun nextAlarmText(pending: List<Alarm>, now: ZonedDateTime, is24Hour: Boolean): String? {
    val next = pending.filter { it.kind == AlarmKind.Alarm }.minByOrNull { it.at } ?: return null
    val at = Instant.ofEpochMilli(next.at).atZone(ZoneId.systemDefault())
    val days = ChronoUnit.DAYS.between(now.toLocalDate(), at.toLocalDate())
    val day = when (days) {
        0L -> "dnes"
        1L -> "zajtra"
        else -> at.format(DateTimeFormatter.ofPattern("EEEE", SK))
    }
    return "Ďalší budík: $day ${at.format(DateTimeFormatter.ofPattern(if (is24Hour) "H:mm" else "h:mm a", SK))}"
}
