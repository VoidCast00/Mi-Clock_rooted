package local.smartclock.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.smartclock.Screen
import local.smartclock.alarms.Alarm
import local.smartclock.alarms.AlarmKind
import local.smartclock.alarms.timeText
import local.smartclock.faces.common.Outfit
import local.smartclock.weather.Weather
import local.smartclock.weather.degrees
import local.smartclock.weather.describe
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * The long-press menu: four big tiles over the blurred clock, each saying what's behind it,
 * and a status line (next alarm, weather) on top. A tap outside the tiles goes back.
 */
@Composable
fun HomeMenu(
    now: ZonedDateTime,
    pending: List<Alarm>,
    weather: Weather?,
    faceName: String,
    music: local.smartclock.music.NowPlaying,
    radio: local.smartclock.radio.RadioState,
    lamp: local.smartclock.lamp.LampState,
    is24Hour: Boolean,
    animated: Boolean,
    onNavigate: (Screen) -> Unit,
) {
    val appear = remember { Animatable(if (animated) 0f else 1f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(220, easing = FastOutSlowInEasing)) }

    val nextAlarm = pending.filter { it.kind == AlarmKind.Alarm }.minByOrNull { it.at }
    val timers = pending.count { it.kind == AlarmKind.Timer }
    val alarmsOn = pending.count { it.kind == AlarmKind.Alarm && !it.id.endsWith("-snooze") }
    val alarmText = when {
        timers == 1 -> "Časovač beží"
        timers > 1 -> "Bežia $timers časovače"
        alarmsOn == 0 -> "Žiadny zapnutý"
        alarmsOn == 1 -> "1 zapnutý"
        alarmsOn in 2..4 -> "$alarmsOn zapnuté"
        else -> "$alarmsOn zapnutých"
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(remember { MutableInteractionSource() }, indication = null) { onNavigate(Screen.Clock) }
            .graphicsLayer {
                alpha = appear.value
                val scale = 0.96f + 0.04f * appear.value
                scaleX = scale
                scaleY = scale
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // "Utorok 15. decembra · meniny má Ivica"
            Text(
                listOfNotNull(
                    now.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d. MMMM", java.util.Locale.forLanguageTag("sk")))
                        .replaceFirstChar { it.titlecase() },
                    local.smartclock.calendar.SlovakCalendar.dayText(now.toLocalDate()),
                ).joinToString("  ·  "),
                fontFamily = Outfit, fontSize = 16.sp, color = Palette.text,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(8.dp))
            StatusLine(nextAlarm, now, weather, is24Hour)
            Spacer(Modifier.height(16.dp))
            // A fifth tile for the desk lamp once one is paired; the tiles get narrower to fit.
            val narrow = lamp.configured
            Row(horizontalArrangement = Arrangement.spacedBy(if (narrow) 8.dp else 12.dp)) {
                Tile("alarm", Palette.accent, "Budíky", alarmText, narrow = narrow) { onNavigate(Screen.Alarms) }
                Tile("palette", Palette.blue, "Ciferníky", faceName, narrow = narrow) { onNavigate(Screen.Faces) }
                Tile("music_note", Palette.green, "Hudba", when {
                    radio.on -> radio.station?.name.orEmpty()
                    music.hasTrack -> music.title.orEmpty()
                    else -> "Rádio a telefón"
                }, narrow = narrow) { onNavigate(Screen.Music) }
                if (lamp.configured) Tile("lightbulb", Color(0xFFFFC27A), "Lampa", when {
                    !lamp.connected -> "Nedostupná"
                    lamp.on -> "Svieti ${lamp.brightness} %"
                    else -> "Vypnutá"
                }, narrow = narrow) { onNavigate(Screen.Lamp) }
                Tile("settings", Palette.teal, "Nastavenia", "Budík, Wi-Fi a počasie", narrow = narrow) { onNavigate(Screen.Settings) }
            }
            Spacer(Modifier.height(14.dp))
            // A visible way back (a tap anywhere outside the tiles works too).
            Row(
                Modifier
                    .height(48.dp)
                    .background(Palette.card.copy(alpha = 0.94f), RoundedCornerShape(50))
                    .clickable { onNavigate(Screen.Clock) }
                    .padding(horizontal = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Symbol("close", size = 22.dp, color = Palette.text)
                Spacer(Modifier.width(8.dp))
                Text("Späť k hodinám", fontFamily = Outfit, fontSize = 17.sp, color = Palette.text)
            }
        }
    }
}

@Composable
private fun StatusLine(nextAlarm: Alarm?, now: ZonedDateTime, weather: Weather?, is24Hour: Boolean) {
    Row(
        Modifier.background(Palette.card.copy(alpha = 0.85f), RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Symbol(if (nextAlarm != null) "alarm" else "alarm_off", size = 18.dp, color = if (nextAlarm != null) Palette.accent else Palette.muted)
        Spacer(Modifier.width(6.dp))
        Text(
            if (nextAlarm != null) "Budík " + whenText(nextAlarm.at, now, is24Hour) else "Žiadny budík",
            fontFamily = Outfit, fontSize = 15.sp, color = Palette.text,
        )
        if (weather != null) {
            Text("   ·   ", fontFamily = Outfit, fontSize = 15.sp, color = Palette.muted)
            val (description, icon) = describe(weather.code, weather.isDay)
            Symbol(icon, size = 18.dp)
            Spacer(Modifier.width(6.dp))
            Text("${degrees(weather.temperature)}  $description", fontFamily = Outfit, fontSize = 15.sp, color = Palette.text)
        }
    }
}

@Composable
private fun Tile(icon: String, tint: Color, title: String, subtitle: String, narrow: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier
            .width(if (narrow) 98.dp else 116.dp).height(158.dp)
            .background(Palette.card.copy(alpha = 0.94f), RoundedCornerShape(26.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = if (narrow) 6.dp else 10.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(54.dp).background(tint.copy(alpha = 0.18f), CircleShape), contentAlignment = Alignment.Center) {
            Symbol(icon, size = 30.dp, color = tint)
        }
        Spacer(Modifier.height(12.dp))
        Text(title, fontFamily = Outfit, fontSize = if (narrow) 15.sp else 18.sp, color = Palette.text, maxLines = 1)
        Spacer(Modifier.height(3.dp))
        Text(
            subtitle, fontFamily = Outfit, fontSize = 14.sp, color = Color(0xFFB4B4BA),
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 17.sp,
        )
    }
}

/** "7:00", "zajtra 7:00", "st 7:00" (Slovak short weekday within a week). */
private fun whenText(at: Long, now: ZonedDateTime, is24Hour: Boolean): String {
    val time = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    val days = ChronoUnit.DAYS.between(now.toLocalDate(), time.toLocalDate())
    val clock = timeText(time.hour, time.minute, is24Hour)
    return when (days) {
        0L -> "dnes $clock"
        1L -> "zajtra $clock"
        else -> "${local.smartclock.alarms.DAY_SHORT[time.dayOfWeek.value - 1].lowercase()} $clock"
    }
}
