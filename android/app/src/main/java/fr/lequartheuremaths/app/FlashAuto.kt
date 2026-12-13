package fr.lequartheuremaths.app

// ⚡ Questions flash, 🏁 marathon et automatismes : portés du site via l'iOS.
// Une série de 5 à chaque fois, avec des nombres qui changent ; le marathon
// mélange 10 exercices et le score suit tes réussites enregistrées.

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

// Notions « ⚡ Automatismes » / « Questions flash » : comptées à part, comme sur le site.
internal fun estNotionAuto(label: String): Boolean =
    Regex("^\\s*(⚡\\s*)?(automatismes?\\b|questions flash)", RegexOption.IGNORE_CASE).containsMatchIn(label)

// Titre d'un automatisme : première ligne de l'énoncé, sans la Réf de cours « [cours 3ac47404] ».
internal fun titreAuto(ex: Exercise): String {
    val premiere = ex.prompt.lines().firstOrNull() ?: ""
    return premiere.replace(Regex("\\s*\\[cours\\s+[0-9a-f]{8}\\]\\s*$", RegexOption.IGNORE_CASE), "").trim()
}

internal fun refCoursAuto(ex: Exercise): String? {
    val premiere = ex.prompt.lines().firstOrNull() ?: ""
    return Regex("\\[cours\\s+([0-9a-f]{8})\\]\\s*$", RegexOption.IGNORE_CASE).find(premiere)?.groupValues?.get(1)
}

internal fun titreAutomatismeAffiche(titre: String): String =
    if (titre.startsWith("⭐")) titre.drop(1).trim() + " ⭐" else titre

// Consigne d'un automatisme : l'énoncé sans sa première ligne (le titre).
internal fun consigneAuto(ex: Exercise): String {
    val lignes = ex.prompt.split("\n")
    if (lignes.size <= 1) return ""
    return lignes.drop(1).joinToString(" ").trim()
}

internal fun libelleNiveauSuivant(id: String): String = when (id) {
    "6e" -> "5e"; "5e" -> "4e"; "4e" -> "3e"; "3e" -> "2nde"
    else -> "l’année suivante"
}

internal data class ColonneAuto(val palier: Int, val icone: String, val nom: String, val petit: String)

// Les trois colonnes d'automatismes d'un niveau, comme sur le site.
internal fun colonnesAutomatismes(niveau: String): List<ColonneAuto> = listOf(
    ColonneAuto(1, "✅", "Avant la " + niveau, "Je dois maîtriser"),
    ColonneAuto(2, "🚀", "Programme de " + niveau, "Je consolide cette année"),
    ColonneAuto(3, "🎯", "Je maîtrise la " + niveau, "Pour être prêt en " + libelleNiveauSuivant(niveau))
)

// Le cours pas à pas (palier C), le renforcement (palier R) et les notions ⚡ ne comptent pas.
internal fun horsCompte(ex: Exercise): Boolean = ex.palier == "R" || ex.palier == "C" || estNotionAuto(ex.topic)

internal fun typeLabel(type: String): String = when (type.lowercase(Locale.ROOT)) {
    "qcm" -> "QCM"; "qcm-multiple" -> "QCM multiples"; "nombre" -> "Nombre"
    "completer" -> "Compléter"; "ordre" -> "Ordre"; "associer" -> "Associer"
    "vrai-faux" -> "Vrai-faux"; "expression" -> "Expression"; "factoriser" -> "Factoriser"
    "erreur" -> "Trouve l'erreur"; "cours" -> "Cours"; else -> type.replaceFirstChar { it.uppercase(Locale.ROOT) }
}

// Chapitre « N3. Le théorème » → (code, titre), comme sur le site.
internal data class PartsChapitre(val code: String?, val titre: String)
internal fun chapterParts(title: String): PartsChapitre {
    val parts = title.split(".", limit = 2)
    if (parts.size != 2 || !Regex("^[A-Za-z][0-9]+$").containsMatchIn(parts[0])) return PartsChapitre(null, title)
    return PartsChapitre(parts[0], parts[1].trim())
}

internal data class ExerciseRecord(
    val exercise: Exercise, val source: String, val identity: String,
    val alternatives: List<VariantData> = emptyList(), val original: Exercise? = null
)

// Applique l'environnement de variables à un exercice : {a}, {a*b}… remplacés par leur valeur.
internal fun Exercise.appliquerVariables(env: Map<String, Double>): Exercise =
    if (env.isEmpty()) this else copy(
        prompt = substituerMath(prompt, env), answer = substituerMath(answer, env),
        choices = substituerMath(choices, env), correction = substituerMath(correction, env),
        image = substituerMath(image, env), hint = substituerMath(hint, env),
        tolerance = substituerMath(tolerance, env)
    )

// Comme le site : 5 questions d'exercices différents (même énoncé = même exercice), dans l'ordre du chapitre.
internal fun tirerFlash(pool: List<ExerciseRecord>): List<ExerciseRecord> {
    val melange = pool.shuffled()
    val pris = mutableListOf<ExerciseRecord>()
    val vus = mutableSetOf<String>()
    for (record in melange) {
        if (pris.size >= 5) break
        if (!vus.contains(record.exercise.topic + "\u0001" + record.exercise.prompt)) {
            vus.add(record.exercise.topic + "\u0001" + record.exercise.prompt); pris.add(record)
        }
    }
    for (record in melange) {
        if (pris.size >= 5) break
        if (pris.none { it.identity == record.identity }) pris.add(record)
    }
    val rang = pool.withIndex().associate { (i, r) -> r.identity to i }
    return pris.sortedBy { rang[it.identity] ?: 9999 }
}

// 🏁 Marathon : 10 exercices mélangés du chapitre.
internal fun tirerMarathon(pool: List<ExerciseRecord>): List<ExerciseRecord> =
    pool.shuffled().take(minOf(10, pool.size))

// Comme le site : 5 questions ; si le groupe en a moins, on complète avec celles à nombres aléatoires.
internal fun tirerDrill(groupe: List<ExerciseRecord>): List<ExerciseRecord> {
    val melange = groupe.shuffled()
    val pris = melange.take(5).toMutableList()
    val avecVariables = melange.filter { it.exercise.variables.isNotEmpty() }
    if (pris.size < 5 && avecVariables.isNotEmpty()) {
        for (k in 0 until (5 - pris.size)) pris.add(avecVariables[k % avecVariables.size])
    }
    val rang = groupe.withIndex().associate { (i, r) -> r.identity to i }
    return pris.sortedBy { rang[it.identity] ?: 9999 }
}

// ————— chargement des réserves du chapitre —————

internal data class PoolsChapitre(
    val flash: List<ExerciseRecord> = emptyList(),
    val marathon: List<ExerciseRecord> = emptyList(),
    val notionsAuto: List<String> = emptyList()
)

internal data class GroupeAuto(val notion: String, val palier: Int, val titre: String, val records: List<ExerciseRecord>)

internal fun canonChapitre(value: String): String =
    Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        .replace(Regex("[^a-z0-9]+"), "")

internal suspend fun chargerPoolsChapitre(
    store: CatalogueDistant, chapter: Chapter, files: List<ExerciseFile>
): PoolsChapitre = withContext(Dispatchers.IO) {
    val flash = mutableListOf<ExerciseRecord>()
    val marathon = mutableListOf<ExerciseRecord>()
    val notions = linkedSetOf<String>()
    val vusEnonce = mutableSetOf<String>()
    for (file in files) {
        val doc = store.exerciseData(file.name) ?: continue
        val variants = store.variantData(file.name)?.let { b ->
            runCatching {
                val o = JSONObject(String(b, Charsets.UTF_8))
                val map = mutableMapOf<Int, List<VariantData>>()
                for (cle in o.keys()) {
                    val idx = cle.toIntOrNull() ?: continue
                    val groupe = o.optJSONArray(cle) ?: continue
                    map[idx] = (0 until groupe.length()).map { j ->
                        val v = groupe.getJSONObject(j)
                        VariantData(v.getString("enonce"), v.getString("reponse"), v.getString("choix"), v.getString("correction"), v.getString("aide"))
                    }
                }
                map
            }.getOrNull()
        } ?: emptyMap()
        val originals = runCatching {
            val json = JSONObject(String(doc, Charsets.UTF_8)).getJSONArray("exercices")
            (0 until json.length()).map { i -> json.getJSONObject(i).let { e ->
                Exercise(e.getString("sousPartie"), e.getString("type"), e.getString("enonce"), e.getString("reponse"),
                    e.getString("choix"), e.getString("correction"), e.getString("image"), e.getString("variables"), e.getString("figure"), e.getString("aide"),
                    e.optString("ref", ""), file.name, e.getString("tolerance"), "", emptyList(),
                    e.optString("palier", "").ifEmpty { null })
            } }
        }.getOrDefault(emptyList())
        val keyCounts = originals.groupingBy(::exerciseKey).eachCount()
        for ((index, original) in originals.withIndex()) {
            if (estNotionAuto(original.topic)) {
                notions.add(original.topic)
                if (vusEnonce.contains(original.prompt)) continue
                vusEnonce.add(original.prompt)
                val alternatives = variants[index] ?: emptyList()
                val key = exerciseKey(original)
                val identity = if ((keyCounts[key] ?: 0) > 1) "$key-$index" else key
                flash.add(ExerciseRecord(original, file.name, identity, alternatives))
            } else {
                val palierTexte = original.palier ?: "1"
                val palier = if (palierTexte == "1" || palierTexte.isEmpty()) 1 else palierTexte.toIntOrNull() ?: 1
                if (palier in 1..3 && isSupportedExercise(original)) {
                    val key = exerciseKey(original)
                    val identity = if ((keyCounts[key] ?: 0) > 1) "$key-$index" else key
                    marathon.add(ExerciseRecord(original, file.name, identity))
                }
            }
        }
    }
    PoolsChapitre(flash, marathon, notions.toList())
}

// Groupes d'automatismes d'un lot de fichiers (notion ⚡ ou « Mes automatismes ») :
// un automatisme = un même titre dans un palier donné.
internal suspend fun chargerGroupesAuto(store: CatalogueDistant, files: List<ExerciseFile>): List<GroupeAuto> =
    withContext(Dispatchers.IO) {
        val groupes = mutableListOf<GroupeAuto>()
        val index = mutableMapOf<String, Int>()
        for (file in files) {
            val doc = store.exerciseData(file.name) ?: continue
            val originals = runCatching {
                val json = JSONObject(String(doc, Charsets.UTF_8)).getJSONArray("exercices")
                (0 until json.length()).map { i -> json.getJSONObject(i).let { e ->
                    Exercise(e.getString("sousPartie"), e.getString("type"), e.getString("enonce"), e.getString("reponse"),
                        e.getString("choix"), e.getString("correction"), e.getString("image"), e.getString("variables"), e.getString("figure"), e.getString("aide"),
                        e.optString("ref", ""), file.name, e.getString("tolerance"), "", emptyList(),
                        e.optString("palier", "").ifEmpty { null })
                } }
            }.getOrDefault(emptyList())
            val keyCounts = originals.groupingBy(::exerciseKey).eachCount()
            for ((indexEx, original) in originals.withIndex()) {
                if (original.palier == "C" || original.palier == "R" || !estNotionAuto(original.topic)) continue
                val palierTexte = original.palier ?: "1"
                val palier = if (palierTexte == "1" || palierTexte.isEmpty()) 1 else palierTexte.toIntOrNull() ?: 1
                val titre = titreAuto(original)
                val cleIndex = "${original.topic}|$palier|$titre"
                val rang = index.getOrPut(cleIndex) { groupes.size }
                if (rang == groupes.size) groupes.add(GroupeAuto(original.topic, palier, titre, emptyList()))
                val key = exerciseKey(original)
                val identity = if ((keyCounts[key] ?: 0) > 1) "$key-$indexEx" else key
                groupes[rang] = groupes[rang].copy(records = groupes[rang].records + ExerciseRecord(original, file.name, identity))
            }
        }
        groupes
    }

// ————— cartes et vues —————

@Composable internal fun CarteConsultation(record: ExerciseRecord, accent: AccentData, dark: Boolean) {
    val context = LocalContext.current
    var montreCorrection by remember { mutableStateOf(false) }
    val tire = record.exercise.appliquerVariables(tirerVariables(record.exercise.variables))
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(17.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(typeLabel(record.exercise.type), color = accent.couleur(dark),
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            if (tire.image.isNotEmpty()) {
                val illustration = remember(tire.image) {
                    runCatching { context.assets.open("images/${tire.image}").use { BitmapFactory.decodeStream(it)?.asImageBitmap() } }.getOrNull()
                }
                illustration?.let { Image(it, "Illustration", modifier = Modifier.fillMaxWidth().heightIn(max = 350.dp), contentScale = ContentScale.Fit) }
            }
            if (contientMaths(tire.prompt)) MathText(deprotegerMath(tire.prompt), dark, MaterialTheme.colorScheme.onSurface)
            else Text(readableCourse(tire.prompt), style = MaterialTheme.typography.bodyLarge)
            if (record.exercise.correction.isNotEmpty()) {
                HorizontalDivider()
                TextButton(onClick = { montreCorrection = !montreCorrection }) {
                    Text(if (montreCorrection) "Masquer la correction" else "Voir la correction ✓", fontWeight = FontWeight.Bold)
                }
                if (montreCorrection) {
                    if (contientMaths(record.exercise.correction)) MathText(deprotegerMath(record.exercise.correction), dark, MaterialTheme.colorScheme.onSurface)
                    else Text(readableCourse(record.exercise.correction), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (record.exercise.hint.isNotEmpty()) {
                if (contientMaths(record.exercise.hint)) MathText(deprotegerMath(record.exercise.hint), dark, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
                else Text(readableCourse(record.exercise.hint), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

// Carte d'une question tirée : jouable, ou en consultation.
@Composable internal fun CarteQuestionTiree(record: ExerciseRecord, numero: Int, sansTitre: Boolean, progress: LocalProgress, accent: AccentData, dark: Boolean, onOuvrir: (Exercise) -> Unit) {
    if (isSupportedExercise(record.exercise)) {
        val etat = progress.state(record.source + "|" + record.identity)
        Card(onClick = {
            val tire = (record.alternatives.randomOrNull()?.let { v ->
                record.exercise.copy(prompt = v.prompt, answer = v.answer, choices = v.choices, correction = v.correction, hint = v.hint, variables = "")
            } ?: record.exercise.appliquerVariables(tirerVariables(record.exercise.variables)))
            onOuvrir(if (sansTitre) avecConsigne(tire).copy(alternatives = record.alternatives) else tire.copy(alternatives = record.alternatives))
        }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).background(accent.couleur(dark).copy(alpha = 0.12f), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                    Text("$numero", fontWeight = FontWeight.Bold, color = accent.couleur(dark))
                }
                Spacer(Modifier.width(13.dp))
                Column {
                    Text("Question $numero", style = MaterialTheme.typography.titleMedium)
                    Text(if (etat.second) "Réussie" else if (etat.first > 0) "Déjà essayée" else "À découvrir",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (etat.second) Color(0xFF16A34A) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                }
                Spacer(Modifier.weight(1f))
                Text(if (etat.second) "✓" else "→", color = if (etat.second) Color(0xFF16A34A) else accent.couleur(dark), fontSize = 20.sp)
            }
        }
    } else {
        CarteConsultation(record, accent, dark)
    }
}

// Énoncé d'une question d'automatisme : sans sa première ligne (le titre), nombres déjà tirés.
internal fun avecConsigne(ex: Exercise): Exercise {
    val consigne = consigneAuto(ex)
    if (consigne.isEmpty()) return ex
    return ex.copy(prompt = consigne, variables = "")
}

// ⚡ Série de questions flash : 5 questions tirées dans la réserve du chapitre, nouvelle série sur demande.
@Composable internal fun FlashSeriesView(titre: String, pool: List<ExerciseRecord>, progress: LocalProgress, accent: AccentData, dark: Boolean, onOuvrir: (Exercise) -> Unit) {
    var serie by remember { mutableStateOf(tirerFlash(pool)) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { HeroSerie("⚡ QUESTIONS FLASH", "Réviser en 2 minutes", "5 questions rapides mélangées sur le chapitre « $titre ». Une nouvelle série à chaque fois.", accent) }
        item { Text("La série", style = MaterialTheme.typography.titleLarge) }
        for (i in serie.indices) item { CarteQuestionTiree(serie[i], i + 1, false, progress, accent, dark, onOuvrir) }
        item { Button(onClick = { serie = tirerFlash(pool) }, modifier = Modifier.fillMaxWidth()) { Text("Nouvelle série de questions") } }
    }
}

// 🏁 Marathon d'un chapitre : 10 exercices mélangés, le score suit tes réussites enregistrées.
@Composable internal fun MarathonView(titre: String, pool: List<ExerciseRecord>, progress: LocalProgress, accent: AccentData, dark: Boolean, onOuvrir: (Exercise) -> Unit) {
    var serie by remember { mutableStateOf(tirerMarathon(pool)) }
    val reussis = serie.count { progress.state(it.source + "|" + it.identity).second }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { HeroSerie("🏁 MARATHON", "Jusqu’au bout !", "10 exercices mélangés du chapitre « $titre ». Le score suit tes réussites enregistrées.", accent) }
        item { Text("Le parcours — $reussis/${serie.size} réussi${if (reussis > 1) "s" else ""}", style = MaterialTheme.typography.titleLarge) }
        for (i in serie.indices) item { CarteQuestionTiree(serie[i], i + 1, false, progress, accent, dark, onOuvrir) }
        item { Button(onClick = { serie = tirerMarathon(pool) }, modifier = Modifier.fillMaxWidth()) { Text("Nouveau marathon") } }
    }
}

// 🎯 Drill d'un automatisme : 5 questions tirées dans le groupe, cours retrouvé par sa Réf.
@Composable internal fun AutomatismDrillView(
    titre: String, palier: Int, niveauID: String, groupe: List<ExerciseRecord>,
    tousLesFichiers: List<ExerciseFile>, store: CatalogueDistant, progress: LocalProgress,
    accent: AccentData, dark: Boolean, onOuvrir: (Exercise) -> Unit
) {
    var serie by remember { mutableStateOf(tirerDrill(groupe)) }
    var coursOuvert by remember { mutableStateOf(false) }
    var coursCharge by remember { mutableStateOf(false) }
    var coursTrouve by remember { mutableStateOf<Pair<String, List<Exercise>>?>(null) }
    val colonne = colonnesAutomatismes(niveauID).firstOrNull { it.palier == palier } ?: colonnesAutomatismes(niveauID)[0]
    val ref = groupe.firstOrNull()?.let { refCoursAuto(it.exercise) }
    val rappel = groupe.firstOrNull()?.exercise?.hint ?: ""
    LaunchedEffect(coursCharge) {
        if (coursCharge && coursTrouve == null && ref != null) {
            withContext(Dispatchers.IO) {
                for (file in tousLesFichiers) {
                    val doc = store.exerciseData(file.name) ?: continue
                    val lignes = runCatching {
                        val json = JSONObject(String(doc, Charsets.UTF_8)).getJSONArray("exercices")
                        (0 until json.length()).map { i -> json.getJSONObject(i).let { e ->
                            Exercise(e.getString("sousPartie"), e.getString("type"), e.getString("enonce"), e.getString("reponse"),
                                e.getString("choix"), e.getString("correction"), e.getString("image"), e.getString("variables"), e.getString("figure"), e.getString("aide"),
                                e.optString("ref", ""), file.name, e.getString("tolerance"), "", emptyList(), e.optString("palier", "").ifEmpty { null })
                        } }
                    }.getOrDefault(emptyList())
                    if (lignes.any { it.ref == ref }) {
                        val cours = lignes.filter { it.palier == "C" }
                        if (cours.isNotEmpty()) coursTrouve = Pair(file.level, cours)
                        break
                    }
                }
            }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { HeroSerie("⚡ AUTOMATISME", colonne.icone + "  " + titreAutomatismeAffiche(titre), "${colonne.nom} · ${colonne.petit}", accent) }
        item { Text("La série", style = MaterialTheme.typography.titleLarge) }
        if (ref != null || rappel.isNotEmpty()) {
            item {
                OutlinedButton(onClick = { coursCharge = true; coursOuvert = !coursOuvert }) {
                    Text(if (ref != null) "Revoir le cours" else "Rappel")
                }
                if (coursOuvert) {
                    val trouve = coursTrouve
                    Card(Modifier.fillMaxWidth().padding(top = 10.dp), shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (trouve != null) {
                                Text("Cours de ${trouve.first} · ${groupe.firstOrNull()?.exercise?.topic ?: ""}", fontWeight = FontWeight.Bold, color = accent.couleur(dark))
                                for (ligne in trouve.second) {
                                    if (contientMaths(ligne.prompt)) MathText(deprotegerMath(ligne.prompt), dark, MaterialTheme.colorScheme.onSurface)
                                    else Text(readableCourse(ligne.prompt), style = MaterialTheme.typography.bodyMedium)
                                    if (ligne.image.isNotEmpty()) ImageCours(ligne.image)
                                }
                            } else if (rappel.isNotEmpty()) {
                                Text("Rappel", fontWeight = FontWeight.Bold, color = accent.couleur(dark))
                                if (contientMaths(rappel)) MathText(deprotegerMath(rappel), dark, MaterialTheme.colorScheme.onSurface)
                                else Text(readableCourse(rappel), style = MaterialTheme.typography.bodyMedium)
                            } else Text("Le cours arrive bientôt.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        for (i in serie.indices) item { CarteQuestionTiree(serie[i], i + 1, true, progress, accent, dark, onOuvrir) }
        item { Button(onClick = { serie = tirerDrill(groupe) }, modifier = Modifier.fillMaxWidth()) { Text("5 autres questions") } }
    }
}

@Composable internal fun ImageCours(nom: String) {
    val context = LocalContext.current
    val illustration = remember(nom) {
        runCatching { context.assets.open("images/$nom").use { BitmapFactory.decodeStream(it)?.asImageBitmap() } }.getOrNull()
    }
    illustration?.let { Image(it, "Illustration du cours", modifier = Modifier.fillMaxWidth().heightIn(max = 350.dp), contentScale = ContentScale.Fit) }
}

// Vue d'une notion ⚡ : les trois colonnes ✅ 🚀 🎯, un automatisme = une série de 5 questions.
@Composable internal fun AutoNotionView(topic: String, files: List<ExerciseFile>, store: CatalogueDistant, niveauID: String, progress: LocalProgress, accent: AccentData, dark: Boolean, onOuvrirAuto: (GroupeAuto) -> Unit) {
    var groupes by remember { mutableStateOf<List<GroupeAuto>>(emptyList()) }
    var charge by remember { mutableStateOf(false) }
    LaunchedEffect(topic) { groupes = chargerGroupesAuto(store, files); charge = true }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column {
                Text("Les automatismes", style = MaterialTheme.typography.titleLarge)
                Text("Une série de 5 questions à chaque fois, avec des nombres qui changent : entraîne-toi jusqu'au réflexe.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (charge && groupes.isEmpty()) item { Text("Les automatismes de cette notion arrivent bientôt.") }
        for (colonne in colonnesAutomatismes(niveauID)) {
            val deLaColonne = groupes.filter { it.palier == colonne.palier }
            if (deLaColonne.isEmpty()) continue
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(colonne.icone, fontSize = 22.sp)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(colonne.nom, fontWeight = FontWeight.Bold)
                            Text(colonne.petit, style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.weight(1f))
                        Text("${deLaColonne.size}", fontWeight = FontWeight.Bold, color = accent.couleur(dark))
                    }
                    for (groupe in deLaColonne) {
                        Card(onClick = { onOuvrirAuto(groupe) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(44.dp).background(accent.couleur(dark).copy(alpha = 0.12f), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                                    Text(colonne.icone, fontSize = 20.sp)
                                }
                                Spacer(Modifier.width(13.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(titreAutomatismeAffiche(groupe.titre), fontWeight = FontWeight.Bold)
                                    Text("${groupe.records.size} question${if (groupe.records.size > 1) "s" else ""} · série de 5 à chaque fois", style = MaterialTheme.typography.bodySmall)
                                }
                                Text("→", color = accent.couleur(dark))
                            }
                        }
                    }
                }
            }
        }
        item { Text("Progression enregistrée sur cet appareil, sans synchronisation avec le site.", style = MaterialTheme.typography.bodySmall) }
    }
}

// 🎒 « Mes automatismes de… » : les réflexes du niveau, avec recherche.
@Composable internal fun MesAutoNiveauView(level: Level, store: CatalogueDistant, files: List<ExerciseFile>, progress: LocalProgress, accent: AccentData, dark: Boolean, onOuvrirAuto: (GroupeAuto) -> Unit) {
    var recherche by remember { mutableStateOf("") }
    var groupes by remember { mutableStateOf<List<GroupeAuto>>(emptyList()) }
    var charge by remember { mutableStateOf(false) }
    LaunchedEffect(level.id) { groupes = chargerGroupesAuto(store, files); charge = true }
    val q = canonChapitre(recherche.trim())
    val filtrés = if (q.isEmpty()) groupes else groupes.filter {
        canonChapitre(it.titre).contains(q) || canonChapitre(it.notion).contains(q)
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("🎒 Mes automatismes de ${level.label}", style = MaterialTheme.typography.titleLarge) }
        item { Text("Les réflexes du niveau, chapitre par chapitre, comme sur le site. Une série de 5 à chaque fois.", style = MaterialTheme.typography.bodyMedium) }
        item {
            OutlinedTextField(value = recherche, onValueChange = { recherche = it }, label = { Text("Rechercher un automatisme") },
                singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp))
        }
        if (!charge) item { Text("Chargement…", style = MaterialTheme.typography.bodySmall) }
        if (charge && filtrés.isEmpty()) item { Text("Aucun automatisme trouvé pour le moment.") }
        for (groupe in filtrés.sortedWith(compareBy({ it.notion }, { it.palier }))) {
            item {
                Card(onClick = { onOuvrirAuto(groupe) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                    Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(titreAutomatismeAffiche(groupe.titre), fontWeight = FontWeight.Bold)
                            Text("${groupe.notion} · ${colonnesAutomatismes(level.id).firstOrNull { it.palier == groupe.palier }?.icone ?: ""}", style = MaterialTheme.typography.bodySmall)
                        }
                        Text("→", color = accent.couleur(dark))
                    }
                }
            }
        }
        item { Text("Progression enregistrée sur cet appareil, sans synchronisation avec le site.", style = MaterialTheme.typography.bodySmall) }
    }
}

// Bandeau héro commun aux séries (comme l'iOS : dégradé de la couleur de l'app).
@Composable internal fun HeroSerie(surTitre: String, titre: String, sousTitre: String, accent: AccentData) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(accent.heroHaut(), accent.heroBas()))).padding(22.dp)) {
            Text(surTitre, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.85f))
            Spacer(Modifier.height(6.dp))
            Text(titre, style = MaterialTheme.typography.headlineSmall, color = Color.White, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(sousTitre, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f))
        }
    }
}
