import importlib.util
import pathlib
import unittest
from fractions import Fraction

path = pathlib.Path(__file__).resolve().parents[1] / 'tools' / 'generate_variants.py'
spec = importlib.util.spec_from_file_location('variants', path)
g = importlib.util.module_from_spec(spec)
spec.loader.exec_module(g)

class VariantsTest(unittest.TestCase):
    def test_calcul_exact_et_format(self):
        self.assertEqual(g.calc('(5)*(3-1)*(3-2)/2', {}), 5)
        self.assertEqual(g.calc('a/2+3', {'a': Fraction(3)}), Fraction(9, 2))
        self.assertEqual(g.format_value(Fraction(1, 8)), '0,125')
        self.assertEqual(g.format_value(Fraction(-2, 3)), '−0,666666667')

    def test_formes_alternatives_dans_meme_bloc(self):
        texte = 'Avant [[forme 1]]un[[forme 2]]deux[[forme 3]]trois[[/forme]] après'
        for n, attendu in [(1, 'un'), (2, 'deux'), (3, 'trois'), (4, '')]:
            self.assertEqual(g.render(texte, {'forme': n}), 'Avant ' + attendu + ' après')

    def test_formes_blocs_distincts(self):
        texte = '[[forme 1]]a[[/forme]][[forme 2]]b[[/forme]]'
        self.assertEqual(g.render(texte, {'forme': 1}), 'a')
        self.assertEqual(g.render(texte, {'forme': 2}), 'b')

    def test_cases_fraction_numerique(self):
        exercise = {'type': 'completer', 'choix': 'Valeur : [f: −5/6]', 'reponse': ''}
        self.assertTrue(g.valid(exercise))
        for value in ('f: 1/0', 'f: x/2', 'f: 1000000001/1'):
            exercise['choix'] = '[' + value + ']'
            self.assertFalse(g.valid(exercise))

    def test_code_et_division_zero_refuses(self):
        for expr in ['__import__("os")', '1/0', '2**500']:
            with self.assertRaises(g.Unsupported):
                g.calc(expr, {})

if __name__ == '__main__':
    unittest.main()
