#!/usr/bin/env bash
# Compiles the engine of the game to JavaScript and puts the page into web/dist.
# Needs Java and the Kotlin 2.0 compiler, KOTLIN_HOME is its folder.
set -euo pipefail
cd "$(dirname "$0")/.."
kotlin="${KOTLIN_HOME:?folder of the Kotlin compiler}"
main=app/src/main
out=web/dist
tmp="$(mktemp -d)"
std="$kotlin/lib/kotlin-stdlib-js.klib"

"$kotlin/bin/kotlinc-js" -nowarn -libraries "$std" -Xir-produce-klib-dir -ir-output-dir "$tmp/klib" -ir-output-name vyshka \
  $main/java/ru/akimov/podhod/engine $main/java/ru/akimov/podhod/view web/src
"$kotlin/bin/kotlinc-js" -nowarn -libraries "$std" -Xir-produce-js -Xir-dce -Xir-minimized-member-names -Xinclude="$tmp/klib" \
  -ir-output-dir "$tmp/js" -ir-output-name vyshka

mkdir -p $out/data $out/fonts
cp web/index.html "$tmp/js/vyshka.js" $out/
cp $main/assets/*.geo $main/assets/*_g.webp $main/assets/*_r.webp $out/data/
cp $main/res/font/{rc_bold,golos_regular,golos_semi}.ttf $out/fonts/
du -sh $out
