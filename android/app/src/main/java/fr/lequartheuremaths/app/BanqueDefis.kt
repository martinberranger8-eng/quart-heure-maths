package fr.lequartheuremaths.app

// 🎯 Banque des défis du jour : portage fidèle de la banque iOS (56 problèmes originaux).
// Le générateur est identique à celui d'iOS (LCG 64 bits) : la même date et le même
// niveau donnent le même problème chez tout le monde, sur iPhone comme sur Android.

data class DefiPb(val enonce: String, val reponse: String, val indice: String, val explication: String)
data class DefiDistance(val enonce: String, val reponse: String, val indice: String, val explication: String)
data class QuadI(val a: Int, val b: Int, val c: Int, val d: Int)
data class QuintI(val a: Int, val b: Int, val c: Int, val d: Int, val e: Int)
data class QuadIIB(val a: Int, val b: Int, val c: Int, val d: Boolean)
data class SeptIIB(val a: Int, val b: Int, val c: Int, val d: Int, val e: Int, val f: Int, val g: Boolean)

class Generateur(graine: ULong) {
    private var etat: ULong = graine * 0x9E3779B97F4A7C15UL + 0x2545F4914F6CDD1DUL
    private fun suivant(): ULong {
        etat = etat * 6364136223846793005UL + 1442695040888963407UL
        return etat shr 11
    }
    fun entier(a: Int, b: Int): Int = a + (suivant() % (b - a + 1).toULong()).toInt()
    fun choixI(v: List<Int>): Int = v[(suivant() % v.size.toULong()).toInt()]
    fun choixI2(v: List<Pair<Int, Int>>): Pair<Int, Int> = v[(suivant() % v.size.toULong()).toInt()]
    fun choixI3(v: List<Triple<Int, Int, Int>>): Triple<Int, Int, Int> = v[(suivant() % v.size.toULong()).toInt()]
    fun choixI4(v: List<QuadI>): QuadI = v[(suivant() % v.size.toULong()).toInt()]
    fun choixI5(v: List<QuintI>): QuintI = v[(suivant() % v.size.toULong()).toInt()]
    fun choixD3(v: List<Triple<Double, Double, Double>>): Triple<Double, Double, Double> = v[(suivant() % v.size.toULong()).toInt()]
    fun choixIIB(v: List<QuadIIB>): QuadIIB = v[(suivant() % v.size.toULong()).toInt()]
    fun choixSept(v: List<SeptIIB>): SeptIIB = v[(suivant() % v.size.toULong()).toInt()]
}

// Même formatage que côté iOS : virgule décimale, sans zéros inutiles.
fun decFR(x: Double): String {
    val arrondi = Math.round(x * 1000000.0) / 1000000.0
    if (arrondi == Math.round(arrondi).toDouble()) return arrondi.toLong().toString()
    var s = String.format(java.util.Locale.US, "%.6f", arrondi)
    while (s.endsWith("0")) s = s.dropLast(1)
    if (s.endsWith(".")) s = s.dropLast(1)
    return s.replace(".", ",")
}

object BanqueDefis {
    // Défis ajustés à distance (config.json de l'API, phase 1) : prioritaires sur la banque intégrée.
    var surcharge: Map<String, List<DefiDistance>> = emptyMap()

    val parNiveau: Map<String, List<(Generateur) -> DefiPb>> = mapOf(
        "6e" to listOf(::defi6e1, ::defi6e2, ::defi6e3, ::defi6e4, ::defi6e5, ::defi6e6, ::defi6e7, ::defi6e8),
        "5e" to listOf(::defi5e1, ::defi5e2, ::defi5e3, ::defi5e4, ::defi5e5, ::defi5e6, ::defi5e7, ::defi5e8),
        "4e" to listOf(::defi4e1, ::defi4e2, ::defi4e3, ::defi4e4, ::defi4e5, ::defi4e6, ::defi4e7, ::defi4e8),
        "3e" to listOf(::defi3e1, ::defi3e2, ::defi3e3, ::defi3e4, ::defi3e5, ::defi3e6, ::defi3e7, ::defi3e8),
        "2nd" to listOf(::defi2nd1, ::defi2nd2, ::defi2nd3, ::defi2nd4, ::defi2nd5, ::defi2nd6, ::defi2nd7, ::defi2nd8),
        "1ere" to listOf(::defi1ere1, ::defi1ere2, ::defi1ere3, ::defi1ere4, ::defi1ere5, ::defi1ere6, ::defi1ere7, ::defi1ere8),
        "Terminale" to listOf(::defiTerm1, ::defiTerm2, ::defiTerm3, ::defiTerm4, ::defiTerm5, ::defiTerm6, ::defiTerm7, ::defiTerm8),
    )

    fun probleme(niveau: String, graine: ULong, graineHier: ULong = 0UL): DefiPb? {
        val gr = Generateur(graine)
        val listeDistance = surcharge[niveau]
        if (!listeDistance.isNullOrEmpty()) {
            val choisi = listeDistance[indexJour(gr, listeDistance.size, graineHier)]
            return DefiPb(choisi.enonce, choisi.reponse, choisi.indice, choisi.explication)
        }
        val liste = parNiveau[niveau] ?: return null
        return liste[indexJour(gr, liste.size, graineHier)].invoke(gr)
    }

    // Le défi change TOUS les jours : l'index du jour n'est jamais celui d'hier.
    private fun indexJour(gr: Generateur, count: Int, graineHier: ULong): Int {
        var index = gr.entier(0, count - 1)
        if (count > 1) {
            val hier = Generateur(graineHier).entier(0, count - 1)
            if (index == hier) index = (index + 1) % count
        }
        return index
    }
}

private fun defi6e1(g: Generateur): DefiPb {
    val x = g.entier(4, 12); val k = g.entier(3, 6); val c = g.entier(3, 9)
    val total = k * x + c
    val enonce = "Le nombre mystère\n\nJe pense à un nombre. Quand je le multiplie par ${k}, puis que j'ajoute ${c}, j'obtiens ${total}.\n\nQuel est ce nombre mystère ?"
    val reponse = "${x}"
    val indice = "Recommence en partant de la fin : soustrais ${c}, puis divise par ${k}."
    val explication = "En partant de la fin : ${total} − ${c} = ${total - c}, puis ÷ ${k} → ${x}. Le nombre mystère est ${x}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi6e2(g: Generateur): DefiPb {
    val gs = g.entier(2, 9); val e = g.entier(1, 5)
    val total = 2 * gs + e
    val enonce = "Le stylo et la gomme\n\nUn stylo et une gomme coûtent ${total} € en tout. Le stylo coûte ${e} € de plus que la gomme.\n\nCombien coûte la gomme, en euros ?"
    val reponse = "${gs}"
    val indice = "Si le stylo coûtait le même prix que la gomme, le total baisserait de ${e} €."
    val explication = "${total} − ${e} = ${2 * gs} € pour deux gommes : ${2 * gs} ÷ 2 = ${gs} €. La gomme coûte ${gs} €."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi6e3(g: Generateur): DefiPb {
    val x = g.entier(3, 9)
    val somme = 4 * x + 2
    val enonce = "Les frères et sœurs\n\nL'année dernière, Léo avait le triple de l'âge de sa sœur. Cette année, ils ont à eux deux ${somme} ans.\n\nQuel est l'âge de Léo cette année ?"
    val reponse = "${3 * x + 1}"
    val indice = "L'année dernière, leurs deux âges s'ajoutaient pour ${4 * x} ans : cherche quatre parts égales."
    val explication = "L'année dernière : ${4 * x} ans en quatre parts → la sœur avait ${x} ans et Léo ${3 * x} ans. Cette année, Léo a ${3 * x + 1} ans."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi6e4(g: Generateur): DefiPb {
    val l = g.entier(3, 12); val d = g.entier(2, 6)
    val per = 4 * l + 2 * d
    val aire = l * (l + d)
    val enonce = "Le rectangle secret\n\nUn rectangle a un périmètre de ${per} cm. Sa longueur dépasse sa largeur de ${d} cm.\n\nQuelle est son aire, en cm² ?"
    val reponse = "${aire}"
    val indice = "Périmètre = 2 × (largeur + longueur). Pose longueur = largeur + ${d}."
    val explication = "Largeur : (${per} − 2 × ${d}) ÷ 4 = ${l} cm ; longueur : ${l + d} cm. Aire : ${l} × ${l + d} = ${aire} cm²."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi6e5(g: Generateur): DefiPb {
    val n = g.entier(15, 30)
    val somme = n * (n + 1) / 2
    val enonce = "La somme de Gauss\n\nAjoute tous les nombres entiers de 1 à ${n}.\n\nQue vaut cette somme ?"
    val reponse = "${somme}"
    val indice = "Associe les nombres deux par deux : 1 avec ${n}, 2 avec ${n - 1}…"
    val explication = "Astuce de Gauss : ${n} × (${n} + 1) ÷ 2 = ${somme}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi6e6(g: Generateur): DefiPb {
    val enonce = "Le sac de billes\n\nJ'ai plus de 10 billes et moins de 25. Si je les répartis en sacs de 4, il m'en reste 2. Si je les répartis en sacs de 6, il m'en reste encore 2.\n\nCombien ai-je de billes ?"
    val reponse = "14"
    val indice = "Cherche les nombres qui laissent 2 en divisant par 4, puis garde ceux qui marchent aussi pour 6."
    val explication = "Il faut 4 × k + 2 et 6 × m + 2 : 14 convient (4 × 3 + 2 = 14, 6 × 2 + 2 = 14). Entre 11 et 24, seul 14 marche."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi6e7(g: Generateur): DefiPb {
    val y = g.entier(2, 8); val x = g.entier(1, 10)
    val n = x + y
    val somme = 2 * x + 5 * y
    val manque = somme - 2 * n
    val enonce = "Les jetons du porte-monnaie\n\nUne poche contient des jetons de 2 € et des jetons de 5 € : ${n} jetons en tout, pour une somme de ${somme} €.\n\nCombien y a-t-il de jetons de 5 € ?"
    val reponse = "${y}"
    val indice = "Si tous les jetons valaient 2 €, la poche vaudrait ${2 * n} € : il manque ${manque} €, et chaque jeton de 5 € ajoute 3 €."
    val explication = "${somme} − ${2 * n} = ${manque} ; chaque jeton de 5 € apporte 3 € de plus : ${manque} ÷ 3 = ${y} jetons de 5 €."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi6e8(g: Generateur): DefiPb {
    val c = g.choixI(listOf(6, 9, 12, 15))
    val per = 4 * c
    val t = per / 3
    val enonce = "Carré et triangle\n\nUn carré de côté ${c} cm a exactement le même périmètre qu'un triangle équilatéral.\n\nQuel est le côté du triangle, en cm ?"
    val reponse = "${t}"
    val indice = "Périmètre du carré : ${per} cm. Le triangle équilatéral a 3 côtés égaux."
    val explication = "Périmètre du carré : ${c} × 4 = ${per} cm. Chaque côté du triangle : ${per} ÷ 3 = ${t} cm."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi5e1(g: Generateur): DefiPb {
    val x = g.entier(4, 12); val k = g.entier(2, 4); val ss = g.entier(2, 6)
    val inter = k * x - ss
    val total = 2 * inter
    val enonce = "Le nombre mystère, version corsée\n\nJe pense à un nombre. Je le multiplie par ${k}, je soustrais ${ss}, puis je double le résultat : j'obtiens ${total}.\n\nQuel est ce nombre ?"
    val reponse = "${x}"
    val indice = "Part de la fin : ${total} ÷ 2 = ${inter}, puis ajoute ${ss}."
    val explication = "${total} ÷ 2 = ${inter} ; ${inter} + ${ss} = ${k * x} ; ÷ ${k} → ${x}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi5e2(g: Generateur): DefiPb {
    val t = g.choixI(listOf(500, 600, 900))
    val apres1 = 3 * t / 5
    val reste = 9 * t / 20
    val enonce = "La tarte\n\nUne tarte pèse ${t} g. J'en mange les deux cinquièmes, puis le quart de ce qu'il reste.\n\nQuelle masse de tarte reste-t-il, en grammes ?"
    val reponse = "${reste}"
    val indice = "Après les deux cinquièmes, il reste les trois cinquièmes. Puis tu manges un quart de ce reste : il en reste les trois quarts."
    val explication = "Il reste ${t} × 3/5 = ${apres1} g, puis ${apres1} × 3/4 = ${reste} g."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi5e3(g: Generateur): DefiPb {
    val d = g.choixI(listOf(3, 4, 6, 8))
    val km = 2.5 * (d).toDouble()
    val enonce = "La carte au trésor\n\nSur une carte à l'échelle 1/250 000, deux villes sont distantes de ${d} cm.\n\nQuelle est la distance réelle, en km ?"
    val reponse = decFR(km)
    val indice = "1 cm sur la carte représente 250 000 cm réels. Combien de kilomètres ?"
    val explication = "${d} cm représentent ${d} × 2,5 km = ${decFR(km)} km (car 250 000 cm = 2,5 km)."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi5e4(g: Generateur): DefiPb {
    val c1 = g.choixI(listOf(8, 10, 12)); val kk = g.choixI(listOf(2, 4))
    val c2 = c1 - kk
    val aire = kk * (2 * c1 - kk)
    val enonce = "Les carrés imbriqués\n\nDans un carré de côté ${c1} cm, on place un carré de côté ${c2} cm.\n\nQuelle est l'aire de la bande qui reste, en cm² ?"
    val reponse = "${aire}"
    val indice = "Aire de la bande = aire du grand carré − aire du petit carré."
    val explication = "${c1}² − ${c2}² = ${c1 * c1} − ${c2 * c2} = ${aire} cm²."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi5e5(g: Generateur): DefiPb {
    val t0 = g.entier(-3, 5); val a0 = g.entier(4, 8); val b0 = g.entier(2, 5); val c0 = g.entier(3, 7)
    val t1 = t0 - a0
    val t2 = t1 + b0
    val fin = t2 - c0
    val enonce = "La température\n\nÀ midi, il fait ${t0} °C. En fin d'après-midi, la température baisse de ${a0} °C. Dans la nuit, elle remonte de ${b0} °C, puis au petit matin elle baisse encore de ${c0} °C.\n\nQuelle est la température au petit matin ?"
    val reponse = "${fin}"
    val indice = "Fais les changements un par un, en gardant bien les signes."
    val explication = "${t0} − ${a0} = ${t1} ; ${t1} + ${b0} = ${t2} ; ${t2} − ${c0} = ${fin} °C."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi5e6(g: Generateur): DefiPb {
    val y = g.entier(3, 9); val x = g.entier(4, 12)
    val n = x + y
    val p = 2 * x + 4 * y
    val trop = p - 2 * n
    val enonce = "La cour de ferme\n\nDans une cour, il y a des poules (2 pattes) et des moutons (4 pattes) : ${n} têtes et ${p} pattes.\n\nCombien y a-t-il de moutons ?"
    val reponse = "${y}"
    val indice = "Si tous les animaux avaient 2 pattes, il y en aurait ${2 * n}. Chaque mouton ajoute 2 pattes."
    val explication = "${p} − ${2 * n} = ${trop} pattes en trop ; ${trop} ÷ 2 = ${y} moutons."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi5e7(g: Generateur): DefiPb {
    val a0 = g.choixI(listOf(12, 15, 18, 21, 24))
    val b = (180 - a0) / 3
    val enonce = "Le triangle isocèle\n\nUn triangle isocèle a un angle au sommet qui mesure ${a0} ° de plus qu'un angle de la base.\n\nCombien mesure un angle de la base, en degrés ?"
    val reponse = "${b}"
    val indice = "Les deux angles de la base sont égaux, et la somme des trois angles vaut 180°."
    val explication = "Soit b un angle de la base : b + b + (b + ${a0}) = 180 → 3b = ${180 - a0} → b = ${b}°."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi5e8(g: Generateur): DefiPb {
    val t = g.choixI(listOf(32, 40, 56, 72))
    val reste = t / 8
    val enonce = "L'argent du week-end\n\nJ'ai dépensé les trois quarts de mon argent, puis la moitié de ce qui restait. Il me reste ${reste} €.\n\nCombien d'argent avais-je au départ, en euros ?"
    val reponse = "${t}"
    val indice = "Après les trois quarts, il reste un quart. Après la moitié de ce quart, il reste un huitième du total."
    val explication = "Il reste 1/4 × 1/2 = 1/8 du total : ${reste} × 8 = ${t} €."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi4e1(g: Generateur): DefiPb {
    val v = g.choixI4(listOf(QuadI(60, 2, 15, 135), QuadI(60, 3, 30, 210), QuadI(72, 2, 45, 198), QuadI(90, 2, 30, 225), QuadI(80, 3, 15, 260)))
    val (vv, h, m, d) = v
    val duree = (h).toDouble() + (m).toDouble() / 60.0
    val enonce = "Le train\n\nUn train parcourt ${d} km en ${h} h ${m} min.\n\nQuelle est sa vitesse moyenne, en km/h ?"
    val reponse = "${vv}"
    val indice = "Convertis les minutes en heures : ${m} min = ${decFR((m).toDouble() / 60.0)} h."
    val explication = "Durée : ${h} h ${m} min = ${decFR(duree)} h. Vitesse : ${d} ÷ ${decFR(duree)} = ${vv} km/h."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi4e2(g: Generateur): DefiPb {
    val w = g.entier(6, 15); val d = g.entier(3, 9)
    val per = 4 * w + 2 * d
    val aire = w * (w + d)
    val enonce = "Le rectangle et son aire\n\nUn rectangle a un périmètre de ${per} cm. Sa longueur dépasse sa largeur de ${d} cm.\n\nQuelle est son aire, en cm² ?"
    val reponse = "${aire}"
    val indice = "Périmètre = 2 × (largeur + longueur). Pose longueur = largeur + ${d} et résous."
    val explication = "Largeur : (${per} − 2 × ${d}) ÷ 4 = ${w} cm ; longueur ${w + d} cm ; aire ${w} × ${w + d} = ${aire} cm²."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi4e3(g: Generateur): DefiPb {
    val tri = g.choixI3(listOf(Triple(3, 4, 5), Triple(6, 8, 10), Triple(5, 12, 13), Triple(9, 12, 15), Triple(8, 15, 17), Triple(7, 24, 25)))
    val (a0, b0, c0) = tri
    val somme = a0 * a0 + b0 * b0
    val enonce = "Pythagore direct\n\nUn triangle rectangle a deux côtés de l'angle droit qui mesurent ${a0} cm et ${b0} cm.\n\nQuelle est la longueur de l'hypoténuse, en cm ?"
    val reponse = "${c0}"
    val indice = "Théorème de Pythagore : le carré de l'hypoténuse égale la somme des carrés des deux autres côtés."
    val explication = "${a0}² + ${b0}² = ${a0 * a0} + ${b0 * b0} = ${somme}, donc l'hypoténuse mesure ${c0} cm."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi4e4(g: Generateur): DefiPb {
    val v = g.choixI3(listOf(Triple(1, 120, 32), Triple(1, 180, 48), Triple(1, 240, 64), Triple(2, 150, 30), Triple(2, 200, 40), Triple(2, 250, 50)))
    val (variante, total, reste) = v
    val enonce = if (variante == 1) "L'argent du mois\n\nJ'ai dépensé un tiers de mon argent, puis les trois cinquièmes de ce qu'il restait. Il me reste ${reste} €.\n\nCombien avais-je au départ, en euros ?" else "L'argent du mois\n\nJ'ai dépensé deux cinquièmes de mon argent, puis les deux tiers de ce qu'il restait. Il me reste ${reste} €.\n\nCombien avais-je au départ, en euros ?"
    val reponse = "${total}"
    val indice = "Calcule la fraction du total qui reste à la fin, en multipliant les fractions restantes."
    val explication = if (variante == 1) "Il reste 2/3 × 2/5 = 4/15 du total : ${reste} × 15 ÷ 4 = ${total} €." else "Il reste 3/5 × 1/3 = 1/5 du total : ${reste} × 5 = ${total} €."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi4e5(g: Generateur): DefiPb {
    val ouv = g.choixI3(listOf(Triple(3, 12, 4), Triple(4, 12, 6), Triple(4, 16, 8), Triple(6, 12, 9)))
    val (n1, j1, n2) = ouv
    val travail = n1 * j1
    val j2 = travail / n2
    val enonce = "Le chantier\n\n${n1} ouvriers construisent un mur en ${j1} jours, en travaillant tous au même rythme.\n\nCombien de jours faudrait-il à ${n2} ouvriers, au même rythme ?"
    val reponse = "${j2}"
    val indice = "Plus d'ouvriers, moins de jours : le produit (ouvriers × jours) reste constant."
    val explication = "${n1} × ${j1} = ${travail} « ouvriers-jours » ; ${travail} ÷ ${n2} = ${j2} jours."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi4e6(g: Generateur): DefiPb {
    val k = g.entier(5, 8)
    val limite = 1 shl (k + 1)
    val somme = limite - 1
    val dernier = 1 shl k
    val enonce = "Les puissances de 2\n\nCalcule la somme 1 + 2 + 4 + 8 + … jusqu'à ${dernier} (chaque terme double le précédent).\n\nQue vaut cette somme ?"
    val reponse = "${somme}"
    val indice = "Compare la somme avec le double du dernier terme : que manque-t-il ?"
    val explication = "En ajoutant 1 à la somme, on obtient ${limite} : la somme vaut donc ${limite} − 1 = ${somme}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi4e7(g: Generateur): DefiPb {
    val tab = g.choixI2(listOf(84 to 60, 72 to 48, 96 to 60, 80 to 64, 90 to 75))
    val (a0, b0) = tab
    var u = a0; var v = b0
    while (v != 0) { val r = u % v; u = v; v = r }
    val pgcd = u
    val enonce = "Les sachets de carrés\n\nUne tablette de chocolat a ${a0} carrés, une autre en a ${b0}. On prépare des sachets identiques contenant le même nombre de carrés de chaque tablette, sans rien casser et en utilisant tous les carrés.\n\nQuel est le plus grand nombre de carrés par sachet ?"
    val reponse = "${pgcd}"
    val indice = "Cherche le plus grand diviseur commun (algorithme d'Euclide : divise, garde le reste, recommence)."
    val explication = "PGCD(${a0}, ${b0}) = ${pgcd} : on fait des sachets de ${pgcd} carrés de chaque tablette."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi4e8(g: Generateur): DefiPb {
    val duo = g.choixI2(listOf(43 to 12, 38 to 10, 47 to 15, 41 to 13))
    val (p0, f0) = duo
    val t = p0 - 2 * f0
    val pere = p0 + t
    val fils = f0 + t
    val enonce = "Le père et le fils\n\nUn père a ${p0} ans et son fils ${f0} ans.\n\nDans combien d'années l'âge du père sera-t-il le double de celui du fils ?"
    val reponse = "${t}"
    val indice = "Écris ${p0} + x = 2 × (${f0} + x), puis résous."
    val explication = "${p0} + ${t} = ${pere} et 2 × (${fils}) = ${2 * fils} : le double est atteint dans ${t} ans."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi3e1(g: Generateur): DefiPb {
    val duo = g.choixI2(listOf(250 to 180, 200 to 150, 180 to 210, 220 to 140))
    val (c, t) = duo
    val s1 = 2 * c + t
    val s2 = c + 2 * t
    val ticket1 = decFR((s1).toDouble() / 100.0)
    val ticket2 = decFR((s2).toDouble() / 100.0)
    val sommeTickets = s1 + s2
    val enonce = "Au café\n\nDeux cafés et un thé coûtent ${ticket1} €. Un café et deux thés coûtent ${ticket2} €.\n\nCombien coûte un café, en centimes ?"
    val reponse = "${c}"
    val indice = "Additionne les deux tickets : 3 cafés + 3 thés = un prix rond. Soustrais-les : un café − un thé."
    val explication = "En additionnant : 3 × (café + thé) = ${sommeTickets} centimes, donc café + thé = ${c + t}. Alors café = ${s1} − ${c + t} = ${c} centimes."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi3e2(g: Generateur): DefiPb {
    val duo = g.choixI2(listOf(12 to 27, 14 to 33, 16 to 28))
    val (ss, pp) = duo
    val carre = ss * ss
    val r = carre - 2 * pp
    val enonce = "Identités remarquables\n\nDeux nombres x et y vérifient : x + y = ${ss} et x × y = ${pp}.\n\nQue vaut x² + y² ?"
    val reponse = "${r}"
    val indice = "Développe (x + y)² = x² + 2xy + y²."
    val explication = "(x + y)² = ${carre} = x² + y² + 2 × ${pp}, donc x² + y² = ${carre} − ${2 * pp} = ${r}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi3e3(g: Generateur): DefiPb {
    val tri = g.choixIIB(listOf(QuadIIB(5, 12, 13, true), QuadIIB(6, 7, 11, false), QuadIIB(9, 40, 41, true), QuadIIB(8, 10, 12, false), QuadIIB(7, 24, 25, true)))
    val (a0, b0, c0, rect) = tri
    val somme = a0 * a0 + b0 * b0
    val explication = if (rect) "${a0}² + ${b0}² = ${a0 * a0} + ${b0 * b0} = ${somme} = ${c0}² : d'après la réciproque de Pythagore, le triangle est rectangle." else "${a0}² + ${b0}² = ${a0 * a0} + ${b0 * b0} = ${somme} ≠ ${c0 * c0} : le triangle n'est pas rectangle."
    val enonce = "Rectangle ou pas ?\n\nUn triangle a des côtés de ${a0} cm, ${b0} cm et ${c0} cm.\n\nEst-il rectangle ? Réponds par oui ou par non."
    val reponse = if (rect) "oui" else "non"
    val indice = "Vérifie si le carré du plus grand côté égale la somme des carrés des deux autres."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi3e4(g: Generateur): DefiPb {
    val duo = g.choixI3(listOf(Triple(6, 4, 10), Triple(9, 6, 8), Triple(8, 5, 12), Triple(10, 4, 7)))
    val (h, o1, o2) = duo
    val rapport = (h).toDouble() / (o1).toDouble()
    val hh = rapport * (o2).toDouble()
    val enonce = "L'ombre du mât\n\nUn mât vertical de ${h} m projette une ombre de ${o1} m. Au même moment, un arbre projette une ombre de ${o2} m.\n\nQuelle est la hauteur de l'arbre, en mètres ?"
    val reponse = decFR(hh)
    val indice = "Les triangles sont semblables : hauteur ÷ ombre est le même rapport pour les deux."
    val explication = "Rapport : ${h} ÷ ${o1} = ${decFR(rapport)} ; hauteur arbre = ${decFR(rapport)} × ${o2} = ${decFR(hh)} m."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi3e5(g: Generateur): DefiPb {
    val s6 = g.choixI(listOf(5, 6, 7, 8, 9))
    var compt = 0
    val morceaux = mutableListOf<String>()
    for (d1 in 1..6) {
    val d2 = s6 - d1
    if (d2 >= 1 && d2 <= 6) { compt += 1; morceaux.add("${d1}+${d2}") }
    }
    val enonce = "Les deux dés\n\nOn lance deux dés à 6 faces et on note la somme des deux résultats.\n\nCombien de tirages différents donnent une somme de ${s6} ?"
    val reponse = "${compt}"
    val indice = "Pour chaque résultat du premier dé, cherche le résultat du second qui donne la somme ${s6}."
    val explication = "Tirages : ${morceaux.joinToString(", ")} — soit ${compt} tirages."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi3e6(g: Generateur): DefiPb {
    val duo = g.choixI2(listOf(4 to 120, 6 to 180, 8 to 240, 4 to 180))
    val (gg, ll) = duo
    val prod = gg * ll
    val enonce = "PGCD et PPCM\n\nDeux nombres ont un PGCD égal à ${gg} et un PPCM égal à ${ll}.\n\nQue vaut leur produit a × b ?"
    val reponse = "${prod}"
    val indice = "Rappel de cours : PGCD(a, b) × PPCM(a, b) = a × b."
    val explication = "a × b = ${gg} × ${ll} = ${prod}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi3e7(g: Generateur): DefiPb {
    val quad = g.choixI4(listOf(QuadI(3, 7, 2, 5), QuadI(5, 4, 3, 6), QuadI(4, 9, 2, 1), QuadI(6, 5, 4, 7)))
    val (a0, b0, c0, d0) = quad
    val droite = b0 + d0
    val gauche = a0 - c0
    val x = droite / gauche
    val enonce = "L'équation piégée\n\nPour quel nombre x a-t-on exactement : ${a0}x − ${b0} = ${c0}x + ${d0} ?"
    val reponse = "${x}"
    val indice = "Regroupe les x d'un côté et les nombres de l'autre."
    val explication = "${a0}x − ${c0}x = ${b0} + ${d0} → ${gauche}x = ${droite} → x = ${droite} ÷ ${gauche} = ${x}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi3e8(g: Generateur): DefiPb {
    val duo = g.choixI2(listOf(12 to 16, 14 to 10, 16 to 8, 10 to 14))
    val (m1, m2) = duo
    val total = 5 * m1 + 3 * m2
    val moy = (total).toDouble() / 8.0
    val enonce = "Les notes du trimestre\n\nAu trimestre, Léa a eu 5 notes de ${m1}/20 et 3 notes de ${m2}/20.\n\nQuelle est sa moyenne générale (sur 20) ?"
    val reponse = decFR(moy)
    val indice = "Additionne toutes les notes puis divise par le nombre total de notes."
    val explication = "(5 × ${m1} + 3 × ${m2}) ÷ 8 = ${total} ÷ 8 = ${decFR(moy)}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi2nd1(g: Generateur): DefiPb {
    val a0 = g.choixI(listOf(10, 20, 25, 50))
    val baisse = (a0 * a0).toDouble() / 100.0
    val coef = 1 - (a0 * a0).toDouble() / 10000.0
    val enonce = "Hausse puis baisse\n\nUn prix augmente de ${a0} %, puis baisse aussitôt de ${a0} %.\n\nAu total, de combien de pourcentages a-t-il baissé ? (réponds avec le nombre : pour 5 % réponds 5)"
    val reponse = decFR(baisse)
    val indice = "Prends un prix de 100 € et applique les deux changements l'un après l'autre."
    val explication = "Depuis 100 € : × ${decFR(1 + (a0).toDouble() / 100)} puis × ${decFR(1 - (a0).toDouble() / 100)} = ${decFR(coef)} ; baisse de ${decFR(baisse)} %."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi2nd2(g: Generateur): DefiPb {
    val s0 = g.choixI(listOf(4, 6, 8, 10))
    val k = s0 * s0 / 4
    val enonce = "La racine double\n\nL'équation x² − ${s0}x + k = 0 (avec k inconnu) a une unique solution.\n\nQue vaut k ?"
    val reponse = "${k}"
    val indice = "Une unique solution signifie que le discriminant est nul : ${s0}² − 4k = 0."
    val explication = "Δ = ${s0 * s0} − 4k = 0 → k = ${s0 * s0} ÷ 4 = ${k}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi2nd3(g: Generateur): DefiPb {
    val duo = g.choixI2(listOf(11 to 5, 13 to 7, 17 to 9, 15 to 3))
    val (ss, dd) = duo
    val x = (ss + dd) / 2
    val y = (ss - dd) / 2
    val prod = x * y
    val enonce = "Somme et différence\n\nOn sait que x + y = ${ss} et x − y = ${dd}.\n\nQue vaut x × y ?"
    val reponse = "${prod}"
    val indice = "Trouve d'abord x et y : additionne puis soustrais les deux égalités."
    val explication = "x = (${ss} + ${dd}) ÷ 2 = ${x} et y = (${ss} − ${dd}) ÷ 2 = ${y} ; produit = ${x} × ${y} = ${prod}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi2nd4(g: Generateur): DefiPb {
    val r0 = g.choixI(listOf(3, 4, 5, 6))
    val diag = 2 * r0
    val aire = diag * diag / 2
    val enonce = "Le carré inscrit\n\nUn carré est inscrit dans un cercle de rayon ${r0} cm (ses sommets sont sur le cercle).\n\nQuelle est l'aire du carré, en cm² ?"
    val reponse = "${aire}"
    val indice = "La diagonale du carré est un diamètre du cercle ; aire d'un carré = diagonale² ÷ 2."
    val explication = "Diagonale = ${diag} cm ; aire = ${diag}² ÷ 2 = ${diag * diag} ÷ 2 = ${aire} cm²."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi2nd5(g: Generateur): DefiPb {
    val trio = g.choixI3(listOf(Triple(15, 17, 16), Triple(10, 12, 11), Triple(14, 18, 16), Triple(12, 20, 14)))
    val (m1, m2, m3) = trio
    val somme = m1 + m2 + m3
    val enonce = "Les moyennes croisées\n\nLa moyenne de x et y vaut ${m1}, celle de y et z vaut ${m2}, celle de x et z vaut ${m3}.\n\nQue vaut x + y + z ?"
    val reponse = "${somme}"
    val indice = "Additionne les trois égalités : chaque variable y est comptée deux fois."
    val explication = "2(x + y + z) = 2 × (${m1} + ${m2} + ${m3}) = ${2 * somme}, donc x + y + z = ${somme}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi2nd6(g: Generateur): DefiPb {
    val t0 = g.choixI(listOf(10, 5, 20, 8))
    val coef = 1 + (t0).toDouble() / 100
    val apres1 = 1000 * coef
    val v = apres1 * coef
    val enonce = "Les intérêts composés\n\nOn place 1 000 € à ${t0} % par an, intérêts composés (les intérêts rapportent à leur tour).\n\nQuelle est la valeur du placement après 2 ans, en euros ?"
    val reponse = decFR(v)
    val indice = "Applique le coefficient ${decFR(coef)} deux fois de suite."
    val explication = "1 000 × ${decFR(coef)} = ${decFR(apres1)} ; puis × ${decFR(coef)} = ${decFR(v)} €."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi2nd7(g: Generateur): DefiPb {
    val quad = g.choixI4(listOf(QuadI(18, 15, 7, 4), QuadI(20, 14, 6, 3), QuadI(16, 17, 8, 5), QuadI(22, 13, 9, 2)))
    val (a0, e0, d0, n0) = quad
    val langue = a0 + e0 - d0
    val total = langue + n0
    val enonce = "La classe de langues\n\nDans une classe, ${a0} élèves apprennent l'allemand, ${e0} l'espagnol, ${d0} apprennent les deux et ${n0} n'en apprennent aucun.\n\nCombien d'élèves compte la classe ?"
    val reponse = "${total}"
    val indice = "Ceux qui apprennent les deux sont comptés deux fois si on additionne tout."
    val explication = "Allemand ou espagnol : ${a0} + ${e0} − ${d0} = ${langue} ; plus les ${n0} sans langue : ${total} élèves."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi2nd8(g: Generateur): DefiPb {
    val quad = g.choixI5(listOf(QuintI(1, 2, 7, 10, 10), QuintI(0, 0, 9, 12, 15), QuintI(-5, 12, 4, 24, 15), QuintI(0, 0, 8, -6, 10)))
    val (x1, y1, x2, y2, d0) = quad
    val enonce = "La distance\n\nA( ${x1} ; ${y1} ) et B( ${x2} ; ${y2} ) dans un repère orthonormé.\n\nQuelle est la distance AB ?"
    val reponse = "${d0}"
    val indice = "Théorème de Pythagore sur les différences de coordonnées."
    val explication = "AB² = (${x2} − (${x1}))² + (${y2} − (${y1}))² = ${d0 * d0}, donc AB = ${d0}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi1ere1(g: Generateur): DefiPb {
    val trio = g.choixD3(listOf(Triple(100.0, 1.05, 20.0), Triple(200.0, 1.1, 10.0), Triple(150.0, 1.1, 15.0), Triple(120.0, 1.05, 30.0)))
    val (u0, r0, a0) = trio
    val u1 = r0 * u0 + a0
    val u2 = r0 * u1 + a0
    val enonce = "La suite récurrente\n\nUne suite est définie par u₀ = ${decFR(u0)} et, pour tout n : uₙ₊₁ = ${decFR(r0)} × uₙ + ${decFR(a0)}.\n\nQue vaut u₂ ?"
    val reponse = decFR(u2)
    val indice = "Calcule d'abord u₁, puis refais exactement la même opération."
    val explication = "u₁ = ${decFR(r0)} × ${decFR(u0)} + ${decFR(a0)} = ${decFR(u1)} ; u₂ = ${decFR(r0)} × ${decFR(u1)} + ${decFR(a0)} = ${decFR(u2)}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi1ere2(g: Generateur): DefiPb {
    val duo = g.choixI2(listOf(6 to 9, 9 to 18, 12 to 27))
    val (b0, c0) = duo
    val somme = 2 * b0 / 3
    val enonce = "Les extrema\n\nUn polynôme f(x) = x³ − ${b0}x² + ${c0}x admet deux extrema locaux.\n\nQue vaut la somme des abscisses de ces deux extrema ?"
    val reponse = decFR((somme).toDouble())
    val indice = "Les extrema annulent f′(x) = 3x² − ${2 * b0}x + ${c0}. Dans un trinôme ax² + bx + c, la somme des racines vaut −b/a."
    val explication = "f′(x) = 3x² − ${2 * b0}x + ${c0} : somme des racines = ${2 * b0} ÷ 3 = ${somme}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi1ere3(g: Generateur): DefiPb {
    val trio = g.choixD3(listOf(Triple(0.5, 0.4, 0.5), Triple(0.6, 0.5, 0.6), Triple(0.4, 0.5, 0.4)))
    val (pa, pba, pb) = trio
    val inter = pa * pba
    val pab = inter / pb
    val enonce = "Probabilités conditionnelles\n\nOn sait que P(A) = ${decFR(pa)}, P(B sachant A) = ${decFR(pba)} et P(B) = ${decFR(pb)}.\n\nQue vaut P(A sachant B) ?"
    val reponse = decFR(pab)
    val indice = "P(A ∩ B) = P(A) × P(B sachant A), puis P(A sachant B) = P(A ∩ B) ÷ P(B)."
    val explication = "P(A ∩ B) = ${decFR(pa)} × ${decFR(pba)} = ${decFR(inter)} ; P(A sachant B) = ${decFR(inter)} ÷ ${decFR(pb)} = ${decFR(pab)}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi1ere4(g: Generateur): DefiPb {
    val duo = g.choixI2(listOf(4 to 9, 6 to 7, 8 to 15, 10 to 21))
    val (ss, pp) = duo
    val p1 = 1 - ss + pp
    val pm1 = 1 + ss + pp
    val enonce = "Le trinôme mystère\n\nP(x) = x² − sx + p où s et p sont inconnus. On sait que P(1) = ${p1} et P(−1) = ${pm1}.\n\nQue vaut p ?"
    val reponse = "${pp}"
    val indice = "P(1) = 1 − s + p et P(−1) = 1 + s + p : additionne puis soustrais ces deux égalités."
    val explication = "En additionnant : 2 + 2p = ${2 + 2 * pp} → p = ${pp}. (Et s = ${ss}, cohérent avec P(1) = ${p1}.)"
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi1ere5(g: Generateur): DefiPb {
    val tri = g.choixSept(listOf(SeptIIB(1, 2, 4, 6, 7, 10, true), SeptIIB(0, 0, 3, 1, 6, 3, false), SeptIIB(2, 3, 5, 7, 8, 11, true), SeptIIB(1, 1, 4, 5, 9, 11, false)))
    val (xa, ya, xb, yb, xc, yc, ok) = tri
    val det = (xb - xa) * (yc - yb) - (yb - ya) * (xc - xb)
    val explication = if (ok) "vect(AB) = (${xb - xa} ; ${yb - ya}) et vect(BC) = (${xc - xb} ; ${yc - yb}) sont colinéaires (déterminant nul) : les points sont alignés." else "vect(AB) = (${xb - xa} ; ${yb - ya}) et vect(BC) = (${xc - xb} ; ${yc - yb}) : déterminant ${det} ≠ 0, donc ils ne sont pas alignés."
    val enonce = "Alignés ou pas ?\n\nLes points A( ${xa} ; ${ya} ), B( ${xb} ; ${yb} ) et C( ${xc} ; ${yc} ) sont-ils alignés ? Réponds par oui ou par non."
    val reponse = if (ok) "oui" else "non"
    val indice = "Compare les vecteurs AB et BC : leur déterminant (x₁ × y₂ − y₁ × x₂) dit s'ils sont colinéaires."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi1ere6(g: Generateur): DefiPb {
    val p0 = g.choixI(listOf(24, 36, 44, 60))
    val cote = p0 / 4
    val aire = cote * cote
    val enonce = "L'aire maximale\n\nParmi tous les rectangles de périmètre ${p0} cm, on cherche celui d'aire maximale.\n\nQuelle est cette aire maximale, en cm² ?"
    val reponse = "${aire}"
    val indice = "Pour un périmètre fixé, l'aire est maximale quand le rectangle est un carré."
    val explication = "Carré de côté ${p0} ÷ 4 = ${cote} cm : aire = ${cote}² = ${aire} cm²."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi1ere7(g: Generateur): DefiPb {
    val duo = g.choixI2(listOf(7 to 43, 5 to 32, 12 to 48, 3 to 39))
    val (u1, u10) = duo
    val raison = (u10 - u1) / 9
    val u20 = u1 + 19 * raison
    val enonce = "La suite arithmétique\n\nUne suite arithmétique commence à u₁ = ${u1} et atteint u₁₀ = ${u10}.\n\nQue vaut u₂₀ ?"
    val reponse = "${u20}"
    val indice = "La raison vaut (u₁₀ − u₁) ÷ 9 ; puis u₂₀ = u₁ + 19 × raison."
    val explication = "Raison : (${u10} − ${u1}) ÷ 9 = ${raison} ; u₂₀ = ${u1} + 19 × ${raison} = ${u20}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defi1ere8(g: Generateur): DefiPb {
    val duo = g.choixI2(listOf(5 to 3, 4 to 2, 3 to 1, 6 to 3))
    val (n0, k0) = duo
    var comb = 1
    for (i in 1..k0) { comb = comb * (n0 - k0 + i) / i }
    val totale = 1 shl n0
    val proba = (comb).toDouble() / (totale).toDouble()
    val enonce = "Lancer de pièce\n\nOn lance ${n0} fois une pièce équilibrée.\n\nQuelle est la probabilité d'obtenir exactement ${k0} fois pile ? (réponds avec un nombre décimal)"
    val reponse = decFR(proba)
    val indice = "Il y a ${totale} résultats possibles ; compte les combinaisons C(${n0}, ${k0})."
    val explication = "C(${n0}, ${k0}) = ${comb} ; ${comb} ÷ ${totale} = ${decFR(proba)}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defiTerm1(g: Generateur): DefiPb {
    val trio = g.choixD3(listOf(Triple(2.0, 2.0, 3.0), Triple(4.0, 2.0, 3.0), Triple(5.0, 3.0, 1.0), Triple(1.0, 3.0, 2.0)))
    val (u0, r0, a0) = trio
    val u1 = r0 * u0 + a0
    val u2 = r0 * u1 + a0
    val u3 = r0 * u2 + a0
    val enonce = "Suite récurrente, jusqu'à u₃\n\nSuite définie par u₀ = ${decFR(u0)} et uₙ₊₁ = ${decFR(r0)} uₙ + ${decFR(a0)}.\n\nQue vaut u₃ ?"
    val reponse = decFR(u3)
    val indice = "Applique trois fois la même formule, pas à pas."
    val explication = "u₁ = ${decFR(u1)} ; u₂ = ${decFR(u2)} ; u₃ = ${decFR(u3)}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defiTerm2(g: Generateur): DefiPb {
    val duo = g.choixI2(listOf(2 to 1, 3 to 3, 2 to 3, 3 to 1))
    val (a0, b0) = duo
    val f0 = a0 + b0
    val enonce = "Dérivée d'un produit\n\nf(x) = (${a0}x + ${b0}) e^x.\n\nQue vaut f′(0) ?"
    val reponse = "${f0}"
    val indice = "Dérive un produit : (uv)′ = u′v + uv′ avec u = ${a0}x + ${b0} et v = e^x."
    val explication = "f′(x) = (${a0} + ${a0}x + ${b0}) e^x ; f′(0) = ${f0} × 1 = ${f0}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defiTerm3(g: Generateur): DefiPb {
    val trio = g.choixI3(listOf(Triple(3, 2, 2), Triple(3, 4, 2), Triple(6, 2, 2), Triple(3, 4, 3), Triple(3, 2, 3)))
    val (a0, b0, n0) = trio
    val cube = n0 * n0 * n0
    val carre = n0 * n0
    val integrale = a0 * cube / 3 + b0 * carre / 2
    val ca = decFR((a0).toDouble() / 3)
    val cb = decFR((b0).toDouble() / 2)
    val enonce = "Le calcul d'aire\n\nCalcule l'intégrale de 0 à ${n0} de la fonction f(x) = ${a0}x² + ${b0}x.\n\nQue vaut cette intégrale ?"
    val reponse = "${integrale}"
    val indice = "Une primitive de ${a0}x² + ${b0}x est ${ca}x³ + ${cb}x²."
    val explication = "F(${n0}) − F(0) = ${ca} × ${cube} + ${cb} × ${carre} = ${integrale}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defiTerm4(g: Generateur): DefiPb {
    val trio = g.choixD3(listOf(Triple(0.3, 0.9, 0.5), Triple(0.2, 0.8, 0.4), Triple(0.4, 0.75, 0.6), Triple(0.5, 0.7, 0.5)))
    val (pa, pba, pb) = trio
    val inter = pa * pba
    val pab = inter / pb
    val enonce = "Formule de Bayes\n\nP(A) = ${decFR(pa)}, P(B sachant A) = ${decFR(pba)}, P(B) = ${decFR(pb)}.\n\nQue vaut P(A sachant B) ?"
    val reponse = decFR(pab)
    val indice = "P(A ∩ B) = P(A) × P(B sachant A), puis divise par P(B)."
    val explication = "P(A ∩ B) = ${decFR(pa)} × ${decFR(pba)} = ${decFR(inter)} ; P(A sachant B) = ${decFR(inter)} ÷ ${decFR(pb)} = ${decFR(pab)}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defiTerm5(g: Generateur): DefiPb {
    val duo = g.choixI2(listOf(2 to 6, 3 to 7, 5 to 5, 2 to 8))
    val (b0, k0) = duo
    var terme = 1; var somme = 0
    for (unused in 1..k0) { terme *= b0; somme += terme }
    val prochain = b0 * terme
    val enonce = "Somme géométrique\n\nS = ${b0} + ${b0}² + … + ${b0}^${k0} (tous les termes jusqu'à la puissance ${k0}).\n\nQue vaut S ?"
    val reponse = "${somme}"
    val indice = "Multiplie S par ${b0} et compare avec S : la différence révèle la formule."
    val explication = "S = (${prochain} − ${b0}) ÷ ${b0 - 1} = ${somme}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defiTerm6(g: Generateur): DefiPb {
    val duo = g.choixI2(listOf(3 to 5, 6 to 2, 6 to 5, 3 to 2))
    val (r0, h0) = duo
    val volume = 3.14 * (r0 * r0 * h0).toDouble() / 3.0
    val enonce = "Le volume du cône\n\nUn cône a un rayon de ${r0} cm et une hauteur de ${h0} cm (on prend π ≈ 3,14).\n\nQuel est son volume, en cm³ ?"
    val reponse = decFR(volume)
    val indice = "V = π × r² × h ÷ 3."
    val explication = "V = 3,14 × ${r0 * r0} × ${h0} ÷ 3 = ${decFR(volume)} cm³."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defiTerm7(g: Generateur): DefiPb {
    val duo = g.choixI2(listOf(7 to 4, 3 to 2, 12 to 5, 5 to 6))
    val (u1, r0) = duo
    val u20 = u1 + 19 * r0
    val somme = 10 * (u1 + u20)
    val enonce = "Somme des 20 premiers termes\n\nSuite arithmétique de premier terme u₁ = ${u1} et de raison ${r0}.\n\nQue vaut la somme des 20 premiers termes (de u₁ à u₂₀) ?"
    val reponse = "${somme}"
    val indice = "S = nombre de termes × (premier + dernier) ÷ 2 ; calcule d'abord u₂₀ = u₁ + 19 × raison."
    val explication = "u₂₀ = ${u1} + 19 × ${r0} = ${u20} ; S = 20 × (${u1} + ${u20}) ÷ 2 = ${somme}."
    return DefiPb(enonce, reponse, indice, explication)
}
private fun defiTerm8(g: Generateur): DefiPb {
    val duo = g.choixI2(listOf(5 to 3, 6 to 3, 5 to 4, 6 to 2))
    val (n0, k0) = duo
    var comb = 1
    for (i in 1..k0) { comb = comb * (n0 - k0 + i) / i }
    val totale = 1 shl n0
    val proba = (comb).toDouble() / (totale).toDouble()
    val enonce = "Schéma de Bernoulli\n\nOn répète ${n0} fois une expérience de Bernoulli de probabilité de succès p = 0,5.\n\nQuelle est la probabilité d'obtenir exactement ${k0} succès ? (décimal)"
    val reponse = decFR(proba)
    val indice = "X suit la loi binomiale B(${n0} ; 0,5) : P(X = ${k0}) = C(${n0}, ${k0}) × 0,5^${n0}."
    val explication = "C(${n0}, ${k0}) = ${comb} ; ${comb} ÷ ${totale} = ${decFR(proba)}."
    return DefiPb(enonce, reponse, indice, explication)
}
