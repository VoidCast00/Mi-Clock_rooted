package local.smartclock.photos

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import android.util.LruCache

/**
 * Photos on the clock (everything in MediaStore's images: received over Bluetooth, copied over
 * USB, or taken by other apps). Newest first. Needs READ_MEDIA_IMAGES (granted by the install
 * script); without it the list is empty.
 */
object Photos {
    private const val TAG = "Photos"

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
