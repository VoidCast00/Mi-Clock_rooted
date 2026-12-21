package local.smartclock.radio

import android.media.AudioManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import local.smartclock.faces.common.Outfit
import local.smartclock.music.SleepTimer
import local.smartclock.ui.Palette
import local.smartclock.ui.RoundIconButton
import local.smartclock.ui.Symbol
import kotlin.math.absoluteValue

/** The dial goes round: this many pages, starting in the middle, page % stations = station. */
private val PAGES = STATIONS.size * 400
private const val SWITCH_DELAY_MS = 600L

/**
 * Rádio tab of the Hudba screen, made for a 4" screen read from bed: one big station card at a
 * time, like turning a radio dial. Swipe it, or tap the arrows or a neighbour peeking in at the
 * side. While the radio plays, the station switches once the dial rests ([SWITCH_DELAY_MS]), so a
 * fast swipe through several stations doesn't start each stream. The list button shows them all.
 */
@Composable
fun RadioPanel(radio: RadioState, sleepAt: Long?, tick: Long) {
    var showList by remember { mutableStateOf(false) }
    val start = STATIONS.indexOf(radio.station ?: Radio.last)
    val pager = rememberPagerState(initialPage = STATIONS.size * 200 + start) { PAGES }
    val shown = STATIONS[pager.currentPage % STATIONS.size]

    // Turning the dial while it plays: switch when it rests.
    val playing by rememberUpdatedState(radio)
    LaunchedEffect(pager.settledPage) {
        val station = STATIONS[pager.settledPage % STATIONS.size]
        delay(SWITCH_DELAY_MS)
        if (playing.on && playing.station != station) Radio.play(station)
    }
    // Chosen from the list (or switched elsewhere): turn the dial to it.
    LaunchedEffect(radio.station?.id) {
        val station = radio.station ?: return@LaunchedEffect
        if (STATIONS[pager.settledPage % STATIONS.size] != station) pager.scrollToPage(nearestPage(pager, station))
    }

    Column(Modifier.fillMaxSize().padding(top = 4.dp, bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (showList) {
            StationList(radio, Modifier.weight(1f)) { station ->
                Radio.play(station)
                showList = false
            }
        } else {
            Dial(pager, radio, Modifier.weight(1f))
            Spacer(Modifier.height(6.dp))
            Dots(pager.currentPage % STATIONS.size)
        }
        Spacer(Modifier.height(8.dp))
        Controls(
            radio, sleepAt, tick, showList,
            onPlay = { if (radio.on) Radio.stop() else Radio.play(shown) },
            onList = { showList = !showList },
        )
    }
}

@Composable
private fun Dial(pager: PagerState, radio: RadioState, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    Box(modifier.fillMaxWidth()) {
        HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = 78.dp),
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val station = STATIONS[page % STATIONS.size]
            val away = ((pager.currentPage - page) + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
            StationCard(
                station,
                live = radio.station == station,
                radio = radio,
                modifier = Modifier
                    .graphicsLayer {
                        val scale = 1f - 0.12f * away
                        scaleX = scale
                        scaleY = scale
                        alpha = 1f - 0.55f * away
                    }
                    .clickable { if (page != pager.currentPage) scope.launch { pager.animateScrollToPage(page) } },
            )
        }
        Arrow("chevron_left", Modifier.align(Alignment.CenterStart).padding(start = 4.dp)) {
            scope.launch { pager.animateScrollToPage(pager.currentPage - 1) }
        }
        Arrow("chevron_right", Modifier.align(Alignment.CenterEnd).padding(end = 4.dp)) {
            scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
        }
    }
}

@Composable
private fun StationCard(station: Station, live: Boolean, radio: RadioState, modifier: Modifier) {
    val color = Color(station.color)
    Column(
        modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(26.dp))
            .background(Brush.verticalGradient(listOf(color.copy(alpha = 0.32f), Palette.card)))
            .then(if (live) Modifier.border(2.dp, color, RoundedCornerShape(26.dp)) else Modifier)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Symbol("radio", 34.dp, color)
        Spacer(Modifier.height(6.dp))
        Text(
            station.name, fontFamily = Outfit, fontSize = 30.sp, fontWeight = FontWeight.SemiBold,
            color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            when {
                !live -> "Spustite ▶ alebo potiahnite prstom do strany"
                radio.failed -> "Bez pripojenia, skúšam znova…"
                !radio.playing -> "Pripája sa…"
                else -> radio.title ?: "Naživo"
            },
            fontFamily = Outfit, fontSize = 17.sp, lineHeight = 21.sp,
            color = when {
                live && radio.failed -> Palette.danger
                live && radio.playing -> Palette.text
                else -> Palette.muted
            },
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Arrow(icon: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.size(56.dp).clip(CircleShape).background(Palette.cardHigh.copy(alpha = 0.92f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Symbol(icon, 36.dp, Palette.text) }
}

@Composable
private fun Dots(selected: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        STATIONS.forEachIndexed { i, station ->
            Box(
                Modifier
                    .size(if (i == selected) 9.dp else 6.dp)
                    .clip(CircleShape)
                    .background(if (i == selected) Color(station.color) else Palette.muted.copy(alpha = 0.5f)),
            )
        }
    }
}

@Composable
private fun Controls(
    radio: RadioState,
    sleepAt: Long?,
    tick: Long,
    showList: Boolean,
    onPlay: () -> Unit,
    onList: () -> Unit,
) {
    val audio = LocalContext.current.getSystemService(AudioManager::class.java)
    fun volume(direction: Int) = audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
    Row(verticalAlignment = Alignment.CenterVertically) {
        RoundIconButton(if (showList) "view_carousel" else "format_list_bulleted", onList, size = 56.dp)
        Spacer(Modifier.width(12.dp))
        RoundIconButton("volume_down", { volume(AudioManager.ADJUST_LOWER) }, size = 56.dp)
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier.size(68.dp).clip(CircleShape).background(Palette.accent).clickable(onClick = onPlay),
            contentAlignment = Alignment.Center,
        ) { Symbol(if (radio.on) "stop" else "play_arrow", 40.dp, Color.Black) }
        Spacer(Modifier.width(12.dp))
        RoundIconButton("volume_up", { volume(AudioManager.ADJUST_RAISE) }, size = 56.dp)
        Spacer(Modifier.width(12.dp))
        SleepTimer(sleepAt, tick)
    }
}

/** All stations at once, three columns; a tap plays the station and returns to the dial. */
@Composable
private fun StationList(radio: RadioState, modifier: Modifier, onPick: (Station) -> Unit) {
    Column(
        modifier.widthIn(max = 500.dp).padding(horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterVertically),
    ) {
        // The station playing, or else the one ▶ would start.
        val current = radio.station ?: Radio.last
        STATIONS.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { station ->
                    val color = Color(station.color)
                    val selected = current == station
                    Row(
                        Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) color.copy(alpha = 0.28f) else Palette.card)
                            .then(if (selected) Modifier.border(2.dp, color, RoundedCornerShape(12.dp)) else Modifier)
                            .clickable { onPick(station) }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(color))
                        Spacer(Modifier.width(9.dp))
                        Text(station.label, fontSize = 17.sp, color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** The page nearest the current one that shows [station]. */
private fun nearestPage(pager: PagerState, station: Station): Int {
    val n = STATIONS.size
    val current = pager.currentPage
    val base = current - current % n + STATIONS.indexOf(station)
    return listOf(base - n, base, base + n).minBy { (it - current).absoluteValue }
}

/** The radio on the clock face: one line, tap to open the Hudba screen. */
@Composable
fun RadioPill(radio: RadioState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val station = radio.station ?: return
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .clip(RoundedCornerShape(26.dp))
                .background(Color(0xCC1C1C1E))
                .clickable(onClick = onClick)
                .padding(start = 14.dp, end = 18.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Symbol("radio", 24.dp, if (radio.playing) Palette.green else Palette.muted)
            Spacer(Modifier.width(10.dp))
            Text(
                listOfNotNull(station.name, radio.title).joinToString(" · "),
                fontSize = 18.sp, color = if (radio.playing) Palette.text else Palette.muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 330.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        // Stop straight from the clock face, without opening the radio.
        Box(
            Modifier.size(46.dp).clip(CircleShape).background(Color(0xCC1C1C1E)).clickable { Radio.stop() },
            contentAlignment = Alignment.Center,
        ) { Symbol("stop", 26.dp, Palette.text) }
    }
}
