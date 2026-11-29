#!/bin/sh
# `just run [command] [arguments]`: runs the mutastic command built from here, MUTASTIC_BIN, which
# the recipe names. The command is mutastic's (`run`, `mutants`, `explain`, …), `run` unless the
# first word names one, so `just run`, `just run samples/pricing` and `just run explain ID` all
# work; the build is samples/pricing unless an argument names one. The editions' run.sh scripts
# share these rules, so `just run` reads the same in each.
set -eu
top=$(cd "$(dirname "$0")/.." && pwd)
bin=${MUTASTIC_BIN:?MUTASTIC_BIN names the mutastic command to run}

# The command, when the first word is one of mutastic's; `run` otherwise.
command=run
case ${1:-} in
  run | verify | explain | ignore | next | mutants | gate | baseline)
    command=$1
    shift
    ;;
esac
# Whether an argument names a build: a directory, from the top, with a Gradle or Maven build file
# in it. What follows -- is the build's, not mutastic's.
has_build=false
for argument in "$@"; do
  case $argument in
    --) break ;;
    -*) ;;
    *)
      for file in build.gradle.kts build.gradle settings.gradle.kts settings.gradle pom.xml; do
        if [ -f "$argument/$file" ]; then has_build=true; fi
      done
      ;;
  esac
done
# The sample is named as typed from the top, and last, before any --, where every command takes
# its directory, so the commands a card offers read as the docs' do.
if [ "$has_build" = false ]; then
  cd "$top"
  count=$#
  placed=false
  for argument in "$@"; do
    if [ "$placed" = false ] && [ "$argument" = -- ]; then
      set -- "$@" samples/pricing
      placed=true
    fi
    set -- "$@" "$argument"
  done
  shift "$count"
  if [ "$placed" = false ]; then set -- "$@" samples/pricing; fi
fi
exec "$bin" "$command" "$@"
