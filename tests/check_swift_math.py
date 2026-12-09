#!/usr/bin/env python3
"""Teste avec Swift les fonctions effectivement utilisées par l'interface iOS."""
from pathlib import Path
import subprocess
import tempfile

source = (Path(__file__).resolve().parents[1] / 'QuartHeureMaths/ContentView.swift').read_text(encoding='utf8')
def extract(start, end):
    a = source.index(start); return source[a:source.index(end,a)]
code = 'import Foundation\n' + extract('func plainNumber(', 'struct CompletionField') + extract('func completionEqual(', 'func supportedExercise') + extract('struct CourseBlock:', 'struct SimpleCourseView:') + r'''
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
print("Tests des réponses et blocs de cours Swift réussis.")
'''
with tempfile.TemporaryDirectory() as d:
    path=Path(d)/'MathAnswersTest.swift'; path.write_text(code,encoding='utf8')
    subprocess.run(['swift',str(path)],check=True)
