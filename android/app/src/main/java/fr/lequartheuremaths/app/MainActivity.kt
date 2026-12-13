package fr.lequartheuremaths.app

import android.os.Bundle
import android.graphics.BitmapFactory
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.LruCache
import android.content.Intent
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.Manifest
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.Normalizer
import java.time.LocalDate
import android.net.Uri
import androidx.core.app.NotificationCompat
import android.content.Context
import java.util.Locale

internal data class Chapter(val level: String, val section: String, val title: String, val topics: List<Topic>) {
    val id: String get() = "$level|$section|$title"
}
internal data class Topic(val title: String, val videos: List<String>)
internal data class ExerciseFile(val name: String, val level: String, val chapter: String)
internal data class VariantData(val prompt: String, val answer: String, val choices: String, val correction: String, val hint: String)
internal data class Exercise(val topic: String, val type: String, val prompt: String, val answer: String,
    val choices: String, val correction: String, val image: String, val variables: String, val figure: String, val hint: String,
    val ref: String, val source: String, val tolerance: String, val identity: String = "", val alternatives: List<VariantData> = emptyList(),
    val palier: String? = null)
internal data class CatalogData(val chapters: List<Chapter>, val files: List<ExerciseFile>)
internal data class Level(val id: String, val label: String)
internal val levels = listOf(Level("6e", "6ème"), Level("5e", "5ème"), Level("4e", "4ème"), Level("3e", "3ème"), Level("2nd", "Seconde"), Level("1ere", "Première"), Level("Terminale", "Terminale"))

internal suspend fun fetchChapters(store: CatalogueDistant): CatalogData = withContext(Dispatchers.IO) {
        val root = JSONObject(String(store.siteData() ?: throw IllegalStateException("catalogue introuvable"), Charsets.UTF_8))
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

internal fun canonical(value: String): String = Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]+"), "")

internal suspend fun fetchExercises(store: CatalogueDistant, files: List<ExerciseFile>, topic: String): List<Exercise> = withContext(Dispatchers.IO) {
    files.flatMap { file ->
        require(file.name.matches(Regex("[A-Za-z0-9_-]+")))
        val brut = store.exerciseData(file.name) ?: return@flatMap emptyList<Exercise>()
        val json = JSONObject(String(brut, Charsets.UTF_8)).getJSONArray("exercices")
        val variants = try { JSONObject(String(store.variantData(file.name) ?: return@flatMap emptyList<Exercise>(), Charsets.UTF_8)) } catch (_: Exception) { JSONObject() }
        val originals = (0 until json.length()).map { i -> json.getJSONObject(i).let { e ->
            Exercise(e.getString("sousPartie"), e.getString("type"), e.getString("enonce"), e.getString("reponse"),
                e.getString("choix"), e.getString("correction"), e.getString("image"), e.getString("variables"), e.getString("figure"), e.getString("aide"), e.optString("ref", ""), file.name, e.getString("tolerance"),
                "", emptyList(), e.optString("palier", "").ifEmpty { null })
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
internal data class CompletionField(val index: Int, val answer: String, val choices: List<String>, val fraction: Boolean)
internal data class CompletionPiece(val text: String = "", val field: CompletionField? = null)
internal fun completionPieces(body: String): List<CompletionPiece>? {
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
internal fun isSupportedExercise(e: Exercise): Boolean {
    if (e.figure.isNotEmpty()) return false
    if (e.image.isNotEmpty() && !e.image.matches(Regex("[A-Za-z0-9_.-]+\\.png"))) return false
    val fields = listOf(e.prompt, e.answer, e.choices, e.hint, e.correction)
    if (fields.any { f -> f.contains("[image]") }) return false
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
        "expression", "factoriser" -> choices.isEmpty() && e.answer.isNotEmpty() && runCatching { MathExpr.compiler(e.answer) }.isSuccess
        "erreur" -> {
            val marquees = choices.filter { it.startsWith("*") }
            val why = erreurWhyOptions(e.answer)
            choices.size >= 2 && marquees.size == 1 && choices.toSet().size == choices.size &&
                why != null && why.first.toSet().size == why.first.size && why.first.size >= 2
        }
        else -> false
    }
}

internal fun youtubeId(raw: String): String? {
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

// 🎨 Tous les réglages de l'apparence, persistants sur l'appareil (jamais synchronisés).
// 🔔 Rappels quotidiens (comme l'iOS : clés notifications.daily(.hour), canal qhm.rappel.quotidien).
object RappelsQuotidiens {
    internal const val CANAL = "qhm.rappel.quotidien"
    private fun prefs(context: Context) = context.getSharedPreferences("notifications", Context.MODE_PRIVATE)
    fun actif(context: Context): Boolean = prefs(context).getBoolean("daily", false)
    fun heure(context: Context): Int = prefs(context).getInt("daily.hour", 18).coerceIn(16, 20)
    fun planifier(context: Context, heure: Int) {
        val h = heure.coerceIn(16, 20)
        prefs(context).edit().putBoolean("daily", true).putInt("daily.hour", h).apply()
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(NotificationChannel(CANAL, "Rappel quotidien", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val calendrier = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, h); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0)
            if (before(java.util.Calendar.getInstance())) add(java.util.Calendar.DAY_OF_YEAR, 1)
        }
        val intention = Intent(context, ReceveurRappels::class.java)
        val pi = PendingIntent.getBroadcast(context, 0, intention, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, calendrier.timeInMillis, pi)
    }
    fun annuler(context: Context) {
        prefs(context).edit().putBoolean("daily", false).apply()
        val pi = PendingIntent.getBroadcast(context, 0, Intent(context, ReceveurRappels::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pi)
    }
    // Icône alternative de l'app (hivernale ❄️ / classique 📘) via activity-alias.
    fun changerIcone(context: Context, id: String) {
        val classique = "fr.lequartheuremaths.app.MainActivityIconeClassique"
        val hivernale = "fr.lequartheuremaths.app.MainActivityIconeHivernale"
        val cible = if (id == "hivernale") hivernale else classique
        val autre = if (id == "hivernale") classique else hivernale
        val pack = context.packageManager
        pack.setComponentEnabledSetting(android.content.ComponentName(context, cible),
            android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED, android.content.pm.PackageManager.DONT_KILL_APP)
        pack.setComponentEnabledSetting(android.content.ComponentName(context, autre),
            android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP)
        prefs(context).edit().putString("icone", id).apply()
    }
}

class ReceveurRappels : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!RappelsQuotidiens.actif(context)) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(NotificationChannel(RappelsQuotidiens.CANAL, "Rappel quotidien", NotificationManager.IMPORTANCE_DEFAULT))
        val ouvrir = Intent(context, MainActivity::class.java)
        val pi = PendingIntent.getActivity(context, 0, ouvrir, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, RappelsQuotidiens.CANAL)
            .setSmallIcon(R.drawable.site_logo)
            .setContentTitle("Quart d'Heure Maths 🎯")
            .setContentText("Une petite heure de maths aujourd'hui ? 15 minutes suffisent pour progresser.")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        manager.notify(1001, notification)
        RappelsQuotidiens.planifier(context, RappelsQuotidiens.heure(context))
    }
}

internal class Apparence(private val prefs: android.content.SharedPreferences) {
    var theme by mutableStateOf(prefs.getString("theme", "automatic") ?: "automatic")
    var accent by mutableStateOf(prefs.getString("accent", "indigo") ?: "indigo")
    var motif by mutableStateOf(prefs.getString("motif", "uni") ?: "uni")
    var palette by mutableStateOf(prefs.getString("palette", "neige") ?: "neige")
    var decorations by mutableStateOf(prefs.getBoolean("decorations", true))
    var compact by mutableStateOf(prefs.getBoolean("compact", false))
    var textSize by mutableStateOf(prefs.getString("textsize", "system") ?: "system")
    var rounded by mutableStateOf(prefs.getBoolean("rounded", true))
    var shadows by mutableStateOf(prefs.getBoolean("shadows", true))
    var haptics by mutableStateOf(prefs.getBoolean("haptics", true))
    var icone by mutableStateOf(prefs.getString("icone", "hivernale") ?: "hivernale")
    val fontScale: Float get() = when (textSize) {
        "petit" -> 0.85f; "moyen" -> 1.15f; "grand" -> 1.3f; "tresgrand" -> 1.45f
        else -> 1f
    }
    fun changerTheme(v: String) { theme = v; prefs.edit().putString("theme", v).apply() }
    fun changerAccent(v: String) { accent = v; prefs.edit().putString("accent", v).apply() }
    fun changerMotif(v: String) { motif = v; prefs.edit().putString("motif", v).apply() }
    fun changerPalette(v: String) { palette = v; prefs.edit().putString("palette", v).apply() }
    fun changerTextSize(v: String) { textSize = v; prefs.edit().putString("textsize", v).apply() }
    fun changerIcone(v: String) { icone = v; prefs.edit().putString("icone", v).apply() }
    fun basculer(cle: String) {
        when (cle) {
            "decorations" -> decorations = !decorations
            "compact" -> compact = !compact
            "rounded" -> rounded = !rounded
            "shadows" -> shadows = !shadows
            "haptics" -> haptics = !haptics
        }
        prefs.edit().putBoolean(cle, when (cle) {
            "decorations" -> decorations; "compact" -> compact; "rounded" -> rounded
            "shadows" -> shadows; else -> haptics
        }).apply()
    }
    fun reinitialiser() {
        changerTheme("automatic"); changerAccent("indigo"); changerMotif("uni"); changerPalette("neige")
        changerTextSize("system"); changerIcone("hivernale")
        decorations = true; compact = false; rounded = true; shadows = true; haptics = true
        prefs.edit().putBoolean("decorations", true).putBoolean("compact", false).putBoolean("rounded", true)
            .putBoolean("shadows", true).putBoolean("haptics", true).apply()
    }
}

// Retour tactile doux, comme l'iOS (vibration à la réussite d'un exercice).
internal fun retourTactile(context: Context) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            manager.defaultVibrator.vibrate(VibrationEffect.createOneShot(30, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            val vib = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            vib.vibrate(VibrationEffect.createOneShot(30, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    } catch (_: Exception) { }
}

// Cache d'images (comme le NSCache d'iOS) : les images du catalogue restent en mémoire.
internal object CacheImages {
    val cache = object : LruCache<String, android.graphics.Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(cle: String, image: android.graphics.Bitmap): Int = image.byteCount
    }
    fun local(context: Context, nom: String): android.graphics.Bitmap? {
        if (nom.isEmpty() || !nom.matches(Regex("[A-Za-z0-9_.-]+\\.png"))) return null
        cache.get("local:$nom")?.let { return it }
        return try {
            val image = context.assets.open("images/$nom").use { BitmapFactory.decodeStream(it) } ?: return null
            cache.put("local:$nom", image)
            image
        } catch (_: Exception) { null }
    }
    fun distant(context: Context, nom: String, terminé: () -> Unit): android.graphics.Bitmap? {
        if (nom.isEmpty() || !nom.matches(Regex("[A-Za-z0-9_.-]+\\.png"))) return null
        cache.get("distant:$nom")?.let { return it }
        Thread {
            try {
                val flux = java.net.URL("https://lequartheuremaths.fr/donnees/images/$nom").openStream()
                val image = BitmapFactory.decodeStream(flux)
                if (image != null) { cache.put("distant:$nom", image); terminé() }
            } catch (_: Exception) { }
        }.start()
        return null
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val preferences = remember { getSharedPreferences("appearance", Context.MODE_PRIVATE) }
            val apparence = remember { Apparence(preferences) }
            val dark = when (apparence.theme) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }
            val choisi = Accents.par(apparence.accent)
            val colors = if (dark) darkColorScheme(primary = choisi.couleur(true), onPrimary = Color(0xFF12102A), secondary = Color(0xFFF6B042), background = PalettesFond.par(apparence.palette).base(true), surface = Color(0xFF191A30), surfaceContainer = Color(0xFF1C1E3A))
                else lightColorScheme(primary = choisi.couleur(false), onPrimary = Color.White, secondary = Color(0xFFAD6500), background = PalettesFond.par(apparence.palette).base(false), surface = Color.White, surfaceContainer = Color.White)
            val densite = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(densite.density, if (apparence.textSize == "system") densite.fontScale else apparence.fontScale)
            ) {
                MaterialTheme(colorScheme = colors) {
                    MathApp(apparence, dark)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun MathApp(apparence: Apparence, dark: Boolean) {
    val context = LocalContext.current
    val progress = remember { LocalProgress(context) }
    val store = remember { CatalogueDistant(context) }
    val portee = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    var feteSerie by remember { mutableStateOf<Int?>(null) }
    var etincelles by remember { mutableIntStateOf(0) }
    var confettisDefi by remember { mutableIntStateOf(0) }
    var serieCelebree by remember { mutableStateOf(progress.serie) }
    var defiOuvert by remember { mutableStateOf(false) }
    var annonce by remember { mutableStateOf(store.annonce) }
    var documentsCharges by remember { mutableStateOf(store.documents) }
    var versionContenu by remember { mutableStateOf(store.contentVersion) }
    var pools by remember { mutableStateOf<PoolsChapitre?>(null) }
    var flashOuvert by remember { mutableStateOf(false) }
    var marathonOuvert by remember { mutableStateOf(false) }
    var mesAuto by remember { mutableStateOf(false) }
    var autoNotion by remember { mutableStateOf<String?>(null) }
    var autoFichiers by remember { mutableStateOf<List<ExerciseFile>>(emptyList()) }
    var drill by remember { mutableStateOf<GroupeAuto?>(null) }
    var drillNiveau by remember { mutableStateOf("6e") }
    var revoir by remember { mutableStateOf<Exercise?>(null) }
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
    var missingList by remember { mutableStateOf<List<Exercise>>(emptyList()) }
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
    fun back() {
        when {
            feteSerie != null -> feteSerie = null
            revoir != null -> revoir = null
            drill != null -> drill = null
            autoNotion != null -> autoNotion = null
            mesAuto -> mesAuto = false
            flashOuvert -> flashOuvert = false
            marathonOuvert -> marathonOuvert = false
            showSettings -> showSettings = false
            showProgress -> showProgress = false
            video != null -> video = null
            exercise != null -> exercise = null
            course != null -> course = null
            topic != null -> topic = null
            chapter != null -> chapter = null
            level != null -> level = null
        }
    }
    BackHandler(enabled = feteSerie != null || revoir != null || drill != null || autoNotion != null || mesAuto || flashOuvert || marathonOuvert || showSettings || showProgress || video != null || exercise != null || course != null || topic != null || chapter != null || level != null) { back() }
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
    // Extras du site, puis mise à jour du catalogue à l'ouverture et à chaque retour dans l'app.
    LaunchedEffect(Unit) {
        annonce = store.annonce
        documentsCharges = store.documents
        versionContenu = store.contentVersion
        portee.launch {
            store.reloadRemote()
            annonce = store.annonce
            documentsCharges = store.documents
            versionContenu = store.contentVersion
        }
    }
    val cycleVie = LocalLifecycleOwner.current
    DisposableEffect(cycleVie) {
        val observateur = LifecycleEventObserver { _, evenement ->
            if (evenement == Lifecycle.Event.ON_RESUME) {
                portee.launch {
                    store.reloadRemote()
                    annonce = store.annonce
                    documentsCharges = store.documents
                    versionContenu = store.contentVersion
                }
            }
        }
        cycleVie.lifecycle.addObserver(observateur)
        onDispose { cycleVie.lifecycle.removeObserver(observateur) }
    }
    LaunchedEffect(retry) {
        loading = true
        try { val catalog = fetchChapters(store); chapters = catalog.chapters; files = catalog.files; error = false } catch (_: Exception) { error = true }
        loading = false
    }
    LaunchedEffect(topic, chapter) {
        val t = topic; val c = chapter
        if (t != null && c != null) {
            exercisesLoading = true; exercisesError = false
            try {
                val matched = files.filter { it.level == c.level && canonical(it.chapter) == canonical(c.title) }
                val all = fetchExercises(store, matched, t.title)
                exercises = all.filter { isSupportedExercise(it) }
                courses = all.filter { isSimpleCourse(context, it) }
                missingList = all.filter { !isSupportedExercise(it) && !isSimpleCourse(context, it) }
            } catch (_: Exception) { exercisesError = true }
            exercisesLoading = false
        }
    }
    // Les réserves du chapitre : questions flash, marathon, notions d'automatismes.
    LaunchedEffect(chapter, files) {
        val c = chapter
        if (c != null) {
            val matched = files.filter { it.level == c.level && canonical(it.chapter) == canonical(c.title) }
            pools = try { chargerPoolsChapitre(store, c, matched) } catch (_: Exception) { null }
        } else pools = null
    }
    LaunchedEffect(level, chapters, files) {
        val l = level ?: return@LaunchedEffect
        if (mesAuto && autoFichiers.isEmpty()) {
            autoFichiers = files.filter { f -> chapters.any { it.level == l.id && canonical(it.title) == canonical(f.chapter) && canonChapitre(it.title).contains("automatisme") } }
        }
    }
    Box(Modifier.fillMaxSize()) {
        SiteFond(dark, apparence.motif, apparence.palette, Accents.par(apparence.accent).couleur(dark), Modifier.fillMaxSize())
    Scaffold(containerColor = Color.Transparent, bottomBar = {
        NavigationBar {
            NavigationBarItem(selected = !showProgress && !showSettings, onClick = { showProgress = false; showSettings = false }, icon = { Icon(Icons.Default.Home, null) }, label = { Text("Accueil") })
            NavigationBarItem(selected = showProgress, onClick = { showProgress = true; showSettings = false }, icon = { Icon(Icons.Default.Person, null) }, label = { Text("Mon espace") })
            NavigationBarItem(selected = showSettings, onClick = { showSettings = true; showProgress = false }, icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Réglages") })
        }
    }, topBar = {
        TopAppBar(title = { Text(when {
            revoir != null -> "Exercice"
            drill != null -> "Automatisme"
            autoNotion != null || mesAuto -> "Mes automatismes"
            flashOuvert -> "Questions flash"
            marathonOuvert -> "Marathon"
            showSettings -> "Réglages"
            showProgress -> "Mon espace"
            video != null -> "Vidéo"
            exercise != null -> "Exercice"
            course != null -> "Cours"
            else -> topic?.title ?: chapter?.title ?: level?.label ?: "Quart d’Heure Maths"
        }) },
            navigationIcon = { if (revoir != null || drill != null || autoNotion != null || mesAuto || flashOuvert || marathonOuvert || level != null || showProgress || showSettings) IconButton(onClick = { back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") } },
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
            revoir != null -> NativeExercise(revoir!!, progress, dark, Modifier.padding(padding))
            drill != null -> AutomatismDrillView(drill!!.titre, drill!!.palier, drillNiveau, drill!!.records, files, store, progress, Accents.par(apparence.accent), dark) { e -> revoir = null; exercise = e }
            autoNotion != null -> AutoNotionView(autoNotion!!, autoFichiers, store, level?.id ?: "6e", progress, Accents.par(apparence.accent), dark) { groupe -> drillNiveau = level?.id ?: "6e"; drill = groupe }
            mesAuto -> MesAutoNiveauView(level ?: levels[0], store, autoFichiers, progress, Accents.par(apparence.accent), dark) { groupe -> drillNiveau = level?.id ?: "6e"; drill = groupe }
            flashOuvert && pools != null -> FlashSeriesView(chapter!!.title, pools!!.flash, progress, Accents.par(apparence.accent), dark) { e -> exercise = e }
            marathonOuvert && pools != null -> MarathonView(chapter!!.title, pools!!.marathon, progress, Accents.par(apparence.accent), dark) { e -> exercise = e }
            showSettings -> SettingsContent(apparence, progress, dark, Modifier.padding(padding))
            showProgress -> EspaceContent(progress, apparence, dark, chapters, files, store, Modifier.padding(padding),
                onOuvrirFavori = { saved -> level = levels.firstOrNull { it.id == saved.level }; chapter = saved; topic = null; video = null; exercise = null; course = null; showProgress = false },
                onOuvrirRevoir = { e -> revoir = e },
                onOuvrirVideo = { id -> video = id },
                onEffacer = { confirmReset = true })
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
            exercise != null -> NativeExercise(exercise!!, progress, dark, Modifier.padding(padding))
            topic != null -> {
                val estAuto = estNotionAuto(topic!!.title)
                if (estAuto) {
                    AutoNotionView(topic!!.title, files.filter { it.level == (level?.id ?: chapter?.level ?: "6e") && canonical(it.chapter) == canonical(chapter?.title ?: "") }, store, level?.id ?: "6e", progress, Accents.par(apparence.accent), dark) { groupe -> drillNiveau = level?.id ?: "6e"; drill = groupe }
                } else {
                    NotionContent(progress, apparence, dark, topic!!, chapter, exercises, courses, missingList, exercisesLoading, exercisesError,
                        onOuvrirExercice = { e -> exercise = e },
                        onOuvrirCours = { c -> course = c })
                }
            }
            chapter != null -> {
                val fichiersDuChapitre = files.filter { it.level == chapter!!.level && canonical(it.chapter) == canonical(chapter!!.title) }
                val documents = documentsCharges.filter { it.niveau == chapter!!.level && canonChapitre(it.chapitre) == canonChapitre(chapter!!.title) }
                val voisins = chapters.filter { it.level == chapter!!.level }
                val rangVoisin = voisins.indexOfFirst { it.id == chapter!!.id }
                LazyColumn(contentPadding = padding) {
                    item { Box(Modifier.padding(16.dp)) { AppHero(chapter!!.title, "${chapter!!.level} · ${chapter!!.section}", Accents.par(apparence.accent)) } }
                    if (pools != null && pools!!.flash.isNotEmpty()) item {
                        CarteLigne("⚡", "Questions flash du chapitre", "Une série de 5, nouvelle à chaque fois", Accents.par(apparence.accent), dark) { flashOuvert = true }
                    }
                    if (pools != null && pools!!.marathon.isNotEmpty()) item {
                        CarteLigne("🏁", "Marathon du chapitre", "10 exercices mélangés, jusqu'au bout", Accents.par(apparence.accent), dark) { marathonOuvert = true }
                    }
                    if (pools != null && pools!!.notionsAuto.isNotEmpty()) {
                        for (notionAuto in pools!!.notionsAuto) item {
                            CarteLigne("🎒", "Mes automatismes · $notionAuto", "Les réflexes du chapitre, en séries de 5", Accents.par(apparence.accent), dark) {
                                autoFichiers = fichiersDuChapitre
                                autoNotion = notionAuto
                            }
                        }
                    }
                    if (documents.isNotEmpty()) {
                        item { Text("Les documents", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
                        for (doc in documents) item {
                            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), shape = RoundedCornerShape(16.dp)) {
                                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("📄", fontSize = 20.sp)
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(doc.nom, style = MaterialTheme.typography.titleSmall)
                                        Text((doc.categorie ?: "Document") + " · sur le site, avec un compte", style = MaterialTheme.typography.bodySmall)
                                    }
                                    Spacer(Modifier.weight(1f))
                                    Text("🔒", fontSize = 14.sp)
                                }
                            }
                        }
                    }
                    item { Text("Les notions du chapitre", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
                    items(chapter!!.topics) { itemTopic ->
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                            TextButton(onClick = { topic = itemTopic }) { Text(itemTopic.title, style = MaterialTheme.typography.titleMedium) }
                            itemTopic.videos.forEachIndexed { index, url -> youtubeId(url)?.let { id ->
                                TextButton(onClick = { progress.marquerVideoVue(id); video = id }) {
                                    Text((if (progress.videosVues.contains(id)) "✓ " else "▶  ") + "Vidéo ${index + 1}")
                                }
                            } }
                        }
                        HorizontalDivider()
                    }
                    if (rangVoisin >= 0) item {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (rangVoisin > 0) OutlinedButton(onClick = { chapter = voisins[rangVoisin - 1]; topic = null }, modifier = Modifier.weight(1f)) { Text("← Précédent") }
                            if (rangVoisin + 1 < voisins.size) OutlinedButton(onClick = { chapter = voisins[rangVoisin + 1]; topic = null }, modifier = Modifier.weight(1f)) { Text("Suivant →") }
                        }
                    }
                    item { Text("Une partie des cours et des exercices est disponible. La progression est enregistrée uniquement sur cet appareil.", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
                }
            }
            level != null -> {
                val chapitresAuto = chapters.filter { it.level == level!!.id && canonChapitre(it.title).contains("automatisme") }
                LazyColumn(contentPadding = padding) {
                    val fait = progress.defiReussiAujourdhui(level!!.id)
                    val acc = Accents.par(apparence.accent)
                    item {
                        Card(onClick = { defiOuvert = true }, modifier = Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(24.dp)) {
                            Row(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(acc.heroHaut(), acc.heroBas()))).padding(18.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(if (fait) "🏆 Défi réussi !" else "🎯 Défi du jour", color = Color.White, style = MaterialTheme.typography.titleMedium)
                                    Text(if (fait) "Le problème du jour est résolu — à demain !" else "Un problème original t'attend, le même pour tout le monde", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                                }
                                Text("→", color = Color.White, style = MaterialTheme.typography.titleLarge)
                            }
                        }
                    }
                    if (chapitresAuto.isNotEmpty()) item {
                        CarteLigne("🎒", "Mes automatismes de ${level!!.label}", "Les réflexes du niveau, chapitre par chapitre", acc, dark) {
                            level = level
                            autoFichiers = files.filter { f -> chapitresAuto.any { canonical(it.title) == canonical(f.chapter) } }
                            mesAuto = true
                        }
                    }
                    item {
                        OutlinedTextField(value = search, onValueChange = { search = it }, label = { Text("Rechercher un chapitre") },
                            singleLine = true, modifier = Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(20.dp))
                    }
                    val allInLevel = chapters.filter { it.level == level!!.id && !canonChapitre(it.title).contains("automatisme") }
                    val filtered = allInLevel.filter { it.title.contains(search, ignoreCase = true) || it.section.contains(search, ignoreCase = true) }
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
                    item { CarteSurprise(chapters.filter { it.level == level!!.id && !canonChapitre(it.title).contains("automatisme") }, files) { c, t2 ->
                        level = level; chapter = c; topic = Topic(t2, emptyList())
                    } }
                }
            }
            else -> {
                val salutation = when (java.time.LocalTime.now().hour) {
                    in 5..11 -> "Bonjour ☀️"
                    in 12..17 -> "Bon après-midi 🌤"
                    in 18..22 -> "Bonsoir 🌙"
                    else -> "Il est tard 🦉"
                }
                LazyColumn(contentPadding = padding) {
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
                            val accueil = Accents.par(apparence.accent)
                            val heroColors = listOf(accueil.accueilHaut(dark), accueil.accueilBas(dark))
                            Card(modifier = Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(24.dp)) {
                                Column(Modifier.fillMaxWidth().background(androidx.compose.ui.graphics.Brush.linearGradient(heroColors)).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Image(painterResource(R.drawable.site_logo), "Logo Le Quart d’Heure Maths", modifier = Modifier.size(74.dp))
                                    Spacer(Modifier.height(10.dp))
                                    Text(salutation, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                                    Text("Le Quart d’Heure Maths", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                                    Spacer(Modifier.height(8.dp))
                                    Text("Vidéos courtes, exercices interactifs et progressifs, suivi de tes progrès.", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                                }
                            }
                        }
                        // Bandeau « Quoi de neuf ? » : le texte vient du site, la croix le fait disparaître.
                        val annonceVisible = annonce != null && !progress.annonceVue(annonce!!.id)
                        if (annonceVisible) item {
                            val a = annonce!!
                            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = RoundedCornerShape(22.dp)) {
                                Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFFFFF5E0), Color(0xFFFFEBCC)))).padding(18.dp)) {
                                    Row(verticalAlignment = Alignment.Top) {
                                        Text("📣", fontSize = 26.sp)
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Text("QUOI DE NEUF ?", style = MaterialTheme.typography.labelLarge, color = Color(0xFF8C4A05), fontWeight = FontWeight.Bold)
                                                a.date?.let { Text("$it", style = MaterialTheme.typography.labelSmall, color = Color(0xFF8C4A05).copy(alpha = 0.7f)) }
                                            }
                                            Text(a.texte, style = MaterialTheme.typography.bodyMedium)
                                            if (!a.lien.isNullOrEmpty()) TextButton(onClick = { uriHandler.openUri(a.lien) }) {
                                                Text(a.lienTexte?.ifEmpty { null } ?: "En savoir plus", color = Color(0xFF8C4A05), fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        TextButton(onClick = { progress.marquerAnnonceVue(a.id) }) { Text("✕") }
                                    }
                                }
                            }
                        }
                        // REPRENDRE : le dernier chapitre consulté.
                        progress.lastChapter?.let { dernierID ->
                            chapters.firstOrNull { it.id == dernierID }?.let { reprendre ->
                                item {
                                    Card(onClick = { level = levels.firstOrNull { it.id == reprendre.level }; chapter = reprendre }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), shape = RoundedCornerShape(20.dp)) {
                                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Box(Modifier.size(50.dp).background(Brush.linearGradient(listOf(Accents.par(apparence.accent).heroHaut(), Accents.par(apparence.accent).heroBas())), RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                                                Text("🔖", fontSize = 22.sp)
                                            }
                                            Spacer(Modifier.width(14.dp))
                                            Column {
                                                Text("REPRENDRE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                                Text(reprendre.title, style = MaterialTheme.typography.titleMedium)
                                                Text("${reprendre.level} · ${reprendre.section}", style = MaterialTheme.typography.bodySmall)
                                            }
                                            Spacer(Modifier.weight(1f))
                                            Text("→", color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                        }
                        // TON NIVEAU : chips mémorisées, mises en avant dès l'accueil.
                        item {
                            Column(Modifier.padding(horizontal = 16.dp)) {
                                Text("TON NIVEAU", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                                    levels.forEach { niveau ->
                                        val choisi2 = progress.niveauPrefere == niveau.id
                                        Surface(shape = RoundedCornerShape(50), color = if (choisi2) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                                            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
                                            onClick = { progress.definirNiveauPrefere(niveau.id); if (apparence.haptics) retourTactile(context) }) {
                                            Text(niveau.id, Modifier.padding(horizontal = 14.dp, vertical = 8.dp), fontWeight = FontWeight.Bold,
                                                color = if (choisi2) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                                        }
                                    }
                                }
                            }
                        }
                        listOf("Collège" to levels.take(4), "Lycée" to levels.drop(4)).forEach { (heading, group) ->
                            item { Text(heading, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) }
                            items(group) { l ->
                                val groupColor = Accents.par(apparence.accent).heroHaut()
                                val count = chapters.count { it.level == l.id }
                                val notions = chapters.filter { it.level == l.id }.sumOf { it.topics.size }
                                val videos = chapters.filter { it.level == l.id }.sumOf { c -> c.topics.sumOf { t -> t.videos.count { youtubeId(it) != null } } }
                                Card(onClick = {
                                    if (progress.niveauPrefere != l.id) progress.definirNiveauPrefere(l.id)
                                    level = l
                                }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
                                    shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                    Row(Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(Modifier.size(48.dp).background(groupColor, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                                                Text(l.label.take(1), color = Color.White, style = MaterialTheme.typography.titleLarge)
                                            }
                                            Spacer(Modifier.width(14.dp))
                                            Column {
                                                Text(l.label, style = MaterialTheme.typography.titleMedium)
                                                Text(if (count == 0) "Bientôt" else "$count chapitres", style = MaterialTheme.typography.bodySmall)
                                            }
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text("→", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge)
                                            Text(levelInfoLine(videos, notions), style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }
                        item { Text("Le catalogue se met à jour automatiquement. Les vidéos nécessitent une connexion Internet ; tes progrès restent sur cet appareil.", modifier = Modifier.padding(20.dp), style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
    }
            Confettis(confettisDefi, 45, Modifier.fillMaxSize())
        feteSerie?.let { jours -> FeteSerie(jours, Accents.par(apparence.accent), dark) { feteSerie = null } }
    }
    if (confirmReset) AlertDialog(onDismissRequest = { confirmReset = false }, title = { Text("Effacer la progression ?") },
        text = { Text("Cette action efface les résultats enregistrés sur cet appareil.") },
        confirmButton = { TextButton(onClick = { progress.reset(); confirmReset = false }) { Text("Effacer") } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Annuler") } })
    if (defiOuvert && level != null) DefiDialog(level!!, progress, Accents.par(apparence.accent), onReussi = { confettisDefi++ }) { defiOuvert = false }
}

// Texte : formules KaTeX s'il y a des $, texte simple sinon (comme l'iOS).
@Composable internal fun MathOuTexte(texte: String, dark: Boolean) {
    if (contientMaths(texte)) MathText(deprotegerMath(texte), dark, MaterialTheme.colorScheme.onSurface)
    else Text(readableCourse(texte), style = MaterialTheme.typography.titleMedium)
}


internal fun levelInfoLine(videos: Int, notions: Int): String {
    val parts = mutableListOf<String>()
    if (videos > 0) parts.add("$videos vidéo${if (videos > 1) "s" else ""}")
    if (notions > 0) parts.add("$notions notion${if (notions > 1) "s" else ""}")
    return parts.joinToString(" · ")
}

// Carte générique avec emoji, utilisée par les chapitres et les niveaux.
@Composable internal fun CarteLigne(emoji: String, titre: String, sousTitre: String, accent: AccentData, dark: Boolean, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).background(accent.couleur(dark).copy(alpha = 0.12f), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                Text(emoji, fontSize = 22.sp)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(titre, style = MaterialTheme.typography.titleMedium)
                Text(sousTitre, style = MaterialTheme.typography.bodySmall)
            }
            Text("→", color = accent.couleur(dark))
        }
    }
}

// 🎲 Carte « Surprend-moi » : une notion au hasard dans ce niveau.
@Composable internal fun CarteSurprise(chapitres: List<Chapter>, files: List<ExerciseFile>, onOuvrir: (Chapter, String) -> Unit) {
    var cible by remember { mutableStateOf<Pair<Chapter, String>?>(null) }
    LaunchedEffect(cible) {
        val paire = cible ?: return@LaunchedEffect
        cible = null
        onOuvrir(paire.first, paire.second)
    }
    Card(onClick = {
        for (chapter in chapitres.shuffled()) {
            val fichiers = files.filter { it.level == chapter.level && canonical(it.chapter) == canonical(chapter.title) }
            if (fichiers.isEmpty()) continue
            for (topic in chapter.topics.filter { !estNotionAuto(it.title) }.shuffled()) {
                cible = Pair(chapter, topic.title)
                return@Card
            }
        }
        }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(50.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
                Text("🎲", fontSize = 24.sp)
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text("Surprend-moi", style = MaterialTheme.typography.titleMedium)
                Text("Une notion au hasard", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

// Carte d'un exercice dans une notion : numérotée, avec son état (comme le site).
@Composable internal fun CarteExerciceNotion(exercise: Exercise, numero: Int, progress: LocalProgress, accent: AccentData, dark: Boolean, onOuvrir: (Exercise) -> Unit) {
    if (isSupportedExercise(exercise)) {
        val etat = progress.state(exercise.source + "|" + exercise.identity.ifEmpty { exerciseKey(exercise) })
        Card(onClick = { onOuvrir(exercise) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).background(accent.couleur(dark).copy(alpha = 0.12f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Text("$numero", fontWeight = FontWeight.Bold, color = accent.couleur(dark))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Exercice $numero", style = MaterialTheme.typography.titleSmall)
                    Text(if (etat.second) "Réussi ✓" else if (etat.first > 0) "Déjà essayé" else "À découvrir",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (etat.second) Color(0xFF16A34A) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                }
                Text(if (etat.second) "✓" else "→", color = if (etat.second) Color(0xFF16A34A) else accent.couleur(dark))
            }
        }
    } else {
        CarteConsultation(ExerciseRecord(exercise, exercise.source, exercise.identity.ifEmpty { exerciseKey(exercise) }), accent, dark)
    }
}

// La vue d'une notion : cours pas à pas, puis les paliers 🌱 🏃 🏆 🛠 (comme le site).
@Composable internal fun NotionContent(
    progress: LocalProgress, apparence: Apparence, dark: Boolean, topic: Topic, chapitre: Chapter?,
    exercises: List<Exercise>, courses: List<Exercise>, missingList: List<Exercise>,
    exercisesLoading: Boolean, exercisesError: Boolean,
    onOuvrirExercice: (Exercise) -> Unit, onOuvrirCours: (Exercise) -> Unit
) {
    val accent = Accents.par(apparence.accent)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Les résultats sont enregistrés sur cet appareil uniquement ; ils ne sont pas synchronisés avec le site.", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
        if (exercisesLoading) item { CircularProgressIndicator(Modifier.padding(16.dp)) }
        else if (exercisesError) item { Text("Impossible de charger les exercices inclus dans l’application.", modifier = Modifier.padding(16.dp)) }
        else {
            val tout = exercises + missingList
            if (courses.isNotEmpty()) {
                item { Text("📖 Le cours pas à pas", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(vertical = 6.dp)) }
                items(courses.size) { index ->
                    Card(onClick = { onOuvrirCours(courses[index]) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                        Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(44.dp).background(accent.couleur(dark).copy(alpha = 0.10f), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                                Text("📖", fontSize = 20.sp)
                            }
                            Spacer(Modifier.width(13.dp))
                            Column {
                                Text("Le cours pas à pas", style = MaterialTheme.typography.titleMedium)
                                Text("Étape ${index + 1}", style = MaterialTheme.typography.bodySmall)
                            }
                            Spacer(Modifier.weight(1f))
                            Text("→", color = accent.couleur(dark))
                        }
                    }
                }
            }
            val comptes = tout.filter { !horsCompte(it) }.size
            if (tout.isNotEmpty()) item { Text("S’entraîner · $comptes exercice${if (comptes > 1) "s" else ""}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(vertical = 6.dp)) }
            if (tout.isEmpty() && courses.isEmpty()) item { Text("La vidéo de cette notion arrive bientôt.", modifier = Modifier.padding(16.dp)) }
            val paliers = listOf(
                Triple("🌱", "Palier 1 · Je démarre", tout.filter { it.palier == "1" || it.palier == null || it.palier == "" }),
                Triple("🏃", "Palier 2 · Je progresse", tout.filter { it.palier == "2" }),
                Triple("🏆", "Palier 3 · Je vais plus loin", tout.filter { it.palier == "3" }),
                Triple("🛠", "Renforcement", tout.filter { it.palier == "R" })
            )
            for ((badge, titre, records) in paliers) {
                if (records.isEmpty()) continue
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(badge, fontSize = 18.sp)
                        Spacer(Modifier.width(8.dp))
                        Text(titre, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.weight(1f))
                        Text("${records.size}", fontWeight = FontWeight.Bold, color = accent.couleur(dark))
                    }
                }
                items(records.size) { index ->
                    CarteExerciceNotion(records[index], index + 1, progress, accent, dark, onOuvrirExercice)
                }
            }
            if (missingList.isNotEmpty()) item { Text("Certains exercices s'affichent en lecture : leurs interactions arrivent bientôt.", modifier = Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall) }
            item { Text("Progression enregistrée sur cet appareil, sans synchronisation avec le site.", modifier = Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall) }
        }
    }
}

// Mon espace : tuiles, semaine, par domaine, à revoir, vidéos vues (comme l'iOS).
@Composable internal fun EspaceContent(
    progress: LocalProgress, apparence: Apparence, dark: Boolean,
    chapters: List<Chapter>, files: List<ExerciseFile>, store: CatalogueDistant,
    modifier: Modifier = Modifier,
    onOuvrirFavori: (Chapter) -> Unit, onOuvrirRevoir: (Exercise) -> Unit,
    onOuvrirVideo: (String) -> Unit, onEffacer: () -> Unit
) {
    val accent = Accents.par(apparence.accent)
    val context = LocalContext.current
    var aRevoir by remember { mutableStateOf<List<Exercise>>(emptyList()) }
    var domaines by remember { mutableStateOf<List<Triple<String, Int, Int>>>(emptyList()) }
    var videosListees by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    LaunchedEffect(progress.revision, files.size) {
        val resultat = withContext(Dispatchers.IO) {
            val revoirs = mutableListOf<Exercise>()
            val dispoParSection = mutableMapOf<String, Int>()
            val resoluParSection = mutableMapOf<String, Int>()
            for (file in files) {
                val brut = store.exerciseData(file.name) ?: continue
                val originals = runCatching {
                    val json = org.json.JSONObject(String(brut, Charsets.UTF_8)).getJSONArray("exercices")
                    (0 until json.length()).map { i -> json.getJSONObject(i).let { e ->
                        Exercise(e.getString("sousPartie"), e.getString("type"), e.getString("enonce"), e.getString("reponse"),
                            e.getString("choix"), e.getString("correction"), e.getString("image"), e.getString("variables"), e.getString("figure"), e.getString("aide"),
                            e.optString("ref", ""), file.name, e.getString("tolerance"), "", emptyList(), e.optString("palier", "").ifEmpty { null })
                    } }
                }.getOrDefault(emptyList())
                val keyCounts = originals.groupingBy(::exerciseKey).eachCount()
                originals.forEachIndexed { index, ex ->
                    val identity = ex.identity.ifEmpty {
                        val key = exerciseKey(ex)
                        if ((keyCounts[key] ?: 0) > 1) "$key-$index" else key
                    }
                    val cle = ex.source + "|" + identity
                    val etat = progress.state(cle)
                    if (isSupportedExercise(ex) && !horsCompte(ex)) {
                        dispoParSection[file.chapter] = (dispoParSection[file.chapter] ?: 0) + 1
                        if (etat.second) resoluParSection[file.chapter] = (resoluParSection[file.chapter] ?: 0) + 1
                    }
                    if (etat.first > 0 && !etat.second && isSupportedExercise(ex)) revoirs.add(ex)
                }
            }
            val domaines2 = dispoParSection.keys.sorted().map { section ->
                Triple(section, resoluParSection[section] ?: 0, dispoParSection[section] ?: 0)
            }
            val videos = mutableListOf<Pair<String, String>>()
            for (c in chapters) {
                var numero = 0
                for (t in c.topics) for (v in t.videos) {
                    youtubeId(v)?.let { id ->
                        numero++
                        if (progress.videosVues.contains(id)) videos.add(Pair("$numero. ${t.title}", c.title))
                    }
                }
            }
            Triple(revoirs, domaines2, videos)
        }
        aRevoir = resultat.first
        domaines = resultat.second
        videosListees = resultat.third
    }
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { AppHero("Mon espace", "Retrouve tes favoris et tes progrès.", accent) }
        item { Text("Mes favoris", style = MaterialTheme.typography.titleLarge) }
        val favoriteChapters = chapters.filter { progress.isFavorite(it.id) }
        if (favoriteChapters.isEmpty()) item {
            Card(Modifier.fillMaxWidth()) { Text("Ajoute un chapitre à tes favoris pour le retrouver ici.", Modifier.padding(18.dp)) }
        }
        items(favoriteChapters) { saved ->
            Card(onClick = { onOuvrirFavori(saved) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(18.dp)) { Text(saved.title, style = MaterialTheme.typography.titleMedium); Text("${saved.level} · ${saved.section}", style = MaterialTheme.typography.bodySmall) }
            }
        }
        item { Text("Mon compte", style = MaterialTheme.typography.titleLarge) }
        item { Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(18.dp)) { Text("Compte élève", style = MaterialTheme.typography.titleMedium); Text("La connexion avec un code élève et la synchronisation avec le site ne sont pas encore disponibles dans l’application.") } } }
        item { Text("Ma progression", style = MaterialTheme.typography.titleLarge) }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TuileProgress("${progress.solvedCount}", "Exercices réussis", Modifier.weight(1f))
                TuileProgress("${progress.videosVues.size}", "Vidéos vues", Modifier.weight(1f))
                TuileProgress("${progress.attemptCount}", "Tentatives", Modifier.weight(1f))
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TuileProgress("${progress.serie}", if (progress.serie > 1) "Jours d’affilée 🔥" else "Jour d’affilée 🔥", Modifier.weight(1f))
                TuileProgress("${progress.defisJours.size}", "Défis réussis 🎯", Modifier.weight(1f))
                TuileProgress("${progress.exosAujourdhui}", "Réussis aujourd’hui", Modifier.weight(1f))
            }
        }
        item { Text("Cette semaine", style = MaterialTheme.typography.titleLarge) }
        item {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                Row(Modifier.padding(17.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    val lettres = listOf("L", "M", "M", "J", "V", "S", "D")
                    for (i in 0..6) {
                        val date = LocalDate.now().minusDays((6 - i).toLong())
                        val nombre = progress.jour(date.toString())
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(lettres[(date.dayOfWeek.value - 1) % 7], style = MaterialTheme.typography.labelSmall,
                                color = if (i == 6) accent.couleur(dark) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), fontWeight = FontWeight.Bold)
                            Box(Modifier.size(30.dp).background(
                                accent.couleur(dark).copy(alpha = if (nombre > 0) minOf(0.22f + nombre * 0.14f, 0.92f) else 0.08f),
                                RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
                                if (nombre > 0) Text("$nombre", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
                                    color = if (nombre > 3) Color.White else accent.couleur(dark))
                            }
                        }
                    }
                }
            }
        }
        if (domaines.isNotEmpty()) {
            item { Text("Par domaine", style = MaterialTheme.typography.titleLarge) }
            item {
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        for ((section, reso, dispo) in domaines) {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(section, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                    Text("$reso/$dispo", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                }
                                LinearProgressIndicator(
                                    progress = { if (dispo > 0) reso.toFloat() / dispo else 0f },
                                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                    color = accent.couleur(dark), trackColor = accent.couleur(dark).copy(alpha = 0.15f)
                                )
                            }
                        }
                    }
                }
            }
        }
        item {
            Text("Ces résultats restent sur cet appareil ; ils ne sont pas synchronisés avec le site.", modifier = Modifier.padding(4.dp), style = MaterialTheme.typography.bodySmall)
        }
        item { Text("À revoir", style = MaterialTheme.typography.titleLarge) }
        if (aRevoir.isEmpty()) item {
            Card(Modifier.fillMaxWidth()) { Text("Aucun exercice à revoir : continue comme ça !", Modifier.padding(18.dp)) }
        } else {
            items(aRevoir.take(12)) { ex ->
                Card(onClick = { onOuvrirRevoir(ex) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                    Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).background(Color(0xFFFAbf26).copy(alpha = 0.18f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                            Text("↻", fontSize = 20.sp, color = Color(0xFFB87208))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(ex.topic.ifEmpty { "Exercice à revoir" }, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                            Text(ex.source, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
                        Text("→", color = Color(0xFFB87208))
                    }
                }
            }
            item { Text("Les exercices déjà essayés sans succès, pour les retenter quand tu veux.", modifier = Modifier.padding(4.dp), style = MaterialTheme.typography.bodySmall) }
        }
        if (videosListees.isNotEmpty()) {
            item { Text("Mes vidéos vues", style = MaterialTheme.typography.titleLarge) }
            items(videosListees.take(10)) { (titre, chapitre) ->
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                    Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).background(Color(0xFFD93845).copy(alpha = 0.1f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                            Text("▶", fontSize = 18.sp, color = Color(0xFFD93845))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(titre, style = MaterialTheme.typography.titleSmall)
                            Text(chapitre, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        item { TextButton(onClick = onEffacer) { Text("Effacer ma progression", color = MaterialTheme.colorScheme.error) } }
    }
}

@Composable internal fun TuileProgress(valeur: String, titre: String, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(valeur, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(titre, style = MaterialTheme.typography.bodySmall, maxLines = 2)
        }
    }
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

@Composable private fun SettingsContent(apparence: Apparence, progress: LocalProgress, dark: Boolean, modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    var legal by remember { mutableStateOf<String?>(null) }
    var versionContenu by remember { mutableStateOf("") }
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "—" }.getOrDefault("—") }
    var rappelActif by remember { mutableStateOf(RappelsQuotidiens.actif(context)) }
    var rappelHeure by remember { mutableIntStateOf(RappelsQuotidiens.heure(context)) }
    var rappelRefuse by remember { mutableStateOf(false) }
    val demandeNotification = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { accorde ->
        if (accorde) { RappelsQuotidiens.planifier(context, rappelHeure); rappelActif = true } else rappelRefuse = true
    }
    LaunchedEffect(Unit) { versionContenu = CatalogueDistant(context).contentVersion }
    fun basculerRappel() {
        if (rappelActif) { RappelsQuotidiens.annuler(context); rappelActif = false }
        else {
            if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                demandeNotification.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else { RappelsQuotidiens.planifier(context, rappelHeure); rappelActif = true }
        }
    }
    LazyColumn(modifier = modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { AppHero("À ta façon", "Personnalise ton expérience sur cet appareil.", Accents.par(apparence.accent)) }
        item { Text("Thème", style = MaterialTheme.typography.titleLarge) }
        item {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    listOf("automatic" to "Auto", "light" to "Clair", "dark" to "Sombre").forEach { (valeur, etiquette) ->
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (apparence.theme == valeur) MaterialTheme.colorScheme.primary else Color.Transparent,
                            onClick = { apparence.changerTheme(valeur) }
                        ) {
                            Text(etiquette, Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                fontWeight = FontWeight.Bold,
                                color = if (apparence.theme == valeur) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }
        item { Text("Couleur de l’app", style = MaterialTheme.typography.titleLarge) }
        item { Text("Trente couleurs pour personnaliser l’app.", style = MaterialTheme.typography.bodySmall) }
        items(Accents.tous.chunked(5)) { ligne ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                ligne.forEach { unAccent ->
                    val choisi = unAccent.id == apparence.accent
                    Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp))
                        .background(if (dark) Color(unAccent.dr / 255f, unAccent.dg / 255f, unAccent.db / 255f) else Color(unAccent.lr / 255f, unAccent.lg / 255f, unAccent.lb / 255f))
                        .border(if (choisi) 3.dp else 1.dp, if (choisi) MaterialTheme.colorScheme.onSurface else Color.Gray.copy(alpha = 0.4f), RoundedCornerShape(15.dp))
                        .selectable(selected = choisi, role = Role.RadioButton, onClick = { apparence.changerAccent(unAccent.id) }), contentAlignment = Alignment.Center) {
                        if (choisi) Text("✓", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item { Text("Fond des écrans", style = MaterialTheme.typography.titleLarge) }
        item { Text("1 · Le motif", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
        items(MotifsFond.tous.chunked(4)) { ligne ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                ligne.forEach { m ->
                    val choisi = m.id == apparence.motif
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(58.dp).clip(RoundedCornerShape(14.dp))
                            .background(if (m.gradient) Brush.linearGradient(listOf(PalettesFond.par(apparence.palette).base(dark), PalettesFond.par(apparence.palette).ton2(dark))) else androidx.compose.ui.graphics.SolidColor(PalettesFond.par(apparence.palette).base(dark)))
                            .border(if (choisi) 3.dp else 1.dp, if (choisi) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.4f), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                            if (choisi) Text("✓", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                        Text(m.nom, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        item { Text("2 · La couleur", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
        items(PalettesFond.tous.chunked(4)) { ligne ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                ligne.forEach { pal ->
                    val choisi = pal.id == apparence.palette
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(58.dp).clip(RoundedCornerShape(14.dp))
                            .background(pal.base(dark))
                            .border(if (choisi) 3.dp else 1.dp, if (choisi) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.4f), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                            if (choisi) Text("✓", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                        Text(pal.nom, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        item { Text("Compose ton fond : les motifs sont dessinés avec la couleur de l’app, sur la couleur choisie.", style = MaterialTheme.typography.bodySmall) }
        item { Text("Taille du texte", style = MaterialTheme.typography.titleLarge) }
        item {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    listOf("petit" to "Petit", "system" to "Système", "moyen" to "Moyen", "grand" to "Grand", "tresgrand" to "Très grand").forEach { (valeur, etiquette) ->
                        Surface(shape = RoundedCornerShape(50),
                            color = if (apparence.textSize == valeur) MaterialTheme.colorScheme.primary else Color.Transparent,
                            onClick = { apparence.changerTextSize(valeur) }) {
                            Text(etiquette, Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                fontWeight = FontWeight.Bold, fontSize = 11.sp,
                                color = if (apparence.textSize == valeur) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }
        item { Text("Icône de l’app", style = MaterialTheme.typography.titleLarge) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                listOf("hivernale" to "❄️ Hivernale", "classique" to "📘 Classique").forEach { (id, etiquette) ->
                    Surface(shape = RoundedCornerShape(14.dp),
                        color = if (apparence.icone == id) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surface,
                        border = androidx.compose.foundation.BorderStroke(1.dp, if (apparence.icone == id) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.4f)),
                        onClick = { apparence.changerIcone(id); RappelsQuotidiens.changerIcone(context, id) }) {
                        Text(etiquette, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item { Text("S’applique à l’icône de l’écran d’accueil.", style = MaterialTheme.typography.bodySmall) }
        item { Text("Affichage", style = MaterialTheme.typography.titleLarge) }
        item {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                Column {
                    LigneReglage("Formules décoratives", "Petites formules flottantes sur l’accueil", apparence.decorations) { apparence.basculer("decorations") }
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    LigneReglage("Cartes compactes", "Plus de contenu à l’écran", apparence.compact) { apparence.basculer("compact") }
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    LigneReglage("Coins arrondis", "Désactive pour des cartes aux coins nets", apparence.rounded) { apparence.basculer("rounded") }
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    LigneReglage("Ombres des cartes", "Désactive pour un rendu plus plat", apparence.shadows) { apparence.basculer("shadows") }
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    LigneReglage("Retour tactile", "Vibration à la réussite d’un exercice", apparence.haptics) { apparence.basculer("haptics") }
                }
            }
        }
        item { TextButton(onClick = { apparence.reinitialiser() }) { Text("Réinitialiser l’apparence") } }
        item { Text("Rappels", style = MaterialTheme.typography.titleLarge) }
        item {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                Column {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Rappel quotidien", style = MaterialTheme.typography.titleSmall)
                            Text(if (rappelActif) "Tous les jours à $rappelHeure h" else "Désactivé", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = rappelActif, onCheckedChange = { basculerRappel() })
                    }
                    if (rappelActif) {
                        HorizontalDivider(Modifier.padding(start = 16.dp))
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Changer l’heure", style = MaterialTheme.typography.titleSmall)
                                Text("De 16 h à 20 h, à l’heure choisie", style = MaterialTheme.typography.bodySmall)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                (16..20).forEach { h ->
                                    Surface(shape = RoundedCornerShape(50),
                                        color = if (rappelHeure == h) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        onClick = { rappelHeure = h; if (rappelActif) RappelsQuotidiens.planifier(context, h) }) {
                                        Text("$h", Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                            color = if (rappelHeure == h) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (rappelRefuse) item { Text("Autorisation refusée : active les notifications de l’app dans les réglages Android.", style = MaterialTheme.typography.bodySmall) }
        item { Text("Le site", style = MaterialTheme.typography.titleLarge) }
        item { TextButton(onClick = { uriHandler.openUri("https://lequartheuremaths.fr/") }) { Text("Ouvrir le site ↗") } }
        item { TextButton(onClick = { uriHandler.openUri("mailto:contact@lequartheuremaths.fr?subject=Retour%20sur%20l%E2%80%99application%20Android") }) { Text("Écrire un retour") } }
        item { Text("À propos", style = MaterialTheme.typography.titleLarge) }
        item { Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row { Text("Version", Modifier.weight(1f)); Text(version) }
                Row { Text("Version du contenu", Modifier.weight(1f)); Text(versionContenu.ifEmpty { "—" }) }
                Row { Text("Langue de l’interface", Modifier.weight(1f)); Text("Français") }
                TextButton(onClick = { legal = "mentions" }) { Text("Mentions légales") }
                TextButton(onClick = { legal = "privacy" }) { Text("Données personnelles") }
            }
        } }
        item { Text("Le catalogue se met à jour automatiquement quand une nouvelle version est publiée ; les images restent incluses dans l’app. Les vidéos nécessitent une connexion Internet.", style = MaterialTheme.typography.bodySmall) }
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
                Text("Le thème, la couleur, le fond, les favoris et les résultats des exercices sont conservés sur cet appareil pour personnaliser l’application et suivre tes progrès. Ils ne sont pas synchronisés avec le site. Tu peux effacer les résultats dans Mon espace et retirer chaque favori depuis son chapitre. La désinstallation efface ces données sur cet appareil.")
                Text("Vidéos et liens extérieurs", style = MaterialTheme.typography.titleMedium)
                Text("Lorsque tu ouvres une vidéo, le lecteur YouTube se connecte à ses serveurs. YouTube et Google peuvent recevoir des données techniques, notamment ton adresse IP, et utiliser des cookies ou identifiants selon leurs propres règles. L’ouverture du site utilise ton navigateur. Consulte les politiques de ces services pour connaître leurs pratiques.")
                Text("Sur le site", style = MaterialTheme.typography.titleMedium)
                Text("Le site dispose de sa propre politique de données personnelles. Certaines fonctionnalités du site utilisent notamment un code élève et des données de progression ; ces fonctionnalités ne sont pas synchronisées avec l’application.")
                Text("Tes droits et contact", style = MaterialTheme.typography.titleMedium)
                Text("Pour toute question concernant les données personnelles, contacte contact@lequartheuremaths.fr. Selon la situation, tu peux demander l’accès, la rectification ou l’effacement de tes données, ainsi que l’exercice de tes autres droits. Les parents peuvent accompagner les mineurs. Tu peux aussi adresser une réclamation à la CNIL.")
            }
        } }, confirmButton = { TextButton(onClick = { legal = null }) { Text("Fermer") } })
}

@Composable private fun LigneReglage(titre: String, detail: String, actif: Boolean, onBasculer: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(titre, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = actif, onCheckedChange = { onBasculer() })
    }
}

@Composable private fun YoutubePlayer(id: String) {
    val context = LocalContext.current
    val appId = context.packageName.lowercase()
    val html = """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"></head>
        <body style="margin:0;background:#000"><iframe title="Vidéo YouTube" width="100%" height="100%" style="position:absolute;inset:0;border:0" src="https://www.youtube-nocookie.com/embed/$id?playsinline=1" allow="encrypted-media; picture-in-picture; fullscreen" allowfullscreen></iframe></body></html>"""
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

@Composable private fun NativeExercise(exercise: Exercise, progress: LocalProgress, dark: Boolean, modifier: Modifier = Modifier) {
    var current by remember(exercise) { mutableStateOf(exercise.appliquerVariables(tirerVariables(exercise.variables))) }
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
    var expressionInput by remember(exercise) { mutableStateOf("") }
    var selectedWhy by remember(exercise) { mutableStateOf<String?>(null) }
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
    val canVerify = when (kind) { "ordre" -> arranged.size == choices.size; "associer" -> matches.size == pairs.size && pairs.indices.all { !matches[it].isNullOrEmpty() }; "completer" -> completionFields.isNotEmpty() && completionFields.all { !completed[it.index].isNullOrBlank() }; "nombre" -> plainNumber(number) != null; "vrai-faux" -> answers.size == choices.size; "expression", "factoriser" -> expressionInput.isNotEmpty(); "erreur" -> selected.isNotEmpty() && selectedWhy != null; else -> selected.isNotEmpty() }
    Box(modifier) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (illustration != null) item { Image(illustration, "Illustration de l’exercice", modifier = Modifier.fillMaxWidth().heightIn(max = 350.dp), contentScale = ContentScale.Fit) }
        item { MathOuTexte(current.prompt, dark) }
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
        if (kind == "expression" || kind == "factoriser") item {
            OutlinedTextField(value = expressionInput, onValueChange = { expressionInput = it; checked = false }, label = { Text("Ton expression") }, singleLine = true)
        }
        if (kind == "erreur") {
            item { Text("Quel est le résultat qui ne va pas ?", style = MaterialTheme.typography.titleSmall) }
            items(choices.map { it.removePrefix("*") }) { proposition ->
                Row(Modifier.fillMaxWidth()) {
                    RadioButton(selected = selected.contains(proposition), onClick = { checked = false; selected = setOf(proposition) })
                    TextButton(onClick = { checked = false; selected = setOf(proposition) }) { Text(proposition) }
                }
            }
            val why = erreurWhyOptions(current.answer)
            if (why != null) {
                item { Text("Pourquoi ?", style = MaterialTheme.typography.titleSmall) }
                items(why.first) { option ->
                    Row(Modifier.fillMaxWidth()) {
                        RadioButton(selected = selectedWhy == option, onClick = { checked = false; selectedWhy = option })
                        TextButton(onClick = { checked = false; selectedWhy = option }) { Text(option) }
                    }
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
                "expression", "factoriser" -> expressionsMathEgales(expressionInput, current.answer) == true
                "erreur" -> {
                    val marque = choices.firstOrNull { it.startsWith("*") }?.removePrefix("*")
                    val why = erreurWhyOptions(current.answer)
                    selected == setOf(marque) && why != null && selectedWhy == why.second
                }
                else -> selected == expected.toSet()
            }
            checked = true; progress.record(exercise.source + "|" + exercise.identity.ifEmpty { exerciseKey(exercise) }, wasCorrect)
            if (wasCorrect) confettis++
        }) { Text("Vérifier") } }
        if (checked) item {
            Text(if (wasCorrect) "Bonne réponse" else "Ce n’est pas encore ça", style = MaterialTheme.typography.titleMedium)
            if (contientMaths(correctionText)) MathText(deprotegerMath(correctionText), dark, MaterialTheme.colorScheme.onSurface)
            else Text(correctionText)
        }
        if (current.hint.isNotEmpty()) item {
            TextButton(onClick = { hint = !hint }) { Text(if (hint) "Masquer le coup de pouce" else "Coup de pouce") }
            if (hint) {
                if (contientMaths(current.hint)) MathText(deprotegerMath(current.hint), dark, MaterialTheme.colorScheme.onSurface)
                else Text(current.hint)
            }
        }
        if (exercise.variables.isNotEmpty()) item {
            TextButton(onClick = {
                current = exercise.appliquerVariables(tirerVariables(exercise.variables))
                selected = emptySet(); answers.clear(); completed.clear(); arranged.clear(); matches.clear(); number = ""; checked = false; hint = false; expressionInput = ""; selectedWhy = null
                shuffled = current.choices.split("|").map(String::trim).filter(String::isNotEmpty).shuffled()
            }) { Text("Autres nombres") }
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

internal fun exerciseKey(e: Exercise): String {
    val ref = e.ref.trim().lowercase(Locale.ROOT)
    if (ref.matches(Regex("[0-9a-f]{8}"))) return ref
    val text = listOf(e.type.lowercase(Locale.ROOT), e.prompt.trim(), e.choices.trim(), e.answer.trim()).joinToString("\u0001")
    var hash = 0x811c9dc5L
    for (c in text) hash = ((hash xor c.code.toLong()) * 0x01000193L) and 0xffffffffL
    return "%08x".format(hash)
}
internal fun isSimpleCourse(context: Context, e: Exercise): Boolean {
    if (!e.type.equals("cours", true) || e.variables.isNotEmpty() || e.figure.isNotEmpty()) return false
    if (e.image.isEmpty() && "[image]" in e.prompt) return false
    if (e.image.isNotEmpty()) {
        if (!e.image.matches(Regex("[A-Za-z0-9_.-]+\\.png"))) return false
        if (runCatching { context.assets.open("images/${e.image}").use { } }.isFailure) return false
    }
    return listOf("{", "\$", "<", "[arbre]").none { e.prompt.contains(it) }
}
@Composable internal fun CourseContent(exercise: Exercise, modifier: Modifier = Modifier) {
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
internal fun readableCourse(text: String): String = text.replace("[retenir]", "\nÀ retenir\n")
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
    val context = LocalContext.current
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
                    TextButton(onClick = {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, "J'ai résolu le défi du jour de ${niveau.label} ! 🎯🔥 — Quart d'Heure Maths")
                        }
                        context.startActivity(Intent.createChooser(intent, "Partager"))
                    }) { Text("Partager 🎯") }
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
        dismissButton = { if (pb != null && !dejaFait) TextButton(onClick = onFermer) { Text("Fermer") } })
}

internal class LocalProgress(context: Context) {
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
        val par = runCatching { JSONObject(daily.getString("parjour", "{}") ?: "{}") }.getOrDefault(JSONObject())
        par.put(aujourd, par.optInt(aujourd, 0) + 1)
        daily.edit().putString("jour", aujourd).putInt("exos", n).putString("parjour", par.toString()).apply()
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
    // Vidéos vues, annonce lue, dernier chapitre, niveau préféré — mêmes clés locales que l'iOS.
    private val videosPrefs = context.getSharedPreferences("local.videos.v1", Context.MODE_PRIVATE)
    private val diversPrefs = context.getSharedPreferences("local.divers.v1", Context.MODE_PRIVATE)
    var videosVues by mutableStateOf(videosPrefs.getStringSet("vues", emptySet()) ?: emptySet())
        private set
    var lastChapter by mutableStateOf(diversPrefs.getString("dernier.chapitre", "") ?: "")
        private set
    var niveauPrefere by mutableStateOf(diversPrefs.getString("niveau.prefere", null))
        private set
    fun marquerVideoVue(id: String) {
        val ensemble = videosPrefs.getStringSet("vues", emptySet())?.toMutableSet() ?: mutableSetOf()
        if (!ensemble.add(id)) return
        videosPrefs.edit().putStringSet("vues", ensemble).apply(); videosVues = ensemble
    }
    fun annonceVue(id: String): Boolean { val ignore = revision; return diversPrefs.getString("annonce.vue", "") == id }
    fun marquerAnnonceVue(id: String) { diversPrefs.edit().putString("annonce.vue", id).apply() }
    fun definirDernierChapitre(id: String) { diversPrefs.edit().putString("dernier.chapitre", id).apply(); lastChapter = id }
    fun definirNiveauPrefere(niveau: String) { diversPrefs.edit().putString("niveau.prefere", niveau).apply(); niveauPrefere = niveau }
    val defisJours: List<String> get() {
        val ignore = revision
        return (defisPrefs.getStringSet("defis", emptySet()) ?: emptySet()).mapNotNull { it.split("|").firstOrNull() }.distinct().sorted()
    }
    fun jour(date: String): Int {
        val ignore = revision
        val par = runCatching { JSONObject(daily.getString("parjour", "{}") ?: "{}") }.getOrDefault(JSONObject())
        return par.optInt(date, 0)
    }
}
