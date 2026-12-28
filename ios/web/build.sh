#!/usr/bin/env bash
# Compiles the game's own Kotlin, unchanged, for the web view: ios/web/build.sh writes ios/build/web, which goes into
# the app. android/ stands in for the parts of the Android framework the game touches, page/ for its activity and view,
# game/ for its audio output. Needs Java 17 or newer and downloads the Kotlin compiler (about 60 MB) once.
set -euo pipefail
cd "$(dirname "$0")"
SOURCES=../../app/src/main/kotlin
# Android's own entry points and outputs.
LEFT_OUT='/(MainActivity|GameView)[.]kt$|/main/.*/AudioEngine[.]kt$'

CACHE="${KOTLIN_JS_CACHE:-$HOME/.cache/kotlin-js-2.2.21}"
mkdir -p "$CACHE"
while read -r sum path; do
  file="$CACHE/${path##*/}"
  [ -f "$file" ] || { curl -fsSL --retry 5 --retry-delay 5 -o "$file.part" "https://repo1.maven.org/maven2/$path" && mv "$file.part" "$file"; }
  echo "$sum  $file" | shasum -a 256 -c - > /dev/null || { rm -f "$file"; echo "$file: wrong checksum" >&2; exit 1; }
done <<'JARS'
ace2a10dc8e2d5fd34925ecac03e4988b2c0f851650c94b8cef49ba1bd111478 org/jetbrains/annotations/13.0/annotations-13.0.jar
9588fa696ac5507af764fd5660df6894185e12704ec1bc3f5cb772af4987f295 org/jetbrains/kotlin/kotlin-compiler-embeddable/2.2.21/kotlin-compiler-embeddable-2.2.21.jar
91c0673c22e44b054ae0314d323860ebe1f3aff3f0ebc74fff82c4733dde09be org/jetbrains/kotlin/kotlin-daemon-embeddable/2.2.21/kotlin-daemon-embeddable-2.2.21.jar
3277ac102ae17aad10a55abec75ff5696c8d109790396434b496e75087854203 org/jetbrains/kotlin/kotlin-reflect/1.6.10/kotlin-reflect-1.6.10.jar
2b1519b427b514d1536c1b425674b03fe914af637924028e9959c6625442df51 org/jetbrains/kotlin/kotlin-script-runtime/2.2.21/kotlin-script-runtime-2.2.21.jar
6558a3d233da56a20934b32159f9db5f86ed5816ef098f78a2c223dc6abb79dd org/jetbrains/kotlin/kotlin-stdlib/2.2.21/kotlin-stdlib-2.2.21.jar
7d7da27bf87987aa912c51b0f1e7c3dc329248e9164306b630087f3c1ea15233 org/jetbrains/kotlin/kotlin-stdlib-js/2.2.21/kotlin-stdlib-js-2.2.21.klib
9860906a1937490bf5f3b06d2f0e10ef451e65b95b269f22daf68a3d1f5065c5 org/jetbrains/kotlinx/kotlinx-coroutines-core-jvm/1.8.0/kotlinx-coroutines-core-jvm-1.8.0.jar
c5fd725bffab51846bf3c77db1383c60aaaebfe1b7fe2f00d23fe1b7df0a439d org/jetbrains/intellij/deps/trove4j/1.0.20200330/trove4j-1.0.20200330.jar
JARS
STDLIB="$CACHE/kotlin-stdlib-js-2.2.21.klib"

mkdir -p ../build
build="$(cd ../build && pwd)"
out="$build/web"
work="$build/kotlin"
rm -rf "$out" "$work"
mkdir -p "$out" "$work"
kotlin() { java -cp "$(ls "$CACHE"/*.jar | tr '\n' ':')" org.jetbrains.kotlin.cli.js.K2JSCompiler "$@" > "$work/log" 2>&1 || { cat "$work/log"; exit 1; }; }

find android page game "$SOURCES" -name '*.kt' | grep -vE "$LEFT_OUT" | sort > "$work/sources"
kotlin -Xallow-kotlin-package -Xir-produce-klib-file -libraries "$STDLIB" -ir-output-dir "$work/lib" -ir-output-name game $(cat "$work/sources")
kotlin -Xir-produce-js -Xir-dce -Xir-minimized-member-names -module-kind plain -libraries "$STDLIB" \
  -Xinclude="$work/lib/game.klib" -ir-output-dir "$work/js" -ir-output-name game

# The script is one function, so that a worker can be handed the same code without loading anything.
{
  echo 'function game() {'
  cat "$work/js/game.js"
  echo '}'
  echo 'function GameWorker() { return new Worker(URL.createObjectURL(new Blob(["(" + game + ")()"], { type: "text/javascript" }))); }'
  echo 'game();'
} > "$out/game.js"
cp index.html "$out/"
cp -R fonts "$out/"
ls -l "$out/game.js"
