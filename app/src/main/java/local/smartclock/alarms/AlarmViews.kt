package local.smartclock.alarms

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.smartclock.faces.common.FaceColors
import local.smartclock.faces.common.Outfit
import local.smartclock.rememberNow
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private val RING = Color(0xFFFF9F0A)
/** Slovak weekday abbreviations, Monday first (ISO order). */
internal val DAY_SHORT = listOf("Po", "Ut", "St", "Št", "Pi", "So", "Ne")

/** Full screen while something rings. Stop (or volume + and − together) silences it. */
@Composable
fun RingingScreen(
    ringing: List<Alarm>,
    is24Hour: Boolean,
    animated: Boolean,
    onStop: (Alarm) -> Unit,
    onSnooze: (Alarm) -> Unit,
    snoozeMinutes: Int = 9,
) {
    val alarm = ringing.firstOrNull() ?: return
    val now = rememberNow(everySecond = false)
    val pulse by rememberInfiniteTransition(label = "ring").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Restart), label = "ring-pulse",
    )
    val (title, subtitle) = when (alarm.kind) {
        AlarmKind.Timer -> "Čas vypršal" to (alarm.label.ifBlank { null }
            ?: "Časovač ${durationText(alarm.durationMs)}")
        AlarmKind.Alarm -> clockText(now, is24Hour) to alarm.label.ifBlank { "Budík" }
        AlarmKind.Reminder -> alarm.label.ifBlank { "Pripomienka" } to "Pripomienka"
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .background(Brush.radialGradient(listOf(RING.copy(alpha = 0.18f), Color.Transparent), radius = 700f))
            // An alarm snoozes with a tap anywhere; only the button switches it off.
            .clickable(remember { MutableInteractionSource() }, indication = null) {
                if (alarm.kind == AlarmKind.Alarm) onSnooze(alarm)
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val base = size.minDimension * 0.28f
            val p = if (animated) pulse else 0.4f
            drawCircle(RING.copy(alpha = 0.5f * (1 - p)), base * (1 + p * 0.9f), style = Stroke(3.dp.toPx()))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
            Text(subtitle, fontFamily = Outfit, fontSize = 20.sp, color = RING, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                title,
                fontFamily = Outfit, fontWeight = FontWeight.Light,
                fontSize = if (title.length > 14) 40.sp else 72.sp,
                lineHeight = if (title.length > 14) 48.sp else 80.sp,
                color = Color.White, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            if (alarm.kind == AlarmKind.Alarm) {
                Text("Ťuknite kamkoľvek a budík sa odloží", fontFamily = Outfit, fontSize = 15.sp, color = FaceColors.secondary)
            }
            if (ringing.size > 1) {
                Text("+${ringing.size - 1} ďalšie", fontFamily = Outfit, fontSize = 15.sp, color = FaceColors.secondary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 18.dp)) {
                if (alarm.kind == AlarmKind.Alarm) {
                    FilledTonalButton(onClick = { onSnooze(alarm) }, shape = RoundedCornerShape(20.dp)) {
                        Text("Odložiť o $snoozeMinutes min", fontSize = 18.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp))
                    }
                }
                Button(
                    onClick = { onStop(alarm) },
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RING, contentColor = Color.Black),
                ) {
                    Text(if (alarm.kind == AlarmKind.Reminder) "OK" else "Vypnúť", fontSize = 20.sp,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp))
                }
            }
        }
    }
}

/** Small row on the clock face: running timers count down, alarms and reminders show their time. */
@Composable
fun AlarmChips(pending: List<Alarm>, is24Hour: Boolean, modifier: Modifier = Modifier) {
    if (pending.isEmpty()) return
    val now = rememberNow(everySecond = pending.any { it.kind == AlarmKind.Timer })
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        pending.take(3).forEach { alarm ->
            Row(
                Modifier
                    .background(Color(0xCC1C1C1E), RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    (if (alarm.id.endsWith("-snooze")) "Odložený" else alarm.label.ifBlank { alarm.kind.title }).take(18),
                    fontFamily = Outfit, fontSize = 13.sp, color = FaceColors.secondary, maxLines = 1,
                )
                Spacer(Modifier.size(6.dp))
                Text(
                    whenText(alarm, now, is24Hour),
                    fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = RING,
                )
            }
        }
        if (pending.size > 3) {
            Text("+${pending.size - 3}", fontFamily = Outfit, fontSize = 13.sp, color = FaceColors.secondary,
                modifier = Modifier.align(Alignment.CenterVertically))
        }
    }
}

private fun whenText(alarm: Alarm, now: ZonedDateTime, is24Hour: Boolean): String {
    if (alarm.kind == AlarmKind.Timer) return countdown(alarm.at - now.toInstant().toEpochMilli())
    val at = Instant.ofEpochMilli(alarm.at).atZone(ZoneId.systemDefault())
    val days = java.time.temporal.ChronoUnit.DAYS.between(now.toLocalDate(), at.toLocalDate())
    val prefix = when {
        days == 0L -> ""
        days == 1L -> "zajtra "
        days < 7 -> DAY_SHORT[at.dayOfWeek.value - 1] + " "
        else -> at.format(DateTimeFormatter.ofPattern("d. M. "))
    }
    return prefix + clockText(at, is24Hour)
}

internal fun repeatText(days: Set<Int>): String? = when {
    days.isEmpty() -> null
    days.size == 7 -> "každý deň"
    days == setOf(1, 2, 3, 4, 5) -> "pracovné dni"
    days == setOf(6, 7) -> "víkendy"
    else -> days.sorted().joinToString(" ") { DAY_SHORT[it - 1] }
}

private fun clockText(time: ZonedDateTime, is24Hour: Boolean): String =
    time.format(DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a"))

internal fun countdown(ms: Long): String {
    val total = ((ms + 999) / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = total / 60 % 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** A timer's length: "10 min", "1 h 30 min", "45 s". */
internal fun durationText(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = total / 60 % 60
    val sec = total % 60
    return listOfNotNull(
        if (h > 0) "$h h" else null,
        if (m > 0) "$m min" else null,
        if (sec > 0 || total == 0L) "$sec s" else null,
    ).joinToString(" ")
}
