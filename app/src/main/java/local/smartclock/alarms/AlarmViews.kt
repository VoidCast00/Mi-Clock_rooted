package local.smartclock.alarms

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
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

/**
 * Full screen while something rings. For an alarm the big bright button (and a tap anywhere, and
 * the buttons on the clock) only snoozes; switching it off needs the other button held down for
 * a moment, so a sleepy tap can't make anyone oversleep.
 */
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
        0f, 1f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "ring-pulse",
    )
    val isAlarm = alarm.kind == AlarmKind.Alarm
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
            .clickable(remember { MutableInteractionSource() }, indication = null) {
                if (isAlarm) onSnooze(alarm)
            },
        contentAlignment = Alignment.Center,
    ) {
        // A slow warm glow behind everything (never a line through the text).
        Canvas(Modifier.fillMaxSize()) {
            val p = if (animated) pulse else 0.5f
            drawRect(Brush.radialGradient(
                listOf(RING.copy(alpha = 0.10f + 0.16f * p), Color.Transparent),
                center = center, radius = size.minDimension * (0.75f + 0.25f * p),
            ))
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 14.dp),
        ) {
            Text(subtitle, fontFamily = Outfit, fontSize = 22.sp, color = RING, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                title,
                fontFamily = Outfit,
                fontSize = if (title.length > 14) 40.sp else 76.sp,
                lineHeight = if (title.length > 14) 46.sp else 80.sp,
                color = Color.White, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (ringing.size > 1) {
                Text("+${ringing.size - 1} ďalšie", fontFamily = Outfit, fontSize = 17.sp, color = FaceColors.secondary)
            }
            Spacer(Modifier.weight(1f))
            when (alarm.kind) {
                AlarmKind.Alarm -> {
                    BigRingButton("Odložiť o $snoozeMinutes min", RING, Color.Black) { onSnooze(alarm) }
                    Spacer(Modifier.size(10.dp))
                    HoldToStop(onStop = { onStop(alarm) })
                }
                AlarmKind.Timer -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BigRingButton("+1 min", Color(0xFF2C2C2E), Color.White, Modifier.weight(1f)) {
                        Alarms.dismiss(alarm.id)
                        Alarms.startTimer(60_000L)
                    }
                    BigRingButton("Vypnúť", RING, Color.Black, Modifier.weight(2f)) { onStop(alarm) }
                }
                AlarmKind.Reminder -> BigRingButton("OK", RING, Color.Black) { onStop(alarm) }
            }
        }
    }
}

@Composable
private fun BigRingButton(text: String, color: Color, textColor: Color, modifier: Modifier = Modifier.fillMaxWidth(), onClick: () -> Unit) {
    Box(
        modifier.height(76.dp).background(color, RoundedCornerShape(22.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, fontFamily = Outfit, fontWeight = FontWeight.Medium, fontSize = 26.sp, color = textColor) }
}

/** "Vypnúť" that has to be held for [HOLD_MS]; a bar fills while the finger is down. */
@Composable
private fun HoldToStop(onStop: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Box(
        Modifier
            .fillMaxWidth(0.7f)
            .height(58.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF2C2C2E))
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val run = scope.launch {
                        progress.animateTo(1f, tween(HOLD_MS, easing = LinearEasing))
                        onStop()
                    }
                    tryAwaitRelease()
                    if (progress.value < 1f) {
                        run.cancel()
                        scope.launch { progress.animateTo(0f, tween(200)) }
                    }
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(progress.value).align(Alignment.CenterStart).background(Color(0xFF5A5A5E)))
        Text(
            if (progress.value > 0f) "Držte…" else "Vypnúť: podržte prst",
            fontFamily = Outfit, fontSize = 20.sp, color = Color.White,
        )
    }
}

private const val HOLD_MS = 1500

/** Small row on the clock face: running timers count down, alarms and reminders show their time. */
@Composable
fun AlarmChips(pending: List<Alarm>, is24Hour: Boolean, modifier: Modifier = Modifier) {
    if (pending.isEmpty()) return
    val now = rememberNow(everySecond = pending.any { it.kind == AlarmKind.Timer })
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        pending.take(2).forEach { alarm ->
            Row(
                Modifier
                    .background(Color(0xCC1C1C1E), RoundedCornerShape(50))
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    (if (alarm.id.endsWith("-snooze")) "Odložený" else alarm.label.ifBlank { alarm.kind.title }).take(18),
                    fontFamily = Outfit, fontSize = 18.sp, color = Color(0xFFD0D0D4), maxLines = 1,
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    whenText(alarm, now, is24Hour),
                    fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, color = RING,
                )
            }
        }
        if (pending.size > 2) {
            Text("+${pending.size - 2}", fontFamily = Outfit, fontSize = 18.sp, color = FaceColors.secondary,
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
