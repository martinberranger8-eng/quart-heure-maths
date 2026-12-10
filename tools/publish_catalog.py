#!/usr/bin/env python3
"""Phase A : publie le catalogue embarqué (Content/) vers l'API statique (api/v1/).

La source de vérité est le dossier Content/ de l'application. Ce script :
1. valide les JSON (schémas réellement attendus par l'app) ;
2. vérifie que site.json ne référence que des fichiers publiés ;
3. calcule une version déterministe (date + hash du contenu) ;
4. copie les fichiers vers le dépôt d'hébergement et écrit manifest.json ;
5. retire les fichiers obsolètes pour que le manifest n'annonce jamais un fichier absent.

Usage :
  python3 tools/publish_catalog.py --out /chemin/qhm-content-api/api/v1
  python3 tools/publish_catalog.py --out /chemin/qhm-content-api/api/v1 --check
"""
import argparse
import hashlib
import json
import re
import shutil
import sys
from datetime import datetime, timezone
from pathlib import Path

ID_PATTERN = re.compile(r'^[A-Za-z0-9_-]+$')
EMAIL_PATTERN = re.compile(r'[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}')
EXERCICE_KEYS = ('sousPartie', 'type', 'enonce', 'reponse', 'choix', 'correction', 'image', 'variables', 'figure', 'aide', 'tolerance')
VARIANTE_KEYS = ('enonce', 'reponse', 'choix', 'aide', 'correction')


def load_json(path: Path):
    return json.loads(path.read_text(encoding='utf-8'))


def validate(content: Path) -> tuple[list[str], list[str]]:
    site = load_json(content / 'site.json')
    assert isinstance(site.get('videos'), dict) and isinstance(site['videos'].get('chapitres'), list), 'site.json : chapitres absents'
    assert isinstance(site.get('exercices'), list), 'site.json : liste exercices absente'
    exercices = sorted(p.stem for p in (content / 'exercices').glob('*.json'))
    variants = sorted(p.stem for p in (content / 'variants').glob('*.json'))
    for name in exercices + variants:
        assert ID_PATTERN.match(name), f'Identifiant invalide : {name}'
    fichiers_site = sorted(e['fichier'] for e in site['exercices'])
    assert len(set(fichiers_site)) == len(fichiers_site), 'site.json : identifiants d’exercices en double'
    absents = [f for f in fichiers_site if f not in exercices]
    if absents:
        sys.exit(f'Fichiers référencés par site.json mais absents : {absents}')
    non_referenced = [f for f in exercices if f not in set(fichiers_site)]
    if non_referenced:
        print('Avertissement : fichiers d’exercices non référencés par site.json :', non_referenced)
    for name in exercices:
        doc = load_json(content / 'exercices' / f'{name}.json')
        assert isinstance(doc.get('exercices'), list) and doc['exercices'], f'{name} : exercices absents'
        for ex in doc['exercices']:
            for key in EXERCICE_KEYS:
                assert key in ex, f'{name} : champ manquant {key}'
    for name in variants:
        doc = load_json(content / 'variants' / f'{name}.json')
        assert isinstance(doc, dict), f'{name} : variantes mal formées'
        for index, liste in doc.items():
            assert isinstance(liste, list), f'{name}[{index}] : variantes mal formées'
            for v in liste:
                for key in VARIANTE_KEYS:
                    assert key in v, f'{name} : variante sans champ {key}'
    return exercices, variants


def compute_version(content: Path, exercices: list[str], variants: list[str]) -> str:
    digest = hashlib.sha256()
    for rel in ['site.json'] + [f'exercices/{n}.json' for n in exercices] + [f'variants/{n}.json' for n in variants]:
        digest.update(rel.encode('utf-8'))
        digest.update((content / rel).read_bytes())
    return datetime.now(timezone.utc).strftime('%Y-%m-%d') + '-' + digest.hexdigest()[:8]


def scan_personal_data(content: Path, exercices: list[str], variants: list[str]) -> None:
    for rel in ['site.json'] + [f'exercices/{n}.json' for n in exercices] + [f'variants/{n}.json' for n in variants]:
        text = (content / rel).read_text(encoding='utf-8')
        for match in EMAIL_PATTERN.findall(text):
            print(f'Avertissement : adresse présente dans {rel} : {match} (à vérifier avant publication)')


def main() -> None:
    parser = argparse.ArgumentParser(description='Publie le catalogue vers l’API statique')
    parser.add_argument('--content', default='Content', help='dossier Content/ de l’application')
    parser.add_argument('--out', required=True, help='répertoire cible api/v1 du dépôt d’hébergement')
    parser.add_argument('--check', action='store_true', help='valide et compare sans rien écrire')
    args = parser.parse_args()

    content = Path(args.content)
    out = Path(args.out)
    exercices, variants = validate(content)
    scan_personal_data(content, exercices, variants)
    version = compute_version(content, exercices, variants)
    manifest = {'schema': 1, 'version': version, 'site': 'site', 'exercices': exercices, 'variants': variants}

    published = load_json(out / 'manifest.json') if (out / 'manifest.json').exists() else None
    if args.check:
        print('Version calculée :', version)
        print('Manifest publié :', published.get('version') if published else 'aucun')
        if published != manifest:
            print('Le manifest publié diffère du contenu embarqué : une publication est nécessaire.')
        else:
            print('Catalogue publié identique : rien à faire.')
        return

    if published == manifest:
        print('Catalogue déjà publié, identique : aucune écriture.')
        return

    (out / 'exercices').mkdir(parents=True, exist_ok=True)
    (out / 'variants').mkdir(parents=True, exist_ok=True)
    shutil.copy(content / 'site.json', out / 'site.json')
    for name in exercices:
        shutil.copy(content / 'exercices' / f'{name}.json', out / 'exercices' / f'{name}.json')
    for name in variants:
        shutil.copy(content / 'variants' / f'{name}.json', out / 'variants' / f'{name}.json')
    (out / 'manifest.json').write_text(json.dumps(manifest, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')
    for sub, keep in (('exercices', set(exercices)), ('variants', set(variants))):
        for path in (out / sub).glob('*.json'):
            if path.stem not in keep:
                path.unlink()
                print('Obsolète retiré :', path)
    print('Publié :', out)
    print('Version :', version, '| exercices :', len(exercices), '| variantes :', len(variants))


if __name__ == '__main__':
    main()
