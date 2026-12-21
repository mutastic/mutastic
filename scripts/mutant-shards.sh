#!/bin/sh
# The shares a change's mutants run in, a module at a time, for the Mutants workflow's jobs on a
# pull request or a merge queue entry, as proptastic-rs counts its own:
#
#   sh scripts/mutant-shards.sh BASE    # e.g. origin/main
#
# It prints `shards=` and a JSON list of {module, shard, shards}, for $GITHUB_OUTPUT, and a line a
# module to stderr. The modules are those the Nightly runs, with its floors: the engine, the
# report and the api. One whose main sources the change doesn't touch gets no share, so no job.
# One it touches gets a share for every 500 mutants on its changed lines, at least 1 and at most
# 6, each inside its job's 30 minutes. A Java mutant is quick: on 21 Dec 2026 (#516, 734 mutants
# of the engine's Mutations.java in two shares) each share built for about a minute, ran the
# engine's 582 tests for coverage in under one, and its mutants at about 0.7 s each; the jobs
# took 6m25s and 6m46s. So 500 take about 6 minutes, and 6 shares hold 3000.
#
# The count only sizes the shares. What runs is still `mutastic run --since`, which finds the
# mutants itself, so a module whose changed files hold none still gets its one share. mutastic's
# mutants command doesn't take --since, so the changed lines are read from git here as --since
# reads them: from the merge-base of HEAD and BASE to the working tree. Listing the mutants
# compiles the module's classes, through Gradle; no test runs.
set -eu

base=$1
per=500
most=6
since=$(git merge-base HEAD "$base")
list=$(mktemp)
ranges=$(mktemp)
trap 'rm -f "$list" "$ranges"' EXIT

shards='[]'
for module in mutastic-engine mutastic-report mutastic-api; do
  dir=$module/src/main/
  git diff --quiet "$since" -- "$dir" && continue
  # Each changed hunk's new lines, as path:first:last; a hunk that only removes lines has none.
  git diff -U0 --no-color --no-ext-diff --no-renames "$since" -- "$dir" | awk '
    /^\+\+\+ b\// { file = substr($2, 3) }
    /^@@/ {
      split($3, new, ",")
      first = substr(new[1], 2)
      count = (new[2] == "" ? 1 : new[2])
      if (count > 0) print file ":" first ":" first + count - 1
    }' > "$ranges"
  mutastic mutants . ":$module" > "$list"
  # A mutant's path is the build's or the module's: either is the end of git's.
  mutants=$(awk -F: '
    NR == FNR { file[NR] = $1; first[NR] = $2; last[NR] = $3; n = NR; next }
    $1 ~ /^m[0-9a-f]+ / {
      split($0, words, " ")
      split(words[2], at, ":")
      for (i = 1; i <= n; i++) {
        tail = substr(file[i], length(file[i]) - length(at[1]))
        if ((file[i] == at[1] || tail == "/" at[1]) &&
            at[2] + 0 >= first[i] && at[2] + 0 <= last[i]) { count++; break }
      }
    }
    END { print count + 0 }' "$ranges" "$list")
  count=$(((mutants + per - 1) / per))
  [ "$count" -lt 1 ] && count=1
  [ "$count" -gt "$most" ] && count=$most
  echo "$module: $mutants mutants on its changed lines, in $count shares" >&2
  shards=$(printf '%s' "$shards" | jq -c --arg module "$module" --argjson count "$count" \
    '. + [range(1; $count + 1) | {module: $module, shard: ., shards: $count}]')
done
echo "shards=$shards"
