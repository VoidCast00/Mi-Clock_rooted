package local.smartclock.music

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import local.smartclock.ui.Palette
import local.smartclock.ui.RoundIconButton
import local.smartclock.ui.ScreenHeader
import local.smartclock.ui.Symbol

private val SLEEP_CHOICES = listOf(15, 30, 45, 60)

private enum class Source { Radio, Phone }

@Composable
fun MusicScreen(now: NowPlaying, radio: local.smartclock.radio.RadioState, sleepAt: Long?, onClose: () -> Unit) {
    // Opens on whatever is playing; with nothing playing, on the radio.
    var source by remember { mutableStateOf(if (!radio.on && now.hasTrack) Source.Phone else Source.Radio) }
    // Ticks the progress bar and the sleep countdown.
    var tick by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) {
        while (true) {
            tick = SystemClock.elapsedRealtime()
            delay(500)
        }
    }

    Box(Modifier.fillMaxSize().background(Palette.panel)) {
        if (source == Source.Phone) now.art?.let {
            // The cover, blurred and dark, as the backdrop.
            Image(
                it.asImageBitmap(), null,
                Modifier.fillMaxSize().blur(60.dp),
                contentScale = ContentScale.Crop, alpha = 0.35f,
            )
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
            ScreenHeader("Hudba", onClose) {
                SourceTab("radio", "Rádio", source == Source.Radio) { source = Source.Radio }
                Spacer(Modifier.width(8.dp))
                SourceTab("smartphone", "Z telefónu", source == Source.Phone) { source = Source.Phone }
            }
            when {
                source == Source.Radio -> local.smartclock.radio.RadioPanel(radio, sleepAt, tick)
                now.hasTrack -> Player(now, sleepAt, tick)
                else -> HowTo(now.connected)
            }
        }
    }
}

@Composable
private fun SourceTab(icon: String, text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) Palette.accent else Palette.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Symbol(icon, 18.dp, if (selected) Color.Black else Palette.muted)
        Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 15.sp, color = if (selected) Color.Black else Palette.text)
    }
}

@Composable
private fun Player(now: NowPlaying, sleepAt: Long?, tick: Long) {
    Row(Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(210.dp).clip(RoundedCornerShape(18.dp)).background(Palette.cardHigh),
            contentAlignment = Alignment.Center,
        ) {
            val art = now.art
            if (art != null) {
                Image(art.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Symbol("music_note", 80.dp, Palette.muted)
            }
        }
        Spacer(Modifier.width(26.dp))
        Column(Modifier.weight(1f)) {
            Text(
                now.title.orEmpty(), fontSize = 23.sp, fontWeight = FontWeight.Medium, color = Palette.text,
                maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 27.sp,
            )
            Text(now.artist.orEmpty(), fontSize = 16.sp, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(16.dp))
            Progress(now.positionNow(tick), now.durationMs)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                RoundIconButton("skip_previous", Music::previous, size = 52.dp)
                Spacer(Modifier.width(18.dp))
                Box(
                    Modifier.size(68.dp).clip(CircleShape).background(Palette.accent).clickable { Music.playPause() },
                    contentAlignment = Alignment.Center,
                ) { Symbol(if (now.playing) "pause" else "play_arrow", 40.dp, Color.Black) }
                Spacer(Modifier.width(18.dp))
                RoundIconButton("skip_next", Music::next, size = 52.dp)
            }
            Spacer(Modifier.height(12.dp))
            SleepTimer(sleepAt, tick)
        }
    }
}

@Composable
private fun Progress(positionMs: Long, durationMs: Long) {
    val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(22.dp).pointerInput(durationMs) {
            // Tap on the bar to jump there.
            detectTapGestures { offset -> if (durationMs > 0) Music.seekTo((offset.x / size.width * durationMs).toLong()) }
        },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(Color(0x40FFFFFF)))
        Box(Modifier.fillMaxWidth(fraction).height(5.dp).clip(CircleShape).background(Palette.text))
    }
    Row(Modifier.fillMaxWidth()) {
        Text(mmss(positionMs), fontSize = 12.sp, color = Palette.muted)
        Spacer(Modifier.weight(1f))
        Text(mmss(durationMs), fontSize = 12.sp, color = Palette.muted)
    }
}

/** One chip: tap to cycle through off → 15 → 30 → 45 → 60 min → off. */
@Composable
internal fun SleepTimer(sleepAt: Long?, tick: Long) {
    val left = sleepAt?.let { ((it - tick) / 60_000L + 1).coerceAtLeast(1) }
    val on = left != null
    Row(
        Modifier
            .width(206.dp)
            .height(52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(if (on) Palette.accent.copy(alpha = 0.18f) else Palette.card)
            .clickable {
                val next = if (left == null) SLEEP_CHOICES.first() else SLEEP_CHOICES.firstOrNull { it > left }
                Music.setSleepTimer(next)
            }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Symbol("bedtime", 22.dp, if (on) Palette.accent else Palette.muted)
        Spacer(Modifier.width(8.dp))
        Text(
            if (left == null) "Časovač spánku" else "Vypne sa o $left min",
            fontSize = 15.sp, maxLines = 1, softWrap = false, color = if (on) Palette.accent else Palette.text,
        )
    }
}

/** No music yet: how to play from a phone over Bluetooth. Written for someone who's never done it. */
@Composable
private fun HowTo(connected: Boolean) {
    val context = LocalContext.current
    Row(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(110.dp).clip(CircleShape).background(Palette.blue.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            Symbol(if (connected) "bluetooth_connected" else "bluetooth", 60.dp, Palette.blue)
        }
        Spacer(Modifier.width(26.dp))
        Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            if (connected) {
                Text("Telefón je pripojený", fontSize = 22.sp, color = Palette.text)
                Spacer(Modifier.height(8.dp))
                Text("Pustite hudbu v telefóne (Spotify, YouTube…)\na bude hrať z hodín.", fontSize = 16.sp, color = Palette.muted)
            } else {
                Text("Hrajte hudbu z telefónu", fontSize = 22.sp, color = Palette.text)
                Spacer(Modifier.height(10.dp))
                Step(1, "Ťuknite na Spárovať telefón a potom na Povoliť.")
                Step(2, "V telefóne: Bluetooth → pridať zariadenie → „${Music.DEVICE_NAME}“.")
                Step(3, "Potvrďte párovanie na oboch zariadeniach.")
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.clip(RoundedCornerShape(22.dp)).background(Palette.accent)
                        .clickable { runCatching { context.startActivity(Music.pairingIntent()) } }
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Symbol("add_link", 20.dp, Color.Black)
                    Spacer(Modifier.width(8.dp))
                    Text("Spárovať telefón", fontSize = 16.sp, color = Color.Black)
                }
                Spacer(Modifier.height(6.dp))
                Text("Spárovaný telefón sa nabudúce pripojí sám.", fontSize = 13.sp, color = Palette.muted)
            }
        }
    }
}

@Composable
private fun Step(n: Int, text: String) {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(26.dp).clip(CircleShape).background(Palette.cardHigh), contentAlignment = Alignment.Center) {
            Text("$n", fontSize = 14.sp, color = Palette.text)
        }
        Spacer(Modifier.width(12.dp))
        Text(text, fontSize = 16.sp, color = Palette.text)
    }
}

/** The mini player on the clock face: one line, tap to open the music screen. */
@Composable
fun NowPlayingPill(now: NowPlaying, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(26.dp))
            .background(Color(0xCC1C1C1E))
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = 18.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Symbol(if (now.playing) "music_note" else "pause", 24.dp, if (now.playing) Palette.green else Palette.muted)
        Spacer(Modifier.width(8.dp))
        Text(
            listOfNotNull(now.title, now.artist).joinToString(" · "),
            fontSize = 18.sp, color = if (now.playing) Palette.text else Palette.muted,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 380.dp),
        )
    }
}

private fun mmss(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}
