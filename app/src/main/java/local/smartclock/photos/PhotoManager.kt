package local.smartclock.photos

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import local.smartclock.ui.Palette
import local.smartclock.ui.ScreenHeader
import local.smartclock.ui.Symbol

/**
 * Nastavenia → Fotky: every photo on the clock as a grid, how often the Fotky face changes photo,
 * and per photo "show it on the clock now" or delete.
 */
@Composable
fun PhotoManager(onShowOnClock: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val version by Photos.version.collectAsState()
    val interval by Photos.interval.collectAsState()
    val photos by produceState<List<Uri>?>(null, version) {
        value = withContext(Dispatchers.IO) { Photos.list(context) }
    }
    var open by remember { mutableStateOf<Uri?>(null) }

    Box(
        Modifier.fillMaxSize().background(Palette.panel)
            .clickable(remember { MutableInteractionSource() }, indication = null) {}
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
            ScreenHeader(photos?.let { if (it.isEmpty()) "Fotky" else "Fotky (${it.size})" } ?: "Fotky", onClose)
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Meniť fotku každých", fontSize = 17.sp, color = Color.White, modifier = Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Photos.INTERVAL_CHOICES.forEach { minutes ->
                        val selected = minutes == interval
                        Text(
                            if (minutes == 60) "1 h" else "$minutes min",
                            fontSize = 16.sp,
                            color = if (selected) Color.Black else Color.White,
                            modifier = Modifier
                                .background(if (selected) Palette.accent else Palette.cardHigh, RoundedCornerShape(50))
                                .clickable { Photos.setInterval(context, minutes) }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                        )
                    }
                }
            }
            when {
                photos == null -> Unit
                photos!!.isEmpty() -> Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Symbol("photo_library", 48.dp, Palette.muted)
                    Spacer(Modifier.height(12.dp))
                    Text("Zatiaľ žiadne fotky", fontSize = 20.sp, color = Color.White)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Pošlite ich z telefónu: Zdieľať → Bluetooth → Hodiny",
                        fontSize = 16.sp, color = Color(0xFFB4B4BA), textAlign = TextAlign.Center,
                    )
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(photos!!, key = { it.toString() }) { uri -> Thumb(uri) { open = uri } }
                }
            }
        }
        open?.let { uri ->
            Preview(
                uri,
                onShowOnClock = { Photos.showNow(uri); open = null; onShowOnClock() },
                onDeleted = { open = null },
                onClose = { open = null },
            )
        }
    }
}

@Composable
private fun Thumb(uri: Uri, onClick: () -> Unit) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) { Photos.thumbnail(context, uri) }
    }
    Box(
        Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(10.dp))
            .background(Palette.card).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: Symbol("image", 28.dp, Palette.muted)
    }
}

/** One photo, big, with "Zobraziť na hodinách" and a two-step "Vymazať". */
@Composable
private fun Preview(uri: Uri, onShowOnClock: () -> Unit, onDeleted: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var confirm by remember(uri) { mutableStateOf(false) }
    // The first tap on "Vymazať" asks; the question goes away by itself after a few seconds.
    LaunchedEffect(confirm) { if (confirm) { delay(4_000); confirm = false } }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) { Photos.forget(context, uri); onDeleted() }
    }
    val bitmap by produceState<Bitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) { Photos.load(context, uri) }
    }
    var framing by remember(uri) { mutableStateOf(false) }
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .clickable(remember { MutableInteractionSource() }, indication = null) {}
    ) {
        bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Color(0xCC000000)).padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            local.smartclock.ui.RoundIconButton("arrow_back", onClose, size = 52.dp)
            Spacer(Modifier.weight(1f))
            Action("crop", "Výrez", Palette.cardHigh, Color.White) { framing = true }
            Action("delete", if (confirm) "Naozaj vymazať?" else "Vymazať",
                if (confirm) Palette.danger else Palette.cardHigh, if (confirm) Color.Black else Color.White) {
                if (!confirm) confirm = true
                else if (Photos.delete(context, uri)) onDeleted()
                else runCatching {
                    consent.launch(IntentSenderRequest.Builder(Photos.deleteRequest(context, uri)).build())
                }
            }
            Action("wallpaper", "Zobraziť", Palette.accent, Color.Black, onShowOnClock)
        }
        val b = bitmap
        if (framing && b != null) FramingEditor(uri, b, onDone = { framing = false })
    }
}

/**
 * The photo exactly as the Fotky face shows it (full screen); drag it to pick the part that
 * shows, or switch to the whole photo. Saved per photo.
 */
@Composable
private fun FramingEditor(uri: Uri, bitmap: Bitmap, onDone: () -> Unit) {
    val context = LocalContext.current
    var f by remember(uri) { mutableStateOf(Photos.framing(uri)) }
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxSize().background(Color.Black)
            .clickable(remember { MutableInteractionSource() }, indication = null) {}
    ) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val scale = maxOf(w / bitmap.width, h / bitmap.height)
        // How far the photo sticks out past the screen (0 = that direction can't move).
        val overX = bitmap.width * scale - w
        val overY = bitmap.height * scale - h
        FramedPhoto(
            bitmap, f,
            Modifier.fillMaxSize().pointerInput(uri) {
                detectDragGestures { change, drag ->
                    change.consume()
                    if (!f.whole) f = f.copy(
                        x = if (overX > 1f) (f.x - drag.x / overX).coerceIn(0f, 1f) else 0.5f,
                        y = if (overY > 1f) (f.y - drag.y / overY).coerceIn(0f, 1f) else 0.5f,
                    )
                }
            },
        )
        Text(
            if (f.whole) "Celá fotka, po stranách rozmazaná" else "Posuňte fotku prstom",
            fontSize = 17.sp, color = Color.White,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp)
                .background(Color(0xAA000000), RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 8.dp),
        )
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Color(0x99000000)).padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Action("close", "Zrušiť", Palette.cardHigh, Color.White, onDone)
            Spacer(Modifier.weight(1f))
            Action(
                if (f.whole) "check_box" else "check_box_outline_blank", "Celá fotka",
                Palette.cardHigh, Color.White,
            ) { f = f.copy(whole = !f.whole) }
            Action("check", "Uložiť", Palette.accent, Color.Black) {
                Photos.setFraming(context, uri, f)
                onDone()
            }
        }
    }
}

@Composable
private fun Action(icon: String, text: String, background: Color, content: Color, onClick: () -> Unit) {
    Row(
        Modifier.height(52.dp).background(background, RoundedCornerShape(50)).clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Symbol(icon, 24.dp, content)
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 17.sp, color = content)
    }
}
