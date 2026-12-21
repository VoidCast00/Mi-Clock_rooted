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
import kotlinx.coroutines.withContext
import local.smartclock.faces.common.FaceColors
import local.smartclock.faces.common.Outfit
import local.smartclock.photos.Photos
import local.smartclock.ui.Symbol

private val shadow = Shadow(Color(0xAA000000), blurRadius = 12f)

/**
 * The clock's photos as a slideshow: a new one every minute (in step with the clock's minute
 * tick), with the time and date in the corner. Photos arrive over Bluetooth from a phone.
 */
val PhotoFace = ClockFace(
    id = "photos",
    name = "Fotky",
    weatherAlignment = Alignment.BottomEnd,
) { state ->
    val context = LocalContext.current
    // Re-listed every minute, so new photos show up without a restart.
    val minute = state.now.toEpochSecond() / 60
    val photos by produceState(emptyList<android.net.Uri>(), minute) {
        value = withContext(Dispatchers.IO) { Photos.list(context) }
    }
    val uri = photos.takeIf { it.isNotEmpty() }?.let { it[(minute % it.size).toInt()] }
    // Loaded again every minute until it works: a photo that is still arriving over Bluetooth
    // fails to decode at first. The previous photo stays up meanwhile (cached ones load at once).
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(uri, minute) {
        val loaded = uri?.let { withContext(Dispatchers.IO) { Photos.load(context, it) } }
        if (loaded != null || uri == null) bitmap = loaded
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (photos.isEmpty()) {
            Empty(state)
        } else {
            Crossfade(bitmap, animationSpec = state.motion(tween(1500)), label = "photo") { b ->
                if (b != null) {
                    Image(
                        b.asImageBitmap(), null, Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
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
