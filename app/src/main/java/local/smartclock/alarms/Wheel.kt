package local.smartclock.alarms

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.smartclock.faces.common.FaceColors
import local.smartclock.faces.common.Outfit
import kotlin.math.abs

/**
 * A scroll wheel for picking a number in 0 until [count] (hours, minutes). It wraps around, so
 * 59 is one flick above 00. Reports the centred value through [onValue] whenever it changes.
 * [initial] is only read once: give the wheel a new key to reset it.
 */
@Composable
fun Wheel(
    count: Int,
    initial: Int,
    onValue: (Int) -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 92.dp,
    itemHeight: Dp = 56.dp,
    label: (Int) -> String = { "%02d".format(it) },
) {
    val visible = 3
    val virtual = count * 200 // "endless": far more rows than anyone scrolls through
    val start = virtual / 2 - (virtual / 2) % count + initial
    val state = rememberLazyListState(initialFirstVisibleItemIndex = start)
    val centred by remember {
        derivedStateOf {
            val info = state.layoutInfo
            val middle = (info.viewportStartOffset + info.viewportEndOffset) / 2
            (info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - middle) }?.index ?: start) % count
        }
    }
    val report by rememberUpdatedState(onValue)
    LaunchedEffect(centred) { report(centred) }

    Box(modifier.width(width).height(itemHeight * visible), contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxWidth().height(itemHeight)
                .background(Color(0xFF2C2C2E), RoundedCornerShape(14.dp))
        )
        LazyColumn(
            state = state,
            flingBehavior = rememberSnapFlingBehavior(state),
            contentPadding = PaddingValues(vertical = itemHeight * (visible / 2)),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth().height(itemHeight * visible),
        ) {
            items(virtual) { index ->
                val value = index % count
                Box(Modifier.height(itemHeight).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        label(value),
                        fontFamily = Outfit,
                        fontWeight = if (value == centred) FontWeight.Normal else FontWeight.Light,
                        fontSize = if (value == centred) 40.sp else 28.sp,
                        color = if (value == centred) Color.White else FaceColors.secondary.copy(alpha = 0.6f),
                    )
                }
            }
        }
    }
}
