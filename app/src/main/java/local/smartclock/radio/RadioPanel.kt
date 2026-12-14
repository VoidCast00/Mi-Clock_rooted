package local.smartclock.radio

import android.media.AudioManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.smartclock.music.SleepTimer
import local.smartclock.ui.Palette
import local.smartclock.ui.RoundIconButton
import local.smartclock.ui.Symbol

/** Rádio tab of the Hudba screen: what's on and its controls on the left, the stations on the right. */
@Composable
fun RadioPanel(radio: RadioState, sleepAt: Long?, tick: Long) {
    val context = LocalContext.current
    val audio = context.getSystemService(AudioManager::class.java)
    fun volume(direction: Int) =
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)

    Row(Modifier.fillMaxSize().padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)) {
        val station = radio.station ?: Radio.last
        Column(
            Modifier.width(214.dp).fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(Color(station.color).copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center,
            ) { Symbol("radio", 26.dp, Color(station.color)) }
            Spacer(Modifier.height(6.dp))
            Text(
                station.name, fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Palette.text,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                when {
                    !radio.on -> "Vypnuté"
                    radio.failed -> "Bez pripojenia, skúšam znova…"
                    !radio.playing -> "Pripája sa…"
                    else -> radio.title ?: "Naživo"
                },
                fontSize = 14.sp, color = if (radio.failed) Palette.danger else Palette.muted,
                maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, lineHeight = 17.sp,
                modifier = Modifier.height(36.dp),
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundIconButton("volume_down", { volume(AudioManager.ADJUST_LOWER) }, size = 44.dp)
                Spacer(Modifier.width(14.dp))
                Box(
                    Modifier.size(62.dp).clip(CircleShape).background(Palette.accent).clickable { Radio.toggle() },
                    contentAlignment = Alignment.Center,
                ) { Symbol(if (radio.on) "stop" else "play_arrow", 38.dp, Color.Black) }
                Spacer(Modifier.width(14.dp))
                RoundIconButton("volume_up", { volume(AudioManager.ADJUST_RAISE) }, size = 44.dp)
            }
            Spacer(Modifier.height(12.dp))
            SleepTimer(sleepAt, tick)
        }
        Spacer(Modifier.width(10.dp))
        Column(
            Modifier.weight(1f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            STATIONS.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { StationChip(it, selected = radio.station?.id == it.id, Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun StationChip(station: Station, selected: Boolean, modifier: Modifier) {
    val color = Color(station.color)
    Row(
        modifier
            .height(42.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) color.copy(alpha = 0.22f) else Palette.card)
            .then(if (selected) Modifier.border(1.5.dp, color, RoundedCornerShape(14.dp)) else Modifier)
            // Tapping the station that's on switches the radio off.
            .clickable { if (selected) Radio.stop() else Radio.play(station) }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(9.dp))
        Text(station.label, fontSize = 15.sp, color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The radio on the clock face: one line, tap to open the Hudba screen. */
@Composable
fun RadioPill(radio: RadioState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val station = radio.station ?: return
    Row(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xCC1C1C1E))
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 16.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Symbol("radio", 18.dp, if (radio.playing) Palette.green else Palette.muted)
        Spacer(Modifier.width(8.dp))
        Text(
            listOfNotNull(station.name, radio.title).joinToString(" · "),
            fontSize = 14.sp, color = if (radio.playing) Palette.text else Palette.muted,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 320.dp),
        )
    }
}
