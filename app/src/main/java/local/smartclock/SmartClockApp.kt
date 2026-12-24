package local.smartclock

import android.content.Intent
import android.provider.Settings
import android.text.format.DateFormat
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.blur
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.smartclock.alarms.Alarm
import local.smartclock.alarms.AlarmSetting
import local.smartclock.alarms.AlarmKind
import local.smartclock.alarms.SunriseScreen
import local.smartclock.alarms.rememberSunriseProgress
import local.smartclock.alarms.AlarmChips
import local.smartclock.alarms.AlarmsScreen
import local.smartclock.alarms.RingingScreen
import local.smartclock.faces.ClockFaces
import local.smartclock.faces.FaceState
import local.smartclock.faces.Tick


@Composable
fun SmartClockApp(
    screen: Screen,
    light: AmbientState,
    faceId: String?,
    onFaceChange: (String) -> Unit,
    animated: Boolean,
    onAnimatedChange: (Boolean) -> Unit,
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    onTestAlarm: () -> Unit,
    weather: local.smartclock.weather.Weather?,
    pendingAlarms: List<Alarm>,
    alarmSettings: List<AlarmSetting>,
    ringing: List<Alarm>,
    music: local.smartclock.music.NowPlaying,
    radio: local.smartclock.radio.RadioState,
    lamp: local.smartclock.lamp.LampState,
    sleepAt: Long?,
    onNavigate: (Screen) -> Unit,
) {
    local.smartclock.ui.ClockTheme { androidx.compose.runtime.CompositionLocalProvider(local.smartclock.faces.LocalWeather provides weather) {
        val face = ClockFaces.byId(faceId)
        // Picker previews include second-ticking faces, so tick every second while it's open.
        val now = rememberNow(everySecond = face.tick == Tick.Second || screen == Screen.Faces)
        val is24Hour = settings.use24Hour
        val state = FaceState(now, is24Hour, light.night, animated)
        val sunrise = rememberSunriseProgress(pendingAlarms)
        val sunriseAlarm = local.smartclock.alarms.nextSunrise(pendingAlarms)?.first
        // The desk lamp follows the sunrise: from a glimmer of warm light to bright, in 20 steps.
        val lampStep = sunrise?.let { (it * 20).toInt() }?.takeIf {
            lamp.configured && ringing.isEmpty() &&
                sunriseAlarm?.let { a -> local.smartclock.alarms.AlarmSettings.forAlarm(a.id)?.lamp } == true
        }
        androidx.compose.runtime.LaunchedEffect(lampStep) {
            val p = (lampStep ?: return@LaunchedEffect) / 20f
            local.smartclock.lamp.Lamp.set((p * p * 100).toInt().coerceAtLeast(1), (2700 + p * 1300).toInt())
        }
        val nightAmount by animateFloatAsState(if (light.night && settings.nightTint && settings.tintAllowedAt(now.hour) && sunrise == null && screen != Screen.Morning && screen != Screen.NightLight) 1f else 0f, state.motion(tween(1500)), label = "night")

        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .nightFilter(nightAmount)
        ) {
            val screenSize = DpSize(maxWidth, maxHeight)
            Box(
                Modifier.fillMaxSize()
                    // Behind the menu the clock goes soft, so the tiles stand out.
                    .then(if (screen == Screen.Menu) Modifier.blur(14.dp) else Modifier)
                    .pointerInput(screen, light.night, settings.nightLight) {
                        if (screen == Screen.Clock) detectTapGestures(
                            // In a dark room a tap turns on the night light.
                            // In the dark a tap is the night light; otherwise any tap opens the menu (easier
                            // to find than the long-press, which always opens it).
                            onTap = { onNavigate(if (light.night && settings.nightLight) Screen.NightLight else Screen.Menu) },
                            onLongPress = { onNavigate(Screen.Menu) },
                        )
                    }
            ) {
                Crossfade(targetState = face, animationSpec = state.motion(tween(600)), label = "face") { it.content(state) }
                Column(
                    Modifier.align(Alignment.TopCenter).padding(top = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AlarmChips(pendingAlarms, is24Hour)
                    if (radio.on && screen == Screen.Clock) {
                        local.smartclock.radio.RadioPill(radio, onClick = { onNavigate(Screen.Music) })
                    } else if (music.hasTrack && screen == Screen.Clock) {
                        local.smartclock.music.NowPlayingPill(music, onClick = { onNavigate(Screen.Music) })
                    }
                }
                if (settings.showWeather && weather != null && !face.showsWeather) {
                    local.smartclock.weather.WeatherBar(weather, now, Modifier.align(face.weatherAlignment).padding(horizontal = 12.dp, vertical = 10.dp))
                }
            }
            if (sunrise != null && ringing.isEmpty()) {
                SunriseScreen(
                    progress = sunrise,
                    nextAlarmAt = sunriseAlarm?.at,
                    is24Hour = is24Hour,
                )
            }
            when (screen) {
                Screen.Clock -> Unit
                Screen.Menu -> local.smartclock.ui.HomeMenu(
                    now = now,
                    pending = pendingAlarms,
                    weather = weather,
                    faceName = face.name,
                    music = music,
                    radio = radio,
                    lamp = lamp,
                    is24Hour = is24Hour,
                    animated = animated,
                    onNavigate = onNavigate,
                )
                Screen.Faces -> FacePicker(
                    state = state,
                    selectedId = face.id,
                    screenSize = screenSize,
                    onSelect = { onFaceChange(it.id) },
                    onAnimatedChange = onAnimatedChange,
                    onClose = { onNavigate(Screen.Clock) },
                )
                Screen.Alarms -> AlarmsScreen(
                    pending = pendingAlarms,
                    settings = alarmSettings,
                    is24Hour = is24Hour,
                    onClose = { onNavigate(Screen.Clock) },
                )
                Screen.Settings -> SettingsScreen(
                    settings = settings,
                    onChange = onSettingsChange,
                    onTestAlarm = onTestAlarm,
                    onOpenApps = { onNavigate(Screen.Apps) },
                    onOpenPhotos = { onNavigate(Screen.Photos) },
                    onClose = { onNavigate(Screen.Clock) },
                )
                Screen.Photos -> local.smartclock.photos.PhotoManager(
                    onShowOnClock = { onFaceChange(local.smartclock.faces.PhotoFace.id); onNavigate(Screen.Clock) },
                    onClose = { onNavigate(Screen.Settings) },
                )
                Screen.Apps -> AppDrawer(onClose = { onNavigate(Screen.Clock) })
                Screen.Morning -> local.smartclock.ui.MorningScreen(
                    now = now,
                    weather = weather,
                    pending = pendingAlarms,
                    is24Hour = is24Hour,
                    animated = animated,
                    onClose = { onNavigate(Screen.Clock) },
                )
                Screen.Music -> local.smartclock.music.MusicScreen(music, radio, sleepAt, onClose = { onNavigate(Screen.Clock) })
                Screen.Lamp -> local.smartclock.lamp.LampScreen(lamp, onClose = { onNavigate(Screen.Clock) })
                Screen.NightLight -> NightLight(
                    now = now,
                    is24Hour = is24Hour,
                    level = settings.nightLightLevel,
                    animated = animated,
                    onLevel = { onSettingsChange(settings.copy(nightLightLevel = it)) },
                    onClose = { onNavigate(Screen.Clock) },
                )
            }
            val incoming by local.smartclock.photos.IncomingFiles.pending.collectAsState()
            incoming?.let { local.smartclock.photos.IncomingFilePrompt(it) }
            RingingScreen(
                ringing, is24Hour, animated,
                onStop = {
                    local.smartclock.alarms.Alarms.dismiss(it.id)
                    if (it.kind == AlarmKind.Alarm && settings.morningScreen) onNavigate(Screen.Morning)
                },
                onSnooze = { local.smartclock.alarms.Alarms.snooze(it.id) },
                snoozeMinutes = settings.snoozeMinutes,
            )
        }
    } }
}
