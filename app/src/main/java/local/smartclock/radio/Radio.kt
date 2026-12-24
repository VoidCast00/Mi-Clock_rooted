package local.smartclock.radio

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** An internet radio station. [label] is the short name for the station grid. */
data class Station(val id: String, val name: String, val label: String, val url: String, val color: Long)

/**
 * Slovak stations, streamed straight from the broadcasters (all HTTPS, MP3 128 kbit/s).
 * Addresses checked 2026-12-14; if one stops working, radio-browser.info lists current ones.
 */
val STATIONS = listOf(
    Station("slovensko", "Rádio Slovensko", "Slovensko", "https://icecast.stv.livebox.sk/slovensko_128.mp3", 0xFF4F8EF7),
    Station("regina", "Rádio Regina Západ", "Regina Západ", "https://icecast.stv.livebox.sk/regina-ba_128.mp3", 0xFF30B0C7),
    Station("devin", "Rádio Devín", "Devín", "https://icecast.stv.livebox.sk/devin_128.mp3", 0xFFBF5AF2),
    Station("fm", "Rádio FM", "Rádio FM", "https://icecast.stv.livebox.sk/fm_128.mp3", 0xFFFF6482),
    Station("expres", "Rádio Expres", "Expres", "https://stream.bauermedia.sk/128.mp3", 0xFFFF453A),
    Station("europa2", "Europa 2", "Europa 2", "https://stream.bauermedia.sk/europa2.mp3", 0xFFFFD60A),
    Station("fun", "Fun rádio", "Fun rádio", "https://stream.funradio.sk/fun128.mp3", 0xFFFF9F0A),
    Station("melody", "Rádio Melody", "Melody", "https://stream.bauermedia.sk/melody-hi.mp3", 0xFF64D2FF),
    Station("vlna", "Rádio Vlna", "Vlna", "https://stream.radiovlna.sk/vlna-hi.mp3", 0xFF32D74B),
    Station("rock", "Rock Radio", "Rock Radio", "https://stream.bauermedia.sk/rock-hi.mp3", 0xFFAC8E68),
)

data class RadioState(
    /** The station switched on, or null when the radio is off. */
    val station: Station? = null,
    /** Sound is coming out. */
    val playing: Boolean = false,
    /** The stream can't be reached; it's retried every few seconds. */
    val failed: Boolean = false,
    /** What the station says is playing (ICY metadata), if it says. */
    val title: String? = null,
) {
    val on get() = station != null
}

/**
 * Internet radio through Media3 ExoPlayer. ExoPlayer handles audio focus: a ringing alarm
 * pauses the radio and it resumes afterwards; a phone starting music over Bluetooth takes the
 * focus for good, and then the radio switches off. A dropped stream (Wi-Fi hiccup) is retried
 * until it plays again or the radio is switched off.
 */
object Radio {
    private const val TAG = "Radio"
    private val _state = MutableStateFlow(RadioState())
    val state: StateFlow<RadioState> = _state.asStateFlow()

    private val main = Handler(Looper.getMainLooper())
    private lateinit var app: Context
    private var player: ExoPlayer? = null
    private var failures = 0

    /** The station the play button starts: the last one listened to. */
    var last: Station = STATIONS.first()
        private set

    fun init(context: Context) {
        app = context.applicationContext
        val id = prefs().getString("last_station", null)
        last = STATIONS.firstOrNull { it.id == id } ?: STATIONS.first()
    }

    fun play(station: Station) {
        main.removeCallbacks(retry)
        last = station
        prefs().edit { putString("last_station", station.id) }
        failures = 0
        _state.value = RadioState(station)
        start(station)
    }

    fun stop() {
        main.removeCallbacks(retry)
        main.removeCallbacks(fade)
        player?.release()
        player = null
        asAlarm = false
        fadeWanted = false
        fadeStart = 0L
        _state.value = RadioState()
    }

    /** Playing as an alarm: on the alarm stream, so it follows the alarm volume, not the media volume. */
    private var asAlarm = false

    /**
     * Wakes with [station] (by default the last one), played as an alarm. With [fadeIn] it starts at a whisper once
     * sound actually comes (not while the stream is still connecting) and rises over a minute,
     * on the same curve as the alarm sound.
     */
    fun playAsAlarm(fadeIn: Boolean, station: Station = last) {
        stop()
        asAlarm = true
        fadeWanted = fadeIn
        play(station)
        if (fadeIn) player?.volume = FADE_FROM
    }

    private var fadeWanted = false
    private var fadeStart = 0L
    private var fadeSteps = 0
    private val fade = object : Runnable {
        override fun run() {
            val p = player ?: return
            val t = ((SystemClock.elapsedRealtime() - fadeStart).toFloat() / FADE_MS).coerceIn(0f, 1f)
            // Ears hear loudness roughly logarithmically: square the ramp so it doesn't jump early.
            p.volume = FADE_FROM + (1f - FADE_FROM) * t * t
            if (++fadeSteps % 20 == 0) Log.i(TAG, "Alarm fade-in: ${(p.volume * 100).toInt()} %")
            if (t < 1f) main.postDelayed(this, 500) else Log.i(TAG, "Alarm fade-in done")
        }
    }

    private fun startFade() {
        if (!fadeWanted || fadeStart != 0L) return
        fadeStart = SystemClock.elapsedRealtime()
        fadeSteps = 0
        Log.i(TAG, "Alarm fade-in from ${(FADE_FROM * 100).toInt()} %")
        main.post(fade)
    }

    private const val FADE_FROM = 0.05f
    private const val FADE_MS = 60_000L

    fun toggle() = if (_state.value.on) stop() else play(last)

    private fun start(station: Station) {
        val p = player ?: ExoPlayer.Builder(app)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(if (asAlarm) C.USAGE_ALARM else C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                // ExoPlayer only handles focus for media (it throws for alarms); an alarm needs none.
                /* handleAudioFocus = */ !asAlarm,
            )
            .build()
            .also { it.addListener(listener); player = it }
        p.setMediaItem(MediaItem.fromUri(station.url))
        p.prepare()
        p.playWhenReady = true
    }

    private val retry = Runnable { _state.value.station?.let(::start) }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                failures = 0
                startFade()
            }
            _state.value = _state.value.copy(playing = isPlaying, failed = if (isPlaying) false else _state.value.failed)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            // A live stream never ends by itself: the connection dropped.
            if (playbackState == Player.STATE_ENDED) retryLater()
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.i(TAG, "Stream failed: ${error.errorCodeName}")
            _state.value = _state.value.copy(playing = false, failed = true)
            retryLater()
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            val title = mediaMetadata.title?.toString()?.trim()?.trim('-', ' ')?.takeIf { it.isNotEmpty() }
            _state.value = _state.value.copy(title = title)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // Another app (a phone over Bluetooth) took the audio for good.
            if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS) stop()
        }
    }

    private fun retryLater() {
        if (!_state.value.on) return
        failures++
        main.removeCallbacks(retry)
        main.postDelayed(retry, minOf(3_000L * failures, 30_000L))
    }

    private fun prefs() = app.getSharedPreferences("radio", Context.MODE_PRIVATE)
}
