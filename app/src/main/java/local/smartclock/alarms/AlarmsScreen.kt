package local.smartclock.alarms

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.smartclock.faces.common.FaceColors
import local.smartclock.faces.common.Outfit
import local.smartclock.rememberNow
import java.time.LocalTime
import java.time.ZonedDateTime

private val PANEL = Color(0xFF0C0C0E)
private val CARD = Color(0xFF1C1C1E)
private val ACCENT = Color(0xFFFF9F0A)

private enum class Tab(val title: String) { Alarms("Budíky"), Timers("Časovače") }

/** Alarms (made and switched on here) and timers, all by touch. */
@Composable
fun AlarmsScreen(
    pending: List<Alarm>,
    settings: List<AlarmSetting>,
    is24Hour: Boolean,
    onClose: () -> Unit,
) {
    var tab by remember { mutableStateOf(Tab.Alarms) }
    /** The alarm being edited; a new one has an id not in [settings]. */
    var editing by remember { mutableStateOf<AlarmSetting?>(null) }
    var customTimer by remember { mutableStateOf(false) }

    Box(
        Modifier.fillMaxSize().background(PANEL)
            // Swallow taps so they don't reach the clock behind.
            .clickable(remember { MutableInteractionSource() }, indication = null) {}
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(Modifier.height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                local.smartclock.ui.RoundIconButton("arrow_back", onClose)
                Spacer(Modifier.width(14.dp))
                Tab.entries.forEach { t ->
                    val selected = t == tab
                    Text(
                        t.title,
                        fontSize = 18.sp,
                        color = if (selected) Color.Black else Color.White,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .background(if (selected) Color.White else CARD, RoundedCornerShape(50))
                            .clickable { tab = t }
                            .padding(horizontal = 18.dp, vertical = 9.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            when (tab) {
                Tab.Alarms -> AlarmList(
                    settings, pending, is24Hour,
                    onEdit = { editing = it },
                    onAdd = {
                        val t = LocalTime.now().plusHours(1)
                        editing = AlarmSetting("alarm-${System.currentTimeMillis()}", t.hour, 0)
                    },
                )
                Tab.Timers -> TimersTab(pending, onCustom = { customTimer = true })
            }
        }
        editing?.let { setting ->
            AlarmEditor(
                setting = setting,
                isNew = settings.none { it.id == setting.id },
                isOn = setting.isOn(pending),
                is24Hour = is24Hour,
                onSave = { AlarmSettings.save(it); editing = null },
                onDelete = { AlarmSettings.delete(it); editing = null },
                onSkip = { AlarmSettings.skipNext(it); editing = null },
                onCancel = { editing = null },
            )
        }
        if (customTimer) {
            CustomTimer(
                onStart = { Alarms.startTimer(it); customTimer = false },
                onCancel = { customTimer = false },
            )
        }
    }
}

@Composable
private fun AlarmList(
    settings: List<AlarmSetting>,
    pending: List<Alarm>,
    is24Hour: Boolean,
    onEdit: (AlarmSetting) -> Unit,
    onAdd: () -> Unit,
) {
    val now = rememberNow(everySecond = false)
    if (settings.isEmpty()) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text("Zatiaľ žiadny budík", fontSize = 17.sp, color = FaceColors.secondary)
            Spacer(Modifier.height(16.dp))
            BigButton("+  Pridať budík", onAdd)
        }
        return
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(settings, key = { it.id }) { setting ->
            val ring = pending.filter { it.id == setting.id || it.id == snoozeId(setting.id) }.minByOrNull { it.at }
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(CARD, RoundedCornerShape(16.dp))
                    .clickable { onEdit(setting) }
                    .padding(start = 18.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    timeText(setting.hour, setting.minute, is24Hour),
                    fontFamily = Outfit, fontSize = 40.sp,
                    color = if (ring != null) Color.White else FaceColors.secondary,
                )
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(
                        listOfNotNull(setting.label.ifBlank { null }, repeatText(setting.days) ?: "jednorazovo", AlarmSounds.name(setting.sound)).joinToString(" · ")
                            .replaceFirstChar { it.titlecase() },
                        fontSize = 17.sp, color = Color(0xFFC8C8CE), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (ring != null) {
                        Text(
                            (if (ring.id != setting.id) "odložený · " else "") + "zazvoní o " + inText(ring.at - now.toInstant().toEpochMilli()),
                            fontSize = 16.sp, color = ACCENT, maxLines = 1,
                        )
                    }
                }
                Switch(
                    checked = ring != null,
                    onCheckedChange = { AlarmSettings.switch(setting, it) },
                    colors = SwitchDefaults.colors(checkedTrackColor = ACCENT, checkedThumbColor = Color.White),
                )
            }
        }
        item {
            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                BigButton("+  Pridať budík", onAdd)
            }
        }
    }
}

@Composable
private fun AlarmEditor(
    setting: AlarmSetting,
    isNew: Boolean,
    isOn: Boolean,
    is24Hour: Boolean,
    onSave: (AlarmSetting) -> Unit,
    onDelete: (AlarmSetting) -> Unit,
    onSkip: (AlarmSetting) -> Unit,
    onCancel: () -> Unit,
) {
    var hour by remember { mutableIntStateOf(setting.hour) }
    var minute by remember { mutableIntStateOf(setting.minute) }
    var days by remember { mutableStateOf(setting.days) }
    var sound by remember { mutableStateOf(setting.sound) }
    var fadeIn by remember { mutableStateOf(setting.fadeIn) }
    var sunrise by remember { mutableIntStateOf(setting.sunrise) }
    var lamp by remember { mutableStateOf(setting.lamp) }
    var confirmDelete by remember { mutableStateOf(false) }
    var wakeTab by remember { mutableStateOf(false) }
    var pickingSound by remember { mutableStateOf(false) }
    val lampPaired = local.smartclock.lamp.Lamp.state.collectAsState().value.configured
    val edited = setting.copy(hour = hour, minute = minute, days = days, sound = sound, fadeIn = fadeIn, sunrise = sunrise, lamp = lamp)
    val now = rememberNow(everySecond = false)

    Box(
        Modifier.fillMaxSize().background(Color(0xFF0C0C0E))
            .clickable(remember { MutableInteractionSource() }, indication = null) {}
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Wheel(
                        count = 24, initial = setting.hour, onValue = { hour = it },
                        width = if (is24Hour) 92.dp else 128.dp,
                        label = { h -> if (is24Hour) "%02d".format(h) else "${(h + 11) % 12 + 1} ${if (h < 12) "AM" else "PM"}" },
                    )
                    Text(":", fontFamily = Outfit, fontSize = 40.sp, color = Color.White, modifier = Modifier.padding(horizontal = 6.dp))
                    Wheel(count = 60, initial = setting.minute, onValue = { minute = it })
                }
                Text(
                    "Zazvoní o " + inText(edited.nextRing(now) - now.toInstant().toEpochMilli()),
                    fontSize = 17.sp, color = ACCENT, modifier = Modifier.padding(top = 14.dp),
                )
            }
            Column(Modifier.weight(1f).fillMaxHeight().padding(start = 18.dp)) {
                // Two pages: when it rings, and how it wakes (sound, sunrise, lamp).
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Kedy" to false, "Ako zobudiť" to true).forEach { (name, isWake) ->
                        val on = wakeTab == isWake
                        Box(
                            Modifier.weight(1f).height(44.dp)
                                .background(if (on) Color.White else CARD, RoundedCornerShape(50))
                                .clickable { wakeTab = isWake },
                            contentAlignment = Alignment.Center,
                        ) { Text(name, fontSize = 17.sp, color = if (on) Color.Black else Color.White) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (!wakeTab) {
                    Text("Opakovať", fontSize = 16.sp, color = Color(0xFFB4B4BA))
                    Spacer(Modifier.height(6.dp))
                    // Quick choices first, then single days.
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Jednorazovo" to emptySet(), "Pracovné dni" to (1..5).toSet(), "Každý deň" to (1..7).toSet()).forEach { (name, set) ->
                            val on = days == set
                            Box(
                                Modifier.weight(1f).height(44.dp)
                                    .background(if (on) ACCENT else CARD, RoundedCornerShape(12.dp))
                                    .clickable { days = set },
                                contentAlignment = Alignment.Center,
                            ) { Text(name, fontSize = 15.sp, color = if (on) Color.Black else Color.White, maxLines = 1) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        DAY_SHORT.forEachIndexed { i, name ->
                            val day = i + 1
                            val on = day in days
                            Box(
                                Modifier
                                    .weight(1f).height(44.dp)
                                    .background(if (on) ACCENT else CARD, RoundedCornerShape(12.dp))
                                    .clickable { days = if (on) days - day else days + day },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(name, fontSize = 16.sp, color = if (on) Color.Black else Color.White)
                            }
                        }
                    }
                } else {
                    WakeRow(
                        if (AlarmSounds.station(sound) != null) "radio" else "music_note",
                        AlarmSounds.name(sound),
                        if (fadeIn) "Začne potichu, za minútu naplno" else "Hneď naplno",
                        onClick = { pickingSound = true },
                    ) { local.smartclock.ui.Symbol("chevron_right", 28.dp, Color.White) }
                    Spacer(Modifier.height(6.dp))
                    // The title on its own line: next to four choices it wouldn't fit.
                    Column(
                        Modifier.fillMaxWidth().background(CARD, RoundedCornerShape(14.dp))
                            .padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            local.smartclock.ui.Symbol("wb_twilight", 24.dp, local.smartclock.ui.Palette.muted)
                            Spacer(Modifier.width(10.dp))
                            Text("Východ slnka pred budíkom", fontSize = 17.sp, color = Color.White)
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AlarmSetting.SUNRISE_CHOICES.forEach { m ->
                                val on = m == sunrise
                                Box(
                                    Modifier.weight(1f).height(40.dp)
                                        .background(if (on) ACCENT else Color(0xFF2C2C2E), RoundedCornerShape(50))
                                        .clickable { sunrise = m },
                                    contentAlignment = Alignment.Center,
                                ) { Text(if (m == 0) "Vypnutý" else "$m min", fontSize = 15.sp, color = if (on) Color.Black else Color.White) }
                            }
                        }
                    }
                    if (lampPaired) {
                        Spacer(Modifier.height(6.dp))
                        WakeRow("lightbulb", "Lampa", if (!lamp) "Zostane vypnutá" else if (sunrise > 0) "Rozsvieti sa s východom slnka" else "Rozsvieti sa, keď zazvoní") {
                            Switch(
                                checked = lamp, onCheckedChange = { lamp = it },
                                colors = SwitchDefaults.colors(checkedTrackColor = ACCENT, checkedThumbColor = Color.White),
                            )
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                if (!wakeTab && !isNew && isOn && setting.days.isNotEmpty()) {
                    FilledTonalButton(onClick = { onSkip(setting) }, shape = RoundedCornerShape(14.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                        Text("Preskočiť najbližšie zvonenie", fontSize = 16.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!isNew) {
                        // Two steps, so a stray tap can't delete an alarm.
                        FilledTonalButton(
                            onClick = { if (confirmDelete) onDelete(setting) else confirmDelete = true },
                            shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(horizontal = 14.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (confirmDelete) Color(0xFFFF6961) else CARD,
                                contentColor = if (confirmDelete) Color.Black else Color(0xFFFF6961),
                            ),
                        ) {
                            Text(if (confirmDelete) "Naozaj?" else "Odstrániť", fontSize = 17.sp, modifier = Modifier.padding(vertical = 6.dp))
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    FilledTonalButton(onClick = onCancel, shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(horizontal = 14.dp)) {
                        Text("Zrušiť", fontSize = 17.sp, modifier = Modifier.padding(vertical = 6.dp))
                    }
                    Button(
                        onClick = { onSave(edited) },
                        shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(horizontal = 14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ACCENT, contentColor = Color.Black),
                    ) {
                        Text("Uložiť", fontSize = 17.sp, modifier = Modifier.padding(vertical = 6.dp))
                    }
                }
            }
        }
    }
    if (pickingSound) {
        SoundPicker(sound, fadeIn, onSound = { sound = it }, onFadeIn = { fadeIn = it }, onDone = { pickingSound = false })
    }
}

/** One option on the "Ako zobudiť" page. */
@Composable
private fun WakeRow(icon: String, title: String, subtitle: String?, onClick: (() -> Unit)? = null, control: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(58.dp).background(CARD, RoundedCornerShape(14.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(start = 12.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        local.smartclock.ui.Symbol(icon, 24.dp, local.smartclock.ui.Palette.muted)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = Color(0xFFB4B4BA), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        control()
    }
}

/**
 * The alarm's sound: the clock's calm tones (a tap plays a few seconds at the alarm volume) or a
 * radio station, and whether it starts quietly.
 */
@Composable
private fun SoundPicker(sound: String, fadeIn: Boolean, onSound: (String) -> Unit, onFadeIn: (Boolean) -> Unit, onDone: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val previewer = remember { Ringer(context) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { previewer.stop() } }
    Box(
        Modifier.fillMaxSize().background(PANEL)
            .clickable(remember { MutableInteractionSource() }, indication = null) {}
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Column(Modifier.fillMaxSize()) {
            local.smartclock.ui.ScreenHeader("Zvuk budíka", { previewer.stop(); onDone() })
            androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f).padding(top = 6.dp),
            ) {
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    Text("Pokojné tóny · ťuknutím si ich vypočujete", fontSize = 15.sp, color = ACCENT)
                }
                items(AlarmSounds.TONES.size) { i ->
                    val tone = AlarmSounds.TONES[i]
                    SoundChip(tone.name, "music_note", tone.id == sound) { onSound(tone.id); previewer.preview(tone.id) }
                }
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    Text("Rádio · keď nehrá (bez internetu), zazvoní budík", fontSize = 15.sp, color = ACCENT, modifier = Modifier.padding(top = 6.dp))
                }
                items(local.smartclock.radio.STATIONS.size) { i ->
                    val station = local.smartclock.radio.STATIONS[i]
                    val id = AlarmSounds.radio(station)
                    SoundChip(station.label, "radio", AlarmSounds.station(sound)?.id == station.id) { previewer.stop(); onSound(id) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Postupne zosilňovať", fontSize = 17.sp, color = Color.White)
                Spacer(Modifier.width(10.dp))
                Switch(
                    checked = fadeIn, onCheckedChange = onFadeIn,
                    colors = SwitchDefaults.colors(checkedTrackColor = ACCENT, checkedThumbColor = Color.White),
                )
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = { previewer.stop(); onDone() },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ACCENT, contentColor = Color.Black),
                ) { Text("Hotovo", fontSize = 17.sp, modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp)) }
            }
        }
    }
}

@Composable
private fun SoundChip(name: String, icon: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(52.dp)
            .background(if (selected) ACCENT else CARD, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        local.smartclock.ui.Symbol(icon, 22.dp, if (selected) Color.Black else local.smartclock.ui.Palette.muted)
        Spacer(Modifier.width(8.dp))
        Text(name, fontSize = 16.sp, color = if (selected) Color.Black else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private val PRESETS = listOf(1, 3, 5, 10, 15, 20, 30, 60)

@Composable
private fun TimersTab(pending: List<Alarm>, onCustom: () -> Unit) {
    val timers = pending.filter { it.kind == AlarmKind.Timer }
    val now = rememberNow(everySecond = timers.isNotEmpty())
    Row(Modifier.fillMaxSize().padding(bottom = 4.dp)) {
        // Presets fill the space: one big tap starts a timer.
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (PRESETS.map { minutes ->
                (if (minutes >= 60) "${minutes / 60} h" else "$minutes min") to { Alarms.startTimer(minutes * 60_000L) }
            } + ("Iný čas" to onCustom)).chunked(3).forEach { row ->
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (name, start) ->
                        Box(
                            Modifier
                                .weight(1f).fillMaxHeight()
                                .background(CARD, RoundedCornerShape(16.dp))
                                .clickable(onClick = start),
                            contentAlignment = Alignment.Center,
                        ) { Text(name, fontSize = 22.sp, color = Color.White, maxLines = 1) }
                    }
                }
            }
        }
        if (timers.isNotEmpty()) {
            LazyColumn(
                Modifier.width(220.dp).fillMaxHeight().padding(start = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(timers, key = { it.id }) { timer ->
                    Column(
                        Modifier.fillMaxWidth().background(CARD, RoundedCornerShape(16.dp)).padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(durationText(timer.durationMs), fontSize = 15.sp, color = Color(0xFFB4B4BA))
                        Text(
                            countdown(timer.at - now.toInstant().toEpochMilli()),
                            fontFamily = Outfit, fontSize = 48.sp, lineHeight = 52.sp, color = Color.White,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                            Box(
                                Modifier.weight(1f).height(48.dp).background(Color(0xFF2C2C2E), RoundedCornerShape(12.dp))
                                    .clickable { Alarms.extend(timer.id, 60_000L) },
                                contentAlignment = Alignment.Center,
                            ) { Text("+1 min", fontSize = 17.sp, color = ACCENT) }
                            Box(
                                Modifier.weight(1f).height(48.dp).background(Color(0xFF2C2C2E), RoundedCornerShape(12.dp))
                                    .clickable { Alarms.cancel(timer.id) },
                                contentAlignment = Alignment.Center,
                            ) { Text("Zrušiť", fontSize = 17.sp, color = Color(0xFFFF6961)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomTimer(onStart: (Long) -> Unit, onCancel: () -> Unit) {
    var hours by remember { mutableIntStateOf(0) }
    var minutes by remember { mutableIntStateOf(10) }
    Box(
        Modifier.fillMaxSize().background(Color(0xFF0C0C0E))
            .clickable(remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Wheel(count = 24, initial = 0, onValue = { hours = it }, label = { "$it h" }, width = 100.dp)
            Spacer(Modifier.width(10.dp))
            Wheel(count = 60, initial = 10, onValue = { minutes = it }, label = { "$it min" }, width = 130.dp)
            Column(Modifier.padding(start = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val ms = (hours * 60L + minutes) * 60_000L
                Button(
                    onClick = { if (ms > 0) onStart(ms) },
                    enabled = ms > 0,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ACCENT, contentColor = Color.Black),
                ) { Text("Spustiť", fontSize = 18.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) }
                FilledTonalButton(onClick = onCancel, shape = RoundedCornerShape(16.dp)) {
                    Text("Zrušiť", fontSize = 18.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun BigButton(text: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(containerColor = ACCENT, contentColor = Color.Black),
    ) { Text(text, fontSize = 18.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) }
}

internal fun timeText(hour: Int, minute: Int, is24Hour: Boolean): String =
    if (is24Hour) "%d:%02d".format(hour, minute)
    else "%d:%02d %s".format((hour + 11) % 12 + 1, minute, if (hour < 12) "AM" else "PM")

/** "7 h 5 min", "25 min", "1 min" (rounded up, so it never says 0). */
internal fun inText(ms: Long): String {
    val minutes = ((ms + 59_999) / 60_000).coerceAtLeast(1)
    val d = minutes / (24 * 60)
    val h = minutes / 60 % 24
    val m = minutes % 60
    return listOfNotNull(
        if (d > 0) "$d d" else null,
        if (h > 0) "$h h" else null,
        if (m > 0 || (d == 0L && h == 0L)) "$m min" else null,
    ).joinToString(" ")
}
