package fr.lequartheuremaths.app

// 🎨 Les 30 couleurs de l'application, exactement celles d'iOS (même ordre, mêmes valeurs).
// light/dark = la couleur principale selon le thème, heroTop/heroBottom = le dégradé du bandeau.

import androidx.compose.ui.graphics.Color

data class AccentData(
    val id: String, val nom: String,
    val lr: Int, val lg: Int, val lb: Int,
    val dr: Int, val dg: Int, val db: Int,
    val tr: Int, val tg: Int, val tb: Int,
    val br: Int, val bg: Int, val bb: Int
)

object Accents {
    val tous = listOf(
        AccentData("indigo", "Indigo", 67, 56, 202, 165, 180, 252, 39, 35, 125, 91, 62, 190),
        AccentData("violet", "Violet", 109, 40, 217, 196, 181, 253, 58, 16, 112, 124, 58, 237),
        AccentData("ocean", "Océan", 2, 132, 199, 125, 211, 252, 12, 74, 110, 14, 116, 144),
        AccentData("forest", "Forêt", 5, 120, 85, 110, 231, 183, 6, 78, 59, 5, 150, 105),
        AccentData("sunset", "Soleil", 194, 65, 12, 253, 186, 116, 124, 45, 18, 220, 90, 18),
        AccentData("rose", "Rose", 190, 24, 93, 249, 168, 212, 112, 11, 55, 200, 42, 100),
        AccentData("emeraude", "Émeraude", 13, 148, 136, 94, 234, 212, 17, 94, 89, 16, 163, 127),
        AccentData("menthe", "Menthe", 22, 163, 74, 134, 239, 172, 6, 78, 59, 34, 197, 94),
        AccentData("ambre", "Ambre", 202, 138, 4, 253, 224, 71, 87, 60, 10, 234, 179, 8),
        AccentData("cerise", "Cerise", 220, 38, 38, 252, 165, 165, 127, 29, 29, 220, 38, 38),
        AccentData("prune", "Prune", 162, 28, 175, 240, 171, 252, 80, 7, 95, 168, 32, 180),
        AccentData("bleuroi", "Bleu roi", 37, 99, 235, 147, 197, 253, 30, 58, 138, 59, 130, 246),
        AccentData("moka", "Moka", 146, 92, 44, 217, 169, 122, 59, 37, 16, 146, 92, 44),
        AccentData("ardoise", "Ardoise", 71, 85, 105, 178, 190, 205, 21, 32, 43, 71, 85, 105),
        AccentData("cyan", "Cyan", 8, 145, 178, 165, 243, 252, 12, 74, 110, 6, 182, 212),
        AccentData("ciel", "Ciel", 12, 154, 214, 186, 230, 253, 3, 105, 161, 56, 189, 248),
        AccentData("marine", "Marine", 30, 64, 175, 147, 197, 253, 16, 36, 90, 37, 99, 235),
        AccentData("lavande", "Lavande", 139, 92, 246, 221, 214, 254, 55, 26, 116, 167, 139, 250),
        AccentData("lilas", "Lilas", 140, 100, 225, 226, 220, 255, 60, 34, 125, 180, 146, 252),
        AccentData("fuchsia", "Fuchsia", 192, 38, 211, 240, 171, 252, 86, 11, 105, 217, 70, 239),
        AccentData("corail", "Corail", 244, 63, 94, 253, 164, 175, 136, 19, 55, 244, 63, 94),
        AccentData("guimauve", "Guimauve", 219, 39, 119, 251, 207, 232, 131, 24, 67, 236, 72, 153),
        AccentData("carmin", "Carmin", 153, 27, 27, 252, 165, 165, 75, 10, 10, 185, 28, 28),
        AccentData("or", "Or", 217, 119, 6, 252, 211, 77, 69, 26, 3, 245, 158, 11),
        AccentData("mandarine", "Mandarine", 234, 88, 12, 253, 186, 116, 91, 33, 4, 249, 115, 22),
        AccentData("chocolat", "Chocolat", 124, 63, 32, 214, 145, 96, 36, 17, 6, 124, 63, 32),
        AccentData("lime", "Lime", 77, 124, 15, 190, 242, 100, 26, 46, 5, 101, 163, 13),
        AccentData("printemps", "Printemps", 16, 185, 129, 167, 243, 208, 6, 90, 62, 16, 185, 129),
        AccentData("sauge", "Sauge", 74, 109, 76, 183, 211, 186, 35, 54, 38, 94, 138, 100),
        AccentData("aubergine", "Aubergine", 113, 28, 99, 226, 168, 200, 47, 13, 42, 147, 51, 130)
    )
    fun par(id: String): AccentData = tous.firstOrNull { it.id == id } ?: tous[0]
}

fun AccentData.couleur(dark: Boolean): Color =
    if (dark) Color(dr / 255f, dg / 255f, db / 255f) else Color(lr / 255f, lg / 255f, lb / 255f)
internal fun AccentData.heroHaut(): Color = Color(tr, tg, tb)
internal fun AccentData.heroBas(): Color = Color(br, bg, bb)
internal fun AccentData.accueilHaut(dark: Boolean): Color = couleur(dark).copy(alpha = if (dark) 0.30f else 0.22f)
internal fun AccentData.accueilBas(dark: Boolean): Color = couleur(dark).copy(alpha = 0.0f)


fun AccentData.heroHaut(): Color = Color(tr / 255f, tg / 255f, tb / 255f)

fun AccentData.heroBas(): Color = Color(br / 255f, bg / 255f, bb / 255f)

private fun melanger(a: Color, b: Color, part: Float): Color = Color(
    a.red + (b.red - a.red) * part,
    a.green + (b.green - a.green) * part,
    a.blue + (b.blue - a.blue) * part
)

private val blanc = Color(1f, 1f, 1f)

// Bandeau de l'accueil : deux stops pâles de la couleur choisie, comme sur iOS.
fun AccentData.accueilHaut(dark: Boolean): Color =
    if (dark) heroHaut().copy(alpha = 1f).let { Color(it.red * 0.30f + 0.06f, it.green * 0.30f + 0.06f, it.blue * 0.30f + 0.09f) }
    else melanger(couleur(false), blanc, 0.86f)

fun AccentData.accueilBas(dark: Boolean): Color =
    if (dark) heroBas().copy(alpha = 1f).let { Color(it.red * 0.34f + 0.06f, it.green * 0.34f + 0.06f, it.blue * 0.34f + 0.09f) }
    else melanger(couleur(false), blanc, 0.72f)

// Fond général : très légèrement teinté par la couleur choisie.
fun AccentData.fond(dark: Boolean): Color =
    if (dark) Color(0.072f, 0.072f, 0.128f) else melanger(blanc, couleur(false), 0.085f)
