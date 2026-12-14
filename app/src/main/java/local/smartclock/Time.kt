package local.smartclock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.time.ZonedDateTime

/**
 * Current time. Always updated by the system's minute tick and on manual/NTP time or timezone
 * changes; with [everySecond] also on every second boundary.
 */
@Composable
fun rememberNow(everySecond: Boolean): ZonedDateTime {
    val context = LocalContext.current
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                now = ZonedDateTime.now()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        now = ZonedDateTime.now()
        onDispose { context.unregisterReceiver(receiver) }
    }
    LaunchedEffect(everySecond) {
        while (everySecond) {
            now = ZonedDateTime.now()
            // Sleep to just past the next second boundary so the display never lags a second.
            delay(1_000L - now.nano / 1_000_000 + 5)
        }
    }
    return now
}
