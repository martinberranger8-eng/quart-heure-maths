package fr.lequartheuremaths.app

// 🎨 Le fond des écrans se compose en deux étapes, comme sur iOS : d'abord le motif,
// puis la couleur. Les motifs sont dessinés avec la couleur de l'app, sur la couleur choisie.

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import kotlin.math.sin

internal data class MotifFond(val id: String, val nom: String, val gradient: Boolean, val motif: String?)

internal object MotifsFond {
    val tous = listOf(
        MotifFond("uni", "Uni", false, null),
        MotifFond("degrade", "Dégradé", true, null),
        MotifFond("grille", "Cahier", false, "grille"),
        MotifFond("points", "Points", false, "points"),
        MotifFond("millimetre", "Millimétré", false, "millimetre"),
        MotifFond("rayures", "Rayures", false, "rayures"),
        MotifFond("formules", "Formules", false, "formules"),
        MotifFond("etoiles", "Étoiles", false, "etoiles"),
        MotifFond("bulles", "Bulles", false, "bulles"),
        MotifFond("treillis", "Treillis", false, "treillis"),
        MotifFond("vague", "Vague", false, "vague")
    )
    fun par(id: String): MotifFond = tous.firstOrNull { it.id == id } ?: tous[0]
}

internal data class PaletteFond(
    val id: String, val nom: String,
    val lr: Int, val lg: Int, val lb: Int,
    val dr: Int, val dg: Int, val db: Int
)

internal object PalettesFond {
    val tous = listOf(
        PaletteFond("neige", "Neige", 247, 248, 253, 19, 19, 41),
        PaletteFond("violette", "Violette", 237, 233, 254, 18, 18, 42),
        PaletteFond("ocean", "Océan", 224, 242, 254, 8, 34, 55),
        PaletteFond("rosee", "Rosée", 253, 231, 255, 27, 16, 54),
        PaletteFond("menthe", "Menthe", 217, 249, 231, 6, 34, 24),
        PaletteFond("peche", "Pêche", 255, 237, 226, 38, 20, 12),
        PaletteFond("lavande", "Lavande", 228, 231, 250, 14, 16, 44),
        PaletteFond("sable", "Sable", 250, 244, 227, 34, 28, 14),
        PaletteFond("fraise", "Fraise", 254, 226, 231, 46, 14, 22),
        PaletteFond("citron", "Citron", 254, 249, 195, 43, 35, 8),
        PaletteFond("kiwi", "Kiwi", 231, 250, 208, 20, 40, 12),
        PaletteFond("turquoise", "Turquoise", 204, 251, 241, 8, 42, 38),
        PaletteFond("nuit", "Nuit étoilée", 226, 232, 252, 2, 6, 23),
        PaletteFond("cacao", "Cacao", 247, 235, 225, 30, 20, 14),
        PaletteFond("argent", "Argent", 238, 242, 246, 26, 30, 36),
        PaletteFond("braise", "Braise", 254, 226, 213, 52, 14, 8)
    )
    fun par(id: String): PaletteFond = tous.firstOrNull { it.id == id } ?: tous[0]
}

internal fun PaletteFond.base(dark: Boolean): Color =
    if (dark) Color(dr / 255f, dg / 255f, db / 255f) else Color(lr / 255f, lg / 255f, lb / 255f)

// Second ton du dégradé : plus clair le jour, plus sombre la nuit.
internal fun PaletteFond.ton2(dark: Boolean): Color {
    val b = base(dark)
    return if (dark) Color(b.red * 0.70f, b.green * 0.70f, b.blue * 0.70f)
    else Color(
        b.red + (1f - b.red) * 0.35f,
        b.green + (1f - b.green) * 0.35f,
        b.blue + (1f - b.blue) * 0.35f
    )
}

private data class Deco(val x: Float, val y: Float, val symbole: String, val taille: Float)

private val decoFormules = listOf(
    Deco(0.10f, 0.14f, "π", 26f), Deco(0.34f, 0.08f, "∑", 20f), Deco(0.56f, 0.18f, "√", 23f), Deco(0.80f, 0.10f, "×", 26f),
    Deco(0.92f, 0.32f, "÷", 20f), Deco(0.18f, 0.44f, "+", 23f), Deco(0.46f, 0.40f, "π", 18f), Deco(0.68f, 0.54f, "=", 21f),
    Deco(0.88f, 0.64f, "√", 18f), Deco(0.10f, 0.74f, "∑", 19f), Deco(0.36f, 0.84f, "×", 22f), Deco(0.62f, 0.88f, "π", 20f),
    Deco(0.84f, 0.94f, "+", 18f)
)

private val decoEtoiles = listOf(
    Deco(0.08f, 0.12f, "✦", 16f), Deco(0.30f, 0.07f, "+", 14f), Deco(0.52f, 0.16f, "✦", 12f), Deco(0.74f, 0.09f, "•", 16f),
    Deco(0.92f, 0.20f, "✦", 15f), Deco(0.16f, 0.36f, "+", 13f), Deco(0.42f, 0.32f, "•", 14f), Deco(0.64f, 0.42f, "✦", 17f),
    Deco(0.86f, 0.50f, "+", 14f), Deco(0.10f, 0.62f, "✦", 13f), Deco(0.34f, 0.72f, "•", 15f), Deco(0.58f, 0.80f, "+", 14f),
    Deco(0.80f, 0.88f, "✦", 16f), Deco(0.22f, 0.92f, "✦", 12f)
)

private val decoBulles = listOf(
    Deco(0.12f, 0.18f, "", 22f), Deco(0.40f, 0.10f, "", 14f), Deco(0.68f, 0.22f, "", 28f), Deco(0.90f, 0.12f, "", 16f),
    Deco(0.22f, 0.46f, "", 16f), Deco(0.52f, 0.42f, "", 24f), Deco(0.80f, 0.52f, "", 15f), Deco(0.10f, 0.72f, "", 26f),
    Deco(0.38f, 0.80f, "", 15f), Deco(0.64f, 0.86f, "", 22f), Deco(0.90f, 0.82f, "", 14f), Deco(0.26f, 0.96f, "", 12f)
)

// Dessine un motif de fond : encre = couleur de l'app, douce selon le thème.
internal fun DrawScope.dessinerMotif(motif: String, encre: Color, mesureur: androidx.compose.ui.text.TextMeasurer) {
    val taille = size
    when (motif) {
        "grille" -> {
            val path = Path()
            var x = 0f
            while (x <= taille.width) { path.moveTo(x, 0f); path.lineTo(x, taille.height); x += 26f }
            var y = 0f
            while (y <= taille.height) { path.moveTo(0f, y); path.lineTo(taille.width, y); y += 26f }
            drawPath(path, encre, style = Stroke(1f))
        }
        "points" -> {
            var yy = 13f; var ligne = 0
            while (yy <= taille.height) {
                var xx = if (ligne % 2 == 0) 13f else 26f
                while (xx <= taille.width) {
                    drawCircle(encre, 1.6f, Offset(xx, yy))
                    xx += 26f
                }
                yy += 26f; ligne++
            }
        }
        "millimetre" -> {
            val fin = Path(); val fort = Path()
            var x = 0f
            while (x <= taille.width) {
                val cible = if (x % 65f == 0f) fort else fin
                cible.moveTo(x, 0f); cible.lineTo(x, taille.height)
                x += 13f
            }
            var y = 0f
            while (y <= taille.height) {
                val cible = if (y % 65f == 0f) fort else fin
                cible.moveTo(0f, y); cible.lineTo(taille.width, y)
                y += 13f
            }
            drawPath(fin, encre, style = Stroke(0.7f))
            drawPath(fort, encre, style = Stroke(1.4f))
        }
        "rayures" -> {
            val path = Path()
            var x = -taille.height
            while (x <= taille.width) { path.moveTo(x, 0f); path.lineTo(x + taille.height, taille.height); x += 24f }
            drawPath(path, encre, style = Stroke(6f, cap = StrokeCap.Butt))
        }
        "formules", "etoiles" -> {
            val donnees = if (motif == "formules") decoFormules else decoEtoiles
            val famille = if (motif == "formules") FontFamily.Serif else FontFamily.SansSerif
            for (d in donnees) {
                drawText(
                    mesureur, d.symbole,
                    topLeft = Offset(d.x * taille.width - 20f, d.y * taille.height - 20f),
                    style = TextStyle(color = encre, fontWeight = FontWeight.Bold, fontSize = d.taille.sp, fontFamily = famille)
                )
            }
        }
        "bulles" -> {
            for (d in decoBulles) {
                drawCircle(encre, d.taille, Offset(d.x * taille.width, d.y * taille.height), style = Stroke(2.2f))
            }
        }
        "treillis" -> {
            val aller = Path(); val retour = Path()
            var x = -taille.height
            while (x <= taille.width) {
                aller.moveTo(x, 0f); aller.lineTo(x + taille.height, taille.height)
                retour.moveTo(x + taille.height, 0f); retour.lineTo(x, taille.height)
                x += 44f
            }
            drawPath(aller, encre, style = Stroke(1.6f))
            drawPath(retour, encre, style = Stroke(1.6f))
        }
        "vague" -> {
            for (k in 0..4) {
                val path = Path()
                val base = taille.height * (0.16f + 0.18f * k)
                var x = 0f
                while (x <= taille.width + 7f) {
                    val y = base + taille.height * 0.045f * sin(x / 46.0 + k * 1.1).toFloat()
                    if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                    x += 7f
                }
                drawPath(path, encre, style = Stroke(2.2f))
            }
        }
    }
}

// Fond composé : la couleur choisie (+ dégradé éventuel), puis le motif par-dessus.
@Composable internal fun SiteFond(dark: Boolean, motifId: String, paletteId: String, accent: Color, modifier: Modifier = Modifier) {
    val m = MotifsFond.par(motifId)
    val p = PalettesFond.par(paletteId)
    val base = p.base(dark)
    val encre = accent.copy(alpha = if (dark) 0.14f else 0.10f)
    val mesureur = rememberTextMeasurer()
    Box(modifier.background(if (m.gradient) Brush.linearGradient(listOf(base, p.ton2(dark))) else SolidColor(base))) {
        if (m.motif != null) Canvas(Modifier.fillMaxSize()) { dessinerMotif(m.motif, encre, mesureur) }
    }
}
