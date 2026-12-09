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
    return subprocess.run(['adb', *args], check=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE).stdout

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
        except (subprocess.CalledProcessError, ET.ParseError):
            pass
        time.sleep(2)
    raise RuntimeError('Élément non trouvé à l’écran : ' + text)

def tap(node):
    match = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds', ''))
    if not match: raise RuntimeError('Coordonnées indisponibles')
    x1,y1,x2,y2 = map(int, match.groups())
    if x2 <= x1 or y2 <= y1: raise RuntimeError('Élément invisible')
    adb('shell', 'input', 'tap', str((x1+x2)//2), str((y1+y2)//2))

site = json.loads((ROOT/'Content/site.json').read_text(encoding='utf-8'))
chapter = next(c for c in site['videos']['chapitres'] if c['niveau'] == '6e')
adb('install', '-r', str(ROOT/'android/app/build/outputs/apk/debug/app-debug.apk'))
adb('shell', 'am', 'start', '-W', '-n', 'fr.lequartheuremaths.app/.MainActivity')
tap(wait_node('6ème'))
wait_node(chapter['chapitre'])
tap(wait_node('Voir les notions →'))
tap(wait_node(chapter['sousParties'][0]['label']))
wait_node('Les résultats sont enregistrés sur cet appareil uniquement ; ils ne sont pas synchronisés avec le site.')
print('Navigation accueil → niveau → chapitre → notion : réussie.')
