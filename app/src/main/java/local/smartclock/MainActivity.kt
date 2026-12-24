package local.smartclock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.SensorManager
import android.media.AudioManager
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import local.smartclock.alarms.AlarmKind
import local.smartclock.alarms.AlarmSettings
import local.smartclock.alarms.AlarmSounds
import local.smartclock.alarms.Alarms
import local.smartclock.alarms.Ringer
import local.smartclock.weather.WeatherRepository
import kotlinx.coroutines.flow.MutableStateFlow

enum class Screen { Clock, Menu, Faces, Alarms, Settings, Apps, Music, Morning, NightLight, Lamp, Photos }

class MainActivity : ComponentActivity() {
    private var screen by mutableStateOf(Screen.Clock)
    private lateinit var ambient: AmbientLightController
    private val prefs by lazy { getSharedPreferences("smartclock", MODE_PRIVATE) }
    private var faceId by mutableStateOf<String?>(null)
    private var animated by mutableStateOf(true)
    private var settings by mutableStateOf(AppSettings())
    private val audioManager by lazy { getSystemService(AudioManager::class.java) }
    private val ringer by lazy { Ringer(applicationContext) }
    private lateinit var weather: WeatherRepository
    private val place = MutableStateFlow(local.smartclock.weather.Place.DEFAULT)
    private var autoSilence: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setShowWhenLocked(true) // never behind a lock screen when an alarm wakes the display
        WindowCompat.setDecorFitsSystemWindows(window, false)

        // As the home app there is nothing to go "back" to; back only closes overlays.
        onBackPressedDispatcher.addCallback(this) { screen = Screen.Clock }

        faceId = prefs.getString(KEY_FACE, null)
        animated = prefs.getBoolean(KEY_ANIMATED, true)
        settings = AppSettings.load(prefs)
        Alarms.snoozeMs = settings.snoozeMinutes * 60_000L
        place.value = settings.place
        weather = WeatherRepository(applicationContext, lifecycleScope)
        weather.start(place)
        ambient = AmbientLightController(getSystemService(SensorManager::class.java))
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { ambient.run() }
        }
        Alarms.init(this)
        AlarmSettings.init(this)
        local.smartclock.music.Music.start(this)
        local.smartclock.radio.Radio.init(this)
        local.smartclock.photos.Photos.init(this)
        local.smartclock.lamp.Lamp.start(this)
        watchAlarms()

        setContent {
            val light by ambient.state.collectAsStateWithLifecycle()
            val pendingAlarms by Alarms.pending.collectAsStateWithLifecycle()
            val ringing by Alarms.ringing.collectAsStateWithLifecycle()
            val alarmSettings by AlarmSettings.all.collectAsStateWithLifecycle()
            val currentWeather by weather.weather.collectAsStateWithLifecycle()
            val music by local.smartclock.music.Music.state.collectAsStateWithLifecycle()
            val sleepAt by local.smartclock.music.Music.sleepAt.collectAsStateWithLifecycle()
            val radio by local.smartclock.radio.Radio.state.collectAsStateWithLifecycle()
            val lamp by local.smartclock.lamp.Lamp.state.collectAsStateWithLifecycle()
            SmartClockApp(
                screen = screen,
                light = light,
                faceId = faceId,
                onFaceChange = { id ->
                    faceId = id
                    prefs.edit { putString(KEY_FACE, id) }
                },
                animated = animated,
                onAnimatedChange = { on ->
                    animated = on
                    prefs.edit { putBoolean(KEY_ANIMATED, on) }
                },
                settings = settings,
                onSettingsChange = { new ->
                    settings = new
                    new.save(prefs)
                    Alarms.snoozeMs = new.snoozeMinutes * 60_000L
                    place.value = new.place
                    Alarms.reschedule() // the sunrise wake-up depends on its length
                },
                onTestAlarm = ::testAlarm,
                weather = currentWeather,
                pendingAlarms = pendingAlarms,
                alarmSettings = alarmSettings,
                ringing = ringing,
                music = music,
                radio = radio,
                lamp = lamp,
                sleepAt = sleepAt,
                onNavigate = { screen = it },
            )
        }
    }

    /** The middle button switches the display off; doing that while an alarm rings snoozes it. */
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            Alarms.ringing.value.forEach {
                if (it.kind == AlarmKind.Alarm) Alarms.snooze(it.id) else Alarms.dismiss(it.id)
            }
        }
    }

    override fun onDestroy() {
        unregisterReceiver(screenOff)
        super.onDestroy()
    }

    private fun watchAlarms() {
        registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
        // While the clock is on screen, check every second (AlarmManager covers the rest).
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    Alarms.checkDue()
                    delay(1_000L - System.currentTimeMillis() % 1_000L)
                }
            }
        }
        lifecycleScope.launch {
            var announced = emptySet<String>()
            Alarms.ringing.collect { ringing ->
                if (ringing.isNotEmpty()) screen = Screen.Clock
                if (ringing.any { it.kind != AlarmKind.Reminder }) {
                    if (!ringer.isRinging && radioWatch == null) {
                        // Each alarm has its own sound, fade-in and lamp (set in its editor).
                        val alarm = ringing.firstOrNull { it.kind == AlarmKind.Alarm }
                        val setting = alarm?.let { AlarmSettings.forAlarm(it.id) }
                        val sound = setting?.sound ?: AlarmSounds.SYSTEM
                        val fadeIn = alarm != null && (setting?.fadeIn ?: true)
                        // The desk lamp comes on fully with a real alarm (after its sunrise, if any).
                        if (alarm != null && (setting?.lamp ?: true)) {
                            local.smartclock.lamp.Lamp.set(100, 4000)
                        }
                        val station = if (alarm != null) AlarmSounds.station(sound) else null
                        if (station != null && ringing.none { it.kind == AlarmKind.Timer }) {
                            wakeWithRadio(station, fadeIn)
                        } else {
                            ringer.ring(fadeIn = fadeIn, sound = if (alarm != null) sound else AlarmSounds.SYSTEM)
                        }
                        autoSilence?.cancel()
                        autoSilence = launch { delay(AUTO_SILENCE_MS); Alarms.dismissAll() }
                    }
                } else {
                    ringer.stop()
                    radioWatch?.let {
                        it.cancel()
                        radioWatch = null
                        local.smartclock.radio.Radio.stop()
                    }
                    autoSilence?.cancel()
                }
                if (ringing.any { it.kind == AlarmKind.Reminder && it.id !in announced }) ringer.chime()
                announced = ringing.map { it.id }.toSet()
            }
        }
    }

    /** Watches the radio while it is the alarm; null when the radio isn't waking anyone. */
    private var radioWatch: Job? = null

    /**
     * Wakes with the radio. The alarm sound takes over if no sound comes within 20 s (no
     * Wi-Fi, stream down) or the stream drops for 15 s, so the radio can never mean no alarm.
     */
    private fun wakeWithRadio(station: local.smartclock.radio.Station, fadeIn: Boolean) {
        val radio = local.smartclock.radio.Radio
        // Whatever goes wrong with the radio, the alarm still rings.
        if (runCatching { radio.playAsAlarm(fadeIn = fadeIn, station = station) }.onFailure {
                android.util.Log.e("Alarm", "Radio failed, ringing instead", it)
            }.isFailure) {
            runCatching { radio.stop() }
            ringer.ring(fadeIn = false)
            return
        }
        radioWatch = lifecycleScope.launch {
            if (withTimeoutOrNull(RADIO_START_MS) { radio.state.first { it.playing } } != null) {
                while (true) {
                    radio.state.first { !it.playing }
                    if (withTimeoutOrNull(RADIO_GAP_MS) { radio.state.first { it.playing } } == null) break
                }
            }
            android.util.Log.i("Alarm", "Radio silent, ringing instead")
            radio.stop()
            ringer.ring(fadeIn = false)
        }
    }

    // Set when another app covered us; lifecycle state alone is unreliable here because the
    // system may already have restarted us by the time the Home intent arrives.
    private var coveredSinceLastHome = false

    /** Plays the alarm sound for 3 s at the alarm volume (settings screen). */
    private fun testAlarm() {
        if (ringer.isRinging) return
        ringer.ring()
        lifecycleScope.launch {
            delay(3_000)
            if (Alarms.ringing.value.isEmpty()) ringer.stop()
        }
    }

    override fun onStop() {
        super.onStop()
        coveredSinceLastHome = true
    }

    // Home pressed. Coming back from another app: show the clock. Already on the clock:
    // Home toggles the app list, since the stock recents (Quickstep) only works while
    // Launcher3 is the default home.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_RINGING, false)) { // brought to front by a ringing alarm
            screen = Screen.Clock
            coveredSinceLastHome = false
            return
        }
        screen = if (!coveredSinceLastHome && screen == Screen.Clock) Screen.Apps else Screen.Clock
        coveredSinceLastHome = false
    }

    /**
     * Volume keys snooze a ringing alarm (stop a timer); otherwise they change the volume.
     * Snooze rather than stop, so a sleepy press can't make anyone oversleep.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) {
            return super.dispatchKeyEvent(event)
        }
        if (event.action != KeyEvent.ACTION_DOWN) return true
        if (Alarms.ringing.value.isNotEmpty()) {
            if (event.repeatCount == 0) Alarms.ringing.value.forEach {
                if (it.kind == AlarmKind.Alarm) Alarms.snooze(it.id) else Alarms.dismiss(it.id)
            }
            return true
        }
        adjustVolume(code)
        return true
    }

    private fun adjustVolume(keyCode: Int) = audioManager.adjustSuggestedStreamVolume(
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
        AudioManager.USE_DEFAULT_STREAM_TYPE,
        AudioManager.FLAG_SHOW_UI,
    )

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    companion object {
        /** Set on the intent when [local.smartclock.alarms.AlarmReceiver] brings the clock to the front. */
        const val EXTRA_RINGING = "ringing"
        private const val AUTO_SILENCE_MS = 10 * 60_000L
        private const val RADIO_START_MS = 20_000L
        private const val RADIO_GAP_MS = 15_000L
        private const val KEY_FACE = "face"
        private const val KEY_ANIMATED = "animated"
    }
}
