package local.smartclock.faces

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import local.smartclock.faces.common.MaterialSymbols
import local.smartclock.faces.common.Outfit
import local.smartclock.faces.common.displayStyle
import local.smartclock.weather.Weather
import local.smartclock.weather.degrees
import local.smartclock.weather.describe
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** The current forecast, for faces that draw the weather themselves (provided by the app). */
val LocalWeather = staticCompositionLocalOf<Weather?> { null }

/**
 * The sky outside, animated: sun or the real phase of the moon with stars, drifting clouds, rain,
 * snow, fog or a thunderstorm, from Open-Meteo's current weather code. Every particle's position
 * is a pure function of time, so there's no per-frame state: one float drives the whole scene.
 * Animates at ~30 fps, ~12 fps when the room is dark (the screen is dimmed red anyway).
 */
val WeatherFace = ClockFace(id = "weather", name = "Počasie", showsWeather = true) { state ->
    val weather = LocalWeather.current
    val day = isDaytime(weather, state.now)
    val scene = sceneFor(weather?.code ?: 1)
    val moon = moonPhase(state.now.toInstant().toEpochMilli())

    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(state.animated, state.night, scene) {
        if (!state.animated) return@LaunchedEffect
        // Falling rain and snow need ~30 fps to look smooth; drifting clouds and stars don't.
        val falling = scene.rain > 0 || scene.snow > 0
        val frame = when {
            state.night -> 80L
            falling -> 33L
            else -> 66L
        }
        val start = SystemClock.elapsedRealtime() - (t * 1000).toLong()
        while (true) {
            t = (SystemClock.elapsedRealtime() - start) / 1000f
            delay(frame)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            drawSky(scene, day)
            val time = t
            if (scene.clouds < 5 && scene.rain == 0 && scene.snow == 0 && !scene.fog) {
                if (day) drawSun(time) else drawNight(time, moon)
            }
            drawClouds(scene, day, time)
            if (scene.fog) drawFog(time)
            if (scene.rain > 0) drawRain(scene.rain, time)
            if (scene.snow > 0) drawSnow(scene.snow, time)
            if (scene.lightning && !state.night) drawLightning(time)
        }

        BoxWithConstraints(Modifier.fillMaxSize().padding(start = 34.dp), contentAlignment = Alignment.CenterStart) {
            val size = with(LocalDensity.current) { minOf(maxHeight * 0.42f, maxWidth / 3.2f).toSp() }
            val shadow = Shadow(Color(0x66000000), Offset(0f, 2f), 12f)
            Column {
                Row {
                    Text(state.hours, style = displayStyle(Outfit, size, FontWeight.SemiBold, Color.White).copy(shadow = shadow))
                    Text(state.minutes, style = displayStyle(Outfit, size, FontWeight.ExtraLight, Color.White.copy(alpha = 0.9f)).copy(shadow = shadow))
                }
                Spacer(Modifier.height(10.dp))
                val small = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Light, fontSize = 19.sp, color = Color.White, shadow = shadow)
                if (weather != null) {
                    val (text, icon) = describe(weather.code, day)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(icon, fontFamily = MaterialSymbols, fontSize = 26.sp, color = Color.White)
                        Spacer(Modifier.width(8.dp))
                        Text("${degrees(weather.temperature)}  $text", style = small.copy(fontSize = 24.sp, fontWeight = FontWeight.Normal))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${state.format("EEEE d. MMMM")}  ·  ${degrees(weather.today.max)} / ${degrees(weather.today.min)}",
                        style = small.copy(color = Color.White.copy(alpha = 0.85f)),
                    )
                } else {
                    Text(state.format("EEEE d. MMMM"), style = small)
                    Text("Počasie sa načítava…", style = small.copy(fontSize = 15.sp, color = Color.White.copy(alpha = 0.7f)))
                }
            }
        }
    }
}

/** Day by today's sunrise/sunset when known (the forecast's own flag can be 30 min stale). */
private fun isDaytime(weather: Weather?, now: ZonedDateTime): Boolean {
    val rise = weather?.today?.sunrise?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
    val set = weather?.today?.sunset?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
    if (rise != null && set != null) return now.toLocalTime() in rise..set
    return weather?.isDay ?: (now.hour in 7..16)
}

private data class Scene(
    val clouds: Int = 0,
    /** 0 = white clouds, 1 = dark grey. */
    val gloom: Float = 0f,
    val rain: Int = 0,
    val snow: Int = 0,
    val fog: Boolean = false,
    val lightning: Boolean = false,
)

/** WMO weather codes as Open-Meteo reports them. */
private fun sceneFor(code: Int) = when (code) {
    0 -> Scene()
    1 -> Scene(clouds = 1)
    2 -> Scene(clouds = 3)
    3 -> Scene(clouds = 6, gloom = 0.35f)
    45, 48 -> Scene(clouds = 2, gloom = 0.2f, fog = true)
    51, 53, 55 -> Scene(clouds = 5, gloom = 0.45f, rain = 35)
    56, 57, 66, 67 -> Scene(clouds = 5, gloom = 0.5f, rain = 55, snow = 20)
    61, 80 -> Scene(clouds = 5, gloom = 0.55f, rain = 70)
    63, 81 -> Scene(clouds = 6, gloom = 0.6f, rain = 100)
    65, 82 -> Scene(clouds = 6, gloom = 0.7f, rain = 150)
    71, 85 -> Scene(clouds = 4, gloom = 0.3f, snow = 45)
    73, 77 -> Scene(clouds = 5, gloom = 0.35f, snow = 80)
    75, 86 -> Scene(clouds = 6, gloom = 0.4f, snow = 120)
    95, 96, 99 -> Scene(clouds = 6, gloom = 0.85f, rain = 120, lightning = true)
    else -> Scene(clouds = 3)
}

/** Repeatable pseudo-random 0..1 for particle [i], channel [k]. */
private fun rnd(i: Int, k: Int): Float {
    var x = i * 374761393 + k * 668265263
    x = (x xor (x ushr 13)) * 1274126177
    return ((x xor (x ushr 16)) and 0xFFFFFF) / 16777216f
}

private fun DrawScope.drawSky(scene: Scene, day: Boolean) {
    val wet = scene.rain > 0 || scene.snow > 0 || scene.fog
    val (top, bottom) = when {
        day && scene.lightning -> Color(0xFF262B36) to Color(0xFF4A515E)
        day && scene.snow > 0 -> Color(0xFF55657A) to Color(0xFF94A2B3)
        day && scene.fog -> Color(0xFF6F7884) to Color(0xFFA2A9B1)
        day && wet -> Color(0xFF39444F) to Color(0xFF5F6B77)
        day && scene.clouds >= 5 -> Color(0xFF51627A) to Color(0xFF8D9DB0)
        day -> Color(0xFF2E6FD0) to Color(0xFF8CC3F0)
        scene.clouds >= 5 || wet -> Color(0xFF10141C) to Color(0xFF262D3A)
        else -> Color(0xFF050918) to Color(0xFF1A1F42)
    }
    drawRect(Brush.verticalGradient(listOf(top, bottom)))
}

private fun DrawScope.drawSun(t: Float) {
    val c = Offset(size.width * 0.8f, size.height * 0.24f)
    val r = 30.dp.toPx()
    drawCircle(Brush.radialGradient(listOf(Color(0x77FFE9A8), Color.Transparent), c, r * 3.4f), r * 3.4f, c)
    rotate(t * 4f, c) {
        for (i in 0 until 12) {
            val a = i * PI.toFloat() / 6
            val dir = Offset(cos(a), sin(a))
            drawLine(Color(0x55FFE9A8), c + dir * (r * 1.35f), c + dir * (r * 1.9f), 3.dp.toPx(), StrokeCap.Round)
        }
    }
    drawCircle(Color(0xFFFFE28A), r, c)
}

private fun DrawScope.drawNight(t: Float, phase: Float) {
    // Stars twinkle; one shooting star every 40 s.
    for (i in 0 until 46) {
        val p = Offset(rnd(i, 1) * size.width, rnd(i, 2) * size.height * 0.75f)
        val twinkle = 0.45f + 0.4f * sin(t * (0.6f + rnd(i, 3) * 1.4f) + rnd(i, 4) * 6.3f)
        drawCircle(Color.White.copy(alpha = twinkle.coerceIn(0.1f, 0.9f)), (0.7f + rnd(i, 5) * 1.1f).dp.toPx(), p)
    }
    val s = t % 40f
    if (s < 0.9f) {
        val start = Offset(size.width * 0.25f, size.height * 0.1f)
        val head = start + Offset(size.width * 0.35f, size.height * 0.18f) * (s / 0.9f)
        val tail = head - Offset(46.dp.toPx(), 24.dp.toPx())
        drawLine(Brush.linearGradient(listOf(Color.Transparent, Color.White), tail, head), tail, head, 2.dp.toPx(), StrokeCap.Round)
    }
    drawMoon(Offset(size.width * 0.8f, size.height * 0.24f), 24.dp.toPx(), phase)
}

/** The moon with its lit part for [phase] (0 = new, 0.5 = full), as seen from the north. */
private fun DrawScope.drawMoon(c: Offset, r: Float, phase: Float) {
    drawCircle(Brush.radialGradient(listOf(Color(0x33E8E6F0), Color.Transparent), c, r * 3f), r * 3f, c)
    drawCircle(Color(0x22E8E6F0), r, c) // the dark part, faintly
    val k = cos(2 * PI * phase).toFloat() // 1 at new moon, -1 at full
    val disc = Rect(c, r)
    val terminator = Rect(c.x - r * abs(k), c.y - r, c.x + r * abs(k), c.y + r)
    val waxing = phase < 0.5f
    val lit = Path().apply {
        moveTo(c.x, c.y - r)
        // Lit limb: the right half while waxing, the left half while waning.
        arcTo(disc, -90f, if (waxing) 180f else -180f, false)
        // Back to the top along the terminator: bulging toward the lit side for a crescent.
        val crescent = k > 0
        arcTo(terminator, 90f, if (waxing == crescent) -180f else 180f, false)
        close()
    }
    drawPath(lit, Color(0xFFEDEBF5))
}

private fun DrawScope.drawClouds(scene: Scene, day: Boolean, t: Float) {
    val base = if (day) Color.White else Color(0xFF8A93A6)
    val color = androidx.compose.ui.graphics.lerp(base, Color(0xFF59606C), scene.gloom)
    val alpha = if (day) 0.92f else 0.4f
    for (i in 0 until scene.clouds) {
        val scale = 0.7f + rnd(i, 10) * 0.7f
        val w = 150.dp.toPx() * scale
        val speed = (6f + rnd(i, 11) * 8f).dp.toPx()
        val span = size.width + w
        val x = (rnd(i, 12) * span + speed * t) % span - w
        val y = size.height * (0.04f + rnd(i, 13) * 0.4f)
        drawCloud(Offset(x, y), w, color.copy(alpha = alpha))
    }
}

/** One path for the whole cloud, so a see-through cloud doesn't show where its puffs overlap. */
private fun DrawScope.drawCloud(topLeft: Offset, w: Float, color: Color) {
    val h = w * 0.42f
    val cloud = Path().apply {
        addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(topLeft + Offset(0f, h * 0.5f), Size(w, h * 0.5f)), CornerRadius(h * 0.25f)))
        addOval(Rect(topLeft + Offset(w * 0.28f, h * 0.55f), h * 0.34f))
        addOval(Rect(topLeft + Offset(w * 0.52f, h * 0.45f), h * 0.46f))
        addOval(Rect(topLeft + Offset(w * 0.75f, h * 0.62f), h * 0.3f))
    }
    drawPath(cloud, color)
}

private fun DrawScope.drawRain(count: Int, t: Float) {
    val slant = 0.18f
    for (i in 0 until count) {
        val len = (14f + rnd(i, 20) * 12f).dp.toPx()
        val speed = (420f + rnd(i, 21) * 260f).dp.toPx()
        val y = (rnd(i, 22) * (size.height + len) + speed * t) % (size.height + len) - len
        val x = rnd(i, 23) * size.width * 1.2f - size.width * 0.1f - slant * y
        drawLine(
            Color.White.copy(alpha = 0.25f + rnd(i, 24) * 0.3f),
            Offset(x, y), Offset(x - slant * len, y + len), 1.4.dp.toPx(), StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawSnow(count: Int, t: Float) {
    for (i in 0 until count) {
        val r = (1.4f + rnd(i, 30) * 2.6f).dp.toPx()
        val speed = (22f + rnd(i, 31) * 40f).dp.toPx()
        val y = (rnd(i, 32) * (size.height + 2 * r) + speed * t) % (size.height + 2 * r) - r
        val sway = sin(t * (0.4f + rnd(i, 33) * 0.6f) + rnd(i, 34) * 6.3f) * (8f + rnd(i, 35) * 16f).dp.toPx()
        drawCircle(Color.White.copy(alpha = 0.6f + rnd(i, 36) * 0.35f), r, Offset(rnd(i, 37) * size.width + sway, y))
    }
}

private fun DrawScope.drawFog(t: Float) {
    for (i in 0 until 4) {
        val h = size.height * 0.22f
        val y = size.height * (0.3f + i * 0.17f)
        val x = sin(t * 0.05f + i * 1.7f) * size.width * 0.12f - size.width * 0.2f
        drawRoundRect(
            Brush.verticalGradient(listOf(Color.Transparent, Color(0x55E6E8EB), Color.Transparent), y, y + h),
            Offset(x, y), Size(size.width * 1.4f, h), CornerRadius(h / 2),
        )
    }
}

/** A double flash every 11 s. Skipped in a dark room. */
private fun DrawScope.drawLightning(t: Float) {
    val s = t % 11f
    val flash = when {
        s < 0.08f -> 0.55f
        s in 0.18f..0.3f -> 0.35f
        else -> return
    }
    drawRect(Color.White.copy(alpha = flash))
}

/** 0 = new moon, 0.5 = full, from the new moon of 2000-01-06 18:14 UTC. */
private fun moonPhase(epochMs: Long): Float {
    val days = (epochMs - 947_182_440_000L) / 86_400_000.0
    val p = (days / 29.530588853) % 1.0
    return (if (p < 0) p + 1 else p).toFloat()
}

