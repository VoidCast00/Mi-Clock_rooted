package local.smartclock.faces

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import local.smartclock.faces.common.FaceColors
import local.smartclock.faces.common.Outfit
import local.smartclock.photos.FramedPhoto
import local.smartclock.photos.Photos
import local.smartclock.ui.Symbol

private val shadow = Shadow(Color(0xAA000000), blurRadius = 12f)

/**
 * The clock's photos as a slideshow (a new one every 1–60 minutes, set in the photo manager), with
 * the time and date in the corner. Photos arrive over Bluetooth from a phone; a new one shows at once.
 */
val PhotoFace = ClockFace(
    id = "photos",
    name = "Fotky",
    weatherAlignment = Alignment.BottomEnd,
) { state ->
    val context = LocalContext.current
    val minute = state.now.toEpochSecond() / 60
    // Photos.version changes the moment a photo arrives or is deleted; the minute re-list is a backstop.
    val version by Photos.version.collectAsState()
    val interval by Photos.interval.collectAsState()
    val pick by Photos.pick.collectAsState()
    val photos by produceState(emptyList<android.net.Uri>(), minute, version) {
        value = withContext(Dispatchers.IO) { Photos.list(context) }
    }
    // A photo that just arrived (or was picked in the manager) stays up for one round, at least
    // two minutes; then the slideshow carries on, a new photo every [interval] minutes.
    val picked = pick?.takeIf {
        it.uri in photos && state.now.toInstant().toEpochMilli() - it.atMillis < maxOf(interval, 2) * 60_000L
    }?.uri
    val slot = minute / interval.coerceAtLeast(1)
    val uri = picked ?: photos.takeIf { it.isNotEmpty() }?.let { it[(slot % it.size).toInt()] }
    // A photo still arriving over Bluetooth fails to decode at first: retry for a while. The
    // previous photo stays up meanwhile (cached ones load at once).
    var shown by remember { mutableStateOf<Pair<android.net.Uri, Bitmap>?>(null) }
    LaunchedEffect(uri, version) {
        if (uri == null) shown = null
        else for (attempt in 1..15) {
            val loaded = withContext(Dispatchers.IO) { Photos.load(context, uri) }
            if (loaded != null) { shown = uri to loaded; break }
            delay(2_000)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (photos.isEmpty()) {
            Empty(state)
        } else {
            Crossfade(shown, animationSpec = state.motion(tween(1500)), label = "photo") { p ->
                if (p != null) {
                    // The part of the photo picked in the manager (read with version, so a change shows at once).
                    val framing = remember(p, version) { Photos.framing(p.first) }
                    FramedPhoto(
                        p.second, framing, Modifier.fillMaxSize(),
                        // At night a little dimmer; the red night filter dims it further.
                        alpha = if (state.night) 0.7f else 1f,
                    )
                }
            }
            // A soft dark band at the bottom keeps the time readable on bright photos.
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color(0x99000000))
                )
            )
            Column(Modifier.align(Alignment.BottomStart).padding(start = 24.dp, bottom = 14.dp)) {
                Text(
                    "${state.hours}:${state.minutes}",
                    style = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Light, fontSize = 72.sp, color = FaceColors.primary, shadow = shadow),
                )
                Text(
                    state.format("EEEE d. MMMM").replaceFirstChar { it.titlecase() },
                    style = TextStyle(fontFamily = Outfit, fontSize = 18.sp, color = FaceColors.primary, shadow = shadow),
                )
            }
        }
    }
}

/** No photos yet: still a clock (the time comes first), with a short hint how to add photos. */
@androidx.compose.runtime.Composable
private fun Empty(state: FaceState) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Text(
            "${state.hours}:${state.minutes}",
            fontFamily = Outfit, fontSize = 130.sp, lineHeight = 130.sp, color = FaceColors.primary,
        )
        Text(
            state.format("EEEE d. MMMM").replaceFirstChar { it.titlecase() },
            fontFamily = Outfit, fontSize = 22.sp, color = FaceColors.primary,
        )
        Spacer(Modifier.height(22.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Symbol("photo_library", 26.dp, FaceColors.secondary)
            Spacer(Modifier.width(10.dp))
            Text(
                "Fotky pošlete z telefónu: Zdieľať → Bluetooth → Hodiny",
                fontFamily = Outfit, fontSize = 17.sp, color = Color(0xFFB4B4BA),
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}
