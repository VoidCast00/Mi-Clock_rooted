package local.smartclock

import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Tints everything inside dim red, blended in by [amount] (0 = off, 1 = full night).
 * Applied once around the whole UI so individual clock faces don't need a night variant.
 */
fun Modifier.nightFilter(amount: Float): Modifier =
    if (amount <= 0f) {
        this
    } else {
        graphicsLayer {
            renderEffect = RenderEffect
                .createColorFilterEffect(ColorMatrixColorFilter(nightMatrix(amount)))
                .asComposeRenderEffect()
        }
    }

// Luminance-to-red: output keeps brightness only in the red channel, scaled down.
private const val RED = 0.55f
private const val GREEN = 0.12f
private const val BLUE = 0.07f

private val IDENTITY = floatArrayOf(
    1f, 0f, 0f, 0f, 0f,
    0f, 1f, 0f, 0f, 0f,
    0f, 0f, 1f, 0f, 0f,
    0f, 0f, 0f, 1f, 0f,
)

private val NIGHT = floatArrayOf(
    0.30f * RED, 0.59f * RED, 0.11f * RED, 0f, 0f,
    0.30f * GREEN, 0.59f * GREEN, 0.11f * GREEN, 0f, 0f,
    0.30f * BLUE, 0.59f * BLUE, 0.11f * BLUE, 0f, 0f,
    0f, 0f, 0f, 1f, 0f,
)

private fun nightMatrix(amount: Float) =
    FloatArray(20) { i -> IDENTITY[i] + (NIGHT[i] - IDENTITY[i]) * amount }
