# pr.social Auto

## Navigation (extension)
- Options popup : « Reprendre à » et « Ne jamais s'arrêter ».
- « Reprendre à » saute l'étape déjà faite (évite de reprendre une autre tâche après un clic Commencer).
- « Ne jamais s'arrêter » remplace « boucle terminée » par une reprise toutes les 10 s.
- « Exporter comportement » génère behaviour.json (requêtes + cookies).

## Hors navigateur (Python)
1. Exporter behaviour.json.
2. `pip install requests`
3. `python python/runner.py behaviour.json`

## Limites connues
- Le rejeu Python ne fait que rejouer les POST/PUT/PATCH capturés : pas de re-calcul de signature/token dynamique. Si pr.social signe les requêtes, il faudra reproduire la signature.
- Les sélecteurs `data-go` (start/verify/next) doivent être confirmés sur la vraie page ; si absents, le fallback texte s'applique.