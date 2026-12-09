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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.Normalizer
import android.net.Uri
import android.content.Context
import java.util.Locale

private data class Chapter(val level: String, val section: String, val title: String, val topics: List<Topic>)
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
private fun plainNumber(input: String): Double? {
    val clean = input.replace(Regex("[\\s\\u00A0\\u202F()%€]"), "")
        .replace(Regex("°C?$"), "").replace("−", "-").replace("–", "-").replace(",", ".")
    return clean.takeIf { it.matches(Regex("[+-]?[0-9]+(\\.[0-9]+)?")) }?.toDoubleOrNull()
}
private fun fractionParts(input: String): Pair<Long, Long>? {
    val parts = input.replace("−", "-").trim().split("/").map(String::trim)
    if (parts.size != 2 || parts.any { !it.matches(Regex("[+-]?[0-9]{1,10}")) }) return null
    val n = parts[0].toLongOrNull() ?: return null
    val d = parts[1].toLongOrNull() ?: return null
    if (kotlin.math.abs(n) > 1_000_000_000L || kotlin.math.abs(d) > 1_000_000_000L || d == 0L) return null
    return n to d
}
private fun fractionAnswer(raw: String): String? {
    val parts = raw.split(":")
    if (parts.size != 2 || !parts[0].trim().equals("f", true) || fractionParts(parts[1]) == null) return null
    return parts[1].trim()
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
private fun completionEqual(actual: String, expected: String, fraction: Boolean = false): Boolean {
    if (fraction) {
        val (n, d) = fractionParts(actual) ?: return false
        val (en, ed) = fractionParts(expected) ?: return false
        return kotlin.math.abs(n) == kotlin.math.abs(en) && n * ed == en * d
    }
    val expectedNumber = plainNumber(expected)
    if (expectedNumber != null) return plainNumber(actual)?.let { kotlin.math.abs(it - expectedNumber) <= 1e-9 } ?: false
    fun normalized(x: String) = Normalizer.normalize(x.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
    return normalized(actual) == normalized(expected)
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
            val colors = if (isSystemInDarkTheme()) darkColorScheme(primary = Color(0xFFFFB77A)) else lightColorScheme(primary = Color(0xFF994500))
            MaterialTheme(colorScheme = colors) { MathApp() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun MathApp() {
    val context = LocalContext.current
    val progress = remember { LocalProgress(context) }
    var showProgress by remember { mutableStateOf(false) }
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
    fun back() { when { showProgress -> showProgress = false; video != null -> video = null; exercise != null -> exercise = null; course != null -> course = null; topic != null -> topic = null; chapter != null -> chapter = null; level != null -> level = null } }
    BackHandler(enabled = level != null || showProgress) { back() }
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
    Scaffold(topBar = {
        TopAppBar(title = { Text(if (showProgress) "Ma progression" else if (video != null) "Vidéo" else if (exercise != null) "Exercice" else if (course != null) "Cours" else topic?.title ?: chapter?.title ?: level?.label ?: "Quart d’Heure Maths") },
            navigationIcon = { if (level != null || showProgress) IconButton(onClick = { back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") } },
            actions = { if (!showProgress) IconButton(onClick = { showProgress = true }) { Icon(Icons.Default.BarChart, "Ma progression") } })
    }) { padding ->
        when {
            showProgress -> Column(Modifier.padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Sur cet appareil", style = MaterialTheme.typography.titleLarge)
                Text("Exercices réussis : ${progress.solvedCount}")
                Text("Tentatives : ${progress.attemptCount}")
                Text("Ces résultats ne sont pas synchronisés avec le site ni avec d’autres appareils.", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { confirmReset = true }) { Text("Effacer ma progression") }
                if (confirmReset) AlertDialog(onDismissRequest = { confirmReset = false }, title = { Text("Effacer la progression ?") },
                    text = { Text("Cette action efface les résultats enregistrés sur cet appareil.") },
                    confirmButton = { TextButton(onClick = { progress.reset(); confirmReset = false }) { Text("Effacer") } },
                    dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Annuler") } })
            }
            video != null -> Column(Modifier.padding(padding).padding(16.dp)) {
                YoutubePlayer(video!!)
                Text("Lecteur YouTube officiel. Les vues sont comptabilisées selon les règles de YouTube.", style = MaterialTheme.typography.bodySmall)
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
                            Text("Exercice ${index + 1}" + when { state.second -> "  ✓ Réussi"; state.first > 0 -> "  · Déjà essayé"; else -> "  →" })
                        }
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
                item { Text("Une partie des cours et des exercices est disponible. La progression est enregistrée uniquement sur cet appareil.", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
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
    LazyColumn(modifier = modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                else if (field.choices.isEmpty()) OutlinedTextField(value = completed[field.index] ?: "", onValueChange = { completed[field.index] = it; checked = false }, label = { Text(if (field.fraction) "Fraction : numérateur/dénominateur" else "Réponse") }, singleLine = true)
                else Column {
                    field.choices.forEach { choice -> Row {
                        RadioButton(selected = completed[field.index] == choice, onClick = { completed[field.index] = choice; checked = false })
                        TextButton(onClick = { completed[field.index] = choice; checked = false }) { Text(choice) }
                    } }
                }
            }
            "nombre" -> item { OutlinedTextField(value = number, onValueChange = { number = it; checked = false }, label = { Text("Réponse") }, singleLine = true) }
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

private class LocalProgress(context: Context) {
    private val preferences = context.getSharedPreferences("local_progress_v1", Context.MODE_PRIVATE)
    var revision by mutableIntStateOf(0)
        private set
    private fun data(): JSONObject = try { JSONObject(preferences.getString("records", "{}") ?: "{}") } catch (_: Exception) { JSONObject() }
    fun record(key: String, correct: Boolean) {
        val all = data(); val old = all.optJSONObject(key) ?: JSONObject()
        val item = JSONObject().put("attempts", old.optInt("attempts", 0) + 1).put("solved", old.optBoolean("solved", false) || correct)
        all.put(key, item); preferences.edit().putString("records", all.toString()).apply(); revision++
    }
    val solvedCount: Int get() { val ignored = revision; val all = data(); return all.keys().asSequence().count { all.optJSONObject(it)?.optBoolean("solved", false) == true } }
    val attemptCount: Int get() { val ignored = revision; val all = data(); return all.keys().asSequence().sumOf { all.optJSONObject(it)?.optInt("attempts", 0) ?: 0 } }
    fun state(key: String): Pair<Int, Boolean> {
        val ignored = revision; val item = data().optJSONObject(key)
        return Pair(item?.optInt("attempts", 0) ?: 0, item?.optBoolean("solved", false) ?: false)
    }
    fun reset() { preferences.edit().remove("records").apply(); revision++ }
}
