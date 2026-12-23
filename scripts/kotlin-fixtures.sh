#!/bin/sh
# Compiles each Kotlin source in mutastic-engine/src/test/resources/folded-kotlin again, with the
# kotlinc on the PATH or the one KOTLINC names, puts its classes beside it in place of the old,
# then runs the test that holds the engine's reading of Kotlin to them (KotlinSourcesTest). So a
# new Kotlin is checked by one command: a case kotlinc now works out differently fails the test,
# named, and the classes' diff says how.
# After a pass with a new Kotlin, write its version where KotlinSourcesTest's class comment names
# the one the classes were made with, and commit the classes.
#
#   sh scripts/kotlin-fixtures.sh
#   KOTLINC=~/kotlinc-2.3.0/bin/kotlinc sh scripts/kotlin-fixtures.sh
set -eu
cd "$(dirname "$0")/.."
kotlinc=${KOTLINC:-kotlinc}
fixtures=mutastic-engine/src/test/resources/folded-kotlin
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT

"$kotlinc" -version 2>&1 | grep -i kotlin
for folder in "$fixtures"/*/; do
  rm -rf "${out:?}"/*
  "$kotlinc" -jvm-target 17 -d "$out" "$folder"*.kt
  rm -f "${folder:?}"*.class
  find "$out" -name '*.class' -exec cp {} "$folder" \;
  echo "kotlin-fixtures: compiled $folder"
done
./gradlew :mutastic-engine:test --tests io.mutastic.engine.KotlinSourcesTest
