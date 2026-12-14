package local.smartclock.faces

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A clock face: one full-screen design for the clock.
 *
 * ## Adding a new face
 *
 * 1. Create a file in this package, e.g. `MyFace.kt`:
 *    ```
 *    val MyFace = ClockFace(id = "my-face", name = "My face") { state ->
 *        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
 *            Text(state.time, fontSize = 120.sp, color = FaceColors.primary)
 *        }
 *    }
 *    ```
 * 2. Add it to [ClockFaces.all].
 *
 * That's all. It shows up in the face picker (long-press the clock → Faces).
 * [ClassicFace] is the simplest real example to copy from.
 *
 * ## Guidelines
 *
 * - **Size:** design for the full screen: 533×320dp landscape on the Mi Smart Clock. Picker
 *   previews are scaled down automatically, so you never need to handle small sizes. Sizing
 *   text from `BoxWithConstraints` (a fraction of `maxHeight`) keeps a face usable on other
 *   screens too.
 * - **Night mode is automatic:** in the dark the app tints the whole screen dim red. Read
 *   [FaceState.night] only if your face wants a different night look.
 * - **Keep it cheap:** the CPU is slow. Animate when the time changes (see `RollingText`,
 *   `animateFloatAsState`); avoid animations that loop forever.
 * - **Respect the Animations switch:** wrap every animation spec in [FaceState.motion], e.g.
 *   `animateFloatAsState(x, state.motion(tween(500)))`. When the user turns animations off it
 *   becomes an instant change. `RollingText` takes `animated = state.animated`.
 * - **Ticks:** the face is redrawn every minute. Set `tick = Tick.Second` only if it shows
 *   seconds or animates every second.
 * - **Shared helpers** live in `faces/common`: fonts ([Outfit][local.smartclock.faces.common.Outfit],
 *   [BebasNeue][local.smartclock.faces.common.BebasNeue]), [FaceColors][local.smartclock.faces.common.FaceColors]
 *   and [RollingText][local.smartclock.faces.common.RollingText].
 */
class ClockFace(
    /** Stable identifier, saved as the user's choice. Never change it once released. */
    val id: String,
    /** Name shown in the face picker. */
    val name: String,
    /** How often [content] receives a new [FaceState]. */
    val tick: Tick = Tick.Minute,
    /** Where the weather bar goes on this face: somewhere the face leaves empty. */
    val weatherAlignment: androidx.compose.ui.Alignment = androidx.compose.ui.Alignment.BottomCenter,
    /** The face draws the weather itself (from [LocalWeather]), so the app hides its weather bar. */
    val showsWeather: Boolean = false,
    /** Draws the face. Fill the available space (e.g. `Modifier.fillMaxSize()`). */
    val content: @Composable (state: FaceState) -> Unit,
)

enum class Tick { Minute, Second }

/** Everything a face needs to draw itself. */
@Immutable
data class FaceState(
    val now: ZonedDateTime,
    /** The user's 12/24-hour preference from Android settings. */
    val is24Hour: Boolean,
    /** True when the room is dark (the app already dims the screen; see [ClockFace]). */
    val night: Boolean,
    /** False when the user turned animations off in the face picker. */
    val animated: Boolean = true,
) {
    /** [spec] when animations are on, otherwise an instant jump. */
    fun <T> motion(spec: FiniteAnimationSpec<T>): FiniteAnimationSpec<T> = if (animated) spec else snap()

    /** "07" / "19" in 24-hour mode, "7" in 12-hour mode. */
    val hours: String get() = now.format(if (is24Hour) HOURS_24 else HOURS_12)
    val minutes: String get() = "%02d".format(now.minute)
    val seconds: String get() = "%02d".format(now.second)
    /** "19:05" or "7:05". */
    val time: String get() = "$hours:$minutes"

    /** Formats [now] with a [DateTimeFormatter] pattern in the device language, e.g. "EEEE d MMMM". */
    fun format(pattern: String): String =
        now.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))

    private companion object {
        val HOURS_24: DateTimeFormatter = DateTimeFormatter.ofPattern("HH")
        val HOURS_12: DateTimeFormatter = DateTimeFormatter.ofPattern("h")
    }
}
