package fr.lequartheuremaths.app

// Texte avec formules : rendu KaTeX identique au site et à l'iOS (les $…$ deviennent des
// formules). KaTeX est embarqué dans l'app (hors ligne, sans CDN ni suivi) ; repli CDN
// automatique si les fichiers embarqués manquaient, comme sur l'iPhone.

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

@SuppressLint("SetJavaScriptEnabled")
@Composable internal fun MathText(texte: String, dark: Boolean, couleurTexte: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var hauteur by remember { mutableIntStateOf(40) }
    val cle = texte + if (dark) "|s" else "|c"
    val web = remember(cle) { WebView(context) }
    AndroidView(
        modifier = modifier.height(maxOf(28, hauteur).dp),
        factory = { web },
        onRelease = { it.stopLoading(); it.destroy() },
        update = { w ->
            w.setBackgroundColor(androidx.compose.ui.graphics.Color.Transparent.toArgb())
            w.settings.javaScriptEnabled = true
            w.settings.allowFileAccess = true
            w.isVerticalScrollBarEnabled = false
            val echappe = texte.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            val ink = String.format("#%06X", 0xFFFFFF and couleurTexte.toArgb())
            val html = """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<link rel="stylesheet" href="KaTeX/katex.min.css">
<script src="KaTeX/katex.min.js"></script>
<script src="KaTeX/auto-render.min.js"></script>
<style>body{margin:0;padding:0;background:transparent;color:$ink;font:400 17px/1.45 -apple-system,'Segoe UI',sans-serif;-webkit-text-size-adjust:100%}.katex{font-size:1.02em}</style>
</head><body><div id="c">$echappe</div>
<script>
function rendu(){ try { renderMathInElement(document.getElementById('c'), {delimiters:[{left:'\u0024\u0024',right:'\u0024\u0024',display:true},{left:'\u0024',right:'\u0024',display:false}],throwOnError:false}); } catch(e) {} }
function repli(){ if (typeof katex === 'undefined') {
var l=document.createElement('link'); l.rel='stylesheet'; l.href='https://cdn.jsdelivr.net/npm/katex@0.16.9/dist/katex.min.css'; document.head.appendChild(l);
var a=document.createElement('script'); a.src='https://cdn.jsdelivr.net/npm/katex@0.16.9/dist/katex.min.js'; a.onload=function(){ var b=document.createElement('script'); b.src='https://cdn.jsdelivr.net/npm/katex@0.16.9/dist/contrib/auto-render.min.js'; b.onload=rendu; document.head.appendChild(b); }; document.head.appendChild(a);
} else { rendu(); } }
repli();
</script></body></html>"""
            w.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String?) {
                    view.postDelayed({
                        view.evaluateJavascript("document.body.scrollHeight") { valeur ->
                            valeur.replace("\"", "").toIntOrNull()?.let { if (it > 0) hauteur = it + 6 }
                        }
                    }, 450)
                }
            }
            w.loadDataWithBaseURL("file:///android_asset/", html, "text/html", "utf-8", null)
        }
    )
}

// Comme l'iOS : avec des $ c'est une formule KaTeX, sinon un texte simple.
internal fun contientMaths(texte: String): Boolean = texte.contains("$")
