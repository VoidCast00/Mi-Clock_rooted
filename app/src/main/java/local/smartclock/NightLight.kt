package local.smartclock

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import local.smartclock.faces.common.Outfit
import local.smartclock.ui.Symbol
import java.time.ZonedDateTime

/** Screen brightness for the three night light levels. */
private val LEVELS = listOf(0.06f, 0.3f, 0.8f)
private const val ON_FOR_MS = 15 * 60_000L
private val BROWN = Color(0xFF6B4321)

/**
 * Night light: a tap on the clock in a dark room turns the screen into a warm lamp for getting
 * up at night. Three brightness levels (remembered), off with a tap anywhere or after 15 minutes.
 * It sets the window's brightness only while it's on; otherwise auto-brightness rules.
 */
@Composable
fun NightLight(
    now: ZonedDateTime,
    is24Hour: Boolean,
    level: Int,
    animated: Boolean,
    onLevel: (Int) -> Unit,
    onClose: () -> Unit,
) {
    val activity = LocalContext.current.findActivity()
    val brightness = LEVELS[level.coerceIn(0, LEVELS.lastIndex)]
    DisposableEffect(activity, brightness) {
        activity?.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = brightness } }
        onDispose {
            activity?.window?.let { w ->
                w.attributes = w.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
            }
        }
    }
    LaunchedEffect(Unit) {
        delay(ON_FOR_MS)
        onClose()
    }
    val appear = remember { Animatable(if (animated) 0f else 1f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(900)) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClose),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = appear.value }
                .background(
                    Brush.radialGradient(
                        listOf(Color(0xFFFFE2B0), Color(0xFFFFC27A), Color(0xFFF29A4A)),
                        radius = 900f,
                    ),
                ),
        )
        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val clock = if (is24Hour) "%02d:%02d".format(now.hour, now.minute)
            else "%d:%02d".format((now.hour + 11) % 12 + 1, now.minute)
            Text(clock, fontFamily = Outfit, fontSize = 30.sp, color = BROWN)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                LEVELS.indices.forEach { i ->
                    val selected = i == level
                    Box(
                        Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(if (selected) BROWN.copy(alpha = 0.85f) else BROWN.copy(alpha = 0.18f))
                            .clickable { onLevel(i) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Symbol("light_mode", (18 + i * 6).dp, if (selected) Color(0xFFFFE2B0) else BROWN)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Ťuknite kamkoľvek a svetlo zhasne", fontFamily = Outfit, fontSize = 14.sp, color = BROWN.copy(alpha = 0.8f))
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
