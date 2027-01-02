#!/usr/bin/env bash
# Compile le simulateur avec le compilateur Kotlin livré dans Gradle 8 : rien à télécharger.
#   construire.sh [dossier de sortie] [dossier des sources de Kira]
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
out=${1:-$here/build}
kira=${2:-$here/../../src/main/kotlin}
lib=${GRADLE_LIB:-/opt/gradle/lib}
root=best/spaghetcodes/kira

rm -rf "$out"
mkdir -p "$out/kira/$root" "$out/classes"

# Le vrai code du bot, sauf ce que le simulateur écrit à sa façon ou dont un duel n'a pas besoin
cp -r "$kira/$root/bot" "$kira/$root/monitor" "$kira/$root/stats" "$kira/$root/utils" "$out/kira/$root/"
rm "$out/kira/$root/monitor/RemoteMonitor.kt" "$out/kira/$root/utils/Clock.kt"
mkdir "$out/kira/$root/core"
for file in Game KiraLog Settings Simulation; do cp "$kira/$root/core/$file.kt" "$out/kira/$root/core/"; done

# Seuls l'heure et le hasard changent : le simulateur va plus vite que l'horloge, et rejoue un même duel
find "$out/kira" -name '*.kt' -exec sed -i \
    -e 's/System\.nanoTime()/best.spaghetcodes.kira.utils.Clock.nanos()/g' \
    -e 's/System\.currentTimeMillis()/best.spaghetcodes.kira.utils.Clock.now()/g' \
    -e 's/ThreadLocalRandom\.current()/simulateur.Chance/g' \
    -e 's/private val random: Random = Random()/private val random: Random = simulateur.Chance/g' {} +
# Et les valeurs de départ de l'apprentissage, que « -Dset= » peut changer
sed -i 's/it\.key to it\.default }/it.key to simulateur.Changes.startOf(it.key, it.default) }/' "$out/kira/$root/bot/tuning/Params.kt"

jars=$(ls "$lib"/kotlin-stdlib-2*.jar "$lib"/gson-*.jar | tr '\n' ':')
compiler=$(ls "$lib"/kotlin-compiler-embeddable-*.jar "$lib"/kotlin-stdlib-2*.jar "$lib"/kotlin-script-runtime-*.jar "$lib"/kotlin-reflect-*.jar "$lib"/kotlinx-coroutines-core-jvm-*.jar "$lib"/trove4j-*.jar "$lib"/annotations-*.jar "$lib"/kotlin-daemon-embeddable-*.jar | tr '\n' ':')
unset JAVA_TOOL_OPTIONS
javac -nowarn -proc:none -encoding UTF-8 -d "$out/classes" $(find "$here/src/stubs/java" -name '*.java')
java -Xmx2g -cp "$compiler" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -nowarn -no-stdlib -no-reflect -jvm-target 17 \
    -cp "$out/classes:$jars" -d "$out/classes" "$out/kira" "$here/src/main/kotlin"
cp "$here"/src/main/resources/* "$out/classes/"
echo "$out/classes:$jars" > "$out/classpath"
