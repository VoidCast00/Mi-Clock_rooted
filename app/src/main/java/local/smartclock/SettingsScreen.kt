package local.smartclock

import local.smartclock.update.Updater
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import local.smartclock.faces.common.FaceColors
import local.smartclock.weather.Place
import local.smartclock.weather.PlaceSearch
import androidx.compose.runtime.mutableStateOf

private val CARD = Color(0xFF1C1C1E)
private val ACCENT = Color(0xFFFF9F0A)

/** The clock's own settings, saved on the clock. */
data class AppSettings(
    val use24Hour: Boolean = true,
    val snoozeMinutes: Int = 9,
    val nightTint: Boolean = true,
    val fadeIn: Boolean = true,
    /** Minutes of sunrise on the screen before an alarm; 0 = off. */
    val sunriseMinutes: Int = 20,
    val showWeather: Boolean = true,
    val place: Place = Place.DEFAULT,
    /** After an alarm is switched off: greeting and the day's weather. */
    val morningScreen: Boolean = true,
    /** A tap on the clock in a dark room turns on the night light. */
    val nightLight: Boolean = true,
    /** Night light brightness, 0..2. */
    val nightLightLevel: Int = 1,
    /** The paired desk lamp rises with the alarm's sunrise and comes on fully when it rings. */
    val lampWithAlarm: Boolean = true,
    /** Alarms wake with the last radio station instead of the alarm sound (which is the fallback). */
    val radioAlarm: Boolean = false,
    /** The red night mode only between [tintFrom] and [tintTo] (whole hours, may wrap past midnight). */
    val tintWindow: Boolean = false,
    val tintFrom: Int = 21,
    val tintTo: Int = 5,
) {
    /** Whether the red night mode may come on at this hour (it still needs a dark room). */
    fun tintAllowedAt(hour: Int): Boolean = !tintWindow || tintFrom == tintTo ||
        if (tintFrom < tintTo) hour in tintFrom until tintTo else hour >= tintFrom || hour < tintTo

    fun save(prefs: SharedPreferences) = prefs.edit {
        putBoolean("use24h", use24Hour)
        putInt("snooze_min", snoozeMinutes)
        putBoolean("night_tint", nightTint)
        putBoolean("fade_in", fadeIn)
        putInt("sunrise_min", sunriseMinutes)
        putBoolean("show_weather", showWeather)
        putBoolean("morning_screen", morningScreen)
        putBoolean("night_light", nightLight)
        putInt("night_light_level", nightLightLevel)
        putBoolean("lamp_with_alarm", lampWithAlarm)
        putBoolean("radio_alarm", radioAlarm)
        putBoolean("tint_window", tintWindow)
        putInt("tint_from", tintFrom)
        putInt("tint_to", tintTo)
        putString("place_name", place.name)
        putString("place_region", place.region)
        putString("place_lat", place.latitude.toString())
        putString("place_lon", place.longitude.toString())
    }

    companion object {
        val SNOOZE_CHOICES = listOf(5, 9, 10, 15)
        val SUNRISE_CHOICES = listOf(0, 10, 20, 30)

        fun load(prefs: SharedPreferences) = AppSettings(
            use24Hour = prefs.getBoolean("use24h", true),
            snoozeMinutes = prefs.getInt("snooze_min", 9),
            nightTint = prefs.getBoolean("night_tint", true),
            fadeIn = prefs.getBoolean("fade_in", true),
            sunriseMinutes = prefs.getInt("sunrise_min", 20),
            showWeather = prefs.getBoolean("show_weather", true),
            place = prefs.getString("place_name", null)?.let { name ->
                Place(
                    name,
                    prefs.getString("place_lat", null)?.toDoubleOrNull() ?: return@let null,
                    prefs.getString("place_lon", null)?.toDoubleOrNull() ?: return@let null,
                    prefs.getString("place_region", "") ?: "",
                )
            } ?: Place.DEFAULT,
            morningScreen = prefs.getBoolean("morning_screen", true),
            nightLight = prefs.getBoolean("night_light", true),
            nightLightLevel = prefs.getInt("night_light_level", 1),
            lampWithAlarm = prefs.getBoolean("lamp_with_alarm", true),
            radioAlarm = prefs.getBoolean("radio_alarm", false),
            tintWindow = prefs.getBoolean("tint_window", false),
            tintFrom = prefs.getInt("tint_from", 21).mod(24),
            tintTo = prefs.getInt("tint_to", 5).mod(24),
        )
    }
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    onTestAlarm: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenPhotos: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var searching by remember { mutableStateOf(false) }
    val lampPaired = local.smartclock.lamp.Lamp.state.collectAsState().value.configured
    Box(
        Modifier.fillMaxSize().background(Color(0xFF0C0C0E))
            .clickable(remember { MutableInteractionSource() }, indication = null) {}
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
            local.smartclock.ui.ScreenHeader("Nastavenia", onClose)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                item { SectionHeader("Budík") }
                item { AlarmVolumeRow(context, onTestAlarm) }
                item {
                    SettingRow("snooze", "Odložiť budík o") {
                        Choices(
                            AppSettings.SNOOZE_CHOICES.map { "$it min" },
                            AppSettings.SNOOZE_CHOICES.indexOf(settings.snoozeMinutes),
                        ) { onChange(settings.copy(snoozeMinutes = AppSettings.SNOOZE_CHOICES[it])) }
                    }
                }
                item {
                    SettingRow(
                        "radio", "Budiť rádiom",
                        "${local.smartclock.radio.Radio.last.name}; keď nehrá, zazvoní budík",
                    ) {
                        Switch(
                            checked = settings.radioAlarm,
                            onCheckedChange = { onChange(settings.copy(radioAlarm = it)) },
                            colors = SwitchDefaults.colors(checkedTrackColor = ACCENT, checkedThumbColor = Color.White),
                        )
                    }
                }
                item {
                    SettingRow("trending_up", "Postupne zosilňovať", "Budík začne potichu a za minútu je naplno") {
                        Switch(
                            checked = settings.fadeIn,
                            onCheckedChange = { onChange(settings.copy(fadeIn = it)) },
                            colors = SwitchDefaults.colors(checkedTrackColor = ACCENT, checkedThumbColor = Color.White),
                        )
                    }
                }
                item {
                    SettingRow("wb_twilight", "Východ slnka", "Pred budíkom sa obrazovka rozjasní") {
                        Choices(
                            AppSettings.SUNRISE_CHOICES.map { if (it == 0) "Vyp." else "$it min" },
                            AppSettings.SUNRISE_CHOICES.indexOf(settings.sunriseMinutes),
                        ) { onChange(settings.copy(sunriseMinutes = AppSettings.SUNRISE_CHOICES[it])) }
                    }
                }
                if (lampPaired) item {
                    SettingRow("lightbulb", "Lampa pri budíku", "Lampa sa rozsvieti s východom slnka pred budíkom") {
                        Switch(
                            checked = settings.lampWithAlarm,
                            onCheckedChange = { onChange(settings.copy(lampWithAlarm = it)) },
                            colors = SwitchDefaults.colors(checkedTrackColor = ACCENT, checkedThumbColor = Color.White),
                        )
                    }
                }
                item {
                    SettingRow("wb_sunny", "Ranný prehľad", "Po vypnutí budíka počasie na celý deň") {
                        Switch(
                            checked = settings.morningScreen,
                            onCheckedChange = { onChange(settings.copy(morningScreen = it)) },
                            colors = SwitchDefaults.colors(checkedTrackColor = ACCENT, checkedThumbColor = Color.White),
                        )
                    }
                }
                item { SectionHeader("Noc") }
                item {
                    SettingRow("light_mode", "Nočné svetlo", "V tme ťuknite na hodiny a rozsvietia sa teplým svetlom") {
                        Switch(
                            checked = settings.nightLight,
                            onCheckedChange = { onChange(settings.copy(nightLight = it)) },
                            colors = SwitchDefaults.colors(checkedTrackColor = ACCENT, checkedThumbColor = Color.White),
                        )
                    }
                }
                item {
                    SettingRow("bedtime", "Červený nočný režim", "V tme sa obrazovka stlmí do červena") {
                        Switch(
                            checked = settings.nightTint,
                            onCheckedChange = { onChange(settings.copy(nightTint = it)) },
                            colors = SwitchDefaults.colors(checkedTrackColor = ACCENT, checkedThumbColor = Color.White),
                        )
                    }
                }
                if (settings.nightTint) item {
                    SettingRow(
                        "schedule", "Len v určitom čase",
                        if (settings.tintWindow) "Mimo tohto času zostane obrazovka normálna aj v tme"
                        else "Teraz vždy, keď je v izbe tma",
                    ) {
                        Switch(
                            checked = settings.tintWindow,
                            onCheckedChange = { onChange(settings.copy(tintWindow = it)) },
                            colors = SwitchDefaults.colors(checkedTrackColor = ACCENT, checkedThumbColor = Color.White),
                        )
                    }
                }
                if (settings.nightTint && settings.tintWindow) item {
                    SettingRow("bedtime", "Od – do") {
                        HourStepper(settings.tintFrom) { onChange(settings.copy(tintFrom = it)) }
                        Text("–", fontSize = 20.sp, color = Color.White, modifier = Modifier.padding(horizontal = 8.dp))
                        HourStepper(settings.tintTo) { onChange(settings.copy(tintTo = it)) }
                    }
                }
                item { SectionHeader("Počasie") }
                item {
                    SettingRow("partly_cloudy_day", "Počasie na ciferníku") {
                        Switch(
                            checked = settings.showWeather,
                            onCheckedChange = { onChange(settings.copy(showWeather = it)) },
                            colors = SwitchDefaults.colors(checkedTrackColor = ACCENT, checkedThumbColor = Color.White),
                        )
                    }
                }
                item {
                    SettingRow("location_on", "Miesto pre počasie", settings.place.name) {
                        TextButton(onClick = { searching = true }) { Text("Zmeniť", fontSize = 16.sp) }
                    }
                }
                item { SectionHeader("Fotky") }
                item { PhotosRow(onOpenPhotos) }
                item { SectionHeader("Hodiny a systém") }
                item {
                    SettingRow("schedule", "Čas") {
                        Choices(listOf("24 h", "12 h"), if (settings.use24Hour) 0 else 1) {
                            onChange(settings.copy(use24Hour = it == 0))
                        }
                    }
                }
                item {
                    SettingRow("calendar_month", "Dátum, čas a časové pásmo") {
                        TextButton(onClick = { context.openSystem(Settings.ACTION_DATE_SETTINGS) }) {
                            Text("Otvoriť", fontSize = 16.sp)
                        }
                    }
                }
                item {
                    SettingRow("wifi", "Wi-Fi") {
                        TextButton(onClick = { context.openSystem(Settings.ACTION_WIFI_SETTINGS) }) {
                            Text("Otvoriť", fontSize = 16.sp)
                        }
                    }
                }
                item { UpdateRow() }
                item {
                    SettingRow("apps", "Aplikácie", "Ostatné aplikácie v hodinách") {
                        TextButton(onClick = onOpenApps) { Text("Otvoriť", fontSize = 16.sp) }
                    }
                }
                item {
                    SettingRow("android", "Systém Android", "Všetky nastavenia zariadenia") {
                        TextButton(onClick = { context.openSystem(Settings.ACTION_SETTINGS) }) {
                            Text("Otvoriť", fontSize = 16.sp)
                        }
                    }
                }
            }
        }
        if (searching) {
            PlaceSearch(
                onPick = { onChange(settings.copy(place = it)); searching = false },
                onCancel = { searching = false },
            )
        }
    }
}

/** A group title in the settings list ("Budík", "Noc", …). */
@Composable
private fun SectionHeader(title: String) {
    Text(
        title, fontSize = 15.sp, color = ACCENT,
        modifier = Modifier.padding(start = 6.dp, top = 12.dp, bottom = 0.dp),
    )
}

/** Fotky: how many photos there are and how often they change; opens the photo manager. */
@Composable
private fun PhotosRow(onOpen: () -> Unit) {
    val context = LocalContext.current
    val version by local.smartclock.photos.Photos.version.collectAsState()
    val interval by local.smartclock.photos.Photos.interval.collectAsState()
    val count by androidx.compose.runtime.produceState(-1, version) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            local.smartclock.photos.Photos.list(context).size
        }
    }
    val every = if (interval == 60) "každú hodinu" else if (interval == 1) "každú minútu" else "každých $interval min"
    val subtitle = when {
        count < 0 -> null
        count == 0 -> "Zatiaľ žiadne; pošlite ich z telefónu cez Bluetooth"
        else -> "${photoCount(count)} · ciferník Fotky ich mení $every"
    }
    SettingRow("photo_library", "Fotky", subtitle) {
        TextButton(onClick = onOpen) { Text("Spravovať", fontSize = 16.sp) }
    }
}

/** "1 fotka", "3 fotky", "7 fotiek". */
internal fun photoCount(n: Int) = when {
    n == 1 -> "1 fotka"
    n in 2..4 -> "$n fotky"
    else -> "$n fotiek"
}

@Composable
private fun AlarmVolumeRow(context: Context, onTest: () -> Unit) {
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val max = remember { audio.getStreamMaxVolume(AudioManager.STREAM_ALARM) }
    val min = remember { audio.getStreamMinVolume(AudioManager.STREAM_ALARM).coerceAtLeast(1) }
    var level by remember { mutableIntStateOf(audio.getStreamVolume(AudioManager.STREAM_ALARM)) }
    fun set(step: Int) {
        level = step.coerceIn(min, max)
        audio.setStreamVolume(AudioManager.STREAM_ALARM, level, 0)
    }
    SettingRow("volume_up", "Hlasitosť budíka", if (level <= 2) "Dosť potichu, dá sa prespať" else null) {
        // Big − and + instead of thin bars: easy to hit, and the level is a number.
        VolumeStep("remove") { set(level - 1) }
        Text(
            "$level / $max", fontSize = 20.sp, color = Color.White, textAlign = TextAlign.Center,
            modifier = Modifier.width(64.dp),
        )
        VolumeStep("add") { set(level + 1) }
        Spacer(Modifier.width(6.dp))
        TextButton(onClick = onTest) { Text("Vyskúšať", fontSize = 16.sp) }
    }
}

/** An hour with − and + (wraps around midnight), e.g. "21:00". */
@Composable
private fun HourStepper(hour: Int, onChange: (Int) -> Unit) {
    VolumeStep("remove") { onChange((hour + 23) % 24) }
    Text(
        "$hour:00", fontSize = 20.sp, color = Color.White, textAlign = TextAlign.Center,
        modifier = Modifier.width(64.dp),
    )
    VolumeStep("add") { onChange((hour + 1) % 24) }
}

@Composable
private fun VolumeStep(icon: String, onClick: () -> Unit) {
    Box(
        Modifier.size(52.dp).background(Color(0xFF2C2C2E), RoundedCornerShape(50)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { local.smartclock.ui.Symbol(icon, size = 28.dp, color = Color.White) }
}

@Composable
private fun SettingRow(icon: String, title: String, subtitle: String? = null, control: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp)
            .background(CARD, RoundedCornerShape(16.dp))
            .padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        local.smartclock.ui.Symbol(icon, size = 24.dp, color = local.smartclock.ui.Palette.muted)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp, color = Color.White)
            if (subtitle != null) Text(subtitle, fontSize = 14.sp, color = Color(0xFFB4B4BA))
        }
        control()
    }
}

@Composable
private fun Choices(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 8.dp)) {
        options.forEachIndexed { i, name ->
            Text(
                name,
                fontSize = 16.sp,
                color = if (i == selected) Color.Black else Color.White,
                modifier = Modifier
                    .background(if (i == selected) ACCENT else Color(0xFF2C2C2E), RoundedCornerShape(50))
                    .clickable { onSelect(i) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

private fun Context.openSystem(action: String) =
    startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

/** Nastavenia → Aktualizácie: check GitHub on request, then download and install. */
@Composable
private fun UpdateRow() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by local.smartclock.update.Updater.state.collectAsState()
    val subtitle = when (val s = state) {
        Updater.State.Idle -> "Verzia ${Updater.currentVersion}"
        Updater.State.Checking -> "Hľadám novú verziu…"
        Updater.State.UpToDate -> "Máte najnovšiu verziu (${Updater.currentVersion})"
        is Updater.State.Available -> "Nová verzia ${s.version}" + if (s.notes.isNotEmpty()) ": ${s.notes}" else ""
        is Updater.State.Downloading -> "Sťahujem… ${s.percent} %"
        Updater.State.Installing -> "Inštalujem, hodiny sa o chvíľu reštartujú…"
        is Updater.State.Failed -> s.message
    }
    SettingRow("system_update", "Aktualizácie", subtitle) {
        when (val s = state) {
            is Updater.State.Available -> TextButton(onClick = { scope.launch { Updater.install(context, s) } }) {
                Text("Aktualizovať", fontSize = 16.sp)
            }
            Updater.State.Checking, is Updater.State.Downloading, Updater.State.Installing ->
                CircularProgressIndicator(Modifier.padding(end = 14.dp).size(24.dp), strokeWidth = 3.dp)
            else -> TextButton(onClick = { scope.launch { Updater.check() } }) {
                Text(if (state is Updater.State.Failed) "Skúsiť znova" else "Skontrolovať", fontSize = 16.sp)
            }
        }
    }
}
