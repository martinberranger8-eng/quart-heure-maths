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
import java.text.Normalizer
import android.net.Uri

private data class Chapter(val level: String, val section: String, val title: String, val topics: List<Topic>)
private data class Topic(val title: String, val videos: List<String>)
private data class ExerciseFile(val name: String, val level: String, val chapter: String)
private data class Exercise(val topic: String, val type: String, val prompt: String, val answer: String,
    val choices: String, val correction: String, val image: String, val variables: String, val figure: String, val hint: String)
private data class CatalogData(val chapters: List<Chapter>, val files: List<ExerciseFile>)
private data class Level(val id: String, val label: String)
private val levels = listOf(Level("6e", "6ème"), Level("5e", "5ème"), Level("4e", "4ème"), Level("3e", "3ème"), Level("2nd", "Seconde"), Level("1ere", "Première"), Level("Terminale", "Terminale"))

private suspend fun fetchChapters(): CatalogData = withContext(Dispatchers.IO) {
    val connection = URL("https://lequartheuremaths.fr/donnees/publie/site.json").openConnection() as HttpURLConnection
    connection.connectTimeout = 15000; connection.readTimeout = 15000
    try {
        check(connection.responseCode in 200..299)
        val root = JSONObject(connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        val data = root.getJSONObject("videos").getJSONArray("chapitres")
        val chapters = (0 until data.length()).map { i ->
            val c = data.getJSONObject(i); val parts = c.getJSONArray("sousParties")
            Chapter(c.getString("niveau"), c.getString("section"), c.getString("chapitre"),
                (0 until parts.length()).map { j ->
                    val topic = parts.getJSONObject(j); val vs = topic.getJSONArray("videos")
                    Topic(topic.getString("label"), (0 until vs.length()).map { vs.getString(it) })
                })
        }
        val source = root.getJSONArray("exercices")
        val files = (0 until source.length()).map { i -> source.getJSONObject(i).let { f ->
            ExerciseFile(f.getString("fichier"), f.getString("niveau"), f.getString("chapitre"))
        } }
        CatalogData(chapters, files)
    } finally { connection.disconnect() }
}

private fun canonical(value: String): String = Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]+"), "")

private suspend fun fetchExercises(files: List<ExerciseFile>, topic: String): List<Exercise> = withContext(Dispatchers.IO) {
    files.flatMap { file ->
        require(file.name.matches(Regex("[A-Za-z0-9_-]+")))
        val connection = URL("https://lequartheuremaths.fr/donnees/publie/exercices/${file.name}.json").openConnection() as HttpURLConnection
        connection.connectTimeout = 15000; connection.readTimeout = 15000
        try {
            check(connection.responseCode in 200..299)
            val json = JSONObject(connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }).getJSONArray("exercices")
            (0 until json.length()).map { i -> json.getJSONObject(i).let { e ->
                Exercise(e.getString("sousPartie"), e.getString("type"), e.getString("enonce"), e.getString("reponse"),
                    e.getString("choix"), e.getString("correction"), e.getString("image"), e.getString("variables"), e.getString("figure"), e.getString("aide"))
            } }.filter { canonical(it.topic) == canonical(topic) }
        } finally { connection.disconnect() }
    }
}
private fun isSimpleQCM(e: Exercise): Boolean {
    val parts = e.choices.split("|").map { it.trim() }.filter { it.isNotEmpty() }
    val fields = listOf(e.prompt, e.answer, e.choices, e.hint, e.correction)
    return e.type.equals("qcm", true) && e.variables.isEmpty() && e.image.isEmpty() && e.figure.isEmpty() &&
        fields.none { f -> listOf("{", "<", "\$", "[").any { f.contains(it) } } && parts.size >= 2 && parts.toSet().size == parts.size && parts.count { it == e.answer.trim() } == 1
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
    var files by remember { mutableStateOf<List<ExerciseFile>>(emptyList()) }
    var topic by remember { mutableStateOf<Topic?>(null) }
    var exercise by remember { mutableStateOf<Exercise?>(null) }
    var exercises by remember { mutableStateOf<List<Exercise>>(emptyList()) }
    var missingCount by remember { mutableIntStateOf(0) }
    var exercisesLoading by remember { mutableStateOf(false) }
    var exercisesError by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var retry by remember { mutableIntStateOf(0) }
    var level by remember { mutableStateOf<Level?>(null) }
    var chapter by remember { mutableStateOf<Chapter?>(null) }
    var video by remember { mutableStateOf<String?>(null) }
    var search by remember(level) { mutableStateOf("") }
    fun back() { when { video != null -> video = null; exercise != null -> exercise = null; topic != null -> topic = null; chapter != null -> chapter = null; level != null -> level = null } }
    BackHandler(enabled = level != null) { back() }
    LaunchedEffect(retry) {
        loading = true
        try { val catalog = fetchChapters(); chapters = catalog.chapters; files = catalog.files; error = false } catch (_: Exception) { error = true }
        loading = false
    }
    LaunchedEffect(topic, chapter) {
        val t = topic; val c = chapter
        if (t != null && c != null) {
            exercisesLoading = true; exercisesError = false
            try {
                val matched = files.filter { it.level == c.level && canonical(it.chapter) == canonical(c.title) }
                val all = fetchExercises(matched, t.title)
                exercises = all.filter(::isSimpleQCM); missingCount = all.size - exercises.size
            } catch (_: Exception) { exercisesError = true }
            exercisesLoading = false
        }
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text(if (video != null) "Vidéo" else if (exercise != null) "Exercice" else topic?.title ?: chapter?.title ?: level?.label ?: "Quart d’Heure Maths") },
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
            exercise != null -> StaticQCM(exercise!!, Modifier.padding(padding))
            topic != null -> LazyColumn(contentPadding = padding) {
                item { Text("Version de travail : les résultats ne sont pas encore synchronisés avec le site.", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
                if (exercisesLoading) item { CircularProgressIndicator(Modifier.padding(16.dp)) }
                else if (exercisesError) item { Text("Impossible de charger les exercices. Vérifie ta connexion.", modifier = Modifier.padding(16.dp)) }
                else {
                    if (exercises.isEmpty()) item { Text("Aucun QCM compatible dans cette notion pour le moment.", modifier = Modifier.padding(16.dp)) }
                    items(exercises.size) { index ->
                        TextButton(onClick = { exercise = exercises[index] }, modifier = Modifier.fillMaxWidth()) { Text("Exercice ${index + 1} →") }
                    }
                    if (missingCount > 0) item { Text("$missingCount autre(s) exercice(s) ne sont pas encore disponibles en natif.", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
                }
            }
            chapter != null -> LazyColumn(contentPadding = padding) {
                items(chapter!!.topics) { itemTopic ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        TextButton(onClick = { topic = itemTopic }) { Text(itemTopic.title, style = MaterialTheme.typography.titleMedium) }
                        itemTopic.videos.forEachIndexed { index, url -> youtubeId(url)?.let { id ->
                            TextButton(onClick = { video = id }) { Text("▶  Vidéo ${index + 1}") }
                        } }
                    }
                    HorizontalDivider()
                }
                item { Text("Les exercices natifs et la synchronisation sont en cours de développement ; seule une partie des QCM est disponible dans cette version de travail.", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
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

@Composable private fun StaticQCM(exercise: Exercise, modifier: Modifier = Modifier) {
    var selected by remember(exercise) { mutableStateOf<String?>(null) }
    var checked by remember(exercise) { mutableStateOf(false) }
    var hint by remember(exercise) { mutableStateOf(false) }
    val choices = exercise.choices.split("|").map { it.trim() }.filter { it.isNotEmpty() }
    LazyColumn(modifier = modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text(exercise.prompt, style = MaterialTheme.typography.titleMedium) }
        items(choices) { choice ->
            Row(Modifier.fillMaxWidth()) {
                RadioButton(selected = selected == choice, onClick = { selected = choice; checked = false })
                TextButton(onClick = { selected = choice; checked = false }) { Text(choice) }
            }
        }
        item { Button(enabled = selected != null, onClick = { checked = true }) { Text("Vérifier") } }
        if (checked) item {
            Text(if (selected == exercise.answer.trim()) "Bonne réponse" else "Ce n’est pas encore ça", style = MaterialTheme.typography.titleMedium)
            Text(exercise.correction.ifEmpty { "Réponse : ${exercise.answer}" })
        }
        if (exercise.hint.isNotEmpty()) item {
            TextButton(onClick = { hint = !hint }) { Text(if (hint) "Masquer le coup de pouce" else "Coup de pouce") }
            if (hint) Text(exercise.hint)
        }
    }
}
