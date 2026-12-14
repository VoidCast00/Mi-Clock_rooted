package local.smartclock.weather

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A place for the forecast. */
data class Place(val name: String, val latitude: Double, val longitude: Double, val region: String = "") {
    companion object {
        val DEFAULT = Place("Rovinka", 48.1003, 17.2272, "Slovensko")
    }
}

data class DayForecast(
    val code: Int,
    val max: Double,
    val min: Double,
    val rainChance: Int?,
    /** Local times like "07:42", if known. */
    val sunrise: String? = null,
    val sunset: String? = null,
)

/** One hour of the forecast; [time] is local, like "2026-12-15T09:00". */
data class HourForecast(val time: String, val temperature: Double, val code: Int, val rainChance: Int?, val isDay: Boolean) {
    val hour: Int get() = time.substringAfter('T').substringBefore(':').toIntOrNull() ?: 0
    val date: String get() = time.substringBefore('T')
}

data class Weather(
    /** When it was fetched, epoch ms. */
    val fetchedAt: Long,
    val temperature: Double,
    val code: Int,
    val isDay: Boolean,
    val today: DayForecast,
    val tomorrow: DayForecast?,
    /** Today and tomorrow, hour by hour (empty in forecasts cached by older versions). */
    val hours: List<HourForecast> = emptyList(),
)

/**
 * Weather from Open-Meteo (open-meteo.com: free, no key, no account). Refreshes every 30 min while
 * the app runs. This clock's Wi-Fi can drop out for a while, so failures retry soon and the last
 * forecast is kept (also across restarts) until it's [MAX_AGE_MS] old.
 */
class WeatherRepository(context: Context, private val scope: CoroutineScope) {
    private val prefs = context.getSharedPreferences("weather", Context.MODE_PRIVATE)
    private val _weather = MutableStateFlow(loadCached())
    val weather: StateFlow<Weather?> = _weather

    fun start(place: StateFlow<Place>) = scope.launch {
        place.collectLatest { p ->
            var failures = 0
            val cachedFor = prefs.getString("place", null)
            if (cachedFor != key(p)) _weather.value = null
            while (true) {
                val result = runCatching { withContext(Dispatchers.IO) { fetch(p) } }
                result.onSuccess {
                    _weather.value = it
                    failures = 0
                    save(p, it)
                }.onFailure {
                    failures++
                    Log.i(TAG, "weather fetch failed ($failures): ${it.message}")
                }
                val fresh = _weather.value?.let { System.currentTimeMillis() - it.fetchedAt < MAX_AGE_MS } == true
                if (!fresh) _weather.value = null
                delay(if (result.isSuccess) REFRESH_MS else minOf(60_000L * failures, 10 * 60_000L))
            }
        }
    }

    private fun fetch(p: Place): Weather {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${p.latitude}&longitude=${p.longitude}" +
            "&current=temperature_2m,weather_code,is_day" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset" +
            "&hourly=temperature_2m,weather_code,precipitation_probability,is_day" +
            "&timezone=auto&forecast_days=2"
        return parse(getJson(url), System.currentTimeMillis())
    }

    private fun save(p: Place, w: Weather) = prefs.edit {
        putString("place", key(p))
        putLong("fetched", w.fetchedAt)
        putString("json", lastJson)
    }

    private fun loadCached(): Weather? = runCatching {
        val json = prefs.getString("json", null) ?: return null
        val fetched = prefs.getLong("fetched", 0)
        if (System.currentTimeMillis() - fetched > MAX_AGE_MS) return null
        parse(JSONObject(json), fetched)
    }.getOrNull()

    @Volatile private var lastJson: String = ""

    private fun getJson(url: String): JSONObject {
        val text = httpGet(url)
        lastJson = text
        return JSONObject(text)
    }

    companion object {
        private const val TAG = "Weather"
        private const val REFRESH_MS = 30 * 60_000L
        private const val MAX_AGE_MS = 6 * 60 * 60_000L

        private fun key(p: Place) = "${p.latitude},${p.longitude}"

        fun parse(o: JSONObject, fetchedAt: Long): Weather {
            val current = o.getJSONObject("current")
            val daily = o.getJSONObject("daily")
            fun day(i: Int): DayForecast? {
                val codes = daily.getJSONArray("weather_code")
                if (i >= codes.length()) return null
                val rain = daily.optJSONArray("precipitation_probability_max")
                return DayForecast(
                    code = codes.getInt(i),
                    max = daily.getJSONArray("temperature_2m_max").getDouble(i),
                    min = daily.getJSONArray("temperature_2m_min").getDouble(i),
                    rainChance = rain?.takeIf { !it.isNull(i) }?.getInt(i),
                    sunrise = daily.optJSONArray("sunrise")?.optString(i)?.substringAfter('T')?.takeIf { it.isNotEmpty() },
                    sunset = daily.optJSONArray("sunset")?.optString(i)?.substringAfter('T')?.takeIf { it.isNotEmpty() },
                )
            }
            val hourly = o.optJSONObject("hourly")
            val hours = hourly?.let { h ->
                val times = h.getJSONArray("time")
                val rain = h.optJSONArray("precipitation_probability")
                List(times.length()) { i ->
                    HourForecast(
                        time = times.getString(i),
                        temperature = h.getJSONArray("temperature_2m").getDouble(i),
                        code = h.getJSONArray("weather_code").getInt(i),
                        rainChance = rain?.takeIf { !it.isNull(i) }?.getInt(i),
                        isDay = h.optJSONArray("is_day")?.optInt(i, 1) != 0,
                    )
                }
            }.orEmpty()
            return Weather(
                fetchedAt = fetchedAt,
                temperature = current.getDouble("temperature_2m"),
                code = current.getInt("weather_code"),
                isDay = current.optInt("is_day", 1) == 1,
                today = day(0)!!,
                tomorrow = day(1),
                hours = hours,
            )
        }

        /** Place search for the settings (Open-Meteo geocoding), names in Slovak where known. */
        suspend fun searchPlaces(query: String): List<Place> = withContext(Dispatchers.IO) {
            val q = URLEncoder.encode(query.trim(), "UTF-8")
            val o = JSONObject(httpGet("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=8&language=sk"))
            val results = o.optJSONArray("results") ?: return@withContext emptyList()
            List(results.length()) { i ->
                val r = results.getJSONObject(i)
                Place(
                    name = r.getString("name"),
                    latitude = r.getDouble("latitude"),
                    longitude = r.getDouble("longitude"),
                    region = listOf(r.optString("admin1"), r.optString("country")).filter { it.isNotBlank() }.joinToString(", "),
                )
            }
        }

        private fun httpGet(url: String): String {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            try {
                if (connection.responseCode != 200) error("HTTP ${connection.responseCode}")
                return connection.inputStream.bufferedReader().use { it.readText() }
            } finally {
                connection.disconnect()
            }
        }
    }
}

/** Slovak description and Material Symbols icon for a WMO weather code. */
fun describe(code: Int, isDay: Boolean = true): Pair<String, String> = when (code) {
    0 -> "Jasno" to if (isDay) "clear_day" else "clear_night"
    1 -> "Prevažne jasno" to if (isDay) "partly_cloudy_day" else "partly_cloudy_night"
    2 -> "Polojasno" to if (isDay) "partly_cloudy_day" else "partly_cloudy_night"
    3 -> "Zamračené" to "cloud"
    45, 48 -> "Hmla" to "foggy"
    51, 53, 55 -> "Mrholenie" to "rainy_light"
    56, 57, 66, 67 -> "Mrznúci dážď" to "weather_mix"
    61, 63 -> "Dážď" to "rainy"
    65 -> "Silný dážď" to "rainy_heavy"
    71, 73, 75, 77 -> "Sneženie" to "weather_snowy"
    80, 81 -> "Prehánky" to "rainy"
    82 -> "Silné prehánky" to "rainy_heavy"
    85, 86 -> "Snehové prehánky" to "weather_snowy"
    95, 96, 99 -> "Búrka" to "thunderstorm"
    else -> "" to "cloud"
}
