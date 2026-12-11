#!/usr/bin/env python3
"""Teste avec Swift les fonctions effectivement utilisées par l'interface iOS."""
from pathlib import Path
import subprocess
import tempfile

source = (Path(__file__).resolve().parents[1] / 'QuartHeureMaths/ContentView.swift').read_text(encoding='utf8')
moteur = (Path(__file__).resolve().parents[1] / 'QuartHeureMaths/MathEngine.swift').read_text(encoding='utf8')
def extract(start, end, text=None):
    s = text if text is not None else source
    a = s.index(start); return s[a:s.index(end,a)]
code = 'import Foundation\n' + extract('// --- moteur ---', '// --- interface math ---', moteur) + extract('func plainNumber(', 'struct CompletionField') + extract('struct CompletionField', 'func completionEqual') + extract('func completionEqual(', 'func supportedExercise') + extract('func erreurWhyOptions(', 'func typeLabel') + extract('struct CourseBlock:', 'struct CourseText:') + r'''
assert(completionEqual("-5/6", "−5/6", fraction: true))
assert(completionEqual("5/-6", "−5/6", fraction: true))
assert(!completionEqual("-10/12", "−5/6", fraction: true))
assert(!completionEqual("-5/0", "−5/6", fraction: true))
assert(!completionEqual("-5/7", "−5/6", fraction: true))
if let _ = fractionParts("1000000001/1") { fatalError("fraction trop grande acceptée") }
assert(completionEqual("2,5", "2.5"))
assert(completionEqual("Égalité", "egalite"))
assert(!completionEqual("2,6", "2.5"))
assert(fractionAnswer("f: −5/6") == "−5/6")
assert(fractionAnswer("f: 1/0") == nil)
let blocks = courseBlocks("Introduction\n[retenir]Important[image]Suite[/retenir][exemple]Texte[/exemple]Fin")
assert(blocks.map(\.kind) == ["text", "retenir", "image", "retenir", "exemple", "text"])
assert(blocks.map(\.text) == ["Introduction", "Important", "", "Suite", "Texte", "Fin"])
// Crochets littéraux : protégés à l'analyse, déprotégés à l'affichage (comme le site).
assert(deprotegerMath("\\[E[D]) et \\[E[F])") == "[E[D]) et [E[F])")
let protégé = protegerMath("les demi-droites \\[E[D]) et \\[E[F])")
assert(!protégé.contains("\\[") && protégé.contains("\u{E000}"), "protégé : \(protégé)")
assert(courseBlocks("Intro \\[image\\] gardée").map(\.kind) == ["text"], "balise littérale mal protégée")
let pp = completionPieces("Les demi-droites \\[E[D]) et \\[E[F])")
assert(pp?.count == 5, "pièces : \(String(describing: pp?.map { $0.text + "|" + String($0.field != nil) }))")
assert(pp?[0].text == "Les demi-droites [E", "préfixe 1 : \(pp?.first?.text ?? "?")")
assert(pp?[1].field?.answer == "D", "réponse 1 : \(pp?[1].field?.answer ?? "?")")
assert(pp?[2].text == ") et [E", "préfixe 2 : \(pp?[2].text ?? "?")")
assert(pp?[3].field?.answer == "F", "réponse 2 : \(pp?[3].field?.answer ?? "?")")
assert(pp?[4].text == ")", "fin : \(pp?.last?.text ?? "?")")
let pq = completionPieces("Le côté \\[IJ ; JK ; *IK]")
let e1 = completionPieces("Le côté \\[IJ ; JK ; *IK]")
let e2 = completionPieces("Le côté \\[IJ ; JK]")
let e3 = completionPieces("Le côté \\[AB]")
let e4 = completionPieces("[IJ ; JK]")
let corpsPq = "Le côté \\[IJ ; JK ; *IK]"
let protPq = protegerMath(corpsPq)
let rxPq = try! NSRegularExpression(pattern: "\\[([^\\]]+)\\]")
let nsPq = protPq as NSString
let msPq = rxPq.matches(in: protPq, range: NSRange(location: 0, length: nsPq.length))
let brutPq = msPq.first.map { nsPq.substring(with: NSRange(location: 0, length: $0.range.location)) } ?? "?"
let rawPq = msPq.first.map { nsPq.substring(with: $0.range(at: 1)) } ?? "?"
assert(false, "DIAG3 || e1: \(String(describing: e1?.map { $0.text })) || e2: \(String(describing: e2?.map { $0.text })) || e3: \(String(describing: e3?.map { $0.text })) || e4: \(String(describing: e4?.map { $0.text })) || prot: \(protPq.unicodeScalars.map { $0.value }) || nb: \(msPq.count) || brut: \(brutPq.unicodeScalars.map { $0.value }) || raw: \(rawPq)")
// Moteur de variables du site : tirage, substitution et égalité d'expressions.
let env1 = tirerVariables("a=2..2 ; b=3|5 ; c=a*10")
assert(env1["a"] == 2 && env1["c"] == 20 && (env1["b"] == 3 || env1["b"] == 5))
assert(substituerMath("Somme : {a*b} et {a+1}", env: ["a": 3, "b": 4]) == "Somme : 12 et 4")
assert(substituerMath("$\\dfrac{{a}}{{b}}$", env: ["a": 1, "b": 2]) == "$\\dfrac{{1}}{{2}}$")
assert(substituerMath("{a}x^2 - {b+c}x", env: ["a": 3, "b": 2, "c": 5]) == "3x^2 - 7x")
assert(expressionsMathEgales("3x^2-7x+12", "3x^2 - 7x + 12") == true)
assert(expressionsMathEgales("3x+5", "3x+6") == false)
assert(expressionsMathEgales("2(x+3)", "2x+6") == true)
assert(expressionsMathEgales("2((", "x") == nil)
assert(formaterNombreMath(2.5, enFormule: false) == "2,5")
assert(formaterNombreMath(123456789, enFormule: true) == "123456789")
let formes = appliquerFormes("X[[forme 1]]A\n[[/forme]]Y[[forme 2]]B\n[[/forme]]Z", env: ["forme": 2])
assert(formes == "XYBZ", "formes : \(formes)")
assert(appliquerFormes("[[forme 1]]A\n[[/forme]] [[forme 2]]B\n[[/forme]]", env: ["forme": 2]) == " B", "espaces : \(appliquerFormes("[[forme 1]]A\n[[/forme]] [[forme 2]]B\n[[/forme]]", env: ["forme": 2]))")
assert(erreurWhyOptions("Pourquoi ? [*Il fallait ajouter ; Diviser ; Soustraire]")?.answer == "Il fallait ajouter")
print("Tests des réponses, du moteur de variables et des blocs de cours Swift réussis.")
'''
with tempfile.TemporaryDirectory() as d:
    path=Path(d)/'MathAnswersTest.swift'; path.write_text(code,encoding='utf8')
    subprocess.run(['swift',str(path)],check=True)
