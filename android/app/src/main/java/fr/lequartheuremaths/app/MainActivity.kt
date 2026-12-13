package fr.lequartheuremaths.app

import android.os.Bundle
import android.graphics.BitmapFactory
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.Normalizer
import java.time.LocalDate
import android.net.Uri
import android.content.Context
import java.util.Locale

private data class Chapter(val level: String, val section: String, val title: String, val topics: List<Topic>) {
    val id: String get() = "$level|$section|$title"
}
private data class Topic(val title: String, val videos: List<String>)
private data class ExerciseFile(val name: String, val level: String, val chapter: String)
private data class VariantData(val prompt: String, val answer: String, val choices: String, val correction: String, val hint: String)
private data class Exercise(val topic: String, val type: String, val prompt: String, val answer: String,
    val choices: String, val correction: String, val image: String, val variables: String, val figure: String, val hint: String,
    val ref: String, val source: String, val tolerance: String, val identity: String = "", val alternatives: List<VariantData> = emptyList())
private data class CatalogData(val chapters: List<Chapter>, val files: List<ExerciseFile>)
private data class Level(val id: String, val label: String)
private val levels = listOf(Level("6e", "6ème"), Level("5e", "5ème"), Level("4e", "4ème"), Level("3e", "3ème"), Level("2nd", "Seconde"), Level("1ere", "Première"), Level("Terminale", "Terminale"))

private suspend fun fetchChapters(context: Context): CatalogData = withContext(Dispatchers.IO) {
        val root = JSONObject(context.assets.open("site.json").bufferedReader(Charsets.UTF_8).use { it.readText() })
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
        val extra = (0 until source.length()).mapNotNull { i ->
            val f = source.getJSONObject(i)
            val level = f.getString("niveau"); val title = f.getString("chapitre")
            if (chapters.any { it.level == level && canonical(it.title) == canonical(title) }) null
            else {
                val parts = f.optJSONArray("sousParties")
                val topics = if (parts == null) emptyList() else (0 until parts.length()).map { j -> Topic(parts.getJSONObject(j).getString("label"), emptyList()) }
                Chapter(level, "Exercices complémentaires", title, topics)
            }
        }.distinctBy { it.level to canonical(it.title) }
        CatalogData(chapters + extra, files)
}

private fun canonical(value: String): String = Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]+"), "")

private suspend fun fetchExercises(context: Context, files: List<ExerciseFile>, topic: String): List<Exercise> = withContext(Dispatchers.IO) {
    files.flatMap { file ->
        require(file.name.matches(Regex("[A-Za-z0-9_-]+")))
        val json = JSONObject(context.assets.open("exercices/${file.name}.json").bufferedReader(Charsets.UTF_8).use { it.readText() }).getJSONArray("exercices")
        val variants = try { JSONObject(context.assets.open("variants/${file.name}.json").bufferedReader(Charsets.UTF_8).use { it.readText() }) } catch (_: java.io.FileNotFoundException) { JSONObject() }
        val originals = (0 until json.length()).map { i -> json.getJSONObject(i).let { e ->
            Exercise(e.getString("sousPartie"), e.getString("type"), e.getString("enonce"), e.getString("reponse"),
                e.getString("choix"), e.getString("correction"), e.getString("image"), e.getString("variables"), e.getString("figure"), e.getString("aide"), e.optString("ref", ""), file.name, e.getString("tolerance"))
        } }
        val keyCounts = originals.groupingBy(::exerciseKey).eachCount()
        originals.mapIndexed { i, original ->
            val key = exerciseKey(original)
            val identity = if ((keyCounts[key] ?: 0) > 1) "$key-$i" else key
            val group = variants.optJSONArray(i.toString())
            if (group == null || group.length() == 0) original.copy(identity = identity)
            else {
                val alternatives = (0 until group.length()).map { index -> group.getJSONObject(index).let { v ->
                    VariantData(v.getString("enonce"), v.getString("reponse"), v.getString("choix"), v.getString("correction"), v.getString("aide"))
                } }
                val v = alternatives.random()
                original.copy(prompt = v.prompt, answer = v.answer, choices = v.choices,
                    correction = v.correction, hint = v.hint, variables = "", identity = identity, alternatives = alternatives)
            }
        }.filter { canonical(it.topic) == canonical(topic) }
    }
}
private data class CompletionField(val index: Int, val answer: String, val choices: List<String>, val fraction: Boolean)
private data class CompletionPiece(val text: String = "", val field: CompletionField? = null)
private fun completionPieces(body: String): List<CompletionPiece>? {
    if ('|' in body) return null
    val regex = Regex("\\[([^\\[\\]]+)\\]")
    val matches = regex.findAll(body).toList(); if (matches.isEmpty()) return null
    val pieces = mutableListOf<CompletionPiece>(); var offset = 0; var index = 0
    for (match in matches) {
        val prefix = body.substring(offset, match.range.first)
        if ('[' in prefix || ']' in prefix) return null
        if (prefix.isNotEmpty()) pieces += CompletionPiece(text = prefix)
        val raw = match.groupValues[1].trim()
        var answer = raw; var options = emptyList<String>(); var fraction = false
        val expectedFraction = fractionAnswer(raw)
        if (expectedFraction != null) { answer = expectedFraction; fraction = true }
        else if (';' in raw) {
            val parts = raw.split(";").map { it.trim() }
            val marked = parts.filter { it.startsWith("*") }
            if (marked.size != 1 || parts.any { it.isEmpty() }) return null
            answer = marked[0].drop(1).trim()
            options = parts.map { (if (it.startsWith("*")) it.drop(1) else it).trim() }
            if (answer.isEmpty() || options.any { it.isEmpty() } || options.size != options.toSet().size) return null
        } else if (plainNumber(raw) == null && !raw.matches(Regex("[A-Za-zÀ-ÿœŒ '’\\u00A0-]{5,}"))) return null
        pieces += CompletionPiece(field = CompletionField(index++, answer, options, fraction)); offset = match.range.last + 1
    }
    val tail = body.substring(offset)
    if ('[' in tail || ']' in tail) return null
    if (tail.isNotEmpty()) pieces += CompletionPiece(text = tail)
    return pieces
}
private fun isSupportedExercise(context: Context, e: Exercise): Boolean {
    if (e.variables.isNotEmpty() || e.figure.isNotEmpty()) return false
    if (e.image.isNotEmpty() && (!e.image.matches(Regex("[A-Za-z0-9_.-]+\\.png")) || runCatching { context.assets.open("images/${e.image}").use { } }.isFailure)) return false
    val fields = listOf(e.prompt, e.answer, e.choices, e.hint, e.correction)
    if (fields.any { f -> listOf("[image]", "{", "<", "\$", "\\").any { f.contains(it) } }) return false
    if (e.type.equals("completer", true)) return completionPieces(e.choices) != null
    if (!e.type.equals("ordre", true) && !e.type.equals("associer", true) && fields.any { "[" in it }) return false
    val choices = e.choices.split("|").map { it.trim() }.filter { it.isNotEmpty() }
    val answers = e.answer.split("|").map { it.trim() }.filter { it.isNotEmpty() }
    return when (e.type.lowercase(Locale.ROOT)) {
        "ordre" -> choices.size >= 2 && choices.toSet().size == choices.size && choices.none { it.startsWith("~") }
        "associer" -> {
            val pairs = choices.map { it.replace("→", "->").split("->").map(String::trim) }
            pairs.size >= 2 && pairs.all { it.size == 2 && it.all(String::isNotEmpty) } && pairs.map { it[0] }.toSet().size == pairs.size && pairs.map { it[1] }.toSet().size == pairs.size
        }
        "qcm" -> choices.size >= 2 && choices.toSet().size == choices.size && choices.count { it == e.answer.trim() } == 1
        "qcm-multiple" -> choices.size >= 2 && choices.toSet().size == choices.size && answers.isNotEmpty() && answers.toSet().size == answers.size && answers.all { it in choices }
        "vrai-faux" -> choices.isNotEmpty() && choices.size == answers.size && answers.all { it.uppercase(Locale.ROOT).firstOrNull() in listOf('V', 'F') }
        "nombre" -> plainNumber(e.answer) != null && (e.tolerance.isEmpty() || (plainNumber(e.tolerance) ?: -1.0) >= 0)
        else -> false
    }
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
            val preferences = remember { getSharedPreferences("appearance", Context.MODE_PRIVATE) }
            var theme by remember { mutableStateOf(preferences.getString("theme", "automatic") ?: "automatic") }
            var accent by remember { mutableStateOf(preferences.getString("accent", "indigo") ?: "indigo") }
            val dark = when (theme) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }
            val choisi = Accents.par(accent)
            val colors = if (dark) darkColorScheme(primary = choisi.couleur(true), onPrimary = Color(0xFF12102A), secondary = Color(0xFFF6B042), background = choisi.fond(true), surface = Color(0xFF191A30), surfaceContainer = Color(0xFF1C1E3A))
                else lightColorScheme(primary = choisi.couleur(false), onPrimary = Color.White, secondary = Color(0xFFAD6500), background = choisi.fond(false), surface = Color.White, surfaceContainer = Color.White)
            MaterialTheme(colorScheme = colors) {
                MathApp(theme, accent, dark, { value -> theme = value; preferences.edit().putString("theme", value).apply() }, { value -> accent = value; preferences.edit().putString("accent", value).apply() })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun MathApp(theme: String, accent: String, dark: Boolean, onThemeChange: (String) -> Unit, onAccentChange: (String) -> Unit) {
    val context = LocalContext.current
    val progress = remember { LocalProgress(context) }
    var feteSerie by remember { mutableStateOf<Int?>(null) }
    var etincelles by remember { mutableIntStateOf(0) }
    var confettisDefi by remember { mutableIntStateOf(0) }
    var serieCelebree by remember { mutableStateOf(progress.serie) }
    var defiOuvert by remember { mutableStateOf(false) }
    var showProgress by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var chapters by remember { mutableStateOf<List<Chapter>>(emptyList()) }
    var files by remember { mutableStateOf<List<ExerciseFile>>(emptyList()) }
    var topic by remember { mutableStateOf<Topic?>(null) }
    var exercise by remember { mutableStateOf<Exercise?>(null) }
    var course by remember { mutableStateOf<Exercise?>(null) }
    var courses by remember { mutableStateOf<List<Exercise>>(emptyList()) }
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
    var globalSearch by remember { mutableStateOf("") }
    fun back() { when { feteSerie != null -> feteSerie = null; showSettings -> showSettings = false; showProgress -> showProgress = false; video != null -> video = null; exercise != null -> exercise = null; course != null -> course = null; topic != null -> topic = null; chapter != null -> chapter = null; level != null -> level = null } }
    BackHandler(enabled = feteSerie != null || level != null || showProgress || showSettings) { back() }
    // Étincelle de la flamme à chaque exercice réussi ; grand écran de fête uniquement si la série gagne un jour.
    LaunchedEffect(progress.revision) {
        if (progress.succesRevision > 0) {
            etincelles++
            val total = progress.serie
            if (total > serieCelebree) {
                serieCelebree = total
                delay(1200)
                feteSerie = total
            }
        }
    }
    LaunchedEffect(retry) {
        loading = true
        try { val catalog = fetchChapters(context); chapters = catalog.chapters; files = catalog.files; error = false } catch (_: Exception) { error = true }
        loading = false
    }
    LaunchedEffect(topic, chapter) {
        val t = topic; val c = chapter
        if (t != null && c != null) {
            exercisesLoading = true; exercisesError = false
            try {
                val matched = files.filter { it.level == c.level && canonical(it.chapter) == canonical(c.title) }
                val all = fetchExercises(context, matched, t.title)
                exercises = all.filter { isSupportedExercise(context, it) }; courses = all.filter { isSimpleCourse(context, it) }; missingCount = all.size - exercises.size - courses.size
            } catch (_: Exception) { exercisesError = true }
            exercisesLoading = false
        }
    }
    Box(Modifier.fillMaxSize()) {
    Scaffold(bottomBar = {
        NavigationBar {
            NavigationBarItem(selected = !showProgress && !showSettings, onClick = { showProgress = false; showSettings = false }, icon = { Icon(Icons.Default.Home, null) }, label = { Text("Accueil") })
            NavigationBarItem(selected = showProgress, onClick = { showProgress = true; showSettings = false }, icon = { Icon(Icons.Default.Person, null) }, label = { Text("Mon espace") })
            NavigationBarItem(selected = showSettings, onClick = { showSettings = true; showProgress = false }, icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Réglages") })
        }
    }, topBar = {
        TopAppBar(title = { Text(if (showSettings) "Réglages" else if (showProgress) "Mon espace" else if (video != null) "Vidéo" else if (exercise != null) "Exercice" else if (course != null) "Cours" else topic?.title ?: chapter?.title ?: level?.label ?: "Quart d’Heure Maths") },
            navigationIcon = { if (level != null || showProgress || showSettings) IconButton(onClick = { back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") } },
            actions = {
                if (!showSettings) FlammeSerie(progress.serie, etincelles)
                if (!showProgress && !showSettings && chapter != null && topic == null && video == null && exercise == null && course == null) {
                val saved = progress.isFavorite(chapter!!.id)
                IconButton(onClick = { progress.toggleFavorite(chapter!!.id) }) {
                    Icon(if (saved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder, if (saved) "Retirer des favoris" else "Ajouter aux favoris")
                }
            } })
    }) { padding ->
        when {
            showSettings -> SettingsContent(theme, accent, dark, onThemeChange, onAccentChange, progress, Modifier.padding(padding))
            showProgress -> LazyColumn(modifier = Modifier.padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { AppHero("Mon espace", "Retrouve tes favoris et tes progrès.", Accents.par(accent)) }
                item { Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("🔥", fontSize = 34.sp)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("Série : ${progress.serie} jour${if (progress.serie > 1) "s" else ""}", style = MaterialTheme.typography.titleMedium)
                            Text("Exercices réussis aujourd'hui : ${progress.exosAujourdhui}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                } }
                item { Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("🎯", fontSize = 30.sp)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("Défis relevés : ${progress.defisReussis()}", style = MaterialTheme.typography.titleMedium)
                            Text("Un défi par jour et par niveau, le même pour tout le monde.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                } }
                item { Text("Mes favoris", style = MaterialTheme.typography.titleLarge) }
                val favoriteChapters = chapters.filter { progress.isFavorite(it.id) }
                if (favoriteChapters.isEmpty()) item {
                    Card(Modifier.fillMaxWidth()) { Text("Ajoute un chapitre à tes favoris pour le retrouver ici.", Modifier.padding(18.dp)) }
                }
                items(favoriteChapters) { saved ->
                    Card(onClick = { level = levels.firstOrNull { it.id == saved.level }; chapter = saved; topic = null; video = null; exercise = null; course = null; showProgress = false }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.padding(18.dp)) { Text(saved.title, style = MaterialTheme.typography.titleMedium); Text("${saved.level} · ${saved.section}", style = MaterialTheme.typography.bodySmall) }
                    }
                }
                item { Text("Mon compte", style = MaterialTheme.typography.titleLarge) }
                item { Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(18.dp)) { Text("Compte élève", style = MaterialTheme.typography.titleMedium); Text("La connexion avec un code élève et la synchronisation avec le site ne sont pas encore disponibles dans l’application.") } } }
                item { Text("Ma progression", style = MaterialTheme.typography.titleLarge) }
                item { Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Exercices réussis : ${progress.solvedCount}")
                    Text("Tentatives : ${progress.attemptCount}")
                    Text("Ces résultats restent sur cet appareil ; ils ne sont pas synchronisés avec le site.", style = MaterialTheme.typography.bodySmall)
                } } }
                item { TextButton(onClick = { confirmReset = true }) { Text("Effacer ma progression", color = MaterialTheme.colorScheme.error) } }
            }
            video != null -> Column(Modifier.padding(padding).padding(16.dp)) {
                YoutubePlayer(video!!)
                Text("Les vidéos nécessitent une connexion Internet.", style = MaterialTheme.typography.bodySmall)
            }
            loading -> Box(Modifier.padding(padding).padding(24.dp)) { CircularProgressIndicator() }
            error && chapters.isEmpty() -> Column(Modifier.padding(padding).padding(24.dp)) {
                Text("Impossible de charger les chapitres inclus dans l’application.")
                Button(onClick = { retry++ }) { Text("Réessayer") }
            }
            course != null -> CourseContent(course!!, Modifier.padding(padding))
            exercise != null -> NativeExercise(exercise!!, progress, Modifier.padding(padding))
            topic != null -> LazyColumn(contentPadding = padding) {
                item { Text("Les résultats sont enregistrés sur cet appareil uniquement ; ils ne sont pas synchronisés avec le site.", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
                if (exercisesLoading) item { CircularProgressIndicator(Modifier.padding(16.dp)) }
                else if (exercisesError) item { Text("Impossible de charger les exercices inclus dans l’application.", modifier = Modifier.padding(16.dp)) }
                else {
                    if (courses.isNotEmpty()) {
                        item { Text("Cours pas à pas", modifier = Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleMedium) }
                        items(courses.size) { index ->
                            TextButton(onClick = { course = courses[index] }, modifier = Modifier.fillMaxWidth()) { Text("Étape ${index + 1} →") }
                        }
                    }
                    if (exercises.isEmpty()) item { Text("Aucun exercice compatible dans cette notion pour le moment.", modifier = Modifier.padding(16.dp)) }
                    items(exercises.size) { index ->
                        TextButton(onClick = { exercise = exercises[index] }, modifier = Modifier.fillMaxWidth()) {
                            val item = exercises[index]
                            val state = progress.state(item.source + "|" + item.identity.ifEmpty { exerciseKey(item) })
                            Text("Exercice ${index + 1}" + when { state.second -> "  Réussi ✓"; state.first > 0 -> "  · Déjà essayé"; else -> "  →" })
                        }
                    }
                    if (missingCount > 0) item { Text("$missingCount autre(s) exercice(s) ne sont pas encore disponibles en natif.", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
                }
            }
            chapter != null -> LazyColumn(contentPadding = padding) {
                item { Box(Modifier.padding(16.dp)) { AppHero(chapter!!.title, "${chapter!!.level} · ${chapter!!.section}", Accents.par(accent)) } }
                item { Text("Les notions du chapitre", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
                items(chapter!!.topics) { itemTopic ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        TextButton(onClick = { topic = itemTopic }) { Text(itemTopic.title, style = MaterialTheme.typography.titleMedium) }
                        itemTopic.videos.forEachIndexed { index, url -> youtubeId(url)?.let { id ->
                            TextButton(onClick = { video = id }) { Text("▶  Vidéo ${index + 1}") }
                        } }
                    }
                    HorizontalDivider()
                }
                item { Text("Une partie des cours et des exercices est disponible. La progression est enregistrée uniquement sur cet appareil.", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
            }
            level != null -> LazyColumn(contentPadding = padding) {
                val allInLevel = chapters.filter { it.level == level!!.id }
                val filtered = allInLevel.filter { it.title.contains(search, ignoreCase = true) || it.section.contains(search, ignoreCase = true) }
                item {
                    val fait = progress.defiReussiAujourdhui(level!!.id)
                    val acc = Accents.par(accent)
                    Card(onClick = { defiOuvert = true }, modifier = Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(24.dp)) {
                        Row(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(acc.heroHaut(), acc.heroBas()))).padding(18.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("🎯 Défi du jour", color = Color.White, style = MaterialTheme.typography.titleMedium)
                                Text(if (fait) "Réussi ✓ — reviens demain !" else "Un problème original t'attend", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                            }
                            Text("→", color = Color.White, style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }
                item {
                    OutlinedTextField(value = search, onValueChange = { search = it }, label = { Text("Rechercher un chapitre") },
                        singleLine = true, modifier = Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(20.dp))
                }
                if (allInLevel.isEmpty()) item { Text("Les cours de ce niveau arrivent progressivement.", modifier = Modifier.padding(16.dp)) }
                else if (filtered.isEmpty()) item { Text("Aucun chapitre trouvé.", modifier = Modifier.padding(16.dp)) }
                items(filtered) { c ->
                    Card(onClick = { chapter = c }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(c.title, style = MaterialTheme.typography.titleMedium)
                            Text(c.section, style = MaterialTheme.typography.bodySmall)
                            Text("${c.topics.size} notions · Découvrir →", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            else -> LazyColumn(contentPadding = padding) {
                item {
                    OutlinedTextField(value = globalSearch, onValueChange = { globalSearch = it },
                        label = { Text("Rechercher une notion, un chapitre") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), shape = RoundedCornerShape(16.dp))
                }
                if (globalSearch.isNotBlank()) {
                    val q = canonical(globalSearch.trim())
                    val results = if (q.isEmpty()) emptyList() else chapters.filter { c ->
                        canonical(c.title).contains(q) || canonical(c.section).contains(q) || c.topics.any { canonical(it.title).contains(q) }
                    }
                    if (results.isEmpty()) item { Text("Aucun chapitre ou notion trouvé.", modifier = Modifier.padding(20.dp)) }
                    items(results) { found ->
                        TextButton(onClick = { level = levels.firstOrNull { it.id == found.level }; chapter = found }) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(found.title, style = MaterialTheme.typography.titleMedium)
                                Text("${found.level} · ${found.section}", style = MaterialTheme.typography.bodySmall)
                                found.topics.firstOrNull { canonical(it.title).contains(q) }?.let { Text(it.title, style = MaterialTheme.typography.bodySmall) }
                            }
                        }
                        HorizontalDivider()
                    }
                } else {
                item {
                    val accueil = Accents.par(accent)
                    val heroColors = listOf(accueil.accueilHaut(dark), accueil.accueilBas(dark))
                    Card(modifier = Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(24.dp)) {
                        Column(Modifier.fillMaxWidth().background(androidx.compose.ui.graphics.Brush.linearGradient(heroColors)).padding(22.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                            Image(painterResource(R.drawable.site_logo), "Logo Le Quart d’Heure Maths", modifier = Modifier.size(74.dp))
                            Spacer(Modifier.height(10.dp))
                            Text("Le Quart d’Heure Maths", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            Spacer(Modifier.height(8.dp))
                            Text("Vidéos courtes, exercices interactifs et progressifs, suivi de vos progrès.", style = MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                }
                listOf("Collège" to levels.take(4), "Lycée" to levels.drop(4)).forEach { (heading, group) ->
                    item { Text(heading, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) }
                    items(group) { l ->
                        val groupColor = Accents.par(accent).heroHaut()
                        Card(onClick = { level = l }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
                            shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Row(Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                    Box(Modifier.size(48.dp).background(groupColor, RoundedCornerShape(14.dp)), contentAlignment = androidx.compose.ui.Alignment.Center) {
                                        Text(l.label.take(1), color = Color.White, style = MaterialTheme.typography.titleLarge)
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Column {
                                        Text(l.label, style = MaterialTheme.typography.titleMedium)
                                        val count = chapters.count { it.level == l.id }
                                        Text(if (count == 0) "Bientôt" else "$count chapitres", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                Text("→", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge)
                            }
                        }
                    }
                }
                item { Text("Cours et exercices disponibles progressivement dans cette version. La progression reste sur cet appareil.", modifier = Modifier.padding(20.dp), style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        }
        Confettis(confettisDefi, 45, Modifier.fillMaxSize())
        feteSerie?.let { jours -> FeteSerie(jours, Accents.par(accent), dark) { feteSerie = null } }
    }
    if (confirmReset) AlertDialog(onDismissRequest = { confirmReset = false }, title = { Text("Effacer la progression ?") },
        text = { Text("Cette action efface les résultats enregistrés sur cet appareil.") },
        confirmButton = { TextButton(onClick = { progress.reset(); confirmReset = false }) { Text("Effacer") } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Annuler") } })
    if (defiOuvert && level != null) DefiDialog(level!!, progress, Accents.par(accent), onReussi = { confettisDefi++ }) { defiOuvert = false }
}

@Composable private fun AppHero(title: String, subtitle: String, accent: AccentData) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(accent.heroHaut(), accent.heroBas()))).padding(22.dp)) {
            Text(title, color = Color.White, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(6.dp))
            Text(subtitle, color = Color.White.copy(alpha = 0.82f), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable private fun SettingsContent(theme: String, accent: String, dark: Boolean, onThemeChange: (String) -> Unit, onAccentChange: (String) -> Unit, progress: LocalProgress, modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    var legal by remember { mutableStateOf<String?>(null) }
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "—" }.getOrDefault("—") }
    LazyColumn(modifier = modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { AppHero("À ta façon", "Personnalise ton expérience sur cet appareil.", Accents.par(accent)) }
        item { Text("Apparence", style = MaterialTheme.typography.titleLarge) }
        items(listOf("automatic" to "Automatique", "light" to "Clair", "dark" to "Sombre")) { (value, label) ->
            Row(Modifier.fillMaxWidth().selectable(selected = theme == value, role = Role.RadioButton, onClick = { onThemeChange(value) }), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = theme == value, onClick = null); Text(label, modifier = Modifier.padding(start = 8.dp))
            }
        }
        item { Text("Couleur de l'app", style = MaterialTheme.typography.titleLarge) }
        item { Text("Trente couleurs pour personnaliser l'app.", style = MaterialTheme.typography.bodySmall) }
        items(Accents.tous.chunked(5)) { ligne ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                ligne.forEach { unAccent ->
                    val choisi = unAccent.id == accent
                    Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp))
                        .background(if (dark) Color(unAccent.dr / 255f, unAccent.dg / 255f, unAccent.db / 255f) else Color(unAccent.lr / 255f, unAccent.lg / 255f, unAccent.lb / 255f))
                        .border(if (choisi) 3.dp else 1.dp, if (choisi) MaterialTheme.colorScheme.onSurface else Color.Gray.copy(alpha = 0.4f), RoundedCornerShape(15.dp))
                        .selectable(selected = choisi, role = Role.RadioButton, onClick = { onAccentChange(unAccent.id) }), contentAlignment = Alignment.Center) {
                        if (choisi) Text("✓", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item { Text("Le site", style = MaterialTheme.typography.titleLarge) }
        item { TextButton(onClick = { uriHandler.openUri("https://lequartheuremaths.fr/") }) { Text("Ouvrir le site ↗") } }
        item { Text("À propos", style = MaterialTheme.typography.titleLarge) }
        item { Text("Version $version") }
        item { Text("Langue de l’interface : français") }
        item { TextButton(onClick = { legal = "mentions" }) { Text("Mentions légales") } }
        item { TextButton(onClick = { legal = "privacy" }) { Text("Données personnelles") } }
        item { Text("Le catalogue est embarqué dans l’app. Les vidéos nécessitent une connexion Internet.", style = MaterialTheme.typography.bodySmall) }
    }
    if (legal != null) AlertDialog(onDismissRequest = { legal = null }, title = { Text(if (legal == "mentions") "Mentions légales" else "Données personnelles") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (legal == "mentions") {
                Text("Application officielle", style = MaterialTheme.typography.titleMedium)
                Text("Le Quart d’Heure Maths est une application de ressources de mathématiques, de la 6e à la Terminale. Développement de l’application : Martin Berranger, à titre personnel.\nContact : contact@lequartheuremaths.fr")
                Text("Éditeurs du site", style = MaterialTheme.typography.titleMedium)
                Text("Florent Marty et Delphine Loze, professeurs de mathématiques, éditent le site lequartheuremaths.fr à titre personnel.\nContact : contact@lequartheuremaths.fr")
                Text("Hébergement du site", style = MaterialTheme.typography.titleMedium)
                Text("o2switch, 222-224 boulevard Gustave Flaubert, 63000 Clermont-Ferrand, France. Cet hébergement concerne le site web.")
                Text("Propriété intellectuelle", style = MaterialTheme.typography.titleMedium)
                Text("Les contenus, vidéos, exercices et documents appartiennent à leurs auteurs. Leur utilisation en classe ou pour réviser est autorisée par les éditeurs du site ; leur copie ou diffusion ailleurs nécessite une autorisation.")
                Text("Services tiers", style = MaterialTheme.typography.titleMedium)
                Text("Les vidéos sont proposées avec le lecteur YouTube. Leur disponibilité et leur fonctionnement dépendent de ce service et d’une connexion Internet.")
            } else {
                Text("Dans cette application", style = MaterialTheme.typography.titleMedium)
                Text("Le thème, les favoris et les résultats des exercices sont conservés sur cet appareil pour personnaliser l’application et suivre tes progrès. Ils ne sont pas synchronisés avec le site. Tu peux effacer les résultats dans Mon espace et retirer chaque favori depuis son chapitre. La désinstallation efface ces données sur cet appareil.")
                Text("Vidéos et liens extérieurs", style = MaterialTheme.typography.titleMedium)
                Text("Lorsque tu ouvres une vidéo, le lecteur YouTube se connecte à ses serveurs. YouTube et Google peuvent recevoir des données techniques, notamment ton adresse IP, et utiliser des cookies ou identifiants selon leurs propres règles. L’ouverture du site utilise ton navigateur. Consulte les politiques de ces services pour connaître leurs pratiques.")
                Text("Sur le site", style = MaterialTheme.typography.titleMedium)
                Text("Le site dispose de sa propre politique de données personnelles. Certaines fonctionnalités du site utilisent notamment un code élève et des données de progression ; ces fonctionnalités ne sont pas synchronisées avec l’application.")
                Text("Tes droits et contact", style = MaterialTheme.typography.titleMedium)
                Text("Pour toute question concernant les données personnelles, contacte contact@lequartheuremaths.fr. Selon la situation, tu peux demander l’accès, la rectification ou l’effacement de tes données, ainsi que l’exercice de tes autres droits. Les parents peuvent accompagner les mineurs. Tu peux aussi adresser une réclamation à la CNIL.")
            }
        } }, confirmButton = { TextButton(onClick = { legal = null }) { Text("Fermer") } })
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

@Composable private fun NativeExercise(exercise: Exercise, progress: LocalProgress, modifier: Modifier = Modifier) {
    var current by remember(exercise) { mutableStateOf(exercise) }
    val kind = current.type.lowercase(Locale.ROOT)
    val context = LocalContext.current
    val illustration = remember(current.image) { if (current.image.isEmpty()) null else runCatching { context.assets.open("images/${current.image}").use { BitmapFactory.decodeStream(it)?.asImageBitmap() } }.getOrNull() }
    var shuffled by remember(exercise) { mutableStateOf(current.choices.split("|").map(String::trim).filter(String::isNotEmpty).shuffled()) }
    val arranged = remember(exercise) { mutableStateListOf<String>() }
    val matches = remember(exercise) { mutableStateMapOf<Int, String>() }
    var selected by remember(exercise) { mutableStateOf(setOf<String>()) }
    val answers = remember(exercise) { mutableStateMapOf<Int, Boolean>() }
    var number by remember(exercise) { mutableStateOf("") }
    val completed = remember(exercise) { mutableStateMapOf<Int, String>() }
    var checked by remember(exercise) { mutableStateOf(false) }
    var wasCorrect by remember(exercise) { mutableStateOf(false) }
    var hint by remember(exercise) { mutableStateOf(false) }
    var confettis by remember(exercise) { mutableIntStateOf(0) }
    var champActif by remember(exercise) { mutableIntStateOf(0) }
    val choices = current.choices.split("|").map { it.trim() }.filter { it.isNotEmpty() }
    val expected = current.answer.split("|").map { it.trim() }.filter { it.isNotEmpty() }
    val pairs = choices.map { it.replace("→", "->").split("->").map(String::trim) }
    val completionFields = completionPieces(current.choices)?.mapNotNull { it.field } ?: emptyList()
    val correctionText = current.correction.ifEmpty {
        when (kind) {
            "completer" -> "Réponses : " + completionFields.joinToString(" · ") { it.answer }
            "ordre" -> choices.mapIndexed { index, choice -> "${index + 1}. $choice" }.joinToString("\n")
            "associer" -> pairs.joinToString("\n") { "${it[0]} → ${it[1]}" }
            "vrai-faux" -> choices.zip(expected).joinToString("\n") { "${it.first} : ${it.second}" }
            else -> "Réponse : ${current.answer}"
        }
    }
    val canVerify = when (kind) { "ordre" -> arranged.size == choices.size; "associer" -> matches.size == pairs.size && pairs.indices.all { !matches[it].isNullOrEmpty() }; "completer" -> completionFields.isNotEmpty() && completionFields.all { !completed[it.index].isNullOrBlank() }; "nombre" -> plainNumber(number) != null; "vrai-faux" -> answers.size == choices.size; else -> selected.isNotEmpty() }
    Box(modifier) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (illustration != null) item { Image(illustration, "Illustration de l’exercice", modifier = Modifier.fillMaxWidth().heightIn(max = 350.dp), contentScale = ContentScale.Fit) }
        item { Text(current.prompt, style = MaterialTheme.typography.titleMedium) }
        when (kind) {
            "ordre" -> {
                item { Text("Appuie sur les étapes dans le bon ordre ; touche une étape choisie pour la retirer.", style = MaterialTheme.typography.bodySmall) }
                items(shuffled) { choice ->
                    TextButton(onClick = { checked = false; if (choice in arranged) arranged.remove(choice) else arranged.add(choice) }) {
                        Text((arranged.indexOf(choice).takeIf { it >= 0 }?.let { "${it + 1}. " } ?: "○ ") + choice)
                    }
                }
            }
            "associer" -> items(pairs.size) { index ->
                Column {
                    Text(pairs[index][0], style = MaterialTheme.typography.titleSmall)
                    pairs.map { it[1] }.sorted().forEach { choice -> Row {
                        RadioButton(selected = matches[index] == choice, onClick = { matches[index] = choice; checked = false })
                        TextButton(onClick = { matches[index] = choice; checked = false }) { Text(choice) }
                    } }
                }
            }
            "completer" -> items(completionPieces(current.choices) ?: emptyList()) { piece ->
                val field = piece.field
                if (field == null) Text(piece.text)
                else if (field.choices.isEmpty()) OutlinedTextField(value = completed[field.index] ?: "", onValueChange = { completed[field.index] = it; champActif = field.index; checked = false }, label = { Text(if (field.fraction) "Fraction : numérateur/dénominateur" else "Réponse") }, singleLine = true)
                else Column {
                    field.choices.forEach { choice -> Row {
                        RadioButton(selected = completed[field.index] == choice, onClick = { completed[field.index] = choice; checked = false })
                        TextButton(onClick = { completed[field.index] = choice; checked = false }) { Text(choice) }
                    } }
                }
            }
            "nombre" -> item { Column {
                OutlinedTextField(value = number, onValueChange = { number = it; checked = false }, label = { Text("Réponse") }, singleLine = true)
                PaveNum { symbole -> number += symbole; checked = false }
            } }
            "vrai-faux" -> items(choices.size) { index ->
                Column {
                    Text(choices[index])
                    Row {
                        RadioButton(selected = answers[index] == true, onClick = { answers[index] = true; checked = false }); Text("Vrai", Modifier.padding(top = 12.dp))
                        RadioButton(selected = answers[index] == false, onClick = { answers[index] = false; checked = false }); Text("Faux", Modifier.padding(top = 12.dp))
                    }
                }
            }
            else -> items(choices) { choice ->
                Row(Modifier.fillMaxWidth()) {
                    val choose = { checked = false; selected = if (kind == "qcm") setOf(choice) else if (choice in selected) selected - choice else selected + choice }
                    if (kind == "qcm") RadioButton(selected = choice in selected, onClick = choose)
                    else Checkbox(checked = choice in selected, onCheckedChange = { choose() })
                    TextButton(onClick = choose) { Text(choice) }
                }
            }
        }
        if (kind == "completer") item { PaveNum { symbole -> if (champActif >= 0) { completed[champActif] = (completed[champActif] ?: "") + symbole; checked = false } } }
        item { Button(enabled = canVerify, onClick = {
            wasCorrect = when (kind) {
                "ordre" -> arranged.toList() == choices
                "associer" -> pairs.indices.all { matches[it] == pairs[it][1] }
                "completer" -> completionFields.all { completionEqual(completed[it.index] ?: "", it.answer, it.fraction) }
                "nombre" -> kotlin.math.abs((plainNumber(number) ?: Double.NaN) - (plainNumber(current.answer) ?: Double.NaN)) <= (plainNumber(current.tolerance) ?: 0.0) + 1e-9
                "vrai-faux" -> choices.indices.all { answers[it] == expected[it].uppercase(Locale.ROOT).startsWith("V") }
                else -> selected == expected.toSet()
            }
            checked = true; progress.record(exercise.source + "|" + exercise.identity.ifEmpty { exerciseKey(exercise) }, wasCorrect)
            if (wasCorrect) confettis++
        }) { Text("Vérifier") } }
        if (checked) item {
            Text(if (wasCorrect) "Bonne réponse" else "Ce n’est pas encore ça", style = MaterialTheme.typography.titleMedium)
            Text(correctionText)
        }
        if (current.hint.isNotEmpty()) item {
            TextButton(onClick = { hint = !hint }) { Text(if (hint) "Masquer le coup de pouce" else "Coup de pouce") }
            if (hint) Text(current.hint)
        }
        if (exercise.alternatives.size > 1) item {
            TextButton(onClick = {
                val other = exercise.alternatives.filter { it.prompt != current.prompt || it.choices != current.choices || it.answer != current.answer }
                other.randomOrNull()?.let { v -> current = current.copy(prompt = v.prompt, answer = v.answer, choices = v.choices, correction = v.correction, hint = v.hint) }
                selected = emptySet(); answers.clear(); completed.clear(); arranged.clear(); matches.clear(); number = ""; checked = false; hint = false
                shuffled = current.choices.split("|").map(String::trim).filter(String::isNotEmpty).shuffled()
            }) { Text("Refaire avec d’autres nombres") }
        }
    }
    Confettis(confettis, 30, Modifier.matchParentSize())
    }
}

private fun exerciseKey(e: Exercise): String {
    val ref = e.ref.trim().lowercase(Locale.ROOT)
    if (ref.matches(Regex("[0-9a-f]{8}"))) return ref
    val text = listOf(e.type.lowercase(Locale.ROOT), e.prompt.trim(), e.choices.trim(), e.answer.trim()).joinToString("\u0001")
    var hash = 0x811c9dc5L
    for (c in text) hash = ((hash xor c.code.toLong()) * 0x01000193L) and 0xffffffffL
    return "%08x".format(hash)
}
private fun isSimpleCourse(context: Context, e: Exercise): Boolean {
    if (!e.type.equals("cours", true) || e.variables.isNotEmpty() || e.figure.isNotEmpty()) return false
    if (e.image.isEmpty() && "[image]" in e.prompt) return false
    if (e.image.isNotEmpty()) {
        if (!e.image.matches(Regex("[A-Za-z0-9_.-]+\\.png"))) return false
        if (runCatching { context.assets.open("images/${e.image}").use { } }.isFailure) return false
    }
    return listOf("{", "\$", "<", "[arbre]").none { e.prompt.contains(it) }
}
@Composable private fun CourseContent(exercise: Exercise, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val image = remember(exercise.image) {
        if (exercise.image.isEmpty()) null else runCatching { context.assets.open("images/${exercise.image}").use { BitmapFactory.decodeStream(it)?.asImageBitmap() } }.getOrNull()
    }
    val chunks = exercise.prompt.split("[image]")
    LazyColumn(modifier = modifier, contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (chunks.size == 1 && image != null) item { Image(image, "Illustration du cours", modifier = Modifier.fillMaxWidth().heightIn(max = 350.dp), contentScale = ContentScale.Fit) }
        chunks.forEachIndexed { index, chunk ->
            if (index > 0 && image != null) item { Image(image, "Illustration du cours", modifier = Modifier.fillMaxWidth().heightIn(max = 350.dp), contentScale = ContentScale.Fit) }
            item { Text(readableCourse(chunk), style = MaterialTheme.typography.bodyLarge) }
        }
    }
}
private fun readableCourse(text: String): String = text.replace("[retenir]", "\nÀ retenir\n")
    .replace("[/retenir]", "\n").replace("[exemple]", "\nExemple\n").replace("[/exemple]", "\n")
    .replace("**", "").replace(Regex("(?m)^#{1,3}\\s*"), "")

// Pavé de puissances : x², x³ et xⁿ, comme sur iOS.
@Composable private fun PaveNum(inserer: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("x²" to "²", "x³" to "³", "xⁿ" to "^").forEach { (etiquette, symbole) ->
            OutlinedButton(onClick = { inserer(symbole) }, modifier = Modifier.height(38.dp)) {
                Text(etiquette, fontWeight = FontWeight.Bold)
            }
        }
        Text("Puissances", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 4.dp))
    }
}

// 🎯 Défi du jour : la graine est calculée comme sur iOS (FNV du « yyyy-MM-dd|niveau »),
// donc le même problème apparaît le même jour sur iPhone et sur Android.
private fun graineDefi(date: LocalDate, niveau: String): ULong {
    var g = 0UL
    for (octet in (date.toString() + "|" + niveau).encodeToByteArray()) {
        g = g * 6364136223846793005UL + (octet.toInt() and 0xFF).toULong()
    }
    return g
}

private fun normaliserDefi(texte: String): String {
    val sansAccents = Normalizer.normalize(texte.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
    return sansAccents.replace(" ", "").replace(",", ".")
}

private fun defiEgal(saisie: String, attendue: String): Boolean {
    val d = normaliserDefi(saisie); val a = normaliserDefi(attendue)
    if (d.isEmpty()) return false
    val nd = d.toDoubleOrNull(); val na = a.toDoubleOrNull()
    return if (nd != null && na != null) kotlin.math.abs(nd - na) <= maxOf(0.0000005, kotlin.math.abs(na) * 0.000001) else d == a
}

@Composable private fun DefiDialog(niveau: Level, progress: LocalProgress, accent: AccentData, onReussi: () -> Unit, onFermer: () -> Unit) {
    val graine = remember(niveau.id) { graineDefi(LocalDate.now(), niveau.id) }
    val graineHier = remember(niveau.id) { graineDefi(LocalDate.now().minusDays(1), niveau.id) }
    val pb = remember(graine) { BanqueDefis.probleme(niveau.id, graine, graineHier) }
    var dejaFait by remember(graine) { mutableStateOf(progress.defiReussiAujourdhui(niveau.id)) }
    var indiceVu by remember(graine) { mutableStateOf(false) }
    var saisie by remember(graine) { mutableStateOf("") }
    var faux by remember(graine) { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onFermer, title = { Text("🎯 Défi du jour — ${niveau.label}") },
        text = {
            if (pb == null) Text("Le défi de ce niveau arrive bientôt.")
            else Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(pb.enonce)
                Spacer(Modifier.height(10.dp))
                if (dejaFait) {
                    Text("Réussi ✓", color = Color(0xFF16A34A), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(pb.explication, style = MaterialTheme.typography.bodySmall)
                    Text("Le défi n'est pas compté comme réussi deux fois — reviens demain pour un nouveau problème !", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                } else {
                    TextButton(onClick = { indiceVu = !indiceVu }) { Text(if (indiceVu) "Masquer l'indice" else "💡 Indice") }
                    if (indiceVu) Text(pb.indice, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = saisie, onValueChange = { saisie = it; faux = false }, label = { Text("Ta réponse") }, singleLine = true)
                    if (faux) Text("Ce n'est pas encore ça… Essaye encore, ou regarde l'indice.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                }
            }
        },
        confirmButton = {
            when {
                pb == null || dejaFait -> TextButton(onClick = onFermer) { Text("Fermer") }
                else -> TextButton(enabled = saisie.isNotBlank(), onClick = {
                    if (defiEgal(saisie, pb.reponse)) {
                        progress.defiReussi(niveau.id)
                        dejaFait = true
                        onReussi()
                    } else faux = true
                }) { Text("Valider") }
            }
        },
        dismissButton = if (pb != null && !dejaFait) TextButton(onClick = onFermer) { Text("Fermer") } else null)
}

private class LocalProgress(context: Context) {
    private val preferences = context.getSharedPreferences("local_progress_v1", Context.MODE_PRIVATE)
    private val daily = context.getSharedPreferences("local.daily.v1", Context.MODE_PRIVATE)
    private val defisPrefs = context.getSharedPreferences("local.challenges.v1", Context.MODE_PRIVATE)
    var revision by mutableIntStateOf(0)
        private set
    var succesRevision by mutableIntStateOf(0)
        private set
    private fun data(): JSONObject = try { JSONObject(preferences.getString("records", "{}") ?: "{}") } catch (_: Exception) { JSONObject() }
    fun record(key: String, correct: Boolean) {
        val all = data(); val old = all.optJSONObject(key) ?: JSONObject()
        val item = JSONObject().put("attempts", old.optInt("attempts", 0) + 1).put("solved", old.optBoolean("solved", false) || correct)
        all.put(key, item); preferences.edit().putString("records", all.toString()).apply(); revision++
        // 🔥 Comme sur iOS : la série avance dès qu'un exercice est travaillé.
        actualiserStreak()
        if (correct) { succesRevision++; enregistrerJour() }
    }
    // 🔥 Série de jours (local.streak) : un jour compte dès qu'un exercice est travaillé.
    private fun actualiserStreak() {
        val aujourd = LocalDate.now().toString()
        val hier = LocalDate.now().minusDays(1).toString()
        val dernier = daily.getString("dernier", "") ?: ""
        if (dernier == aujourd) return
        val total = if (dernier == hier) daily.getInt("serie", 0) + 1 else 1
        daily.edit().putInt("serie", total).putString("dernier", aujourd).apply()
    }
    // 📅 Exercices réussis aujourd'hui, comme sur iOS (local.daily.v1).
    private fun enregistrerJour() {
        val aujourd = LocalDate.now().toString()
        val n = if (daily.getString("jour", "") == aujourd) daily.getInt("exos", 0) + 1 else 1
        daily.edit().putString("jour", aujourd).putInt("exos", n).apply()
    }
    val serie: Int get() { val ignore = revision; return daily.getInt("serie", 0) }
    val exosAujourdhui: Int get() {
        val ignore = revision
        return if (daily.getString("jour", "") == LocalDate.now().toString()) daily.getInt("exos", 0) else 0
    }
    // 🎯 Un défi réussi est daté : un par jour et par niveau au plus (local.challenges.v1).
    fun defiReussi(niveau: String) {
        val cle = LocalDate.now().toString() + "|" + niveau
        val ensemble = defisPrefs.getStringSet("defis", emptySet())?.toMutableSet() ?: mutableSetOf()
        if (!ensemble.add(cle)) return
        defisPrefs.edit().putStringSet("defis", ensemble).apply()
        revision++
    }
    fun defiReussiAujourdhui(niveau: String): Boolean {
        val ignore = revision
        return (defisPrefs.getStringSet("defis", emptySet()) ?: emptySet()).contains(LocalDate.now().toString() + "|" + niveau)
    }
    fun defisReussis(): Int { val ignore = revision; return (defisPrefs.getStringSet("defis", emptySet()) ?: emptySet()).size }
    val solvedCount: Int get() { val ignored = revision; val all = data(); return all.keys().asSequence().count { all.optJSONObject(it)?.optBoolean("solved", false) == true } }
    val attemptCount: Int get() { val ignored = revision; val all = data(); return all.keys().asSequence().sumOf { all.optJSONObject(it)?.optInt("attempts", 0) ?: 0 } }
    fun state(key: String): Pair<Int, Boolean> {
        val ignored = revision; val item = data().optJSONObject(key)
        return Pair(item?.optInt("attempts", 0) ?: 0, item?.optBoolean("solved", false) ?: false)
    }
    fun isFavorite(id: String): Boolean { val ignored = revision; return preferences.getStringSet("favorites", emptySet())?.contains(id) == true }
    fun toggleFavorite(id: String) {
        val favorites = preferences.getStringSet("favorites", emptySet())?.toMutableSet() ?: mutableSetOf()
        if (!favorites.add(id)) favorites.remove(id)
        preferences.edit().putStringSet("favorites", favorites).apply(); revision++
    }
    fun reset() { preferences.edit().remove("records").apply(); daily.edit().clear().apply(); defisPrefs.edit().clear().apply(); succesRevision = 0; revision++ }
}
