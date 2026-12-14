package local.smartclock.weather

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import local.smartclock.faces.common.FaceColors

/** Find the town for the weather by name (Open-Meteo geocoding), then pick it from a list. */
@Composable
fun PlaceSearch(onPick: (Place) -> Unit, onCancel: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Place>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus() }

    fun search() {
        if (query.isBlank() || busy) return
        busy = true
        error = null
        keyboard?.hide() // it would cover the results on this small screen
        scope.launch {
            runCatching { WeatherRepository.searchPlaces(query) }
                .onSuccess { results = it }
                .onFailure { error = "Hľadanie zlyhalo. Sú hodiny pripojené na internet?" }
            busy = false
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color(0xFF0C0C0E))
            .clickable(remember { MutableInteractionSource() }, indication = null) {}
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Mesto alebo obec") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() }),
                    modifier = Modifier.weight(1f).focusRequester(focus),
                )
                Button(onClick = ::search, enabled = !busy, shape = RoundedCornerShape(14.dp)) { Text("Hľadať", fontSize = 16.sp) }
                TextButton(onClick = onCancel) { Text("Zrušiť", fontSize = 16.sp) }
            }
            error?.let { Text(it, fontSize = 15.sp, color = Color(0xFFFF6961), modifier = Modifier.padding(8.dp)) }
            if (results?.isEmpty() == true) {
                Text("Nič sa nenašlo.", fontSize = 15.sp, color = FaceColors.secondary, modifier = Modifier.padding(8.dp))
            }
            LazyColumn(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(results.orEmpty()) { place ->
                    Column(
                        Modifier.fillMaxWidth()
                            .background(Color(0xFF1C1C1E), RoundedCornerShape(14.dp))
                            .clickable { onPick(place) }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(place.name, fontSize = 18.sp, color = Color.White)
                        if (place.region.isNotBlank()) Text(place.region, fontSize = 13.sp, color = FaceColors.secondary)
                    }
                }
            }
        }
    }
}
