#!/usr/bin/env python3
"""Contrôle élémentaire de navigation, sur émulateur Android déjà démarré."""
import json
import pathlib
import re
import subprocess
import time
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[1]

def adb(*args):
    result = subprocess.run(['adb', *args], stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    if result.returncode:
        raise RuntimeError(f"adb {args}: {result.stderr.decode('utf8', 'replace')}")
    return result.stdout

def wait_node(text):
    deadline = time.monotonic() + 35
    while time.monotonic() < deadline:
        try:
            adb('shell', 'uiautomator', 'dump', '/sdcard/qhm-screen.xml')
            data = adb('exec-out', 'cat', '/sdcard/qhm-screen.xml')
            tree = ET.fromstring(data)
            for node in tree.iter():
                if text in (node.get('text', ''), node.get('content-desc', '')):
                    return node
        except (RuntimeError, ET.ParseError):
            pass
        time.sleep(2)
    print('Arbre d’accessibilité au moment de l’échec :', data.decode('utf8', 'replace') if 'data' in locals() else 'indisponible', flush=True)
    raise RuntimeError('Élément non trouvé à l’écran : ' + text)

def tap(node):
    match = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds', ''))
    if not match: raise RuntimeError('Coordonnées indisponibles')
    x1,y1,x2,y2 = map(int, match.groups())
    if x2 <= x1 or y2 <= y1: raise RuntimeError('Élément invisible')
    adb('shell', 'input', 'tap', str((x1+x2)//2), str((y1+y2)//2))

def wait_preference(value):
    deadline = time.monotonic() + 15
    while time.monotonic() < deadline:
        try:
            saved = adb('shell', 'run-as', 'fr.lequartheuremaths.app', 'cat', '/data/data/fr.lequartheuremaths.app/shared_prefs/appearance.xml').decode('utf8')
            if '>' + value + '</string>' in saved:
                return
        except RuntimeError:
            pass
        time.sleep(1)
    raise RuntimeError('Thème non enregistré : ' + value)

site = json.loads((ROOT/'Content/site.json').read_text(encoding='utf-8'))
chapter = next(c for c in site['videos']['chapitres'] if c['niveau'] == '6e')
adb('install', '-r', str(ROOT/'android/app/build/outputs/apk/debug/app-debug.apk'))
adb('shell', 'am', 'start', '-W', '-n', 'fr.lequartheuremaths.app/.MainActivity')
# Les trois modes sont sélectionnables et enregistrés, y compris après redémarrage.
tap(wait_node('Réglages'))
for label, value in [('Clair', 'light'), ('Sombre', 'dark'), ('Automatique', 'automatic')]:
    tap(wait_node(label))
    wait_preference(value)
adb('shell', 'am', 'force-stop', 'fr.lequartheuremaths.app')
adb('shell', 'am', 'start', '-W', '-n', 'fr.lequartheuremaths.app/.MainActivity')
tap(wait_node('Réglages'))
wait_node('Automatique')
wait_preference('automatic')
adb('shell', 'input', 'keyevent', 'KEYCODE_BACK')
tap(wait_node('Rechercher une notion, un chapitre'))
adb('shell', 'input', 'text', 'entiers')
wait_node(chapter['chapitre'])
adb('shell', 'am', 'force-stop', 'fr.lequartheuremaths.app')
adb('shell', 'am', 'start', '-W', '-n', 'fr.lequartheuremaths.app/.MainActivity')
tap(wait_node('6ème'))
wait_node(chapter['chapitre'])
tap(wait_node('Voir les notions →'))
tap(wait_node(chapter['sousParties'][0]['label']))
wait_node('Les résultats sont enregistrés sur cet appareil uniquement ; ils ne sont pas synchronisés avec le site.')
print('Réglages persistants, recherche globale et navigation accueil → niveau → chapitre → notion : réussis.')
