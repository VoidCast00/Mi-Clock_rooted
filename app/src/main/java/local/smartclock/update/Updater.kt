package local.smartclock.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import local.smartclock.BuildConfig
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Updates from GitHub Releases of [BuildConfig.UPDATE_REPO], when someone presses the button in
 * Nastavenia (nothing happens by itself). A release is tagged `v<versionName>` and has the APK
 * attached (see release.sh). The APK must be signed with the same key as the installed app;
 * Android refuses anything else, and we check it first for a clear message.
 *
 * Installing replaces the running app: Android stops it and the home screen comes back with the
 * new version. Alarms stay scheduled (AlarmManager keeps them across updates).
 */
object Updater {
    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val version: String, val notes: String, val url: String, val size: Long) : State
        data class Downloading(val percent: Int) : State
        data object Installing : State
        data class Failed(val message: String) : State
    }

    private const val TAG = "Updater"
    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    val currentVersion: String get() = BuildConfig.VERSION_NAME

    suspend fun check() {
        _state.value = State.Checking
        _state.value = try {
            withContext(Dispatchers.IO) { latest() }
        } catch (e: Exception) {
            Log.w(TAG, "Update check failed", e)
            State.Failed("Nedá sa spojiť s GitHubom. Sú hodiny pripojené na internet?")
        }
    }

    private fun latest(): State {
        val conn = URL("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest").openConnection() as HttpURLConnection
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "bedside-clock")
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        try {
            if (conn.responseCode == 404) return State.UpToDate // no release published yet
            if (conn.responseCode != 200) return State.Failed("GitHub odpovedal chybou ${conn.responseCode}.")
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val version = json.getString("tag_name").removePrefix("v")
            if (compareVersions(version, currentVersion) <= 0) return State.UpToDate
            val assets = json.getJSONArray("assets")
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                .firstOrNull { it.getString("name").endsWith(".apk") }
                ?: return State.Failed("Verzia $version nemá priložený súbor APK.")
            return State.Available(
                version = version,
                notes = json.optString("body").lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty(),
                url = apk.getString("browser_download_url"),
                size = apk.optLong("size"),
            )
        } finally {
            conn.disconnect()
        }
    }

    suspend fun install(context: Context, update: State.Available) {
        val app = context.applicationContext
        try {
            val file = withContext(Dispatchers.IO) { download(app, update) }
            verify(app, file)?.let { _state.value = State.Failed(it); return }
            _state.value = State.Installing
            withContext(Dispatchers.IO) { commit(app, file) }
        } catch (e: Exception) {
            Log.w(TAG, "Update failed", e)
            _state.value = State.Failed("Sťahovanie zlyhalo. Skúste to znova.")
        }
    }

    private fun download(context: Context, update: State.Available): File {
        val file = File(context.cacheDir, "update.apk")
        var url = URL(update.url)
        // GitHub redirects release downloads to its CDN.
        repeat(5) {
            val conn = url.openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", "bedside-clock")
            conn.connectTimeout = 10_000
            conn.readTimeout = 30_000
            try {
                if (conn.responseCode in 300..399) {
                    url = URL(url, conn.getHeaderField("Location"))
                    return@repeat
                }
                check(conn.responseCode == 200) { "HTTP ${conn.responseCode}" }
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: update.size
                conn.inputStream.use { input ->
                    file.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        var lastPercent = -1
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            val percent = if (total > 0) (done * 100 / total).toInt() else 0
                            if (percent != lastPercent) {
                                lastPercent = percent
                                _state.value = State.Downloading(percent)
                            }
                        }
                    }
                }
                return file
            } finally {
                conn.disconnect()
            }
        }
        error("Too many redirects")
    }

    /**
     * Null if the APK is a newer version of this app, else why not. The signature is checked by
     * Android itself when installing (an APK signed with another key fails with
     * STATUS_FAILURE_CONFLICT, see [onResult]); reading it from the archive here was unreliable
     * (no signing info on Android 13 for an APK that was fine).
     */
    private fun verify(context: Context, file: File): String? {
        val pm = context.packageManager
        val apk = pm.getPackageArchiveInfo(file.path, PackageManager.PackageInfoFlags.of(0)) ?: return "Stiahnutý súbor je poškodený."
        val installed = pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        if (apk.packageName != context.packageName) return "Stiahnutý súbor nie je aplikácia hodín."
        if (apk.longVersionCode <= installed.longVersionCode) return "Stiahnutá verzia nie je novšia."
        return null
    }

    private fun commit(context: Context, file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(file.length())
            // With INSTALL_PACKAGES (privileged, see the Magisk module) no confirmation is needed;
            // otherwise Android shows its own "update this app?" dialog.
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("base.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(context, InstallResultReceiver::class.java)
            val pending = PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            session.commit(pending.intentSender)
        }
    }

    internal fun onResult(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // Not privileged: Android asks the user to confirm.
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> Unit // the app restarts as the new version
            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                Log.w(TAG, "Install failed: $status $message")
                _state.value = State.Failed(
                    if (status == PackageInstaller.STATUS_FAILURE_CONFLICT || status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE) {
                        "Aktualizácia je podpísaná iným kľúčom. Nainštalujte ju cez USB."
                    } else {
                        "Inštalácia zlyhala ($status)."
                    },
                )
            }
        }
    }

    /** -1, 0 or 1, comparing dotted numbers ("1.10" > "1.9"). */
    internal fun compareVersions(a: String, b: String): Int {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val c = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Updater.onResult(context, intent)
}
