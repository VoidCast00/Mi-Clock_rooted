package local.smartclock.alarms

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper

/**
 * Plays the system alarm sound (looping) for timers and alarms, and a chime for reminders.
 * With fade-in the alarm starts very quietly and reaches the full alarm volume after [FADE_MS].
 *
 * Ringing takes audio focus, so music from a phone (Bluetooth) pauses and resumes afterwards; a
 * chime only ducks it.
 */
class Ringer(private val context: Context) {
    private var alarm: Ringtone? = null
    private var fallback: ToneGenerator? = null
    private val handler = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private var focus: AudioFocusRequest? = null
    private var fadeStart = 0L
    private val fadeStep = object : Runnable {
        override fun run() {
            val ringtone = alarm ?: return
            val t = ((System.currentTimeMillis() - fadeStart).toFloat() / FADE_MS).coerceIn(0f, 1f)
            // Ears hear loudness roughly logarithmically: square the ramp so it doesn't jump early.
            ringtone.volume = START_VOLUME + (1f - START_VOLUME) * t * t
            if (t < 1f) handler.postDelayed(this, 500)
        }
    }

    val isRinging get() = alarm?.isPlaying == true || fallback != null

    fun ring(fadeIn: Boolean = false) {
        if (isRinging) return
        focus = takeFocus(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT, AudioAttributes.USAGE_ALARM)
        alarm = sound(RingtoneManager.TYPE_ALARM, AudioAttributes.USAGE_ALARM)?.apply {
            isLooping = true
            volume = if (fadeIn) START_VOLUME else 1f
            play()
        }
        if (fadeIn && alarm != null) {
            fadeStart = System.currentTimeMillis()
            handler.post(fadeStep)
        }
        if (alarm == null) {
            // No alarm sound installed: a repeating beep on the alarm stream instead.
            fallback = ToneGenerator(AudioManager.STREAM_ALARM, 100).apply {
                startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, Int.MAX_VALUE)
            }
        }
    }

    fun chime() {
        if (focus == null) {
            val duck = takeFocus(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, AudioAttributes.USAGE_NOTIFICATION_EVENT)
            handler.postDelayed({ if (focus == null) audio.abandonAudioFocusRequest(duck) }, CHIME_MS)
        }
        sound(RingtoneManager.TYPE_NOTIFICATION, AudioAttributes.USAGE_NOTIFICATION_EVENT)?.play()
            ?: ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80).startTone(ToneGenerator.TONE_PROP_ACK, 400)
    }

    fun stop() {
        handler.removeCallbacks(fadeStep)
        alarm?.stop()
        alarm = null
        fallback?.release()
        fallback = null
        focus?.let { audio.abandonAudioFocusRequest(it) }
        focus = null
    }

    private fun takeFocus(gain: Int, usage: Int): AudioFocusRequest =
        AudioFocusRequest.Builder(gain)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .build()
            .also { audio.requestAudioFocus(it) }

    private fun sound(type: Int, usage: Int): Ringtone? {
        val uri = RingtoneManager.getActualDefaultRingtoneUri(context, type)
            ?: RingtoneManager.getDefaultUri(type)
            ?: return null
        return RingtoneManager.getRingtone(context, uri)?.apply {
            audioAttributes = AudioAttributes.Builder()
                .setUsage(usage)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        }
    }

    private companion object {
        const val FADE_MS = 60_000L
        const val START_VOLUME = 0.04f
        const val CHIME_MS = 3_000L
    }
}
