#!/bin/sh
# What has to hold before a release is prepared, checked before anything builds, so a release
# isn't refused at its end for something a minute could have found: release-prepare runs it
# first, and stops with what to put right. 1.4.0's Rust publish was refused after a 40-minute
# build, its `release` environment with no reviewer; its candidate failed on samples built to be
# refused that it didn't know.
#
#   scripts/release-preflight.sh X.Y.Z
#
# - the `stage` and `release` environments: `release` has a required reviewer, and each deploys
#   only from v* tags;
# - the `release tags` ruleset is there, on v*, restricting creating, moving and deleting a tag
#   (while it isn't enforced, it says so and goes on);
# - the secrets the release's workflows read are there, by name, in the environment of the job
#   that reads them, or the repository's: their values are never read;
# - each sample new since the last release that a CLI test expects refused is one
#   candidate-run.sh lists, in refused_as_built or fails_on_its_own (one refused only on the
#   candidate's machine, as gradle-no-launcher is, no test shows);
# - each sample on a Gradle that can't run on the candidate's JDK 25 is one candidate-run.sh names
#   a JDK for, in daemon_jdk, or lists in refused_as_built;
# - the every-key mutastic.yaml the last release kept has every key the guide's every-key example
#   has, so the hold after this release keeps each.
#
# It reads GitHub through `gh api` (GETs) and this tree, and writes nothing.
set -u
usage() {
  sed -n '8s/^# *//p' "$0" >&2
  exit 2
}
[ "$#" -eq 1 ] || usage
version=$1
if ! printf '%s\n' "$version" | grep -Eqx '[0-9]+\.[0-9]+\.[0-9]+'; then
  echo "release-preflight: '$version' isn't a version, X.Y.Z" >&2
  exit 2
fi
cd "$(dirname "$0")/.." || exit 2

repo=mutastic/mutastic
settings=https://github.com/$repo/settings
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
: > "$tmp/problems"

problem() {
  printf '%s\n' "$*" >> "$tmp/problems"
}

# get <path> <file>: GitHub's answer, read only. On a failure the file holds what gh said.
get() {
  gh api -H 'Accept: application/vnd.github+json' "$1" > "$2" 2> "$tmp/err" || {
    tr '\n' ' ' < "$tmp/err" > "$2"
    return 1
  }
}

for tool in gh jq git; do
  command -v "$tool" > /dev/null || { echo "release-preflight: $tool isn't on the PATH" >&2; exit 1; }
done

echo "release-preflight: the environments, the tag ruleset and the secrets, from GitHub"
for environment in stage release; do
  if ! get "repos/$repo/environments/$environment" "$tmp/environment"; then
    if grep -q 'HTTP 404' "$tmp/environment"; then
      problem "there's no $environment environment: make it, as RELEASING.md's Once says: $settings/environments"
    else
      problem "couldn't read the $environment environment: $(cat "$tmp/environment")"
    fi
    continue
  fi
  reviewers=$(jq -r '[.protection_rules[]? | select(.type == "required_reviewers") | .reviewers[]?] | length' "$tmp/environment")
  if [ "$environment" = release ] && [ "$reviewers" -eq 0 ]; then
    problem "the release environment has no required reviewer, so nothing would publish: add one under Settings, Environments, release: $settings/environments"
  fi
  policies=
  if [ "$(jq -r '.deployment_branch_policy.custom_branch_policies // false' "$tmp/environment")" = true ]; then
    if get "repos/$repo/environments/$environment/deployment-branch-policies" "$tmp/policies"; then
      policies=$(jq -r '[.branch_policies[] | "\(.type // "branch"):\(.name)"] | join(", ")' "$tmp/policies")
    else
      problem "couldn't read the $environment environment's deployment policies: $(cat "$tmp/policies")"
      continue
    fi
  fi
  if [ "$policies" != "tag:v*" ]; then
    problem "the $environment environment deploys from ${policies:-any branch or tag}, not v* tags alone: give it the one tag policy v*: $settings/environments"
  fi
done

if get "repos/$repo/rulesets?per_page=100" "$tmp/rulesets"; then
  id=$(jq -r '[.[] | select(.name == "release tags" and .target == "tag")][0].id // empty' "$tmp/rulesets")
  if [ -z "$id" ]; then
    problem "there's no release tags ruleset: a tag ruleset named release tags on v*, restricting creations, updates and deletions, Brian able to bypass it (RELEASING.md, Once): $settings/rules"
  elif get "repos/$repo/rulesets/$id" "$tmp/ruleset"; then
    if [ "$(jq -r '(.conditions.ref_name.include // []) | index("refs/tags/v*") != null' "$tmp/ruleset")" != true ]; then
      problem "the release tags ruleset doesn't cover refs/tags/v*: $settings/rules/$id"
    fi
    left=$(jq -r '[.rules[].type] as $have | ["creation", "update", "deletion"] - $have | join(", ")' "$tmp/ruleset")
    [ -z "$left" ] || problem "the release tags ruleset doesn't restrict $left: $settings/rules/$id"
    enforcement=$(jq -r .enforcement "$tmp/ruleset")
    if [ "$enforcement" != active ]; then
      echo "release-preflight: the release tags ruleset is $enforcement, so anyone who can push may push a v* tag; set it Active before the tag: $settings/rules/$id"
    fi
  else
    problem "couldn't read the release tags ruleset: $(cat "$tmp/ruleset")"
  fi
else
  problem "couldn't read the rulesets: $(cat "$tmp/rulesets")"
fi

# The secrets each job reads, by its environment ("-" for none): "<environment> <name>".
awk '
  /^  [A-Za-z0-9_-]+:[[:space:]]*$/ { environment = "-" }
  /^    environment:[[:space:]]*[A-Za-z0-9_-]+/ { environment = $2 }
  {
    rest = $0
    while (match(rest, /secrets\.[A-Za-z0-9_]+/)) {
      name = substr(rest, RSTART + 8, RLENGTH - 8)
      if (name != "GITHUB_TOKEN") print (environment == "" ? "-" : environment), name
      rest = substr(rest, RSTART + RLENGTH)
    }
  }
' .github/workflows/release.yml .github/workflows/portal.yml | sort -u > "$tmp/needed"
if get "repos/$repo/actions/secrets?per_page=100" "$tmp/repository"; then
  jq -r '.secrets[].name' "$tmp/repository" > "$tmp/have--"
else
  problem "couldn't read the repository's secrets: $(cat "$tmp/repository")"
  : > "$tmp/have--"
fi
# shellcheck disable=SC2013 # environment names are words
for environment in $(cut -d' ' -f1 "$tmp/needed" | sort -u | grep -vx -- -); do
  if get "repos/$repo/environments/$environment/secrets?per_page=100" "$tmp/secrets"; then
    jq -r '.secrets[].name' "$tmp/secrets" | cat - "$tmp/have--" > "$tmp/have-$environment"
  else
    grep -q 'HTTP 404' "$tmp/secrets" || problem "couldn't read the $environment environment's secrets: $(cat "$tmp/secrets")"
    cp "$tmp/have--" "$tmp/have-$environment"
  fi
done
while read -r environment name; do
  if ! grep -qxF "$name" "$tmp/have-$environment"; then
    if [ "$environment" = - ]; then
      problem "the repository has no secret $name, which the release's workflows read: RELEASING.md, Once"
    else
      problem "the $environment environment has no secret $name, which its jobs read: gh secret set $name --env $environment --repo $repo (RELEASING.md, Once)"
    fi
  fi
done < "$tmp/needed"

last=$(sed -n 's/^lastStableRelease=//p' gradle.properties)
if [ -n "$last" ] && ! git rev-parse -q --verify "refs/tags/v$last" > /dev/null; then
  git fetch --quiet origin tag "v$last" 2> /dev/null || true
fi

echo "release-preflight: the samples new since ${last:-the start}, against the candidate's lists"
# The samples candidate-run.sh knows: the case patterns of refused_as_built and fails_on_its_own.
awk '
  /^(refused_as_built|fails_on_its_own)\(\) \{/ { inside = 1; next }
  inside && /^}/ { inside = 0 }
  inside && /^[[:space:]]+[a-z0-9][a-z0-9 |-]*\)/ {
    sub(/\).*/, ""); gsub(/[[:space:]]/, "")
    n = split($0, names, "|")
    for (i = 1; i <= n; i++) print names[i]
  }
' scripts/candidate-run.sh > "$tmp/listed"
if [ -n "$last" ] && git rev-parse -q --verify "refs/tags/v$last" > /dev/null; then
  git diff --name-only --diff-filter=A "v$last" HEAD -- samples/ | cut -d/ -f2 | sort -u > "$tmp/new"
else
  problem "no tag v$last here, the last release gradle.properties names, so the samples new since can't be found: git fetch origin tag v$last"
  : > "$tmp/new"
fi
# The samples the CLI's tests expect refused: a test method that runs one, by its name or a
# constant naming it, and expects the CLI's usage exit or a run-failed event, not one that checks
# there's none (doesNotContain). "<sample> <test>".
ls samples > "$tmp/samples"
# shellcheck disable=SC2046 # one word a file
awk -v list="$tmp/samples" '
  function flush(   s) {
    if (refused) for (s in used) print s, test
    for (s in used) delete used[s]
    refused = 0
  }
  BEGIN { while ((getline s < list) > 0) samples[s] = 1 }
  FNR == 1 {
    flush(); for (c in constant) delete constant[c]
    test = FILENAME; sub(/^.*\//, "", test); sub(/\.java$/, "", test)
  }
  # A method starts: its annotation, or its declaration at the class indent.
  /^  @/ || /^  [A-Za-z][^=;]*\(.*\{[[:space:]]*$/ { flush() }
  # A constant on two lines: its name, then the path.
  /static final [A-Za-z<>]+ [A-Z_]+ =[[:space:]]*$/ {
    pending = $0; sub(/^.*static final [A-Za-z<>]+ /, "", pending); sub(/ =.*/, "", pending); next
  }
  {
    rest = $0
    while (match(rest, /(resolve\(|"mutastic\.samples"\), )"[a-z0-9][a-z0-9-]*"/)) {
      word = substr(rest, RSTART, RLENGTH); sub(/"$/, "", word); sub(/^.*"/, "", word)
      rest = substr(rest, RSTART + RLENGTH)
      if (!(word in samples)) continue
      if (pending != "") constant[pending] = word
      else if ($0 ~ /static final [A-Za-z<>]+ [A-Z_]+ =/) {
        c = $0; sub(/^.*static final [A-Za-z<>]+ /, "", c); sub(/ =.*/, "", c); constant[c] = word
      } else used[word] = 1
    }
    pending = ""
  }
  !/static final/ { for (c in constant) if ($0 ~ ("(^|[^A-Za-z0-9_])" c "([^A-Za-z0-9_]|$)")) used[constant[c]] = 1 }
  /isEqualTo\(Main\.USAGE\)/ || (/run-failed/ && !/doesNotContain/) { refused = 1 }
  END { flush() }
' $(git ls-files 'mutastic-cli/src/test/java/*.java' 'mutastic-cli/src/integrationTest/java/*.java') /dev/null | sort -u -k1,1 > "$tmp/refused"
while read -r sample test; do
  grep -qxF "$sample" "$tmp/new" || continue
  grep -qxF "$sample" "$tmp/listed" && continue
  problem "samples/$sample is new since $last, and $test expects it refused, but scripts/candidate-run.sh doesn't list it, so the candidate would fail it: add it to refused_as_built with the code it stops with, or to fails_on_its_own"
done < "$tmp/refused"
# A sample on a Gradle before 9.1 can't run on the candidate's JDK 25 (1.5.0's kotlin-source-roots,
# on 8.6): candidate-run.sh names a JDK for it in daemon_jdk, or lists it refused_as_built.
awk '
  /^(daemon_jdk|refused_as_built)\(\) \{/ { inside = 1; next }
  inside && /^}/ { inside = 0 }
  inside && /^[[:space:]]+[a-z0-9][a-z0-9 |-]*\)/ {
    sub(/\).*/, ""); gsub(/[[:space:]]/, "")
    n = split($0, names, "|")
    for (i = 1; i <= n; i++) print names[i]
  }
' scripts/candidate-run.sh > "$tmp/jdk-known"
for wrapper in samples/*/gradle/wrapper/gradle-wrapper.properties; do
  [ -f "$wrapper" ] || continue
  sample=${wrapper#samples/}
  sample=${sample%%/*}
  gradle=$(sed -n 's|^distributionUrl=.*/gradle-\([0-9][0-9.]*\)-[a-z]*\.zip$|\1|p' "$wrapper")
  major=${gradle%%.*}
  minor=${gradle#*.}
  minor=${minor%%.*}
  [ -n "$major" ] || continue
  if [ "$major" -lt 9 ] || { [ "$major" -eq 9 ] && [ "$minor" -lt 1 ]; }; then
    grep -qxF "$sample" "$tmp/jdk-known" ||
      problem "samples/$sample runs on Gradle $gradle, which can't run on the candidate's JDK 25, and scripts/candidate-run.sh names no JDK for it: add it to daemon_jdk with one its Gradle runs on, or to refused_as_built with build-jdk"
  fi
done

echo "release-preflight: the every-key mutastic.yaml the hold keeps"
# The key paths a mutastic.yaml file uses, as hold-release.sh reads them: each key's path is its
# parents' keys, with [] after one whose value is a list of maps.
yaml_keys() {
  awk '
    /^[[:space:]]*(#|$)/ { next }
    {
      match($0, /^ */); indent = RLENGTH; line = substr($0, indent + 1)
      item = line ~ /^- /
      if (item) { line = substr(line, 3); indent += 2 }
      if (line !~ /^[A-Za-z0-9_-]+:( |$)/) next
      key = line; sub(/:.*/, "", key)
      while (depth > 0 && column[depth] >= indent) depth--
      if (item && depth > 0) prefix[depth] = path[depth] "[]"
      parent = depth > 0 ? prefix[depth] "." : ""
      depth++; column[depth] = indent; path[depth] = parent key; prefix[depth] = parent key
      print path[depth]
    }
  ' "$@" | sort -u
}
guide=docs/src/content/docs/guides/configuration.mdx
released=mutastic-cli/src/test/resources/released/$last
every_key=$released/every-key/mutastic.yaml
# The guide's example of every key: its last yaml block that starts with rules:, as
# ConfigurationTest reads it.
awk '
  /^```yaml$/ { if ((getline next_line) > 0 && next_line == "rules:") { inside = 1; block = next_line "\n" } next }
  inside && /^```/ { inside = 0; last = block; next }
  inside { block = block $0 "\n" }
  END { printf "%s", last }
' "$guide" > "$tmp/guide.yaml"
if [ ! -s "$tmp/guide.yaml" ]; then
  problem "$guide has no example of every key (a yaml block starting with rules:) to check the held file against"
elif [ ! -f "$every_key" ]; then
  problem "there's no $every_key, the every-key file the last release, $last, kept: hold the next release to it first (just release-hold $last)"
else
  yaml_keys "$tmp/guide.yaml" > "$tmp/guide-keys"
  # Every file the last release kept counts: theKeptFilesHaveEveryKey reads them all.
  for file in "$released"/*/mutastic.yaml; do yaml_keys "$file"; done | sort -u > "$tmp/kept-keys"
  missing=$(grep -vxF -f "$tmp/kept-keys" "$tmp/guide-keys" | tr '\n' ' ' | sed 's/ $//; s/ /, /g')
  if [ -n "$missing" ]; then
    problem "$every_key doesn't have $missing, which the guide's every-key example has, so the hold after $version wouldn't keep it: add each as the guide has it, then just ids for its .read (RELEASING.md, Holding the next release)"
  fi
fi

count=$(wc -l < "$tmp/problems" | tr -d ' ')
if [ "$count" -eq 0 ]; then
  echo "release-preflight: nothing found that would stop $version"
  exit 0
fi
echo "release-preflight: $count to put right before $version is prepared:" >&2
sed 's/^/  - /' "$tmp/problems" >&2
exit 1
