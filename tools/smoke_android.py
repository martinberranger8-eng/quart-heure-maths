#!/usr/bin/env python3
"""Contrôles réels sur émulateur : couleurs, onglets, textes et favoris."""
import io, json, pathlib, re, subprocess, time, xml.etree.ElementTree as ET
from PIL import Image
ROOT = pathlib.Path(__file__).resolve().parents[1]
def adb(*args):
    p = subprocess.run(['adb', *args], stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    if p.returncode: raise RuntimeError(f'adb {args}: {p.stderr.decode("utf8", "replace")}')
    return p.stdout
def node(text, timeout=25):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        try:
            adb('shell', 'uiautomator', 'dump', '/sdcard/qhm.xml')
            xml = adb('exec-out', 'cat', '/sdcard/qhm.xml'); root = ET.fromstring(xml)
            for n in root.iter():
                if text in (n.get('text',''), n.get('content-desc','')): return n
        except (RuntimeError, ET.ParseError): pass
        time.sleep(1)
    print('Dernier écran:', xml.decode('utf8','replace') if 'xml' in locals() else 'indisponible',flush=True)
    raise AssertionError('Élément introuvable : ' + text)
def tap(n):
    m=re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', n.get('bounds',''))
    assert m
    x,y,X,Y=map(int,m.groups());assert X>x and Y>y
    adb('shell','input','tap',str((x+X)//2),str((y+Y)//2));time.sleep(1)
def preference(value):
    for _ in range(20):
        try:
            data=adb('shell','run-as','fr.lequartheuremaths.app','cat','/data/data/fr.lequartheuremaths.app/shared_prefs/appearance.xml').decode()
            if '>'+value+'</string>' in data:return
        except RuntimeError:pass
        time.sleep(.5)
    raise AssertionError('Thème non enregistré : '+value)
def brightness(dark):
    time.sleep(2)
    image=Image.open(io.BytesIO(adb('exec-out','screencap','-p'))).convert('RGB')
    x,y=int(image.width*.03),int(image.height*.5);p=image.getpixel((x,y));b=sum(p)/(3*255)
    print('Luminosité',p,b,'sombre attendu',dark,flush=True)
    assert (b < .4 if dark else b > .65)

chapter=next(c for c in json.loads((ROOT/'Content/site.json').read_text())['videos']['chapitres'] if c['niveau']=='6e')
adb('install','-r',str(ROOT/'android/app/build/outputs/apk/debug/app-debug.apk'))
adb('shell','pm','clear','fr.lequartheuremaths.app')
adb('shell','am','start','-W','-n','fr.lequartheuremaths.app/.MainActivity')
tap(node('Réglages'))
tap(node('Clair'));preference('light');brightness(False)
tap(node('Sombre'));preference('dark');brightness(True)
adb('shell','am','force-stop','fr.lequartheuremaths.app');adb('shell','am','start','-W','-n','fr.lequartheuremaths.app/.MainActivity')
tap(node('Réglages'));preference('dark');brightness(True)
tap(node('Automatique'));preference('automatic')
# Legal buttons may require a short scroll in settings.
adb('shell','input','swipe','160','460','160','180','400')
tap(node('Mentions légales'));node('Application officielle');node('Fermer');tap(node('Fermer'))
tap(node('Données personnelles'));node('Dans cette application');tap(node('Fermer'))
tap(node('Accueil'));adb('shell','input','swipe','160','460','160','220','400');tap(node('6ème'));tap(node(chapter['chapitre']));node('Les notions du chapitre')
tap(node('Ajouter aux favoris'));node('Retirer des favoris')
tap(node('Mon espace'));node('Mes favoris');node(chapter['chapitre'])
adb('shell','am','force-stop','fr.lequartheuremaths.app');adb('shell','am','start','-W','-n','fr.lequartheuremaths.app/.MainActivity')
tap(node('Mon espace'));tap(node(chapter['chapitre']));node('Retirer des favoris');tap(node('Retirer des favoris'));node('Ajouter aux favoris')
print('Thèmes visuels, persistance, informations légales et favoris : OK',flush=True)
