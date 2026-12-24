package local.smartclock.photos

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

/** A photo filling its box the way [framing] says: one chosen part of it, or all of it. */
@Composable
fun FramedPhoto(bitmap: Bitmap, framing: Photos.Framing, modifier: Modifier = Modifier, alpha: Float = 1f) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    Box(modifier) {
        if (framing.whole) {
            // The empty sides get the same photo, enlarged and blurred, instead of black bars.
            Image(image, null, Modifier.fillMaxSize().blur(28.dp), contentScale = ContentScale.Crop, alpha = alpha * 0.55f)
            Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, alpha = alpha)
        } else {
            Image(
                image, null, Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alignment = BiasAlignment(framing.x * 2 - 1, framing.y * 2 - 1),
                alpha = alpha,
            )
        }
    }
}
