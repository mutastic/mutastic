#!/bin/sh
# The release commit's body, each line within the 72 columns the commit-msg hook allows:
# release-prepare.sh commits it, and scripts/test-release-prepare.sh runs it through the hook.
#
#   scripts/release-body.sh X.Y.Z <entries> [<the Rust pin, "X.Y.Z at abc1234">] < pages
#
# The pages are the shared pages the pin stamped again, one a line, such as concepts/output.
set -eu
[ "$#" -ge 2 ] && [ "$#" -le 3 ] || {
  sed -n '5s/^# *//p' "$0" >&2
  exit 2
}
version=$1
entries=$2
pinned=${3:-}
stamped=$(cat)

echo "The $version release commit: CHANGELOG.md's section, gathered from"
echo "the $entries entries waiting in changes/."
if [ -n "$pinned" ]; then
  echo "The docs pin the Rust edition's release commit,"
  echo "mutastic-rs $pinned."
fi
if [ -n "$stamped" ]; then
  echo "These shared pages were stamped again, and must say what the Rust"
  echo "edition $version does before this merges:"
  printf '%s\n' "$stamped" | sed 's|^|- /|; s|$|/|'
fi
