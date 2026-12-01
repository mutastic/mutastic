#!/usr/bin/env bash
# The release candidate, run before it's tagged: the CLI built from this tree, run over a share of
# every sample's mutants, each from a copy of its own. A run must finish with its reports. It fails
# the candidate when it crashes (`internal`, or no last event), when it can't run (`run-failed`,
# whatever its code), or when the tests fail without any mutant: a release that does that on the
# samples would do it on a user's code. 1.3.0's `duplicate element` was one, and nothing ran the
# release on a project before it shipped.
#
#   scripts/candidate-run.sh [--of=N] [sample ...]
#
# Each run is the first of N shares of its sample's mutants (--shard=1/N, dealt by id), 4 unless
# set, which keeps all of them to a few minutes: what it looks for is a run that breaks, not a
# score. Without a sample named, it runs every directory in samples/. The runs' events and logs
# are kept in build/candidate-run/; the summary goes to $GITHUB_STEP_SUMMARY too, in CI.
set -u

shares=4
named=()
for arg in "$@"; do
  case $arg in
    --of=*) shares=${arg#--of=} ;;
    -*) echo "candidate-run: no option $arg; --of=N" >&2; exit 2 ;;
    *) named+=("${arg%/}") ;;
  esac
done
[[ "$shares" =~ ^[1-9][0-9]*$ ]] || { echo "candidate-run: --of takes a count, not $shares" >&2; exit 2; }

cd "$(dirname "$0")/.."
work=build/candidate-run
rm -rf "$work" && mkdir -p "$work/samples"
summary=${GITHUB_STEP_SUMMARY:-/dev/null}

echo "Building the CLI from the tree…"
./gradlew -q :mutastic-cli:installDist || { echo "candidate-run: the CLI didn't build" >&2; exit 1; }
mutastic=$PWD/mutastic-cli/build/install/mutastic/bin/mutastic
[[ "${RUNNER_OS:-}" == Windows ]] && mutastic=$mutastic.bat

# A sample with several modules and none at its root runs once for each.
modules() {
  case $1 in
    by-name | maven-by-name) echo ":fast :shapes" ;;
    library-resources) echo ":app :labels" ;;
    modules | maven-modules) echo ":app :core" ;;
    *) echo "" ;;
  esac
}

# Samples built so their tests fail on their own, with no mutant in: there, a run that says so is
# the run working. Anywhere else it fails the candidate.
fails_on_its_own() {
  case $1 in
    # Tests that pass in the suite, then fail on the unmutated code when run again alone.
    false-catches) return 0 ;;
    # NeedsAnotherTestSiteTest needs what the test before it left, so alone it fails.
    lifecycle-junit5) return 0 ;;
    # Setup that fails the first time in a JVM and every third time after.
    flaky-setup | flaky) return 0 ;;
    *) return 1 ;;
  esac
}

# Samples built to be refused, each with the one error code it must stop with: there, that
# refusal is the run working. Refused with any other code, or not refused at all, it fails the
# candidate like any other run.
refused_as_built() {
  case $1 in
    # The build's JDK toolchain isn't installed (#253).
    toolchain-missing | maven-toolchain-missing) echo build-jdk ;;
    # Tests on JDK 8, and a Gradle too old for the JDK the build runs on.
    toolchain-8 | gradle-no-launcher) echo build-jdk ;;
    # Tests the JUnit Platform can't start: JUnit 3 alone, TestNG before 6.14.3.
    junit3 | testng-old) echo no-tests ;;
    # Classes compiled without line numbers (A10).
    no-line-numbers) echo other ;;
    *) echo "" ;;
  esac
}

# Samples whose Gradle can't run on the JDK the CLI runs on, with the JDK their copy's
# gradle.properties names as the daemon's, as their tests do, so the run checks what the sample is
# for rather than stopping at the JDK. Kotlin 1.9 needs Gradle 8.6, which runs on JDK 21 at most.
daemon_jdk() {
  case $1 in
    kotlin-source-roots) echo 17 ;;
    *) echo "" ;;
  esac
}

# A JDK's home by its version: setup-java's JAVA_HOME_<N>_X64 or _ARM64, or macOS's java_home.
jdk_home() {
  local x64=JAVA_HOME_$1_X64 arm64=JAVA_HOME_$1_ARM64
  if [ -n "${!x64:-}" ]; then
    echo "${!x64}"
  elif [ -n "${!arm64:-}" ]; then
    echo "${!arm64}"
  elif [ -x /usr/libexec/java_home ]; then
    /usr/libexec/java_home -v "$1" 2> /dev/null
  fi
}

if [ ${#named[@]} -eq 0 ]; then
  for dir in samples/*/; do named+=("$(basename "$dir")"); done
fi

# The last event of a run: `run-finished`, or `run-failed` and its code; `none` if it wrote none.
last_event() {
  python3 -c '
import json, sys
last = None
for line in open(sys.argv[1], encoding="utf-8"):
    line = line.strip()
    if line.startswith("{"):
        try:
            last = json.loads(line)
        except ValueError:
            pass
if last is None or last.get("reason") not in ("run-finished", "run-failed"):
    print("none")
elif last["reason"] == "run-failed":
    print("run-failed", last.get("code", "other"), last.get("message", "").splitlines()[0] if last.get("message") else "")
else:
    count = last.get("mutants", "?")
    print("run-finished", count, "mutant" if count == 1 else "mutants")
' "$1"
}

failures=0
started=$(date +%s)
{
  echo "## Candidate run: every sample, share 1 of $shares"
  echo
  echo "| Run | Took | Result |"
  echo "| --- | ---: | --- |"
} >> "$summary"

run_one() {
  local sample=$1 module=$2
  local name=$sample${module:+ $module}
  local slug=${sample}${module:+-${module#:}}
  local copy=$work/samples/$sample
  [ -d "$copy" ] || cp -R "samples/$sample" "$copy"
  local jdk home
  jdk=$(daemon_jdk "$sample")
  if [ -n "$jdk" ] && ! grep -q '^org.gradle.java.home=' "$copy/gradle.properties" 2> /dev/null; then
    home=$(jdk_home "$jdk")
    if [ -z "$home" ]; then
      echo "candidate-run: $sample's Gradle needs JDK $jdk, and none was found" >&2
      exit 2
    fi
    echo "org.gradle.java.home=$home" >> "$copy/gradle.properties"
  fi
  local began=$SECONDS status verdict
  touch "$work/$slug.started"
  # shellcheck disable=SC2086 # the module is a word, or none
  "$mutastic" run "$copy" $module --shard=1/"$shares" --threshold=0 --format=jsonl \
    > "$work/$slug.jsonl" 2> "$work/$slug.log"
  status=$?
  local took=$((SECONDS - began))s
  local last
  last=$(last_event "$work/$slug.jsonl")
  local own=""
  grep -q 'without any mutant' "$work/$slug.log" "$work/$slug.jsonl" && own=yes
  if [ "$status" -eq 4 ] || [[ "$last" == "run-failed internal"* ]]; then
    verdict="✗ crashed (internal): ${last#run-failed internal }"
  elif [ "$last" = none ]; then
    verdict="✗ ended without a last event (exit $status): it crashed or was stopped"
  elif [[ "$last" == run-failed* ]]; then
    local refusal
    refusal=$(refused_as_built "$sample")
    if [ -n "$refusal" ] && [[ "$last" == "run-failed $refusal "* || "$last" == "run-failed $refusal" ]]; then
      verdict="✓ refused with $refusal, as this sample is built to be"
    elif [ -n "$own" ] && fails_on_its_own "$sample"; then
      verdict="✓ the tests fail without any mutant, as this sample is built to"
    else
      verdict="✗ $last (exit $status)"
    fi
  elif [ "$status" -eq 3 ] || [ -n "$own" ]; then
    if fails_on_its_own "$sample"; then
      verdict="✓ ${last#run-finished }; tests fail without any mutant, as this sample is built to"
    else
      verdict="✗ the tests fail without any mutant (exit $status)"
    fi
  elif [ "$status" -ne 0 ]; then
    verdict="✗ ${last} but exited $status"
  elif [ -z "$(find "$copy" -name mutation.json -size +0 -newer "$work/$slug.started")" ]; then
    verdict="✗ finished with no report"
  else
    verdict="✓ ${last#run-finished }"
  fi
  printf '%-36s %6s  %s\n' "$name" "$took" "$verdict"
  printf '| %s | %s | %s |\n' "$name" "$took" "$verdict" >> "$summary"
  if [[ "$verdict" == ✗* ]]; then
    failures=$((failures + 1))
    tail -n 15 "$work/$slug.log" | sed 's/^/    /'
  fi
}

for sample in "${named[@]}"; do
  [ -d "samples/$sample" ] || { echo "candidate-run: no sample $sample" >&2; exit 2; }
  list=$(modules "$sample")
  if [ -z "$list" ]; then
    run_one "$sample" ""
  else
    for module in $list; do run_one "$sample" "$module"; done
  fi
done

took=$(($(date +%s) - started))
if [ "$failures" -gt 0 ]; then
  echo "candidate-run: $failures runs broke, in ${took}s: don't tag this. Their events and logs are in $work/." >&2
  printf '\n**✗ %s runs broke: don'"'"'t tag this.** Each run'"'"'s events and log are in the artifact.\n' "$failures" >> "$summary"
  exit 1
fi
echo "candidate-run: every run finished, in ${took}s."
printf '\n✓ Every run finished, in %ss.\n' "$took" >> "$summary"
