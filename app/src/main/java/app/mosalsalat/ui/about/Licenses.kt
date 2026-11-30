package app.mosalsalat.ui.about

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mosalsalat.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A library or font the app is built with, and the licence it comes under. */
private data class Lib(val name: String, val by: String, val license: String, val file: String)

private const val APACHE = "Apache License 2.0"
private const val APACHE_FILE = "licenses/apache-2.0.txt"

private val LIBS = listOf(
    Lib("Android Jetpack (AndroidX, Compose, Material 3, WorkManager, Glance, WebKit)", "The Android Open Source Project", APACHE, APACHE_FILE),
    Lib("Kotlin, kotlinx.coroutines, kotlinx.serialization", "JetBrains s.r.o.", APACHE, APACHE_FILE),
    Lib("android-youtube-player", "Pierfrancesco Soffritti", "MIT License", "licenses/mit-android-youtube-player.txt"),
    Lib("Coil", "Coil Contributors", APACHE, APACHE_FILE),
    Lib("OkHttp", "Square, Inc.", APACHE, APACHE_FILE),
    Lib("ZXing", "ZXing authors", APACHE, APACHE_FILE),
    Lib("IBM Plex Sans Arabic", "IBM Corp.", "SIL Open Font License 1.1", "licenses/ofl-1.1.txt"),
    Lib("Aref Ruqaa", "The Aref Ruqaa Project Authors", "SIL Open Font License 1.1", "licenses/ofl-1.1.txt"),
)

/** TMDB's required credit: their name in their colours and the "not endorsed" notice. */
@Composable
fun TmdbAttribution(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier
                .background(Color(0xFF0D253F), RoundedCornerShape(6.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                "TMDB",
                style = TextStyle(
                    brush = Brush.horizontalGradient(listOf(Color(0xFF90CEA1), Color(0xFF01B4E4))),
                    fontSize = 20.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.SansSerif,
                    textDirection = TextDirection.Ltr,
                ),
            )
        }
        Text(stringResource(R.string.tmdb_notice), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
    }
}

/** Every library and font with its licence; choosing one shows the full text. */
@Composable
fun LicensesList(modifier: Modifier = Modifier, contentPadding: PaddingValues = PaddingValues(16.dp)) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn(modifier, contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text(stringResource(R.string.licenses_intro), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item { TmdbAttribution(Modifier.fillMaxWidth().padding(vertical = 8.dp)) }
        item {
            Text(stringResource(R.string.sources_credit), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(LIBS, key = { it.name }) { lib ->
            var focused by remember { mutableStateOf(false) }
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp))
                    .border(2.dp, if (focused) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(12.dp))
                    .onFocusChanged { focused = it.isFocused }
                    .clickable { open = if (open == lib.name) null else lib.name }
                    .padding(14.dp),
            ) {
                Text(lib.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("${lib.by} — ${lib.license}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (open == lib.name) LicenseText(lib.file)
            }
        }
    }
}

@Composable
private fun LicenseText(file: String) {
    val context = LocalContext.current
    val text by produceState("", file) {
        value = withContext(Dispatchers.IO) {
            runCatching { context.assets.open(file).bufferedReader().use { it.readText() } }.getOrDefault("")
        }
    }
    Text(
        text,
        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr, fontSize = 12.sp),
        modifier = Modifier.padding(top = 10.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.licenses_title)) },
            navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
            },
        )
    }) { padding ->
        LicensesList(Modifier.fillMaxSize().padding(padding))
    }
}
