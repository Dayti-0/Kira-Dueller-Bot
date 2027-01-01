#!/usr/bin/env bash
# Joue des duels simulés. Un dossier par lancement : le bot y range ses statistiques, et plusieurs lancements peuvent aller de front.
#   lancer.sh <dossier compilé> <nombre de duels> <adversaires, séparés par des virgules> [première graine] [options -D de Java]
set -euo pipefail
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
out=$1; games=$2; rivals=$3; seed=${4:-1}
folder=$(mktemp -d)
trap 'rm -rf "$folder"' EXIT
java -Xmx700m -XX:+UseSerialGC -XX:CICompilerCount=2 -Dstdout.encoding=UTF-8 -Dkira.folder="$folder" "${@:5}" -cp "$(cat "$out/classpath")" simulateur.MainKt "$games" "$rivals" "$seed"
