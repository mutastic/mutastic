#!/bin/sh
# Runs the docs-lag sweep (docs/scripts/docs-lag.mjs) and keeps one issue, labelled docs-lag,
# saying what lags: opened when the sweep finds a lag and none is open, its description rewritten
# while one is, and closed, with a comment, once nothing lags. So a lag is said once, not every
# night.
# It fails only when the sweep couldn't tell. .github/workflows/docs-lag.yml runs it every night;
# it needs `gh`, signed in, with issues: write. RUN, if set, is the run's URL, for the issue.
#
#   sh scripts/docs-lag.sh
set -u
cd "$(dirname "$0")/.."
label=docs-lag
title="docs.mutastic.io lags behind a release"
report=$(mktemp)
trap 'rm -f "$report" "$report.body"' EXIT

code=0
node docs/scripts/docs-lag.mjs --markdown "$report" || code=$?
if [ "$code" -ne 0 ] && [ "$code" -ne 1 ]; then
  echo "docs-lag: the sweep couldn't tell (exit $code)" >&2
  exit "$code"
fi

open=$(gh issue list --label "$label" --state open --json number --jq '.[0].number // empty') || exit 2
if [ "$code" -eq 0 ]; then
  if [ -n "$open" ]; then
    gh issue close "$open" --comment "Nothing lags now${RUN:+ ($RUN)}." || exit 2
    echo "docs-lag: nothing lags; closed #$open"
  else
    echo "docs-lag: nothing lags"
  fi
  exit 0
fi

{
  cat "$report"
  echo
  echo "Found by the nightly docs-lag sweep (docs/scripts/docs-lag.mjs)${RUN:+, last at $RUN}. It rewrites this description each night while anything lags, and closes the issue once nothing does."
} > "$report.body"
if [ -n "$open" ]; then
  gh issue edit "$open" --body-file "$report.body" || exit 2
  echo "docs-lag: updated #$open"
else
  gh label create "$label" --color FBCA04 --description "docs.mutastic.io lags behind a release" --force || exit 2
  gh issue create --title "$title" --label "$label" --body-file "$report.body" || exit 2
fi
