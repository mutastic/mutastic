#!/bin/sh
# Tests what release-prepare.sh runs before and as it commits: its preflight
# (release-preflight.sh), against a stand-in for gh and a small repository made here, one world
# where nothing stops a release and, from it, one thing at a time that would; and its commit
# body (release-body.sh), run through the commit-msg hook as the release commit is. Needs git and
# jq; takes a second or two.
#
#   sh scripts/test-release-prepare.sh
set -u
cd "$(dirname "$0")/.." || exit 2
here=$PWD

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
failures=0
fail() {
  echo "test-release-prepare: $1" >&2
  [ ! -f "$tmp/out" ] || sed 's/^/    /' "$tmp/out" >&2
  failures=$((failures + 1))
}

# The body: within 72 columns for the longest X.Y.0 it can have, as the hook takes it.
printf 'concepts/output\nreference/a-page-with-a-rather-long-name-for-a-shared-page\n' \
  | sh scripts/release-body.sh 10.10.0 1234 "10.10.0 at 02b7f85" > "$tmp/body"
printf 'chore(release): version 10.10.0\n\n%s\n' "$(cat "$tmp/body")" > "$tmp/message"
sh .githooks/commit-msg "$tmp/message" > "$tmp/out" 2>&1 || fail "the X.Y.0 body doesn't pass commit-msg"
grep -qx 'mutastic-rs 10.10.0 at 02b7f85.' "$tmp/body" || fail "the X.Y.0 body doesn't name the pin"
grep -qx -- '- /concepts/output/' "$tmp/body" || fail "the X.Y.0 body doesn't list the pages"
printf '' | sh scripts/release-body.sh 10.10.1 3 > "$tmp/body"
printf 'chore(release): version 10.10.1\n\n%s\n' "$(cat "$tmp/body")" > "$tmp/message"
sh .githooks/commit-msg "$tmp/message" > "$tmp/out" 2>&1 || fail "the patch body doesn't pass commit-msg"
if grep -q 'Rust' "$tmp/body"; then fail "a patch's body names the Rust pin"; fi
# The hook refuses the line 1.4.0's body had, so the check above can fail.
printf 'chore(release): version 1.4.0\n\n%s\n' \
  "The docs pin the Rust edition's release commit, mutastic-rs 1.4.0 at 02b7f85." > "$tmp/message"
if sh .githooks/commit-msg "$tmp/message" > /dev/null 2>&1; then
  fail "commit-msg takes a body line of 77 characters"
fi
rm -f "$tmp/out"

# The stand-in for gh: gh api [-H <header>] <path>, from $FAKE_GH/<the path, others as _>.
mkdir -p "$tmp/bin"
cat > "$tmp/bin/gh" << 'EOF'
#!/bin/sh
printf '%s\n' "$*" >> "$FAKE_GH.calls"
[ "${1:-}" = api ] || { echo "stand-in gh: only api is a read, not $*" | tee -a "$FAKE_GH.calls" >&2; exit 3; }
shift
path=
while [ "$#" -gt 0 ]; do
  case $1 in
    -H) shift 2 ;;
    -*) echo "stand-in gh: $1 isn't a read" | tee -a "$FAKE_GH.calls" >&2; exit 3 ;;
    *) path=$1 && shift ;;
  esac
done
key=$(printf '%s' "$path" | tr -c 'A-Za-z0-9.-' '_')
if [ -f "$FAKE_GH/$key" ]; then cat "$FAKE_GH/$key"; else echo "gh: Not Found (HTTP 404)" >&2; exit 1; fi
EOF
chmod +x "$tmp/bin/gh"
export PATH="$tmp/bin:$PATH"
export FAKE_GH="$tmp/gh"
repo=mutastic/mutastic
answer() {
  cat > "$FAKE_GH/$(printf '%s' "$1" | tr -c 'A-Za-z0-9.-' '_')"
}
forget() {
  rm -f "$FAKE_GH/$(printf '%s' "$1" | tr -c 'A-Za-z0-9.-' '_')"
}

# A repository with what the preflight reads: released at 1.0.0, then a sample built to be refused.
work=$tmp/repo
mkdir -p "$work/scripts" "$work/.github/workflows" "$work/samples/pricing" \
  "$work/docs/src/content/docs/guides" "$work/mutastic-cli/src/test/resources/released/1.0.0/every-key" \
  "$work/mutastic-cli/src/test/resources/released/1.0.0/configured" \
  "$work/mutastic-cli/src/test/java/io/mutastic/cli"
cp scripts/release-preflight.sh "$work/scripts/"
cd "$work" || exit 2
git init -q -b main . && git config user.email test@example.com && git config user.name test
echo 'lastStableRelease=1.0.0' > gradle.properties
cat > .github/workflows/release.yml << 'EOF'
jobs:
  stage:
    environment: stage
    steps:
      - env:
          SIGNING_KEY: ${{ secrets.SIGNING_KEY }}
          TOKEN: ${{ secrets.MAVEN_CENTRAL_PASSWORD }}
  publish:
    environment: release
    steps:
      - env:
          TOKEN: ${{ secrets.MAVEN_CENTRAL_PASSWORD }} ${{ secrets.GITHUB_TOKEN }}
  deploy-docs:
    steps:
      - env:
          CLOUDFLARE_API_TOKEN: ${{ secrets.CLOUDFLARE_API_TOKEN }}
EOF
cat > .github/workflows/portal.yml << 'EOF'
jobs:
  portal:
    environment: release
    steps:
      - env:
          GRADLE_PUBLISH_KEY: ${{ secrets.GRADLE_PUBLISH_KEY }}
EOF
candidate() {
  cat > scripts/candidate-run.sh << EOF
fails_on_its_own() {
  case \$1 in
    flaky | flaky-setup) return 0 ;;
    *) return 1 ;;
  esac
}

refused_as_built() {
  case \$1 in
    $1) echo build-jdk ;;
    *) echo "" ;;
  esac
}
EOF
}
candidate "toolchain-missing | toolchain-8"
echo pricing > samples/pricing/README
cat > docs/src/content/docs/guides/configuration.mdx << 'EOF'
```yaml title="mutastic.yaml"
timeout-ceiling: 30m
```

```yaml
rules:
  - skip: com.acme.generated.**      # any depth
    reason: protobuf output
timeout-ceiling: 30m                 # the most one mutant's tests may take
```
EOF
printf 'rules:\n  - skip: com.acme.**\n    reason: generated\n' \
  > mutastic-cli/src/test/resources/released/1.0.0/every-key/mutastic.yaml
printf 'timeout-ceiling: 2m\n' > mutastic-cli/src/test/resources/released/1.0.0/configured/mutastic.yaml
git add -A && git commit -q -m "chore: the 1.0.0 release" && git tag v1.0.0
mkdir -p samples/toolchain-8 samples/plain
echo old > samples/toolchain-8/README
echo plain > samples/plain/README
cat > mutastic-cli/src/test/java/io/mutastic/cli/TestsJdkTest.java << 'EOF'
class TestsJdkTest {
  private static final Path SAMPLE = Path.of(System.getProperty("mutastic.samples"), "toolchain-8");

  @Test
  void theRunRefuses() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("copy"));
    var run = Samples.mutastic("run", project.toString());
    assertThat(run.exit()).isEqualTo(Main.USAGE);
  }
}
EOF
cat > mutastic-cli/src/test/java/io/mutastic/cli/PlainTest.java << 'EOF'
class PlainTest {
  @Test
  void itRuns() throws Exception {
    var project = Samples.copy(SAMPLES.resolve("plain"), work.resolve("plain"));
    var run = Samples.mutastic("run", project.toString(), "--format=jsonl");
    assertThat(run.exit()).isZero();
    assertThat(run.out()).doesNotContain("\"reason\":\"run-failed\"");
  }

  @Test
  void aWrongOptionRefuses() throws Exception {
    var project = Samples.copy(SAMPLES.resolve("pricing"), work.resolve("pricing"));
    assertThat(Samples.mutastic("run", "--nosuch").exit()).isEqualTo(Main.USAGE);
  }
}
EOF
git add -A && git commit -q -m "test: a sample built to be refused"

# Nothing that stops a release, as GitHub has it.
world() {
  rm -rf "$FAKE_GH" "$FAKE_GH.calls"
  mkdir -p "$FAKE_GH"
  custom='"deployment_branch_policy":{"protected_branches":false,"custom_branch_policies":true}'
  echo "{\"name\":\"stage\",\"protection_rules\":[{\"type\":\"branch_policy\"}],$custom}" \
    | answer "repos/$repo/environments/stage"
  echo "{\"name\":\"release\",\"protection_rules\":[{\"type\":\"required_reviewers\",\"reviewers\":[{\"type\":\"User\",\"reviewer\":{\"login\":\"brian\"}}]}],$custom}" \
    | answer "repos/$repo/environments/release"
  for environment in stage release; do
    echo '{"branch_policies":[{"name":"v*","type":"tag"}]}' \
      | answer "repos/$repo/environments/$environment/deployment-branch-policies"
  done
  echo '[{"id":7,"name":"release tags","target":"tag","enforcement":"active"}]' \
    | answer "repos/$repo/rulesets?per_page=100"
  echo '{"id":7,"name":"release tags","target":"tag","enforcement":"active","conditions":{"ref_name":{"include":["refs/tags/v*"]}},"rules":[{"type":"creation"},{"type":"update"},{"type":"deletion"}]}' \
    | answer "repos/$repo/rulesets/7"
  echo '{"secrets":[{"name":"SIGNING_KEY"},{"name":"MAVEN_CENTRAL_PASSWORD"}]}' \
    | answer "repos/$repo/environments/stage/secrets?per_page=100"
  echo '{"secrets":[{"name":"MAVEN_CENTRAL_PASSWORD"},{"name":"GRADLE_PUBLISH_KEY"}]}' \
    | answer "repos/$repo/environments/release/secrets?per_page=100"
  echo '{"secrets":[{"name":"CLOUDFLARE_API_TOKEN"}]}' | answer "repos/$repo/actions/secrets?per_page=100"
}

# check <what> <exit status> [<grep -E pattern the output must have>...]
check() {
  what=$1
  expected=$2
  shift 2
  sh scripts/release-preflight.sh 1.1.0 > "$tmp/out" 2>&1
  status=$?
  [ "$status" -eq "$expected" ] || { fail "$what: exit $status, not $expected"; return; }
  for pattern in "$@"; do
    grep -Eq -- "$pattern" "$tmp/out" || { fail "$what: no line matches '$pattern'"; return; }
  done
  if grep -v '^api -H ' "$FAKE_GH.calls" | grep -q .; then
    fail "$what: called gh other than to read"
  fi
  [ -z "$(git status --porcelain)" ] || fail "$what: the tree changed"
}

world
check "nothing to put right" 0 '^release-preflight: nothing found that would stop 1\.1\.0$'

world
echo "{\"name\":\"release\",\"protection_rules\":[{\"type\":\"branch_policy\"}],\"deployment_branch_policy\":{\"custom_branch_policies\":true}}" \
  | answer "repos/$repo/environments/release"
check "a release environment with no reviewer" 1 \
  '^  - the release environment has no required reviewer, so nothing would publish'

world
echo '{"name":"stage","protection_rules":[],"deployment_branch_policy":null}' | answer "repos/$repo/environments/stage"
forget "repos/$repo/environments/release"
check "an environment on any branch, another missing" 1 \
  '^  - the stage environment deploys from any branch or tag, not v\* tags alone' \
  "^  - there's no release environment: make it"

world
echo '[]' | answer "repos/$repo/rulesets?per_page=100"
check "no tag ruleset" 1 "^  - there's no release tags ruleset: a tag ruleset named release tags on v\*"

world
echo '{"id":7,"name":"release tags","target":"tag","enforcement":"disabled","conditions":{"ref_name":{"include":["refs/tags/v*"]}},"rules":[{"type":"creation"},{"type":"deletion"}]}' \
  | answer "repos/$repo/rulesets/7"
check "a tag ruleset disabled, and not restricting a move" 1 \
  '^release-preflight: the release tags ruleset is disabled, so anyone who can push may push a v\* tag' \
  '^  - the release tags ruleset doesn.t restrict update'

world
echo '{"secrets":[{"name":"MAVEN_CENTRAL_PASSWORD"}]}' | answer "repos/$repo/environments/stage/secrets?per_page=100"
echo '{"secrets":[]}' | answer "repos/$repo/actions/secrets?per_page=100"
check "secrets missing" 1 \
  '^  - the stage environment has no secret SIGNING_KEY, which its jobs read: gh secret set SIGNING_KEY --env stage --repo mutastic/mutastic' \
  '^  - the repository has no secret CLOUDFLARE_API_TOKEN'
if grep -q GITHUB_TOKEN "$tmp/out"; then fail "secrets missing: asks for GITHUB_TOKEN"; fi

world
echo '{"secrets":[{"name":"SIGNING_KEY"}]}' | answer "repos/$repo/environments/stage/secrets?per_page=100"
echo '{"secrets":[{"name":"CLOUDFLARE_API_TOKEN"},{"name":"MAVEN_CENTRAL_PASSWORD"}]}' | answer "repos/$repo/actions/secrets?per_page=100"
check "a secret the repository has, for an environment" 0

world
candidate "toolchain-missing"
git commit -q -am "test: forget a sample"
check "a sample built to be refused that the candidate doesn't list" 1 \
  '^  - samples/toolchain-8 is new since 1\.0\.0, and TestsJdkTest expects it refused, but scripts/candidate-run\.sh doesn.t list it'
if grep -q 'samples/plain\|samples/pricing' "$tmp/out"; then fail "a sample that runs, or an old one, taken for refused"; fi
git reset -q --hard HEAD~1

world
printf 'rules:\n  - skip: com.acme.**\n    reason: generated\n' \
  > mutastic-cli/src/test/resources/released/1.0.0/configured/mutastic.yaml
git commit -q -am "test: lose a key"
check "the every-key file without a key the guide has" 1 \
  "^  - mutastic-cli/src/test/resources/released/1\.0\.0/every-key/mutastic\.yaml doesn't have timeout-ceiling, which the guide's every-key example has"
git reset -q --hard HEAD~1

cd "$here" || exit 2
if [ "$failures" -gt 0 ]; then
  echo "test-release-prepare: $failures failed" >&2
  exit 1
fi
echo "test-release-prepare: every case passed"
