#!/usr/bin/env bash
# Lance un vrai Minecraft 1.8.9 avec Forge, Kira et le mod d'essai, puis vérifie les résultats.
# usage : essai-en-jeu.sh <Kira.jar> <kira-essai.jar> [partie]
# Sans partie, tout l'essai se joue à la suite. Leurs noms sont dans Scenario.kt.
# Le jeu tourne sur un écran virtuel, sans compte ni serveur : le mod d'essai remplace Hypixel.
#
# Un chapitre raté est rejoué une fois, dans un jeu tout neuf. S'il réussit alors, l'essai passe, mais ce
# chapitre est annoncé comme instable : un avertissement, et une ligne dans le résumé de l'exécution.
set -euo pipefail

kira=$1 tests=$2 part=${3:-}
first=$PWD/essai-en-jeu
second=$first/deuxieme-passage
summary=${GITHUB_STEP_SUMMARY:-/dev/null}
export LIBGL_ALWAYS_SOFTWARE=1 folder

# play <dossier> <durée au plus> [fichier des chapitres à rejouer]
play() {
  folder=$1
  mkdir -p "$folder/mods"
  cp "$kira" "$tests" "$folder/mods/"

  # Réglages légers : ici, c'est le processeur qui dessine. Et le jeu ne doit pas se mettre en pause tout seul.
  # L'adversaire, lui, ne bouge que si le monde est chargé 32 blocs autour de lui : il faut voir assez loin
  cat > "$folder/options.txt" <<'OPTIONS'
lang:fr_FR
renderDistance:6
fancyGraphics:false
renderClouds:false
ao:0
particles:2
mipmapLevels:0
maxFps:60
enableVsync:false
pauseOnLostFocus:false
snooperEnabled:false
soundCategory_master:0.0
OPTIONS

  local launcher=(
    portablemc start "forge::1.8.9-11.15.1.2318-1.8.9"
    --main-dir "${MINECRAFT_DIR:-$HOME/.minecraft}" --mc-dir "$folder"
    --username KiraTest --resolution 1280x720
    --jvm "$JAVA_HOME_8_X64/bin/java" --jvm-arg=-Xmx2G "--jvm-arg=-Dkira.essai=$part" "--jvm-arg=-Dkira.rejouer=${3:-}"
  )
  timeout --kill-after=30s "$2" xvfb-run --auto-servernum --server-args="-screen 0 1600x1000x24" \
    bash -c 'openbox & "$@" > "$folder/lancement.log" 2>&1 || echo "Le jeu a rendu le code $?"' essai "${launcher[@]}" || true

  local results=$folder/essai/resultats.txt
  [ -f "$results" ] && cat "$results" || echo "Le jeu n'est pas arrivé jusqu'à l'essai"

  # De quoi comprendre un combat raté sans l'avoir vu. Les colonnes sont expliquées dans Trace.kt
  for trace in "$folder"/essai/deroule-*.txt; do
    [ -f "$trace" ] || continue
    echo "::group::$(basename "$trace" .txt)"
    cat "$trace"
    echo "::endgroup::"
  done
}

has_finished() { grep -q '^TERMINE' "$1/essai/resultats.txt" 2>/dev/null; }
has_passed() { grep -qE '^TERMINE : [0-9]+ reussites, 0 echecs$' "$1/essai/resultats.txt" 2>/dev/null; }
failures() { grep -E '^ECHEC' "$1/essai/resultats.txt" 2>/dev/null || true; }

explain_crash() {
  echo "::error::L'essai s'est arrêté en route"
  echo "=== Fin du journal du jeu"
  tail -n 150 "$1/lancement.log" || true
  for report in "$1"/crash-reports/*.txt "$1"/hs_err_pid*.log; do
    [ -f "$report" ] || continue
    echo "=== $(basename "$report")"
    head -n 80 "$report"
  done
}

# report <titre> <dossier> : ce qui a raté, dans le résumé de l'exécution
report() {
  printf '### %s\n\n' "$1" >> "$summary"
  failures "$2" | sed -E 's/^ECHEC +/- /' >> "$summary"
  echo >> "$summary"
}

play "$first" 22m
if ! has_finished "$first"; then
  explain_crash "$first"
  printf "### ❌ Essai %s : arrêté en route\n\n" "$part" >> "$summary"
  exit 1
fi
if has_passed "$first"; then exit 0; fi

again=$first/essai/a-rejouer.txt
if [ ! -f "$again" ]; then
  failures "$first" | sed 's/^/::error::/'
  report "❌ Essai $part : échec qui ne se rejoue pas" "$first"
  exit 1
fi

echo "=== Deuxième passage, pour : $(paste -sd'|' "$again" | sed 's/|/ ; /g')"
play "$second" 12m "$again"
if has_passed "$second"; then
  failures "$first" | sed -E 's/^ECHEC +/::warning title=Instable::Raté puis réussi au deuxième passage : /'
  report "⚠️ Essai $part : instable, raté puis réussi au deuxième passage" "$first"
  exit 0
fi

has_finished "$second" || explain_crash "$second"
failures "$first" | sed 's/^/::error::/'
failures "$second" | sed 's/^/::error::Deuxième passage : /'
report "❌ Essai $part : raté deux fois, premier passage" "$first"
report "❌ Essai $part : deuxième passage" "$second"
exit 1
