package local.smartclock.music

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaControllerCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors

/** What the phone is playing through the clock, as the clock's UI sees it. */
data class NowPlaying(
    /** A phone is connected as a music source. */
    val connected: Boolean = false,
    val title: String? = null,
    val artist: String? = null,
    val durationMs: Long = 0,
    val art: Bitmap? = null,
    val playing: Boolean = false,
    /** Position at [positionAt] (elapsedRealtime); while playing it advances by itself. */
    val positionMs: Long = 0,
    val positionAt: Long = 0,
) {
    val hasTrack get() = connected && !title.isNullOrBlank()
    fun positionNow(now: Long = SystemClock.elapsedRealtime()): Long {
        val p = if (playing) positionMs + (now - positionAt) else positionMs
        return if (durationMs > 0) p.coerceIn(0, durationMs) else p.coerceAtLeast(0)
    }
}

/**
 * The clock is a Bluetooth speaker (A2DP sink + AVRCP controller, switched on by the Magisk
 * module). Android's Bluetooth app plays the sound and publishes the phone's player as a media
 * session in [BT_BROWSER]; this follows that session, sends play/pause/skip back to the phone,
 * and owns the sleep timer.
 */
object Music {
    /** The clock's Bluetooth name, as phones list it. */
    const val DEVICE_NAME = "Hodiny"

    private const val TAG = "Music"
    private val BT_BROWSER = ComponentName("com.android.bluetooth", "com.android.bluetooth.avrcpcontroller.BluetoothMediaBrowserService")

    private val _state = MutableStateFlow(NowPlaying())
    val state: StateFlow<NowPlaying> = _state.asStateFlow()

    /** elapsedRealtime at which the sleep timer pauses the music, or null. */
    private val _sleepAt = MutableStateFlow<Long?>(null)
    val sleepAt: StateFlow<Long?> = _sleepAt.asStateFlow()

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private lateinit var app: Context
    private var browser: MediaBrowserCompat? = null
    private var controller: MediaControllerCompat? = null
    private var artKey: String? = null
    private var art: Bitmap? = null

    fun start(context: Context) {
        app = context.applicationContext
        nameAdapter()
        connect()
    }

    fun playPause() = controller?.transportControls?.let { if (_state.value.playing) it.pause() else it.play() }
    fun next() = controller?.transportControls?.skipToNext()
    fun previous() = controller?.transportControls?.skipToPrevious()
    fun seekTo(ms: Long) = controller?.transportControls?.seekTo(ms)

    /** Makes the clock visible to phones for 2 minutes (Android asks to confirm). */
    fun pairingIntent(): Intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
        .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)

    /** Pauses the phone's music and switches the radio off after [minutes], or cancels the timer when null. */
    fun setSleepTimer(minutes: Int?) {
        main.removeCallbacks(sleep)
        _sleepAt.value = minutes?.let { SystemClock.elapsedRealtime() + it * 60_000L }
        minutes?.let { main.postDelayed(sleep, it * 60_000L) }
    }

    private val sleep = Runnable {
        _sleepAt.value = null
        controller?.transportControls?.pause()
        local.smartclock.radio.Radio.stop()
    }

    /** Phones should list the clock as "Hodiny", not the ROM's "Phh-Treble vanilla". */
    private fun nameAdapter() {
        if (app.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return
        val adapter = app.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        runCatching { if (adapter.isEnabled && adapter.name != DEVICE_NAME) adapter.setName(DEVICE_NAME) }
            .onFailure { Log.w(TAG, "Could not rename Bluetooth", it) }
    }

    private fun connect() {
        if (browser != null) return
        browser = MediaBrowserCompat(app, BT_BROWSER, connection, null).also { it.connect() }
    }

    private val retry = Runnable { connect() }

    /** Bluetooth restarted (or speaker mode is off): try again in a while. */
    private fun reconnectLater() {
        controller?.unregisterCallback(callback)
        controller = null
        browser?.disconnect()
        browser = null
        _state.value = NowPlaying()
        main.removeCallbacks(retry)
        main.postDelayed(retry, 10_000)
    }

    private val connection = object : MediaBrowserCompat.ConnectionCallback() {
        override fun onConnected() {
            val token = browser?.sessionToken ?: return
            controller = MediaControllerCompat(app, token).also {
                it.registerCallback(callback, main)
                update(it.metadata, it.playbackState)
            }
            nameAdapter()
        }

        override fun onConnectionSuspended() = reconnectLater()
        override fun onConnectionFailed() = reconnectLater()
    }

    private val callback = object : MediaControllerCompat.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadataCompat?) = update(metadata = metadata)
        override fun onPlaybackStateChanged(state: PlaybackStateCompat?) = update(playback = state)
        override fun onSessionDestroyed() = reconnectLater()
    }

    private fun update(
        metadata: MediaMetadataCompat? = controller?.metadata,
        playback: PlaybackStateCompat? = controller?.playbackState,
    ) {
        val old = _state.value
        // With no phone connected the Bluetooth app reports an error state ("not connected").
        val connected = playback != null && playback.state != PlaybackStateCompat.STATE_ERROR &&
            playback.state != PlaybackStateCompat.STATE_NONE
        val playing = playback?.state == PlaybackStateCompat.STATE_PLAYING
        loadArt(metadata)
        _state.value = NowPlaying(
            connected = connected,
            title = metadata?.getString(MediaMetadataCompat.METADATA_KEY_TITLE),
            artist = metadata?.getString(MediaMetadataCompat.METADATA_KEY_ARTIST),
            durationMs = metadata?.getLong(MediaMetadataCompat.METADATA_KEY_DURATION)?.takeIf { it > 0 } ?: 0,
            art = art,
            playing = playing,
            positionMs = playback?.position?.takeIf { it >= 0 } ?: 0,
            positionAt = playback?.lastPositionUpdateTime?.takeIf { it > 0 } ?: SystemClock.elapsedRealtime(),
        )
        if (old.playing && !playing && playback?.state == PlaybackStateCompat.STATE_PAUSED && _sleepAt.value != null) {
            setSleepTimer(null) // paused by hand: the timer has nothing left to do
        }
    }

    /** Cover art comes over Bluetooth (AVRCP BIP) as a bitmap or a content:// URI, if the phone sends it. */
    private fun loadArt(metadata: MediaMetadataCompat?) {
        val bitmap = metadata?.getBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON)
        val uri = metadata?.getString(MediaMetadataCompat.METADATA_KEY_ALBUM_ART_URI)
            ?: metadata?.getString(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON_URI)
        val key = uri ?: bitmap?.let { "bitmap:${it.generationId}" }
        if (key == artKey) return
        artKey = key
        art = bitmap
        if (bitmap != null || uri == null) return
        io.execute {
            val loaded = runCatching {
                app.contentResolver.openInputStream(Uri.parse(uri))?.use { BitmapFactory.decodeStream(it) }
            }.onFailure { Log.w(TAG, "Cover art failed: ${it.message}") }.getOrNull() ?: return@execute
            main.post {
                if (artKey != uri) return@post
                art = loaded
                _state.value = _state.value.copy(art = loaded)
            }
        }
    }
}
