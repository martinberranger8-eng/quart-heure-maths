package fr.lequartheuremaths.app

import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import android.net.Uri

private data class Chapter(val level: String, val section: String, val title: String, val topics: List<Topic>)
private data class Topic(val title: String, val videos: List<String>)
private data class Level(val id: String, val label: String)
private val levels = listOf(Level("6e", "6ème"), Level("5e", "5ème"), Level("4e", "4ème"), Level("3e", "3ème"), Level("2nd", "Seconde"), Level("1ere", "Première"), Level("Terminale", "Terminale"))

private suspend fun fetchChapters(): List<Chapter> = withContext(Dispatchers.IO) {
    val connection = URL("https://lequartheuremaths.fr/donnees/publie/site.json").openConnection() as HttpURLConnection
    connection.connectTimeout = 15000; connection.readTimeout = 15000
    try {
        check(connection.responseCode in 200..299)
        val root = JSONObject(connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        val data = root.getJSONObject("videos").getJSONArray("chapitres")
        (0 until data.length()).map { i ->
            val c = data.getJSONObject(i); val parts = c.getJSONArray("sousParties")
            Chapter(c.getString("niveau"), c.getString("section"), c.getString("chapitre"),
                (0 until parts.length()).map { j ->
                    val topic = parts.getJSONObject(j); val vs = topic.getJSONArray("videos")
                    Topic(topic.getString("label"), (0 until vs.length()).map { vs.getString(it) })
                })
        }
    } finally { connection.disconnect() }
}

private fun youtubeId(raw: String): String? {
    val url = Uri.parse(if (raw.startsWith("www.youtube.com/")) "https://$raw" else raw)
    val host = url.host?.lowercase()
    val candidate = when (host) {
        "youtu.be" -> url.pathSegments.firstOrNull()
        "youtube.com", "www.youtube.com", "m.youtube.com" -> when {
            url.path == "/watch" -> url.getQueryParameter("v")
            url.pathSegments.firstOrNull() in listOf("embed", "shorts") -> url.pathSegments.getOrNull(1)
            else -> null
        }
        else -> null
    }
    return candidate?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val colors = if (isSystemInDarkTheme()) darkColorScheme(primary = Color(0xFFFFB77A)) else lightColorScheme(primary = Color(0xFF994500))
            MaterialTheme(colorScheme = colors) { MathApp() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun MathApp() {
    var chapters by remember { mutableStateOf<List<Chapter>>(emptyList()) }
    var error by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var retry by remember { mutableIntStateOf(0) }
    var level by remember { mutableStateOf<Level?>(null) }
    var chapter by remember { mutableStateOf<Chapter?>(null) }
    var video by remember { mutableStateOf<String?>(null) }
    var search by remember(level) { mutableStateOf("") }
    fun back() { when { video != null -> video = null; chapter != null -> chapter = null; level != null -> level = null } }
    BackHandler(enabled = level != null) { back() }
    LaunchedEffect(retry) {
        loading = true
        try { chapters = fetchChapters(); error = false } catch (_: Exception) { error = true }
        loading = false
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text(if (video != null) "Vidéo" else chapter?.title ?: level?.label ?: "Quart d’Heure Maths") },
            navigationIcon = { if (level != null) IconButton(onClick = { back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") } })
    }) { padding ->
        when {
            video != null -> Column(Modifier.padding(padding).padding(16.dp)) {
                YoutubePlayer(video!!)
                Text("Lecteur YouTube officiel. Les vues sont comptabilisées selon les règles de YouTube.", style = MaterialTheme.typography.bodySmall)
            }
            loading -> Box(Modifier.padding(padding).padding(24.dp)) { CircularProgressIndicator() }
            error && chapters.isEmpty() -> Column(Modifier.padding(padding).padding(24.dp)) {
                Text("Impossible de charger les chapitres. Vérifie ta connexion.")
                Button(onClick = { retry++ }) { Text("Réessayer") }
            }
            chapter != null -> LazyColumn(contentPadding = padding) {
                items(chapter!!.topics) { topic ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(topic.title, style = MaterialTheme.typography.titleMedium)
                        topic.videos.forEachIndexed { index, url -> youtubeId(url)?.let { id ->
                            TextButton(onClick = { video = id }) { Text("▶  Vidéo ${index + 1}") }
                        } }
                    }
                    HorizontalDivider()
                }
                item { Text("Les exercices et la synchronisation sont en cours de développement.", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
            }
            level != null -> LazyColumn(contentPadding = padding) {
                val allInLevel = chapters.filter { it.level == level!!.id }
                val filtered = allInLevel.filter { it.title.contains(search, ignoreCase = true) || it.section.contains(search, ignoreCase = true) }
                item {
                    OutlinedTextField(value = search, onValueChange = { search = it }, label = { Text("Rechercher un chapitre") },
                        singleLine = true, modifier = Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(20.dp))
                }
                if (allInLevel.isEmpty()) item { Text("Les cours de ce niveau arrivent progressivement.", modifier = Modifier.padding(16.dp)) }
                else if (filtered.isEmpty()) item { Text("Aucun chapitre trouvé.", modifier = Modifier.padding(16.dp)) }
                items(filtered) { c ->
                    ListItem(headlineContent = { Text(c.title) }, supportingContent = { Text(c.section) }, modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = { chapter = c }) { Text("Voir les notions →") }
                    HorizontalDivider()
                }
            }
            else -> LazyColumn(contentPadding = padding) {
                item {
                    Card(modifier = Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Column(Modifier.padding(20.dp)) {
                            Text("Les maths, à ton rythme.", style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.height(6.dp))
                            Text("Vidéos, cours et exercices, du collège au lycée.", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Text("Choisis ton niveau", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                }
                items(levels) { l ->
                    Card(onClick = { level = l }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
                        shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                        Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text(l.label, style = MaterialTheme.typography.titleMedium)
                                Text("${chapters.count { it.level == l.id }} chapitres", style = MaterialTheme.typography.bodySmall)
                            }
                            Text("→", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun YoutubePlayer(id: String) {
    val context = LocalContext.current
    val appId = context.packageName.lowercase()
    val html = """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"></head>
        <body style="margin:0;background:#000"><iframe title="Vidéo YouTube" width="100%" height="100%" style="position:absolute;inset:0;border:0" src="https://www.youtube.com/embed/$id?playsinline=1" allow="encrypted-media; picture-in-picture; fullscreen" allowfullscreen></iframe></body></html>"""
    AndroidView(modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp).aspectRatio(16f / 9f), factory = { ctx ->
        WebView(ctx).apply {
            settings.javaScriptEnabled = true
            settings.mediaPlaybackRequiresUserGesture = true
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            loadDataWithBaseURL("https://$appId/", html, "text/html", "UTF-8", null)
        }
    }, onRelease = { it.stopLoading(); it.destroy() })
}
