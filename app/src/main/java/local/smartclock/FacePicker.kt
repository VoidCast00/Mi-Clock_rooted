package local.smartclock

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.smartclock.faces.ClockFace
import local.smartclock.faces.ClockFaces
import local.smartclock.faces.FaceState
import local.smartclock.faces.common.FaceColors

private val PREVIEW_WIDTH = 210.dp

/** Live previews of every face in [ClockFaces.all]; tapping one switches to it immediately. */
@Composable
fun FacePicker(
    state: FaceState,
    selectedId: String,
    screenSize: DpSize,
    onSelect: (ClockFace) -> Unit,
    onAnimatedChange: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(local.smartclock.ui.Palette.panel)
            .padding(vertical = 8.dp)
    ) {
        Box(Modifier.padding(horizontal = 12.dp)) { local.smartclock.ui.ScreenHeader("Ciferníky", onClose) }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            // Opens at the face in use, not at the first one.
            val list = androidx.compose.foundation.lazy.rememberLazyListState(
                initialFirstVisibleItemIndex = (ClockFaces.all.indexOfFirst { it.id == selectedId } - 1).coerceAtLeast(0),
            )
            LazyRow(
                state = list,
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(ClockFaces.all, key = { it.id }) { face ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable { onSelect(face) },
                    ) {
                        FacePreview(face, state, screenSize, selected = face.id == selectedId)
                        Text(
                            face.name,
                            fontSize = 18.sp,
                            color = if (face.id == selectedId) FaceColors.accent else Color(0xFFCCCCCC),
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
        }
        // The whole row is the touch target.
        Row(
            Modifier
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(24.dp))
                .toggleable(value = state.animated, role = Role.Switch, onValueChange = onAnimatedChange)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Animácie (pohyb oblakov, dažďa…)", fontSize = 16.sp, color = Color(0xFFCCCCCC), modifier = Modifier.padding(end = 12.dp))
            Switch(checked = state.animated, onCheckedChange = null)
        }
    }
}

/** Renders the face at full screen size and scales it down, so faces never handle small sizes. */
@Composable
private fun FacePreview(face: ClockFace, state: FaceState, screenSize: DpSize, selected: Boolean) {
    val scale = PREVIEW_WIDTH / screenSize.width
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .size(PREVIEW_WIDTH, screenSize.height * scale)
            .clip(shape)
            .background(Color.Black)
            .border(if (selected) 3.dp else 1.dp, if (selected) FaceColors.accent else Color(0xFF3A3A3C), shape),
        contentAlignment = Alignment.Center,
    ) {
        // Centered in the smaller box, then scaled about its center to fit exactly.
        Box(
            Modifier
                .requiredSize(screenSize)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
        ) {
            face.content(state)
        }
    }
}
