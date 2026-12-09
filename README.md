# Le Quart d’Heure Maths — projets natifs

Projets iOS SwiftUI et Android Jetpack Compose **en développement**. Pas d’appel
à l’API élève ni de connexion : catalogue, exercices et illustrations du site
public sont embarqués dans `Content/`. Leur actualisation nécessite pour le
moment une nouvelle version de l’application. Les vidéos utilisent le lecteur
YouTube officiel en ligne ; leur comptabilisation dépend des règles de YouTube.
La progression des exercices compatibles est stockée uniquement sur l’appareil :
elle n’est pas synchronisée et peut disparaître à la désinstallation.

L’interface utilise les couleurs principales du site, avec un réglage natif
clair, sombre ou automatique, conservé sur l’appareil. Les réglages regroupent
la progression locale et des liens externes vers les ressources du site. Ces
liens ne connectent pas l’application et ne synchronisent pas sa progression.

## État et limites

- Les applications ne couvrent encore qu’une partie des cours et des exercices.
  Les contenus non compris sont écartés plutôt que corrigés approximativement.
  Les formules LaTeX, figures et plusieurs types d’interactions restent à porter.
- Les variantes compatibles sont générées à l’avance et limitées à huit par
  exercice ; elles ne remplacent pas encore l’ensemble du moteur du site.
- L’interface est en français ; ni 35 langues ni traduction des cours ne sont
  actuellement fournies. Aucun test sur appareil n’a encore été réalisé.
- Le lecteur YouTube et les différentes tailles d’écran doivent encore être
  vérifiés sur les appareils. Aucun résultat de compilation ne prouve la
  compatibilité avec SideStore, LiveContainer ou une publication en boutique.
- Les fichiers d’essai de la CI ne sont pas des versions finales : iOS est
  compilé sans signature ; Android est un APK de débogage signé avec une clé
  de développement éphémère. Distribution iOS : signature adaptée requise ;
  distribution Android : clé release propre et conservée en sécurité requise.
- L’icône actuelle est une proposition graphique inspirée du logo public ;
  vérifier les droits d’utilisation du nom, du logo et des contenus du site
  avant toute distribution, avec son propriétaire si nécessaire.

## Vérification

`python3 -m unittest discover -s tests -v` contrôle le générateur et la cohérence
des variantes embarquées. La CI construit l’app iOS sans signature avec Xcode 26
et l’app Android en mode debug, puis vérifie la présence des données embarquées.
Ces contrôles ne remplacent pas les tests fonctionnels et d’accessibilité.

`python3 tools/generate_variants.py` régénère les variantes compatibles à partir
des fichiers dans `Content/exercices/`, sans exécuter le code du site ; cette
opération peut prendre plusieurs minutes. Aucun élève ni aucune donnée privée ne
sont nécessaires pour ces tests.
