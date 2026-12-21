package local.smartclock.alarms

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import local.smartclock.MainActivity
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

enum class AlarmKind(val id: String, val title: String) {
    Timer("timer", "Časovač"),
    Alarm("alarm", "Budík"),
    Reminder("reminder", "Pripomienka");

    companion object {
        fun of(id: String) = entries.firstOrNull { it.id == id } ?: Alarm
    }
}

/** A timer, alarm or reminder that is set. Alarms come from [AlarmSettings], timers from the timers tab. */
data class Alarm(
    val id: String,
    val kind: AlarmKind,
    /** When it rings, epoch milliseconds. */
    val at: Long,
    val label: String = "",
    /** Repeating alarms: ISO weekdays, 1 = Monday .. 7 = Sunday. Empty: rings once. */
    val days: Set<Int> = emptySet(),
    /** Timers: their original length, for display. */
    val durationMs: Long = 0,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("kind", kind.id).put("at", at).put("label", label)
        .put("days", JSONArray(days.sorted())).put("duration", durationMs)

    /** For repeating alarms: the next time it rings after [after]. */
    fun nextRepeat(after: Long): Long? {
        if (days.isEmpty()) return null
        val zone = ZoneId.systemDefault()
        val timeOfDay = Instant.ofEpochMilli(at).atZone(zone).toLocalTime()
        var day = Instant.ofEpochMilli(after).atZone(zone).toLocalDate()
        repeat(8) {
            val candidate = day.atTime(timeOfDay).atZone(zone)
            val ms = candidate.toInstant().toEpochMilli()
            if (candidate.dayOfWeek.value in days && ms > after) return ms
            day = day.plusDays(1)
        }
        return null
    }

    companion object {
        fun fromJson(o: JSONObject) = Alarm(
            id = o.getString("id"),
            kind = AlarmKind.of(o.getString("kind")),
            at = o.getLong("at"),
            label = o.optString("label"),
            days = o.optJSONArray("days")?.let { a -> List(a.length()) { a.getInt(it) }.toSet() } ?: emptySet(),
            durationMs = o.optLong("duration"),
        )
    }
}

/**
 * All timers, alarms and reminders. Pending ones are saved, and the earliest is registered with
 * Android's AlarmManager so it fires on time even when another app is open; [AlarmReceiver]
 * then brings the clock to the front. Due items move to [ringing] until stopped.
 */
object Alarms {
    private const val PREFS = "alarms"
    private const val KEY_PENDING = "pending"
    /** Snooze length, from the settings. */
    @Volatile var snoozeMs = 9 * 60_000L

    private lateinit var app: Context
    private val _pending = MutableStateFlow<List<Alarm>>(emptyList())
    val pending: StateFlow<List<Alarm>> = _pending
    private val _ringing = MutableStateFlow<List<Alarm>>(emptyList())
    val ringing: StateFlow<List<Alarm>> = _ringing

    @Synchronized
    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        val saved = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PENDING, null)
        _pending.value = runCatching {
            val a = JSONArray(saved ?: "[]")
            List(a.length()) { Alarm.fromJson(a.getJSONObject(it)) }
        }.getOrDefault(emptyList())
        checkDue()
        schedule()
    }

    @Synchronized
    fun add(alarm: Alarm) {
        setPending(_pending.value.filter { it.id != alarm.id } + alarm)
    }

    /** Cancels a pending item, or stops it if it's ringing. */
    @Synchronized
    fun cancel(id: String) {
        setPending(_pending.value.filter { it.id != id })
        dismiss(id)
    }

    @Synchronized
    fun dismiss(id: String) {
        _ringing.value = _ringing.value.filter { it.id != id }
    }

    @Synchronized
    fun dismissAll() {
        _ringing.value = emptyList()
    }

    @Synchronized
    fun snooze(id: String) {
        val alarm = _ringing.value.firstOrNull { it.id == id } ?: return
        dismiss(id)
        val newId = if (id.endsWith("-snooze")) id else snoozeId(id)
        add(alarm.copy(id = newId, at = System.currentTimeMillis() + snoozeMs, days = emptySet()))
    }

    /** Adds time to a running timer. */
    @Synchronized
    fun extend(id: String, ms: Long) {
        val timer = _pending.value.firstOrNull { it.id == id } ?: return
        add(timer.copy(at = timer.at + ms, durationMs = timer.durationMs + ms))
    }

    /** Starts a timer that rings after [ms]. */
    fun startTimer(ms: Long) = add(
        Alarm("timer-${System.currentTimeMillis()}", AlarmKind.Timer, System.currentTimeMillis() + ms, durationMs = ms)
    )

    /** Moves everything that is due to [ringing]. Returns true if something started ringing. */
    @Synchronized
    fun checkDue(now: Long = System.currentTimeMillis()): Boolean {
        val due = _pending.value.filter { it.at <= now }
        if (due.isEmpty()) return false
        val rest = _pending.value.filter { it.at > now } +
            due.mapNotNull { a -> a.nextRepeat(now)?.let { a.copy(at = it) } }
        setPending(rest)
        _ringing.value = _ringing.value.filter { r -> due.none { it.id == r.id } } + due
        return true
    }

    private fun setPending(list: List<Alarm>) {
        _pending.value = list.sortedBy { it.at }
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putString(KEY_PENDING, JSONArray(_pending.value.map { it.toJson() }).toString())
        }
        schedule()
    }

    /** Re-plans the wake-ups, e.g. after the sunrise length changed in the settings. */
    @Synchronized
    fun reschedule() {
        if (::app.isInitialized) schedule()
    }

    private fun schedule() {
        scheduleSunrise()
        val manager = app.getSystemService(AlarmManager::class.java)
        val fire = PendingIntent.getBroadcast(
            app, 0, Intent(app, AlarmReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val next = _pending.value.minOfOrNull { it.at }
        when {
            next == null -> manager.cancel(fire)
            manager.canScheduleExactAlarms() -> {
                val show = PendingIntent.getActivity(
                    app, 1, Intent(app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
                )
                manager.setAlarmClock(AlarmManager.AlarmClockInfo(next, show), fire)
            }
            else -> manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, fire)
        }
    }

    /**
     * Wakes the display when the sunrise before the next alarm begins, in case it was switched
     * off with the middle button (the sunrise only runs while the clock is on screen).
     */
    private fun scheduleSunrise() {
        val manager = app.getSystemService(AlarmManager::class.java)
        val wake = PendingIntent.getBroadcast(
            app, 2, Intent(app, AlarmReceiver::class.java).setAction(ACTION_SUNRISE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val minutes = app.getSharedPreferences("smartclock", Context.MODE_PRIVATE).getInt("sunrise_min", 20)
        val start = nextSunriseAlarm(_pending.value)?.at?.minus(minutes * 60_000L)
        if (minutes <= 0 || start == null || start <= System.currentTimeMillis()) manager.cancel(wake)
        else manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, start, wake)
    }

    /** Switches the display on (no lock screen on this clock); the clock then keeps it on. */
    fun wakeScreen(context: Context) {
        val power = context.getSystemService(PowerManager::class.java)
        if (power.isInteractive) return
        @Suppress("DEPRECATION") // still the way for an app to switch the screen on
        power.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
            "smartclock:wake",
        ).acquire(5_000)
    }

    const val ACTION_SUNRISE = "local.smartclock.SUNRISE"
}

/**
 * Fired by AlarmManager (and at boot): rings what is due and brings the clock to the front,
 * switching the display on. Also wakes the display when a sunrise begins.
 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Alarms.init(context)
        if (intent.action == Alarms.ACTION_SUNRISE) {
            Alarms.wakeScreen(context)
            return
        }
        if (Alarms.checkDue()) {
            Alarms.wakeScreen(context)
            context.startActivity(
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(MainActivity.EXTRA_RINGING, true)
            )
        }
    }
}
