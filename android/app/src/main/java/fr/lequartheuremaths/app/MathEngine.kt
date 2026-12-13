package fr.lequartheuremaths.app

// Moteur de nombres aléatoires, d'expressions et de formules, porté fidèlement d'iOS
// (MathEngine.swift, lui-même porté du site) pour que l'app affiche exactement les
// mêmes exercices, avec les mêmes règles de calcul et de vérification.

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random

private class ErreurParse : Exception()

internal object MathExpr {
    private class Token {
        var nombre: Double = 0.0
        var lettre: Char = ' '
        var fonction: Boolean = false
        var op: Char = ' '
        var type = 0 // 0 = nombre, 1 = lettre, 2 = fonction, 3 = op
    }

    internal fun normaliser(source: String): String {
        var s = source.replace("×", "*").replace("·", "*")
            .replace("÷", "/").replace("−", "-").replace("–", "-")
            .replace("[", "(").replace("]", ")")
        val exposants = "⁻⁰¹²³⁴⁵⁶⁷⁸⁹"
        val chiffres = "-0123456789"
        val regex = Regex("[⁻⁰¹²³⁴⁵⁶⁷⁸⁹]+")
        regex.findAll(s).toList().reversed().forEach { m ->
            val mapped = m.value.map { c -> chiffres[exposants.indexOf(c)] }.joinToString("")
            s = s.substring(0, m.range.first) + "^(" + mapped + ")" + s.substring(m.range.last + 1)
        }
        return s
    }

    // Compile une expression : retourne (évaluateur, lettres utilisées).
    internal fun compiler(source: String): Pair<(Map<String, Double>) -> Double, List<String>> {
        val chars = normaliser(source).toCharArray()
        val tokens = mutableListOf<Token>()
        val letters = mutableListOf<String>()
        var i = 0
        while (i < chars.size) {
            val c = chars[i]
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') { i++; continue }
            if (c.isDigit() || c == '.' || c == ',') {
                var raw = StringBuilder(); var j = i
                while (j < chars.size && (chars[j].isDigit() || chars[j] == '.' || chars[j] == ',')) {
                    raw.append(if (chars[j] == ',') '.' else chars[j]); j++
                }
                val value = raw.toString().toDoubleOrNull() ?: throw ErreurParse()
                val t = Token(); t.type = 0; t.nombre = value; tokens.add(t); i = j; continue
            }
            if (c.isLetter()) {
                var word = StringBuilder(); var j = i
                while (j < chars.size && chars[j].isLetter()) { word.append(chars[j]); j++ }
                val lower = word.toString().lowercase()
                if (lower == "sqrt" || lower == "racine") { val t = Token(); t.type = 2; tokens.add(t) }
                else { for (l in word.toString()) { val t = Token(); t.type = 1; t.lettre = l; tokens.add(t) } }
                i = j; continue
            }
            if (c == '√') { val t = Token(); t.type = 2; tokens.add(t); i++; continue }
            if ("+-*/^()".contains(c)) { val t = Token(); t.type = 3; t.op = c; tokens.add(t); i++; continue }
            throw ErreurParse()
        }
        for (t in tokens) if (t.type == 1 && !letters.contains(t.lettre.toString())) letters.add(t.lettre.toString())

        var pos = 0
        fun peek(): Token? = if (pos < tokens.size) tokens[pos] else null
        fun peekOp(): Char? = peek()?.takeIf { it.type == 3 }?.op
        fun commenceFacteur(t: Token): Boolean = if (t.type == 3) t.op == '(' else true
        fun binop(op: Char, a: (Map<String, Double>) -> Double, b: (Map<String, Double>) -> Double): (Map<String, Double>) -> Double =
            when (op) {
                '+' -> { env -> a(env) + b(env) }
                '-' -> { env -> a(env) - b(env) }
                '*' -> { env -> a(env) * b(env) }
                '/' -> { env -> a(env) / b(env) }
                else -> { env -> a(env).pow(b(env)) }
            }

        // Règles mutuellement récursives : références liées après déclaration des corps.
        var primaireRef: () -> (Map<String, Double>) -> Double = { throw ErreurParse() }
        var puissanceRef: () -> (Map<String, Double>) -> Double = { throw ErreurParse() }
        var unaireRef: () -> (Map<String, Double>) -> Double = { throw ErreurParse() }
        var termeRef: () -> (Map<String, Double>) -> Double = { throw ErreurParse() }
        var exprRef: () -> (Map<String, Double>) -> Double = { throw ErreurParse() }
        fun primaire(): (Map<String, Double>) -> Double = primaireRef()
        fun puissance(): (Map<String, Double>) -> Double = puissanceRef()
        fun unaire(): (Map<String, Double>) -> Double = unaireRef()
        fun terme(): (Map<String, Double>) -> Double = termeRef()
        fun expr(): (Map<String, Double>) -> Double = exprRef()
        fun corpsPrimaire(): (Map<String, Double>) -> Double {
            val t = peek() ?: throw ErreurParse()
            pos++
            when (t.type) {
                0 -> { val v = t.nombre; return { _ -> v } }
                1 -> { val l = t.lettre.toString(); return { env -> env[l] ?: throw ErreurParse() } }
                2 -> { val arg = puissance(); return { env -> sqrt(arg(env)) } }
                3 -> {
                    if (t.op == '(') {
                        val g = expr()
                        if (peekOp() != ')') throw ErreurParse()
                        pos++
                        return g
                    }
                    throw ErreurParse()
                }
                else -> throw ErreurParse()
            }
        }
        fun corpsPuissance(): (Map<String, Double>) -> Double {
            val b = primaire()
            if (peekOp() == '^') {
                pos++
                val e = unaire()
                return { env -> b(env).pow(e(env)) }
            }
            return b
        }
        fun corpsUnaire(): (Map<String, Double>) -> Double {
            val op = peekOp()
            if (op == '-' || op == '+') {
                pos++
                val u = unaire()
                return if (op == '-') { { env -> -u(env) } } else u
            }
            return puissance()
        }
        fun corpsTerme(): (Map<String, Double>) -> Double {
            var g = unaire()
            while (true) {
                val op = peekOp()
                if (op == '*' || op == '/') { pos++; g = binop(op!!, g, unaire()) }
                else { val t2 = peek() ?: return g; if (commenceFacteur(t2)) g = binop('*', g, puissance()) else return g }
            }
        }
        fun corpsExpr(): (Map<String, Double>) -> Double {
            var g = terme()
            while (true) {
                val op = peekOp()
                if (op == '+' || op == '-') { pos++; g = binop(op!!, g, terme()) } else return g
            }
        }
        primaireRef = { corpsPrimaire() }
        puissanceRef = { corpsPuissance() }
        unaireRef = { corpsUnaire() }
        termeRef = { corpsTerme() }
        exprRef = { corpsExpr() }

        val racine = expr()
        if (pos != tokens.size) throw ErreurParse()
        return Pair(racine, letters)
    }
}

// true si les deux expressions sont égales, false sinon, null si la saisie est illisible.
internal fun expressionsMathEgales(saisie: String, attendue: String): Boolean? {
    val b = try { MathExpr.compiler(attendue) } catch (_: Exception) { return false }
    val a = try { MathExpr.compiler(saisie) } catch (_: Exception) { return null }
    val lettres = a.second.toMutableList()
    for (l in b.second) if (!lettres.contains(l)) lettres.add(l)
    var succes = 0
    repeat(10) {
        val env = lettres.associateWith { 0.37 + Random.nextDouble() * 3.0 }
        val va = try { a.first(env) } catch (_: Exception) { Double.NaN }
        val vb = try { b.first(env) } catch (_: Exception) { Double.NaN }
        if (!va.isNaN() && !vb.isNaN() && va.isFinite() && vb.isFinite()) {
            succes++
            if (abs(va - vb) > 1e-7 * maxOf(1.0, abs(va))) return false
        }
    }
    // Il faut au moins 4 tirages concluants : si l'attendue n'est jamais évaluable
    // (domaine vide, division par zéro…), on ne valide plus n'importe quelle saisie.
    return succes >= 4
}

internal fun evaluerExpression(source: String, env: Map<String, Double>): Double? {
    val compiled = try { MathExpr.compiler(source) } catch (_: Exception) { return null }
    return try { compiled.first(env).takeIf { it.isFinite() } } catch (_: Exception) { null }
}

// « a=2..9 ; b=10|20|50 ; c=a*b » : tirage identique au site.
internal fun tirerVariables(definition: String): Map<String, Double> {
    val env = mutableMapOf<String, Double>()
    val parts = definition.split(';', '\n', '\r')
    for (partie in parts) {
        val m = Regex("^\\s*([a-zA-Z]|forme)\\s*=\\s*(.+?)\\s*$").find(partie) ?: continue
        val name = m.groupValues[1]; val valeur = m.groupValues[2]
        val borne = Regex("^(-?\\d+)\\s*\\.\\.\\s*(-?\\d+)$").find(valeur)
        if (borne != null) {
            val bas = borne.groupValues[1].toIntOrNull()
            val haut = borne.groupValues[2].toIntOrNull()
            if (bas != null && haut != null && bas <= haut) { env[name] = Random.nextInt(bas, haut + 1).toDouble(); continue }
        }
        if (valeur.contains("|")) {
            val liste = valeur.split("|").mapNotNull { plainNumber(it.trim()) }
            if (liste.isNotEmpty()) { env[name] = liste[Random.nextInt(liste.size)]; continue }
        }
        evaluerExpression(valeur, env)?.let { env[name] = it }
    }
    return env
}

internal fun formaterNombreMath(v: Double, enFormule: Boolean): String {
    val arrondi = (v * 1_000_000_000.0).let { kotlin.math.round(it) } / 1_000_000_000.0
    val s = when {
        arrondi == 0.0 -> "0"
        else -> {
            var str = String.format(java.util.Locale.US, "%.9f", arrondi)
            while (str.endsWith("0")) str = str.dropLast(1)
            if (str.endsWith(".")) str = str.dropLast(1)
            str
        }
    }
    return if (enFormule) s.replace(".", "{,}") else s.replace(".", ",").replace(Regex("^-"), "−")
}

// « [[forme 1]] … [[forme 2]] … [[/forme]] » : seul le morceau de la forme tirée est gardé.
private fun appliquerFormes(chaine: String, env: Map<String, Double>): String {
    if (!chaine.contains("[[forme")) return chaine
    val forme = env["forme"]?.let { kotlin.math.round(it).toInt() } ?: 1
    val blocRegex = Regex("\\[\\[forme\\s+\\d+\\]\\][\\s\\S]*?\\[\\[/forme\\]\\]")
    val marqueurRegex = Regex("\\[\\[forme\\s+(\\d+)\\]\\]")
    var out = StringBuilder()
    var curseur = 0
    for (bloc in blocRegex.findAll(chaine)) {
        out.append(chaine.substring(curseur, bloc.range.first))
        curseur = bloc.range.last + 1
        val contenu = bloc.value
        val interieur = contenu.removeSuffix("[[/forme]]")
        val marqueurs = marqueurRegex.findAll(interieur).toList()
        for (index in marqueurs.indices) {
            val marqueur = marqueurs[index]
            val numero = marqueur.groupValues[1].toIntOrNull() ?: continue
            val debut = marqueur.range.last + 1
            val fin = if (index + 1 < marqueurs.size) marqueurs[index + 1].range.first else interieur.length
            if (numero == forme) {
                var morceau = interieur.substring(debut, fin)
                if (morceau.startsWith("\n")) morceau = morceau.drop(1)
                if (morceau.endsWith("\n")) morceau = morceau.dropLast(1)
                out.append(morceau)
                break
            }
        }
    }
    out.append(chaine.substring(curseur))
    return out.toString()
}

private fun remplacerAccolades(s: String, env: Map<String, Double>, enFormule: Boolean): String {
    val regex = Regex("\\{([^{}]+)\\}")
    var out = StringBuilder()
    var curseur = 0
    for (match in regex.findAll(s)) {
        out.append(s.substring(curseur, match.range.first))
        curseur = match.range.last + 1
        val interieur = match.groupValues[1].trim()
        if (interieur == "forme") {
            val formeValeur = env["forme"]
            if (formeValeur != null) { out.append(kotlin.math.round(formeValeur).toInt().toString()); continue }
        }
        val v = evaluerExpression(interieur, env)
        if (v == null) { out.append(match.value); continue }
        out.append(if (enFormule) "{" + formaterNombreMath(v, true) + "}" else formaterNombreMath(v, false))
    }
    out.append(s.substring(curseur))
    return out.toString()
}

// Remplace {a}, {a*b}… par leur valeur ; dans une formule $…$, garde les accolades KaTeX.
internal fun substituerMath(chaine: String, env: Map<String, Double>): String {
    if (env.isEmpty()) return chaine
    val prepared = appliquerFormes(chaine, env)
    val parts = prepared.split("$")
    return parts.mapIndexed { index, morceau -> remplacerAccolades(morceau, env, index % 2 == 1) }.joinToString("$")
}

// Crochets littéraux : le stockage écrit \[ et \] pour ne pas être confondu avec le balisage.
internal fun protegerMath(s: String): String {
    if (!s.contains("\\")) return s
    return s.replace("\\[", "").replace("\\]", "")
}

internal fun deprotegerMath(s: String): String {
    if (!s.contains("") && !s.contains("") && !s.contains("\\")) return s
    return s.replace("", "[").replace("", "]").replace("\\[", "[").replace("\\]", "]")
}

// « Pourquoi ? [*…; …] » : la deuxième question d'un exercice « trouve l'erreur ».
internal fun erreurWhyOptions(reponse: String): Pair<List<String>, String>? {
    val start = reponse.indexOf('[')
    val end = reponse.indexOf(']')
    if (start < 0 || end <= start) return null
    val contenu = reponse.substring(start + 1, end)
    val parts = contenu.split(";").map { it.trim() }.filter { it.isNotEmpty() }
    val marquees = parts.filter { it.startsWith("*") }
    if (marquees.size != 1) return null
    val reponseBonne = marquees[0].drop(1).trim()
    val options = parts.map { (if (it.startsWith("*")) it.drop(1) else it).trim() }
    if (reponseBonne.isEmpty() || options.toSet().size != options.size || options.size < 2) return null
    return Pair(options.map { deprotegerMath(it) }, deprotegerMath(reponseBonne))
}

// Retire les accents (comme le site) : utilisé pour les comparaisons de recherche.
internal fun sansAccents(texte: String): String =
    Normalizer.normalize(texte.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
