package local.smartclock.photos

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.smartclock.ui.Palette
import local.smartclock.ui.Symbol

/** "A phone that isn't paired is sending a photo — accept?" over whatever is on screen. */
@Composable
fun IncomingFilePrompt(file: IncomingFile) {
    val context = LocalContext.current.applicationContext
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xB3000000))
            .clickable(remember { MutableInteractionSource() }, indication = null) {}, // modal
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 420.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(Palette.card)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Symbol("add_photo_alternate", 44.dp, Palette.blue)
            Spacer(Modifier.height(10.dp))
            Text("Telefón posiela súbor", fontSize = 22.sp, color = Palette.text)
            Spacer(Modifier.height(6.dp))
            Text(
                file.text, fontSize = 15.sp, color = Palette.muted, textAlign = TextAlign.Center,
                maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PromptButton("Odmietnuť", Palette.cardHigh, Palette.text) { IncomingFiles.answer(context, file, false) }
                PromptButton("Prijať", Palette.accent, Color.Black) { IncomingFiles.answer(context, file, true) }
            }
        }
    }
}

@Composable
private fun PromptButton(text: String, background: Color, color: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .width(150.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(background)
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, fontSize = 17.sp, color = color) }
}
