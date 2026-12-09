#!/usr/bin/env python3
"""Audit non invasif du catalogue public; aucune donnée élève n'est envoyée."""
import collections
import concurrent.futures
import json
import urllib.parse
import urllib.request

BASE = "https://lequartheuremaths.fr"
def read_json(path):
    request = urllib.request.Request(BASE + path, headers={"User-Agent": "QuartHeureMaths-catalog-audit/0.1"})
    with urllib.request.urlopen(request, timeout=30) as response:
        return json.load(response)

def read_exercises(entry):
    name = urllib.parse.quote(entry["fichier"], safe="")
    return read_json("/donnees/publie/exercices/" + name + ".json")["exercices"]

def main():
    site = read_json("/donnees/publie/site.json")
    video_chapters = site["videos"]["chapitres"]
    exercise_files = site["exercices"]
    chapter_keys = {(c["niveau"].casefold(), c["chapitre"].casefold()) for c in video_chapters}
    unmatched = [(f["niveau"], f["chapitre"]) for f in exercise_files if (f["niveau"].casefold(), f["chapitre"].casefold()) not in chapter_keys]
    types = collections.Counter()
    errors = []
    with concurrent.futures.ThreadPoolExecutor(max_workers=5) as pool:
        jobs = {pool.submit(read_exercises, f): f["fichier"] for f in exercise_files}
        for job in concurrent.futures.as_completed(jobs):
            try:
                types.update(ex.get("type", "(vide)") for ex in job.result())
            except Exception as e:
                errors.append((jobs[job], str(e)))
    print("Chapitres vidéos :", len(video_chapters))
    print("Fichiers d’exercices :", len(exercise_files))
    print("Fichiers sans correspondance exacte niveau + nom :", len(unmatched))
    for level, chapter in unmatched[:12]: print("  -", level, chapter)
    print("Types d’exercices :")
    for typ, count in types.most_common(): print("  -", typ, count)
    print("Échecs de téléchargement :", len(errors))
    for name, error in errors: print("  -", name, error)
    if errors: raise SystemExit(1)

if __name__ == "__main__": main()
