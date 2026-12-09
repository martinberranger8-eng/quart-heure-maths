import importlib.util
import json
import pathlib
import unittest

root = pathlib.Path(__file__).resolve().parents[1]
content = root / 'Content'
spec = importlib.util.spec_from_file_location('variants', root / 'tools' / 'generate_variants.py')
g = importlib.util.module_from_spec(spec)
spec.loader.exec_module(g)

class CatalogueTest(unittest.TestCase):
    def test_fichiers_du_catalogue_presents(self):
        site = json.loads((content / 'site.json').read_text(encoding='utf8'))
        files = site['exercices']
        self.assertGreater(len(files), 0)
        names = [file['fichier'] for file in files]
        self.assertEqual(len(names), len(set(names)))
        for name in names:
            self.assertRegex(name, r'^[A-Za-z0-9_-]+$')
            document = json.loads((content / 'exercices' / (name + '.json')).read_text(encoding='utf8'))
            self.assertIsInstance(document['exercices'], list)

    def test_variantes_referencees_et_valides(self):
        total = 0
        for file in (content / 'variants').glob('*.json'):
            originals = json.loads((content / 'exercices' / file.name).read_text(encoding='utf8'))['exercices']
            groups = json.loads(file.read_text(encoding='utf8'))
            for key, variants in groups.items():
                self.assertTrue(key.isdigit(), (file.name, key))
                self.assertLess(int(key), len(originals), (file.name, key))
                original = originals[int(key)]
                self.assertGreaterEqual(len(variants), 1)
                self.assertLessEqual(len(variants), 8)
                for variant in variants:
                    self.assertEqual(set(variant), set(g.FIELDS), (file.name, key))
                    self.assertFalse(any('[[' in s or '{' in s or '}' in s for s in variant.values()), (file.name, key))
                    self.assertTrue(g.valid(dict(original, **variant)), (file.name, key))
                    total += 1
        self.assertGreater(total, 1000)

if __name__ == '__main__':
    unittest.main()
