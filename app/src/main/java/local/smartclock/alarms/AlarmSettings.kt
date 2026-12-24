package local.smartclock.alarms

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * An alarm the user made on the alarms screen: a time of day and the days it repeats on.
 * Whether it is switched on isn't stored here: it's on while [Alarms] has it pending (under the
 * same id, or snoozed). So a one-time alarm switches itself off after ringing.
 */
data class AlarmSetting(
    val id: String,
    val hour: Int,
    val minute: Int,
    /** ISO weekdays, 1 = Monday .. 7 = Sunday. Empty: rings once. */
    val days: Set<Int> = emptySet(),
    val label: String = "",
    /** What it wakes with: see [AlarmSounds] ("radio:slovensko", "zvoncheky", "system", …). */
    val sound: String = AlarmSounds.DEFAULT,
    /** Starts quietly and reaches the full alarm volume after a minute. */
    val fadeIn: Boolean = true,
    /** Minutes of sunrise on the screen (and the lamp) before it rings; 0 = none. */
    val sunrise: Int = 20,
    /** The paired desk lamp rises with the sunrise and comes on fully when it rings. */
    val lamp: Boolean = true,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("hour", hour).put("minute", minute)
        .put("days", JSONArray(days.sorted())).put("label", label)
        .put("sound", sound).put("fadeIn", fadeIn).put("sunrise", sunrise).put("lamp", lamp)

    /** The next time this rings, strictly after [after]. */
    fun nextRing(after: ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault())): Long {
        var day = after.toLocalDate()
        repeat(8) {
            val candidate = day.atTime(hour, minute).atZone(after.zone)
            if (candidate.isAfter(after) && (days.isEmpty() || candidate.dayOfWeek.value in days)) {
                return candidate.toInstant().toEpochMilli()
            }
            day = day.plusDays(1)
        }
        error("no next ring for $this")
    }

    fun isOn(pending: List<Alarm>) = pending.any { it.id == id || it.id == snoozeId(id) }

    companion object {
        val SUNRISE_CHOICES = listOf(0, 10, 20, 30)

        /** [defaults] fills what alarms saved before 1.16 don't have (from the old global settings). */
        fun fromJson(o: JSONObject, defaults: AlarmSetting? = null) = AlarmSetting(
            id = o.getString("id"),
            hour = o.getInt("hour"),
            minute = o.getInt("minute"),
            days = o.optJSONArray("days")?.let { a -> List(a.length()) { a.getInt(it) }.toSet() } ?: emptySet(),
            label = o.optString("label"),
            sound = o.optString("sound").ifBlank { defaults?.sound ?: AlarmSounds.DEFAULT },
            fadeIn = if (o.has("fadeIn")) o.getBoolean("fadeIn") else defaults?.fadeIn ?: true,
            sunrise = if (o.has("sunrise")) o.getInt("sunrise") else defaults?.sunrise ?: 20,
            lamp = if (o.has("lamp")) o.getBoolean("lamp") else defaults?.lamp ?: true,
        )
    }
}

/** The user's alarms (on or off), saved on the clock. */
object AlarmSettings {
    private const val PREFS = "alarms"
    private const val KEY = "settings"

    private lateinit var app: Context
    private val _all = MutableStateFlow<List<AlarmSetting>>(emptyList())
    val all: StateFlow<List<AlarmSetting>> = _all

    @Volatile private var loaded = false

    // Called from the app and from Alarms (also inside a receiver). Once loaded it takes no lock,
    // so Alarms (which holds its own lock) can't deadlock with a save here.
    fun init(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            app = context.applicationContext
            val saved = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            val legacy = legacyDefaults(app)
            _all.value = runCatching {
                val a = JSONArray(saved ?: "[]")
                List(a.length()) { AlarmSetting.fromJson(a.getJSONObject(it), legacy) }
            }.getOrDefault(emptyList())
            loaded = true
        }
    }

    /** Before 1.16 these were one setting for all alarms; alarms from then keep what was set. */
    private fun legacyDefaults(context: Context): AlarmSetting {
        val p = context.getSharedPreferences("smartclock", Context.MODE_PRIVATE)
        val station = context.getSharedPreferences("radio", Context.MODE_PRIVATE).getString("last_station", null) ?: "slovensko"
        return AlarmSetting(
            "", 0, 0,
            sound = if (p.getBoolean("radio_alarm", false)) "radio:$station" else AlarmSounds.SYSTEM,
            fadeIn = p.getBoolean("fade_in", true),
            sunrise = p.getInt("sunrise_min", 20),
            lamp = p.getBoolean("lamp_with_alarm", true),
        )
    }

    /** The alarm a ringing or pending [Alarm] belongs to (a snoozed copy included). */
    fun forAlarm(alarmId: String): AlarmSetting? {
        val id = alarmId.removeSuffix("-snooze")
        return _all.value.firstOrNull { it.id == id }
    }

    /** Saves [setting] (new or changed) and switches it on, like most alarm clocks do. */
    @Synchronized
    fun save(setting: AlarmSetting) {
        store(_all.value.filter { it.id != setting.id } + setting)
        switch(setting, on = true)
    }

    @Synchronized
    fun delete(setting: AlarmSetting) {
        switch(setting, on = false)
        store(_all.value.filter { it.id != setting.id })
    }

    fun switch(setting: AlarmSetting, on: Boolean) {
        Alarms.cancel(snoozeId(setting.id))
        if (on) {
            Alarms.add(
                Alarm(setting.id, AlarmKind.Alarm, setting.nextRing(), setting.label, setting.days)
            )
        } else {
            Alarms.cancel(setting.id)
        }
    }

    /** Skips the next ring of a repeating alarm (e.g. a holiday); it rings again the time after. */
    fun skipNext(setting: AlarmSetting) {
        val pending = Alarms.pending.value.firstOrNull { it.id == setting.id } ?: return
        val after = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(pending.at), ZoneId.systemDefault())
        Alarms.add(pending.copy(at = setting.nextRing(after)))
    }

    private fun store(list: List<AlarmSetting>) {
        _all.value = list.sortedWith(compareBy({ it.hour }, { it.minute }))
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putString(KEY, JSONArray(_all.value.map { it.toJson() }).toString())
        }
    }
}

/** Id of the snoozed copy of an alarm (see [Alarms.snooze]). */
fun snoozeId(id: String) = "$id-snooze"
