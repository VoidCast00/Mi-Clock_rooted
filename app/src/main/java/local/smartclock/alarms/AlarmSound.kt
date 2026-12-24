package local.smartclock.alarms

import local.smartclock.R
import local.smartclock.radio.STATIONS
import local.smartclock.radio.Station

/** A sound an alarm can wake with: one of the clock's own calm tones, or Android's alarm sound. */
data class AlarmTone(val id: String, val name: String, val res: Int?)

/**
 * What an alarm wakes with, stored per alarm as a short id: a tone ("zvoncheky", "system", …) or
 * a radio station ("radio:slovensko"). The tones are made by tools/make_alarm_sounds.py.
 */
object AlarmSounds {
    const val SYSTEM = "system"
    const val DEFAULT = "radio:slovensko"
    private const val RADIO = "radio:"

    val TONES = listOf(
        AlarmTone("zvoncheky", "Zvončeky", R.raw.alarm_zvoncheky),
        AlarmTone("kalimba", "Kalimba", R.raw.alarm_kalimba),
        AlarmTone("harfa", "Harfa", R.raw.alarm_harfa),
        AlarmTone("skrinka", "Hudobná skrinka", R.raw.alarm_skrinka),
        AlarmTone("akordy", "Teplé akordy", R.raw.alarm_akordy),
        AlarmTone("vlny", "Morské vlny", R.raw.alarm_vlny),
        AlarmTone(SYSTEM, "Klasický budík", null),
    )

    fun radio(station: Station) = RADIO + station.id

    /** The station for a radio sound id, or null for a tone. */
    fun station(id: String): Station? =
        if (id.startsWith(RADIO)) STATIONS.firstOrNull { it.id == id.removePrefix(RADIO) } ?: STATIONS.first() else null

    fun tone(id: String): AlarmTone = TONES.firstOrNull { it.id == id } ?: TONES.last()

    fun name(id: String): String = station(id)?.name ?: tone(id).name
}
