package fr.lequartheuremaths.app

// 🎉 Célébrations, comme sur iOS : confettis discrets quand un exercice ou un défi réussit,
// et grand écran uniquement quand la série de jours gagne un jour. Jamais de micro-toast.

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Random
import kotlin.math.sin

private val couleursConfettis = listOf(
    Color(0xFFEF4444), Color(0xFFF59E0B), Color(0xFF3B82F6), Color(0xFF22C55E),
    Color(0xFF8B5CF6), Color(0xFFEC4899), Color(0xFF14B8A6), Color(0xFFF97316)
)

// Petits points colorés qui tombent : déclenchés en changeant `trigger` (aucun blocage des touches).
@Composable fun Confettis(trigger: Int, nombre: Int = 26, modifier: Modifier = Modifier) {
    if (trigger <= 0) return
    val avance = remember { Animatable(1f) }
    LaunchedEffect(trigger) {
        avance.snapTo(0f)
        avance.animateTo(1f, tween(1500, easing = LinearEasing))
        avance.snapTo(1f)
    }
    if (avance.value < 1f) {
        Canvas(modifier) {
            val tirage = Random(trigger * 7919L)
            repeat(nombre) { i ->
                val depart = tirage.nextFloat()
                val delai = tirage.nextFloat() * 0.22f
                var t = (avance.value - delai) / 0.78f
                if (t > 0f) {
                    if (t > 1f) t = 1f
                    val x = depart * size.width + sin(t * 6.2f + i) * 20f
                    val y = -30f + t * (size.height + 80f)
                    val rayon = 5f + 7f * tirage.nextFloat()
                    drawCircle(couleursConfettis[i % couleursConfettis.size], rayon, Offset(x, y), alpha = (1f - t).coerceIn(0f, 1f))
                }
            }
        }
    }
}

// Grand écran de fête : apparaît uniquement quand la série gagne un jour (délai géré par l'appelant).
@Composable fun FeteSerie(jours: Int, accent: AccentData, dark: Boolean, onFermer: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0f, 0f, 0f, 0.55f))
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
        contentAlignment = Alignment.Center) {
        Confettis(1, 90, Modifier.fillMaxSize())
        Card(Modifier.fillMaxWidth().padding(28.dp), shape = RoundedCornerShape(28.dp)) {
            Column(
                Modifier.fillMaxWidth().background(
                    Brush.verticalGradient(listOf(accent.heroHaut(), accent.heroBas()))
                ).padding(26.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("🔥", fontSize = 64.sp)
                Spacer(Modifier.height(10.dp))
                Text(if (jours > 1) "$jours jours de suite !" else "Série commencée !",
                    color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("Tu as travaillé des maths aujourd'hui.\nReviens demain pour continuer la série.",
                    color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Button(onClick = onFermer) { Text("Continuer") }
            }
        }
    }
}

// 🔥 Flamme en haut à droite : rebondit quand la série gagne un jour, s'étincelle à chaque exercice fini.
@Composable fun FlammeSerie(jours: Int, etincelles: Int, modifier: Modifier = Modifier) {
    val rebond = remember { Animatable(1f) }
    LaunchedEffect(jours) {
        if (jours > 0) {
            rebond.snapTo(1.7f)
            rebond.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
        }
    }
    val etincelle = remember { Animatable(0f) }
    LaunchedEffect(etincelles) {
        if (etincelles > 0) {
            etincelle.snapTo(1f)
            etincelle.animateTo(0f, tween(750, easing = LinearEasing))
        }
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text("✨", fontSize = 13.sp,
            modifier = Modifier.alpha(etincelle.value).offset(y = ((1f - etincelle.value) * -16f).dp))
        Spacer(Modifier.width(2.dp))
        Text("🔥", fontSize = 21.sp, modifier = Modifier.scale(rebond.value))
        Spacer(Modifier.width(3.dp))
        Text("$jours", fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}
