package local.smartclock

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.max

data class AmbientState(
    val lux: Float = Float.NaN,
    val night: Boolean = false,
)

/**
 * Light sensor -> smoothed lux -> hysteresis -> night-mode flag. Backlight brightness itself is
 * left to the system's adaptive brightness so it behaves the same in every app.
 *
 * The sensor is on-change only (no events while the light is stable), so smoothing runs on a
 * fixed tick using the last raw reading instead of per event.
 */
class AmbientLightController(private val sensorManager: SensorManager) {
    private val _state = MutableStateFlow(AmbientState())
    val state: StateFlow<AmbientState> = _state

    /** Runs until cancelled; the sensor is registered only while this is active. */
    suspend fun run() {
        val sensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT) ?: return
        var raw = Float.NaN
        // Delivered on the main looper, same thread as this coroutine.
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                raw = event.values[0]
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        try {
            var smoothed = Float.NaN
            var applied = Float.NaN
            while (true) {
                delay(TICK_MS)
                if (raw.isNaN()) continue
                smoothed = if (smoothed.isNaN()) {
                    raw
                } else {
                    // React quickly to lights on, slowly to darkening (passing shadows, people).
                    val tauMs = if (raw > smoothed) BRIGHTEN_TAU_MS else DARKEN_TAU_MS
                    smoothed + (raw - smoothed) * (TICK_MS.toFloat() / tauMs).coerceAtMost(1f)
                }
                if (applied.isNaN() || abs(smoothed - applied) > max(1f, applied * HYSTERESIS)) {
                    applied = smoothed
                    val wasNight = _state.value.night
                    _state.value = AmbientState(
                        lux = applied,
                        night = if (wasNight) applied < NIGHT_EXIT_LUX else applied <= NIGHT_ENTER_LUX,
                    )
                }
            }
        } finally {
            sensorManager.unregisterListener(listener)
        }
    }

    companion object {
        private const val TICK_MS = 500L
        private const val BRIGHTEN_TAU_MS = 1_000f
        private const val DARKEN_TAU_MS = 5_000f
        private const val HYSTERESIS = 0.2f
        private const val NIGHT_ENTER_LUX = 2f
        private const val NIGHT_EXIT_LUX = 6f
    }
}
