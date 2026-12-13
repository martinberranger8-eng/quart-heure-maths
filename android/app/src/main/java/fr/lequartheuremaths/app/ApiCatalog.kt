package fr.lequartheuremaths.app

// Le catalogue suit le site : d'abord le cache distant (mis à jour depuis l'API miroir),
// puis le contenu embarqué de l'app — exactement comme le CatalogStore d'iOS.
// Extras du site (annonce, documents, configuration des défis) lus du cache pour l'ouverture
// hors ligne, rafraîchis en arrière-plan ; téléchargements en parallèle.

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.regex.Pattern

internal data class SiteAnnonce(val id: String, val date: Long?, val texte: String, val lien: String?, val lienTexte: String?)
internal data class DocumentEntry(val id: String, val niveau: String, val chapitre: String, val categorie: String?, val nom: String, val fichier: String)
private data class ManifesteDistant(val version: String, val exercices: List<String>, val variants: List<String>)

internal class CatalogueDistant(context: Context) {
    companion object {
        // Hébergement statique vérifié ; les identifiants du manifest sont complétés
        // par l'app avec .json et les sous-dossiers exercices/ et variants/.
        const val apiBase = "https://martinberranger8-eng.github.io/qhm-content-api/api/v1/"
        private const val siteBase = "https://lequartheuremaths.fr/"
        private val idValide = Pattern.compile("^[A-Za-z0-9_-]+$")
    }

    private val racine = File(context.filesDir, "RemoteCatalog/v1").also { it.mkdirs() }
    private val prefs = context.getSharedPreferences("remote.catalog", Context.MODE_PRIVATE)
    private val appContext = context.applicationContext
    var annonce: SiteAnnonce? = null
        private set
    var documents: List<DocumentEntry> = emptyList()
        private set
    var contentVersion: String = prefs.getString("version", null)?.let { "$it (distant)" } ?: "Embarquée"
        private set

    init {
        // Mises à jour interrompues : on nettoie les zones temporaires restantes.
        val support = context.filesDir
        support.listFiles()?.filter { it.name.startsWith("staging-") }?.forEach { it.deleteRecursively() }
        // Cache invalide : reparti du contenu embarqué.
        if (!File(racine, "site.json").exists()) {
            prefs.edit().remove("version").apply()
            contentVersion = "Embarquée"
        }
        loadCachedExtras()
    }

    // Cache distant d'abord, puis contenu embarqué de l'app.
    fun data(ressource: String, sousDossier: String?): ByteArray? {
        val dossier = sousDossier?.let { File(racine, it) } ?: racine
        val fichierCache = File(dossier, "$ressource.json")
        if (fichierCache.exists()) return try { fichierCache.readBytes() } catch (_: Exception) { null }
        val chemin = if (sousDossier != null) "$sousDossier/$ressource.json" else "$ressource.json"
        return try { appContext.assets.open(chemin).use { it.readBytes() } } catch (_: Exception) { null }
    }

    fun siteData(): ByteArray? = data("site", null)
    fun exerciseData(fichier: String): ByteArray? = data(fichier, "exercices")
    fun variantData(fichier: String): ByteArray? = data(fichier, "variants")

    // Extras du site : lus du cache pour l'ouverture hors ligne.
    fun loadCachedExtras() {
        File(racine, "annonce.json").takeIf { it.exists() }?.let {
            runCatching { annonce = parseAnnonce(JSONObject(it.readText())) }
        }
        File(racine, "documents.json").takeIf { it.exists() }?.let {
            runCatching { documents = parseDocuments(it.readText()) }
        }
        File(racine, "config.json").takeIf { it.exists() }?.let {
            runCatching { appliquerConfig(JSONObject(it.readText())) }
        }
    }

    private fun parseAnnonce(o: JSONObject): SiteAnnonce = SiteAnnonce(
        o.optString("id", ""), o.optString("date", "").toLongOrNull(),
        o.optString("texte", ""), o.optString("lien", "").ifEmpty { null },
        o.optString("lienTexte", "").ifEmpty { null }
    )

    private fun parseDocuments(texte: String): List<DocumentEntry> {
        val liste = runCatching { org.json.JSONArray(texte) }.getOrElse {
            runCatching { JSONObject(texte).optJSONArray("documents") }.getOrNull() ?: return emptyList()
        }
        return (0 until liste.length()).mapNotNull { i ->
            val d = liste.getJSONObject(i)
            val id = d.optString("id", "")
            val nom = d.optString("nom", d.optString("titre", ""))
            val fichier = d.optString("fichier", "")
            if (id.isEmpty() || fichier.isEmpty()) null
            else DocumentEntry(id, d.optString("niveau", ""), d.optString("chapitre", ""),
                d.optString("categorie", "").ifEmpty { null }, nom, fichier)
        }
    }

    // ⚙️ Configuration ajustable (phase 1) : défis du jour remplaçables à distance.
    private fun appliquerConfig(o: JSONObject) {
        val defis = o.optJSONObject("defis") ?: return
        val map = mutableMapOf<String, List<DefiDistance>>()
        for (cle in defis.keys()) {
            val liste = defis.optJSONArray(cle) ?: continue
            map[cle] = (0 until liste.length()).mapNotNull { i ->
                val d = liste.getJSONObject(i)
                val enonce = d.optString("enonce", "")
                val reponse = d.optString("reponse", "")
                if (enonce.isEmpty() || reponse.isEmpty()) null
                else DefiDistance(enonce, reponse, d.optString("indice", ""), d.optString("explication", ""))
            }
        }
        BanqueDefis.surcharge = map
    }

    private suspend fun telecharger(chemin: String, base: String = apiBase, etag: String? = null): Pair<ByteArray, String?>? = withContext(Dispatchers.IO) {
        try {
            val connexion = URL(base + chemin).openConnection() as HttpURLConnection
            connexion.connectTimeout = 15000
            connexion.readTimeout = 30000
            etag?.let { connexion.setRequestProperty("If-None-Match", it) }
            if (connexion.responseCode != 200) { connexion.disconnect(); return@withContext null }
            val donnees = connexion.inputStream.use { it.readBytes() }
            val nouveauEtag = connexion.getHeaderField("ETag")
            connexion.disconnect()
            Pair(donnees, nouveauEtag)
        } catch (_: Exception) { null }
    }

    private suspend fun telechargerSite(chemin: String): ByteArray? = telecharger(chemin, base = siteBase)?.first

    private suspend fun fetchManifest(): ManifesteDistant? {
        val resultat = telecharger("manifest.json", etag = prefs.getString("etag", null)) ?: return null
        prefs.edit().putString("etag", resultat.second).apply()
        return runCatching {
            val o = JSONObject(String(resultat.first, Charsets.UTF_8))
            val version = o.optString("version", "")
            val schema = o.optInt("schema", -1)
            val exercices = o.optJSONArray("exercices")?.let { liste -> (0 until liste.length()).map { liste.getString(it) } } ?: emptyList()
            val variants = o.optJSONArray("variants")?.let { liste -> (0 until liste.length()).map { liste.getString(it) } } ?: emptyList()
            val ok = (schema == -1 || schema == 1) && idValide.matcher(version).matches() &&
                o.optString("site", "") == "site" && exercices.isNotEmpty() &&
                exercices.all { idValide.matcher(it).matches() } && variants.all { idValide.matcher(it).matches() }
            if (ok) ManifesteDistant(version, exercices, variants) else null
        }.getOrNull()
    }

    // Vérifie le manifest ; télécharge et valide une nouvelle version si nécessaire.
    // Retourne true si le catalogue local a été remplacé. Jamais d'exception propagée.
    suspend fun refresh(): Boolean = withContext(Dispatchers.IO) {
        val manifest = fetchManifest() ?: return@withContext false
        if (manifest.version == prefs.getString("version", null)) return@withContext false
        val staging = File(racine.parentFile, "staging-" + System.currentTimeMillis())
        try {
            File(staging, "exercices").mkdirs(); File(staging, "variants").mkdirs()
            val site = telecharger("site.json")?.first ?: throw IllegalStateException()
            JSONObject(String(site, Charsets.UTF_8)).getJSONObject("videos")
            File(staging, "site.json").writeBytes(site)
            // Téléchargements en parallèle : la mise à jour du catalogue est bien plus
            // rapide qu'en séquentiel.
            // Comme URLSession côté iOS : au plus 6 connexions simultanées, sinon
            // les centaines de requêtes saturent le réseau et le refresh échoue.
            val limite = Semaphore(6)
            val telechargements = coroutineScope {
                val taches = manifest.exercices.map { id -> async {
                    limite.withPermit { Pair("ex:$id", telecharger("exercices/$id.json")?.first) }
                } } +
                    manifest.variants.map { id -> async {
                        limite.withPermit { Pair("va:$id", telecharger("variants/$id.json")?.first) }
                    } }
                taches.awaitAll()
            }
            for ((cle, donnees) in telechargements) {
                val contenu = donnees ?: throw IllegalStateException()
                val json = JSONObject(String(contenu, Charsets.UTF_8))
                if (cle.startsWith("va:")) {
                    File(staging, "variants/" + cle.drop(3) + ".json").writeBytes(contenu)
                } else {
                    json.getJSONArray("exercices")
                    File(staging, "exercices/" + cle.drop(3) + ".json").writeBytes(contenu)
                }
            }
            racine.deleteRecursively()
            staging.renameTo(racine)
            prefs.edit().putString("version", manifest.version).apply()
            contentVersion = manifest.version + " (distant)"
            true
        } catch (_: Exception) {
            staging.deleteRecursively()
            false
        }
    }

    // Relit l'annonce et les documents du site (fichiers légers, sans manifest) :
    // d'abord l'API miroir, puis le site lui-même. Retourne true si ça a changé.
    suspend fun fetchExtras(): Boolean {
        var change = false
        suspend fun charger(cheminAPI: String, cheminSite: String): ByteArray? =
            telecharger(cheminAPI)?.first ?: telechargerSite(cheminSite)

        val annonceData = charger("annonce.json", "donnees/publie/annonce.json")
        if (annonceData != null) {
            runCatching {
                val valeur = parseAnnonce(JSONObject(String(annonceData, Charsets.UTF_8)))
                if (valeur.id.isNotEmpty() && valeur != annonce) {
                    File(racine, "annonce.json").writeBytes(annonceData)
                    annonce = valeur
                    change = true
                }
            }
        }
        val documentsData = charger("documents.json", "donnees/documents.json")
        if (documentsData != null) {
            runCatching {
                val valeur = parseDocuments(String(documentsData, Charsets.UTF_8))
                if (valeur != documents) {
                    File(racine, "documents.json").writeBytes(documentsData)
                    documents = valeur
                    change = true
                }
            }
        }
        val configData = telecharger("config.json")?.first
        if (configData != null) {
            runCatching {
                val o = JSONObject(String(configData, Charsets.UTF_8))
                appliquerConfig(o)
                File(racine, "config.json").writeBytes(configData)
                change = true
            }
        }
        return change
    }

    // À chaque retour dans l'application : le contenu suit le site en continu.
    suspend fun reloadRemote(): Boolean {
        val a = runCatching { refresh() }.getOrDefault(false)
        val b = runCatching { fetchExtras() }.getOrDefault(false)
        return a || b
    }
}
