#!/usr/bin/env python3
"""Phase A : le script de publication produit un manifest cohérent avec Content/."""
import json
import re
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SCRIPT = ROOT / 'tools' / 'publish_catalog.py'
CONTENT = ROOT / 'Content'


class TestPublishCatalog(unittest.TestCase):
    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp())
        self.out = self.tmp / 'api' / 'v1'

    def tearDown(self):
        shutil.rmtree(self.tmp, ignore_errors=True)

    def publish(self, *extra):
        return subprocess.run(
            [sys.executable, str(SCRIPT), '--content', str(CONTENT), '--out', str(self.out), *extra],
            capture_output=True, text=True)

    def test_publication_complete_et_coherente(self):
        result = self.publish()
        self.assertEqual(result.returncode, 0, result.stderr)
        manifest = json.loads((self.out / 'manifest.json').read_text(encoding='utf-8'))
        self.assertEqual(manifest['schema'], 1)
        self.assertEqual(manifest['site'], 'site')
        self.assertRegex(manifest['version'], r'^\d{4}-\d{2}-\d{2}-[0-9a-f]{8}$')
        site = json.loads((self.out / 'site.json').read_text(encoding='utf-8'))
        self.assertEqual(sorted(e['fichier'] for e in site['exercices']), sorted(manifest['exercices']))
        for name in manifest['exercices']:
            path = self.out / 'exercices' / f'{name}.json'
            self.assertTrue(path.exists(), f'{name} annoncé mais absent')
            doc = json.loads(path.read_text(encoding='utf-8'))
            self.assertTrue(doc['exercices'])
        for name in manifest['variants']:
            self.assertTrue((self.out / 'variants' / f'{name}.json').exists())

    def test_republish_inchange_est_idempotent(self):
        self.publish()
        manifest_avant = json.loads((self.out / 'manifest.json').read_text(encoding='utf-8'))
        result = self.publish()
        self.assertEqual(result.returncode, 0, result.stderr)
        manifest_apres = json.loads((self.out / 'manifest.json').read_text(encoding='utf-8'))
        self.assertEqual(manifest_avant, manifest_apres, 'même contenu ⇒ même version')

    def test_check_sans_ecriture(self):
        vide = self.out
        result = self.publish('--check')
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertFalse((vide / 'manifest.json').exists(), '--check ne doit rien écrire')


if __name__ == '__main__':
    unittest.main()
