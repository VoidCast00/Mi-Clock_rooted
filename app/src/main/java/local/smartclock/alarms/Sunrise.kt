package local.smartclock.alarms

import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import local.smartclock.faces.common.Outfit
import local.smartclock.rememberNow
import java.time.Instant
import java.time.ZoneId

/**
 * How far the sunrise before the next alarm has got: null outside that alarm's sunrise minutes,
 * otherwise 0 (just started) to 1 (the alarm rings now).
 */
@Composable
fun rememberSunriseProgress(pending: List<Alarm>): Float? {
    val (alarm, minutes) = nextSunrise(pending) ?: return null
    val next = alarm.at
    val window = minutes * 60_000L
    // The minute tick notices the start; while it runs, an update every 2 s is plenty.
    val minuteTick = rememberNow(everySecond = false).toInstant().toEpochMilli()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val left = next - maxOf(now, minuteTick)
    val active = left in 0..window
    LaunchedEffect(active) {
        while (active) {
            delay(2_000)
            now = System.currentTimeMillis()
        }
    }
    return if (active) 1f - left.toFloat() / window else null
}

/**
 * The next alarm with a sunrise and its length in minutes: a real alarm, not a snoozed one (no
 * second dawn), whose own setting has a sunrise. The one whose dawn starts first wins.
 */
fun nextSunrise(pending: List<Alarm>): Pair<Alarm, Int>? =
    pending.filter { it.kind == AlarmKind.Alarm && !it.id.endsWith("-snooze") }
        .mapNotNull { a -> AlarmSettings.forAlarm(a.id)?.sunrise?.takeIf { it > 0 }?.let { a to it } }
        .minByOrNull { (a, minutes) -> a.at - minutes * 60_000L }

private val SKY_TOP = listOf(Color(0xFF000000), Color(0xFF2A0E12), Color(0xFF8A4A3A), Color(0xFFF2C79B))
private val SKY_LOW = listOf(Color(0xFF0A0000), Color(0xFF6A1A08), Color(0xFFE0702A), Color(0xFFFFE2B0))

/** Samples a colour ramp at [t] in 0..1. */
private fun ramp(colors: List<Color>, t: Float): Color {
    val x = t.coerceIn(0f, 1f) * (colors.size - 1)
    val i = x.toInt().coerceAtMost(colors.size - 2)
    return lerp(colors[i], colors[i + 1], x - i)
}

/**
 * Full-screen dawn before an alarm, with the time on top. Also raises the backlight with it
 * (only while it runs; then brightness goes back to the system's automatic setting).
 */
@Composable
fun SunriseScreen(progress: Float, nextAlarmAt: Long?, is24Hour: Boolean) {
    val activity = LocalContext.current as? Activity
    DisposableEffect(activity) {
        onDispose {
            activity?.window?.let { w ->
                w.attributes = w.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
            }
        }
    }
    LaunchedEffect(progress) {
        activity?.window?.let { w ->
            w.attributes = w.attributes.apply { screenBrightness = 0.02f + 0.98f * progress * progress }
        }
    }
    val now = rememberNow(everySecond = false)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val top = ramp(SKY_TOP, progress)
            val low = ramp(SKY_LOW, progress)
            drawRect(Brush.verticalGradient(listOf(top, low)))
            // The sun rises from below the bottom edge.
            val sunY = size.height * (1.25f - 0.5f * progress)
            val radius = size.minDimension * (0.35f + 0.25f * progress)
            drawCircle(
                Brush.radialGradient(
                    listOf(Color(0xFFFFF1C8).copy(alpha = 0.25f + 0.6f * progress), Color.Transparent),
                    center = Offset(size.width / 2, sunY), radius = radius,
                ),
                radius = radius, center = Offset(size.width / 2, sunY),
            )
        }
        // Light text on the dark early sky, dark text once it's bright; never a grey in between.
        val text = lerp(Color(0xFFFFE6CC), Color(0xFF3A2414), ((progress - 0.45f) / 0.2f).coerceIn(0f, 1f))
        Box(contentAlignment = Alignment.Center) {
            Text(
                timeText(now.hour, now.minute, is24Hour),
                fontFamily = Outfit, fontWeight = FontWeight.Light, fontSize = 120.sp, color = text,
            )
        }
        if (nextAlarmAt != null) {
            val at = Instant.ofEpochMilli(nextAlarmAt).atZone(ZoneId.systemDefault())
            Text(
                "Budík ${timeText(at.hour, at.minute, is24Hour)}",
                fontFamily = Outfit, fontSize = 20.sp, color = text,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp),
            )
        }
    }
}
