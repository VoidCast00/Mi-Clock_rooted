package local.smartclock.weather

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.smartclock.faces.common.FaceColors
import local.smartclock.faces.common.MaterialSymbols
import local.smartclock.faces.common.Outfit
import java.time.ZonedDateTime
import kotlin.math.roundToInt

private val RAIN = Color(0xFF64B5F6)

/** "3°", "-2°" (never "-0°"). */
fun degrees(t: Double): String = "${t.roundToInt().let { if (it == 0) 0 else it }}°"

/**
 * Small weather bar for the clock face: now, plus today's range and chance of rain. In the
 * evening (from 18:00) the range is tomorrow's, which is what matters at bedtime.
 */
@Composable
fun WeatherBar(weather: Weather, now: ZonedDateTime, modifier: Modifier = Modifier) {
    val evening = now.hour >= 18 && weather.tomorrow != null
    val day = if (evening) weather.tomorrow!! else weather.today
    // Big enough to read from bed without glasses; the lighter grey (not FaceColors.secondary) for contrast.
    val soft = Color(0xFFC7C7CC)
    Row(
        modifier
            .background(Color(0xCC1C1C1E), RoundedCornerShape(50))
            .padding(horizontal = 16.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(describe(weather.code, weather.isDay).second, fontFamily = MaterialSymbols, fontSize = 30.sp, color = FaceColors.primary)
        Spacer(Modifier.width(6.dp))
        Text(degrees(weather.temperature), fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, color = FaceColors.primary)
        Spacer(Modifier.width(12.dp))
        if (evening) {
            Text("zajtra", fontFamily = Outfit, fontSize = 20.sp, color = soft)
            Spacer(Modifier.width(5.dp))
            Text(describe(day.code).second, fontFamily = MaterialSymbols, fontSize = 24.sp, color = soft)
            Spacer(Modifier.width(4.dp))
        }
        Text(
            "${degrees(day.max)} / ${degrees(day.min)}",
            fontFamily = Outfit, fontSize = 21.sp, color = soft,
        )
        val rain = day.rainChance
        if (rain != null && rain >= 20) {
            Spacer(Modifier.width(12.dp))
            Text("water_drop", fontFamily = MaterialSymbols, fontSize = 21.sp, color = RAIN)
            Text("$rain %", fontFamily = Outfit, fontSize = 21.sp, color = RAIN)
        }
    }
}
