package local.smartclock.photos

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.util.LruCache
import android.util.Size
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Photos on the clock (everything in MediaStore's images: received over Bluetooth, copied over
 * USB, or taken by other apps). Newest first. Needs READ_MEDIA_IMAGES (granted by the install
 * script); without it the list is empty.
 */
object Photos {
    private const val TAG = "Photos"
    val INTERVAL_CHOICES = listOf(1, 5, 15, 60)

    /** Bumped whenever the clock's photos change (one arrived, one was deleted). */
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    /** Minutes each photo stays on the Fotky face. */
    private val _interval = MutableStateFlow(1)
    val interval: StateFlow<Int> = _interval.asStateFlow()

    /** A photo to show on the Fotky face right now: one that just arrived, or one picked in the manager. */
    data class Pick(val uri: Uri, val atMillis: Long)
    private val _pick = MutableStateFlow<Pick?>(null)
    val pick: StateFlow<Pick?> = _pick.asStateFlow()

    /**
     * Which part of a photo fills the screen: [x] and [y] from 0 (left/top) to 1 (right/bottom),
     * or the [whole] photo (with a blurred copy of itself behind it). Set per photo in the manager.
     */
    data class Framing(val x: Float = 0.5f, val y: Float = 0.5f, val whole: Boolean = false)
    private val framings = java.util.concurrent.ConcurrentHashMap<String, Framing>()

    fun framing(uri: Uri): Framing = framings[key(uri)] ?: Framing()

    fun setFraming(context: Context, uri: Uri, framing: Framing) {
        framings[key(uri)] = framing
        prefs(context).edit().putString("f_${key(uri)}", "${framing.x},${framing.y},${framing.whole}").apply()
        _version.value++
    }

    private fun key(uri: Uri) = uri.lastPathSegment.orEmpty()

    private fun loadFramings(context: Context) {
        prefs(context).all.forEach { (k, v) ->
            if (!k.startsWith("f_") || v !is String) return@forEach
            val p = v.split(",")
            val x = p.getOrNull(0)?.toFloatOrNull() ?: return@forEach
            val y = p.getOrNull(1)?.toFloatOrNull() ?: return@forEach
            framings[k.removePrefix("f_")] = Framing(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f), p.getOrNull(2) == "true")
        }
    }

    private val worker = Executors.newSingleThreadExecutor()
    private var started = false
    private var newestId: Long? = null
    private var scanned = false

    /** Watches MediaStore, so a photo that arrives over Bluetooth shows up on the face at once. */
    fun init(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        _interval.value = prefs(app).getInt("interval_min", 1).takeIf { it in INTERVAL_CHOICES } ?: 1
        runCatching { loadFramings(app) }
        refresh(app)
        runCatching {
            app.contentResolver.registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true,
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) = refresh(app)
                },
            )
        }.onFailure { Log.w(TAG, "Can't watch photos: ${it.message}") }
    }

    private fun refresh(app: Context) = worker.execute {
        val newest = list(app).firstOrNull()
        val id = newest?.let { ContentUris.parseId(it) }
        // A photo newer than any seen before (MediaStore ids only grow): show it now.
        if (scanned && newest != null && id != null && id > (newestId ?: -1L)) {
            Log.i(TAG, "New photo, showing it now")
            _pick.value = Pick(newest, System.currentTimeMillis())
        }
        if (id != null && id > (newestId ?: -1L) || newest == null) newestId = id
        scanned = true
        _version.value++
    }

    fun setInterval(context: Context, minutes: Int) {
        _interval.value = minutes
        prefs(context).edit().putInt("interval_min", minutes).apply()
    }

    /** Show this photo on the Fotky face now (the slideshow carries on from there). */
    fun showNow(uri: Uri) {
        _pick.value = Pick(uri, System.currentTimeMillis())
    }

    /**
     * Deletes a photo. Returns false when Android wants the user's consent first (a photo owned by
     * another app, e.g. received by the Bluetooth app, without "all files" access): then use
     * [deleteRequest].
     */
    fun delete(context: Context, uri: Uri): Boolean {
        val done = try {
            context.contentResolver.delete(uri, null, null) > 0
        } catch (e: SecurityException) {
            Log.i(TAG, "Delete needs consent: ${e.message}")
            return false
        } catch (e: Exception) {
            Log.w(TAG, "Can't delete $uri", e)
            false
        }
        if (done) forget(context, uri)
        return true
    }

    /** Android's own "allow deleting?" dialog, for when [delete] returned false. */
    fun deleteRequest(context: Context, uri: Uri) =
        MediaStore.createDeleteRequest(context.contentResolver, listOf(uri)).intentSender

    fun forget(context: Context, uri: Uri) {
        framings.remove(key(uri))
        prefs(context).edit().remove("f_${key(uri)}").apply()
        cache.remove(uri)
        thumbs.remove(uri)
        if (_pick.value?.uri == uri) _pick.value = null
    }

    private fun prefs(context: Context) = context.getSharedPreferences("photos", Context.MODE_PRIVATE)

    fun list(context: Context): List<Uri> = runCatching {
        val uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        context.contentResolver.query(
            uri, arrayOf(MediaStore.Images.Media._ID), null, null,
            "${MediaStore.Images.Media.DATE_ADDED} DESC",
        )?.use { c ->
            val id = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            buildList { while (c.moveToNext()) add(ContentUris.withAppendedId(uri, c.getLong(id))) }
        }.orEmpty()
    }.onFailure { Log.w(TAG, "Can't list photos: ${it.message}") }.getOrDefault(emptyList())

    private val thumbs = LruCache<Uri, Bitmap>(40)

    /** A small preview for the manager's grid. Slow: call off the main thread. */
    fun thumbnail(context: Context, uri: Uri): Bitmap? {
        thumbs.get(uri)?.let { return it }
        return runCatching { context.contentResolver.loadThumbnail(uri, Size(320, 240), null) }
            .onFailure { Log.w(TAG, "No thumbnail for $uri: ${it.message}") }
            .getOrNull()?.also { thumbs.put(uri, it) }
    }

    // Two screen-sized bitmaps (~1.5 MB each): the one showing and the one fading in.
    private val cache = LruCache<Uri, Bitmap>(3)

    /** Decodes a photo at about screen size, the right way up (ImageDecoder applies EXIF). Slow: call off the main thread. */
    fun load(context: Context, uri: Uri, maxSide: Int = 800): Bitmap? {
        cache.get(uri)?.let { return it }
        return runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                val side = maxOf(info.size.width, info.size.height)
                var sample = 1
                while (side / (sample * 2) >= maxSide) sample *= 2
                decoder.setTargetSampleSize(sample)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }.onFailure { Log.w(TAG, "Can't decode $uri: ${it.message}") }.getOrNull()?.also { cache.put(uri, it) }
    }
}
