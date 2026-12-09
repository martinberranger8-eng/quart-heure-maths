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
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import android.net.Uri
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.net.CookieHandler
import java.net.CookieManager
import java.net.CookiePolicy
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

private data class Chapter(val level: String, val section: String, val title: String, val topics: List<Topic>)
private data class Topic(val title: String, val videos: List<String>)
private data class ExerciseFile(val name: String, val level: String, val chapter: String)
private data class Exercise(val topic: String, val type: String, val prompt: String, val answer: String,
    val choices: String, val correction: String, val image: String, val variables: String, val figure: String, val hint: String,
    val ref: String, val source: String)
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
                    e.getString("choix"), e.getString("correction"), e.getString("image"), e.getString("variables"), e.getString("figure"), e.getString("aide"), e.optString("ref", ""), file.name)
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
        CookieHandler.setDefault(CookieManager(null, CookiePolicy.ACCEPT_ORIGINAL_SERVER))
        setContent {
            val colors = if (isSystemInDarkTheme()) darkColorScheme(primary = Color(0xFFFFB77A)) else lightColorScheme(primary = Color(0xFF994500))
            MaterialTheme(colorScheme = colors) { MathApp() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun MathApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var studentId by remember { mutableStateOf(StudentVault.load(context)) }
    var showLogin by remember { mutableStateOf(false) }
    var loginCode by remember { mutableStateOf("") }
    var rememberStudent by remember { mutableStateOf(true) }
    var loginBusy by remember { mutableStateOf(false) }
    var loginError by remember { mutableStateOf<String?>(null) }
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
    fun back() { when { showLogin -> { showLogin = false; loginCode = "" }; video != null -> video = null; exercise != null -> exercise = null; course != null -> course = null; topic != null -> topic = null; chapter != null -> chapter = null; level != null -> level = null } }
    BackHandler(enabled = level != null || showLogin) { back() }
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
                exercises = all.filter(::isSimpleQCM); courses = all.filter(::isSimpleCourse); missingCount = all.size - exercises.size - courses.size
            } catch (_: Exception) { exercisesError = true }
            exercisesLoading = false
        }
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text(if (showLogin) "Code élève" else if (video != null) "Vidéo" else if (exercise != null) "Exercice" else if (course != null) "Cours" else topic?.title ?: chapter?.title ?: level?.label ?: "Quart d’Heure Maths") },
            navigationIcon = { if (level != null || showLogin) IconButton(onClick = { back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") } },
            actions = { if (!showLogin) IconButton(onClick = { showLogin = true }) { Icon(Icons.Default.AccountCircle, "Code élève") } })
    }) { padding ->
        when {
            showLogin -> Column(Modifier.padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (studentId != null) {
                    Text("Code élève enregistré", style = MaterialTheme.typography.titleMedium)
                    Button(onClick = {
                        StudentVault.remove(context); studentId = null; loginCode = ""; showLogin = false
                        scope.launch { logoutStudent() }
                    }) { Text("Se déconnecter") }
                } else {
                    OutlinedTextField(value = loginCode, onValueChange = { loginCode = it }, label = { Text("Code élève") },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row { Checkbox(checked = rememberStudent, onCheckedChange = { rememberStudent = it }); Text("Retenir sur cet appareil", modifier = Modifier.padding(top = 12.dp)) }
                    Button(enabled = !loginBusy && loginCode.isNotBlank(), onClick = {
                        loginBusy = true; loginError = null
                        val code = loginCode; val remember = rememberStudent
                        scope.launch {
                            try {
                                val id = loginStudent(code)
                                if (id == null) loginError = "Code inconnu ou expiré. Vérifie-le et réessaie."
                                else {
                                    if (remember) StudentVault.save(context, id) else StudentVault.remove(context)
                                    studentId = id; loginCode = ""; showLogin = false
                                }
                            } catch (_: Exception) { loginError = "Connexion impossible. Vérifie le réseau et réessaie." }
                            loginBusy = false
                        }
                    }) { Text(if (loginBusy) "Connexion…" else "Se connecter") }
                    loginError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
                Text("Les réponses aux QCM compatibles sont envoyées au site. La synchronisation complète est encore en développement.", style = MaterialTheme.typography.bodySmall)
            }
            video != null -> Column(Modifier.padding(padding).padding(16.dp)) {
                YoutubePlayer(video!!)
                Text("Lecteur YouTube officiel. Les vues sont comptabilisées selon les règles de YouTube.", style = MaterialTheme.typography.bodySmall)
            }
            loading -> Box(Modifier.padding(padding).padding(24.dp)) { CircularProgressIndicator() }
            error && chapters.isEmpty() -> Column(Modifier.padding(padding).padding(24.dp)) {
                Text("Impossible de charger les chapitres. Vérifie ta connexion.")
                Button(onClick = { retry++ }) { Text("Réessayer") }
            }
            course != null -> LazyColumn(contentPadding = padding) {
                item { Text(readableCourse(course!!.prompt), modifier = Modifier.padding(20.dp), style = MaterialTheme.typography.bodyLarge) }
            }
            exercise != null -> StaticQCM(exercise!!, studentId, Modifier.padding(padding))
            topic != null -> LazyColumn(contentPadding = padding) {
                item { Text("Version de travail : seuls certains QCM sont disponibles. Avec un code élève, les réponses vérifiées sont envoyées au site.", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
                if (exercisesLoading) item { CircularProgressIndicator(Modifier.padding(16.dp)) }
                else if (exercisesError) item { Text("Impossible de charger les exercices. Vérifie ta connexion.", modifier = Modifier.padding(16.dp)) }
                else {
                    if (courses.isNotEmpty()) {
                        item { Text("Cours pas à pas", modifier = Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleMedium) }
                        items(courses.size) { index ->
                            TextButton(onClick = { course = courses[index] }, modifier = Modifier.fillMaxWidth()) { Text("Étape ${index + 1} →") }
                        }
                    }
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
                item { Text("Les exercices natifs et la synchronisation sont en cours de développement ; seule une partie des cours et des QCM est disponible dans cette version de travail.", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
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

@Composable private fun StaticQCM(exercise: Exercise, studentId: String?, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var saving by remember(exercise) { mutableStateOf(false) }
    var saved by remember(exercise) { mutableStateOf(false) }
    var saveError by remember(exercise) { mutableStateOf(false) }
    var selected by remember(exercise) { mutableStateOf<String?>(null) }
    var checked by remember(exercise) { mutableStateOf(false) }
    var hint by remember(exercise) { mutableStateOf(false) }
    val choices = exercise.choices.split("|").map { it.trim() }.filter { it.isNotEmpty() }
    LazyColumn(modifier = modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text(exercise.prompt, style = MaterialTheme.typography.titleMedium) }
        items(choices) { choice ->
            Row(Modifier.fillMaxWidth()) {
                RadioButton(selected = selected == choice, onClick = { selected = choice; checked = false; saved = false; saveError = false })
                TextButton(onClick = { selected = choice; checked = false; saved = false; saveError = false }) { Text(choice) }
            }
        }
        item {
            Button(enabled = selected != null && !saving, onClick = {
                checked = true; saved = false; saveError = false
                val id = studentId
                if (id != null) {
                    saving = true
                    val correct = selected == exercise.answer.trim()
                    scope.launch {
                        try { sendExercise(id, exercise, correct); saved = true }
                        catch (_: Exception) { saveError = true }
                        saving = false
                    }
                }
            }) { Text(if (saving) "Enregistrement…" else "Vérifier") }
            if (saved) Text("Réponse enregistrée sur le site", style = MaterialTheme.typography.bodySmall)
            if (saveError) Text("Réponse non enregistrée sur le site. Vérifie ta connexion puis réessaie.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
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

private object StudentVault {
    private const val alias = "fr.lequartheuremaths.student"
    private const val prefs = "student_session"
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        return generator.generateKey()
    }
    fun save(context: Context, id: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(id.toByteArray(Charsets.UTF_8))
        val value = Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
        check(context.getSharedPreferences(prefs, Context.MODE_PRIVATE).edit().putString("id", value).commit())
    }
    fun load(context: Context): String? {
      return try {
        val value = context.getSharedPreferences(prefs, Context.MODE_PRIVATE).getString("id", null) ?: return null
        val raw = Base64.decode(value, Base64.NO_WRAP); require(raw.size > 12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
        String(cipher.doFinal(raw.copyOfRange(12, raw.size)), Charsets.UTF_8).takeIf { it.matches(Regex("[0-9a-f]{32}")) }
      } catch (_: Exception) { null }
    }
    fun remove(context: Context) { context.getSharedPreferences(prefs, Context.MODE_PRIVATE).edit().remove("id").apply() }
}
private suspend fun loginStudent(rawCode: String): String? = withContext(Dispatchers.IO) {
    val code = rawCode.uppercase(Locale.ROOT).filter { it in 'A'..'Z' || it in '0'..'9' }
    require(code.isNotEmpty())
    val spec = PBEKeySpec(code.toCharArray(), "lqhm-identifiant".toByteArray(Charsets.UTF_8), 150_000, 128)
    val derived = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
    val id = derived.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    val connection = URL("https://lequartheuremaths.fr/api/connexion-code.php").openConnection() as HttpURLConnection
    connection.requestMethod = "POST"; connection.connectTimeout = 15000; connection.readTimeout = 15000
    connection.doOutput = true; connection.setRequestProperty("Content-Type", "application/json")
    try {
        connection.outputStream.use { it.write(JSONObject().put("id", id).toString().toByteArray(Charsets.UTF_8)) }
        check(connection.responseCode in 200..299)
        val data = JSONObject(connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        if (data.optBoolean("ok", false)) id else null
    } finally { connection.disconnect() }
}

private suspend fun logoutStudent() = withContext(Dispatchers.IO) {
    try {
        val connection = URL("https://lequartheuremaths.fr/api/connexion-code.php").openConnection() as HttpURLConnection
        connection.requestMethod = "POST"; connection.connectTimeout = 10000; connection.readTimeout = 10000
        connection.doOutput = true; connection.setRequestProperty("Content-Type", "application/json")
        try {
            connection.outputStream.use { it.write("{\"deconnexion\":true}".toByteArray(Charsets.UTF_8)) }
            connection.responseCode
        } finally { connection.disconnect() }
    } catch (_: Exception) { /* local logout also works offline */ }
    (CookieHandler.getDefault() as? CookieManager)?.cookieStore?.removeAll()
}

private fun exerciseKey(e: Exercise): String {
    val ref = e.ref.trim().lowercase(Locale.ROOT)
    if (ref.matches(Regex("[0-9a-f]{8}"))) return ref
    val text = listOf("qcm", e.prompt.trim(), e.choices.trim(), e.answer.trim()).joinToString("\u0001")
    var hash = 0x811c9dc5L
    for (c in text) hash = ((hash xor c.code.toLong()) * 0x01000193L) and 0xffffffffL
    return "%08x".format(hash)
}
private suspend fun sendExercise(id: String, e: Exercise, correct: Boolean) = withContext(Dispatchers.IO) {
    fun post(path: String, body: JSONObject, requireOk: Boolean) {
        val connection = URL("https://lequartheuremaths.fr$path").openConnection() as HttpURLConnection
        connection.requestMethod = "POST"; connection.connectTimeout = 15000; connection.readTimeout = 15000
        connection.doOutput = true; connection.setRequestProperty("Content-Type", "application/json")
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            check(connection.responseCode in 200..299)
            val result = JSONObject(connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
            check(!result.has("erreur") && (!requireOk || result.optBoolean("ok", false)))
        } finally { connection.disconnect() }
    }
    post("/api/connexion-code.php", JSONObject().put("id", id), true)
    post("/api/progression.php", JSONObject().put("a", "ex").put("id", id).put("f", e.source).put("k", exerciseKey(e)).put("ok", correct), false)
}

private fun isSimpleCourse(e: Exercise): Boolean = e.type.equals("cours", true) && e.variables.isEmpty() &&
    e.image.isEmpty() && e.figure.isEmpty() && listOf("{", "\$", "<", "[image]", "[arbre]").none { e.prompt.contains(it) }
private fun readableCourse(text: String): String = text.replace("[retenir]", "\nÀ retenir\n")
    .replace("[/retenir]", "\n").replace("[exemple]", "\nExemple\n").replace("[/exemple]", "\n")
    .replace("**", "").replace(Regex("(?m)^#{1,3}\\s*"), "")
