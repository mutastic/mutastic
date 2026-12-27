# Releasing mutastic

A release reaches four places, and once it's out on Central it can never be changed or removed:
every library module on Maven Central as `io.mutastic:<module>`, signed; the Gradle plugin on the
Gradle Plugin Portal; the CLI's distribution and a CycloneDX SBOM on the GitHub release, each
attested ([Checking a download](#checking-a-download)), beside notes written for it
([Release notes](#release-notes)); and its docs on [docs.mutastic.io](https://docs.mutastic.io).
So it's built and staged first, where it can still
be thrown away, and published with one approval, in that order.

Pushing the tag `vX.Y.Z` starts `.github/workflows/release.yml`. It checks CI passed on the tag's
commit, builds what ships once, uploads it to Central as a deployment that isn't published, waits
for Central to validate it, builds the docs, and makes a draft GitHub release with the assets and
their attestations. Its run's summary, made by `.github/release-summary.sh`, says what the
approval will publish. Approving the `release` environment then publishes Central's deployment,
waits for repo1 to serve it, publishes the Gradle plugin, publishes the GitHub release, deploys
the docs and opens the pull request that holds the next release to this one. Rejecting it drops
the deployment. The calls to Central are `scripts/central.sh`, curl over the Central Portal's
[Publisher API](https://central.sonatype.org/publish/publish-portal-api/), so they don't depend on
Gradle. A tag with anything after `X.Y.Z`, such as a release candidate's `vX.Y.0-rc1`, starts
neither the release nor a deploy of the docs.

## The release train

From 1.4.0, a minor release leaves every second Tuesday, every edition together for `X.Y.0`: this
one first, then the Rust edition's, whose
[RELEASING.md](https://github.com/mutastic/mutastic-rs/blob/main/RELEASING.md#the-release-train) has
this same section, then the Swift edition's, whose
[RELEASING.md](https://github.com/mutastic/mutastic-swift/blob/main/RELEASING.md) has its own steps
and gates. The gates below are the Java and Rust editions'. Tuesday is a proposal: the day is
Brian's to change. A change that misses a train waits for the next one.

- **The cut-off.** A train takes the `changes/` entries merged by the day before it.
- **The gates.** It leaves only when both editions' nightly corpus (`corpus.yml`) is green, and
  this one's run on the candidate too (`gh workflow run corpus.yml -f version=vX.Y.0-rc1`);
  `scripts/release-check.sh X.Y.0` passes in both editions
  ([Before the release commit](#before-the-release-commit)); and the candidate run passes
  (`candidate-run.yml`, [Before tagging](#before-tagging)).
- **A release candidate,** `vX.Y.0-rc1`, is a GitHub pre-release only, never a Central release:
  each one costs about 244 files of Central's monthly budget. The native `mutastic` already skips
  `-rc` tags, as they aren't plain versions (mutastic-rs's RELEASING.md,
  [A bad Java patch](https://github.com/mutastic/mutastic-rs/blob/main/RELEASING.md#a-bad-java-patch)),
  so nobody is moved onto one. Its tag starts neither `release.yml` nor docs.mutastic.io's
  deploy: both take only a `vX.Y.Z` tag (1.4.0's `-rc1` matched the `v*` they once took).
- **Patches,** between trains, only for a regression or a security fix, never a feature.
- **Central's budget.** Before a second release in a month, check the
  [Usage Center](https://central.sonatype.com/publishing/usage). Before an urgent release that
  would go over a limit, write to central-support first.
- **Who decides.** Brian decides a patch. Agents never cut a release on their own: when asked,
  they prepare the release commit.

## The release, in order

Each step is a recipe in `just --list`'s `release` group. **Brian's** publish, so only Brian runs
them; an agent may run the rest. The sections below say what each does.

`just release-status X.Y.Z`, at any step, says which gates are ready in the Java and Rust editions,
as GitHub has them: the Nightly, both corpora and this one's on the candidate, both candidates, each
release pull request's checks, the environments and tag rulesets, Central's month and the contract's
pending entries. One line a gate, ready, waiting or failing, with its run or link; it exits non-zero
while one isn't ready. It only reads, through `gh`, so run it as often as you like.

1. `just release-prepare X.Y.Z`, from `main`: the release commit on `release-X.Y.Z` and its pull
   request, `chore(release): version X.Y.Z`. For `X.Y.0`, `just release-prepare X.Y.0 <commit>`
   names the Rust edition's release commit on its `main`, and moves the docs' Rust pin to it.
   It first refuses on what would stop the release at its end ([The preflight](#the-preflight)).
   Read the section, and bring up to date any shared page it says it stamped. Should `main` move
   before it merges, `just release-prepare --refresh X.Y.Z [<commit>]`, on the branch, merges
   `main` in, keeping what was edited by hand, gathers the section again with `main`'s new
   entries, moves the pin when a commit is named, and pushes: the pull request stays open, and
   nothing is force-pushed. A section edited by hand, or a conflict, stops it, saying so.
2. `just release-check X.Y.Z` on that branch: ready, or a list of what isn't.
3. `just candidate`: the CLI from the release commit over every sample. Then merge the pull
   request (`just merge`).
4. **Brian's:** `just release X.Y.Z`, the tag `vX.Y.Z` at `main`'s head, pushed. The release
   workflow builds, uploads and validates it, and makes the draft release, publishing nothing.
5. **Brian's:** read the run's summary, then approve the `release` job once. It publishes
   everything, in order, and opens the hold's pull request.

`release-verify.yml` then checks the release by itself, started by the release workflow (`just
release-verify X.Y.Z` runs it again). From 1.0.0 the hold's pull request, `build: hold the next
release to X.Y.Z`, holds the next release to this one: read it and merge it
([Holding the next release](#holding-the-next-release)). For `X.Y.0`, the Rust edition's `vX.Y.0`
is tagged once the GitHub release is published. Should a step after Central's fail, `just
release-portal X.Y.Z` and `just docs-redeploy` (both **Brian's**) and `just release-hold X.Y.Z` do
the Plugin Portal, docs.mutastic.io and the hold by hand ([When a step fails](#when-a-step-fails)).

Brian's recipes ask before they run (`[confirm]`), but that isn't a safety boundary: `just --yes`
or `JUST_YES` skips the question, and an agent's permission rules match only a command's text.
What stands between a recipe and a published release is the `release` environment's required
reviewer: its jobs hold the publishing secrets, and run only once approved. A tag reaches Central
before that, unpublished, so the tag ruleset ([Once](#once), step 8) keeps others from pushing one.

## Once

1. **The namespace.** On [central.sonatype.com](https://central.sonatype.com), go to *Namespaces*,
   then *Add Namespace*, and enter `io.mutastic`. Add the verification key it shows as a DNS TXT
   record on `mutastic.io` (its DNS is at Cloudflare), then press *Verify*.
2. **Bitwarden and the Central token.** Bitwarden is the only place a secret is typed:
   `gh-secrets-bw` (from Brian's dotfiles-nix, with `bw`, `gh` and `gpg` beside it) sets GitHub
   from it, and only once every value checks out. [.github/secrets.yml](.github/secrets.yml)
   lists each environment's secrets and the Bitwarden item each comes from, never a value. `bw
   login` once; then, in the shell the next steps run in, `export BW_SESSION="$(bw unlock
   --raw)"`. The items go in the folder *tastic.releases*. In the Central Portal, open *View
   Account*, then *Generate User Token*, and copy the username and password it shows into an
   item *maven.central.token*, as custom fields `username` and `password`. It's not your Central
   Portal login, and the portal shows it once. Tokens belong to the account, not the namespace,
   so proptastic's manifest names the same item, and generating a new one may retire the old.
3. **The signing key,** used only for mutastic's releases, and only by the `stage` environment,
   which signs before the approval ([Signing keys](#signing-keys) says which key signed which
   release). The stage key, from your own keyring into Bitwarden as *mutastic.signing.key*:
   ```sh
   gh-secrets-bw import-key mutastic EF1163F950BC135DB83265A7AB5A3DE40E561074 --repo mutastic/mutastic
   ```
   It asks for the key's passphrase once, hidden, exports only that key, proves the export signs
   with it in an empty folder of its own, then saves the key, passphrase, fingerprint, short id
   and revocation certificate, and reads them back. A new key, at a rotation, is
   `gh-secrets-bw keygen mutastic --repo mutastic/mutastic`: no prompts, and it sends the public key to both keyservers;
   follow the link keys.openpgp.org emails, and add the key to [Signing keys](#signing-keys).
4. **Two environments and their secrets.** `stage` builds, signs and uploads a release before
   the approval, so it has no reviewer; `release` publishes it, so it has you as its required
   reviewer, and no tag is published without you. Each lets only `v*` tags deploy to it:
   ```sh
   gh-secrets-bw envs --repo mutastic/mutastic   # the environments, tag rule and reviewer
   gh-secrets-bw sync --repo mutastic/mutastic   # check, set, then prove
   ```
   `sync` checks everything first and sets nothing while anything is wrong, each problem with
   its fix: Bitwarden unlocked, every item and field there and one line, the key readable, its
   short id its own and the passphrase unlocking it, the key on a keyserver, and the environments
   as above. Then it sets each secret from Bitwarden and runs
   [secrets-check.yml](.github/workflows/secrets-check.yml) on a tag of `main` it deletes after,
   which signs with the key as gpg and Gradle do, has Central take the token and the Plugin
   Portal the key. `gh-secrets-bw check --repo mutastic/mutastic` checks without setting. The
   signing key is needed only to upload, so only `stage` has it; both have the Central token,
   which uploads and validates in one and publishes in the other. `release` still has the
   `SIGNING_KEY` secrets of the key that signed up to 1.4.0, when it uploaded after the approval;
   no job reads them now, and `check` notes them. Central's tokens can't be limited to
   uploading, so `stage`'s could publish too: what keeps a tag from reaching it unreviewed is that
   only a commit `main` has and CI passed is staged, and the tag ruleset in step 8.
5. **The Gradle Plugin Portal.** Sign in at [plugins.gradle.org](https://plugins.gradle.org), and
   on your profile's *API Keys* tab generate a key and secret, and copy them into an item
   *gradle.plugin.portal.key*, as custom fields `key` and `secret` (proptastic's too, being your
   account's); step 4 sets them. Both environments have it: the portal checks a plugin
   (`publishPlugins --validate-only`) with the same key it publishes with. The portal reviews a
   plugin's first version by hand, usually in a few days, and asks for proof of `mutastic.io`
   with a DNS TXT record. Its DNS is at Cloudflare: *mutastic.io → DNS → Records*, a TXT record
   on `@`, beside the Central one. Keep both.
6. **The docs site.** A Cloudflare Pages project and two repository secrets, so the release and
   docs workflows can deploy: [docs/README.md](docs/README.md) has the steps. They're the
   repository's, not an environment's, as docs.yml's previews use them too, and the release
   workflow deploys the docs after its one approval.
7. **A signed dry run,** to check the key works before a real release: step 4's `sync` runs
   [secrets-check.yml](.github/workflows/secrets-check.yml), which signs a module with Gradle as
   a release does and checks each signature. `gh workflow run` it on a `v*` tag to run it again
   (its header says how).
8. **Tags.** A `v*` tag starts a release, so only you should be able to push one: a ruleset on
   tags `v*` that restricts creating, updating and deleting them, with you able to bypass it
   (*Settings → Rules → Rulesets → New tag ruleset*), named `release tags`, and its enforcement
   *Active*. `release-prepare` refuses while there's none, and `release-status` waits while it isn't
   active.
9. **Releases that can't change.** *Settings → General → Releases → Enable release immutability*:
   once a release is published, its assets and tag are locked, and GitHub attests them. The
   workflow attaches every asset to the draft, before it's published, as that requires.
10. **The hold pull request.** *Settings → Actions → General → Allow GitHub Actions to create and
    approve pull requests*, so the release workflow can open it.

## Each release

1. **The release commit.** With `main` green, write the release notes, `release-notes/X.Y.Z.md`,
   from `scripts/changelog.sh preview X.Y.Z` ([Release notes](#release-notes)). Then
   `just release-prepare X.Y.Z` (`scripts/release-prepare.sh`), which refuses without them,
   gathers the entries into `CHANGELOG.md`, commits it and the notes as
   `chore(release): version X.Y.Z` on a branch, checks it with `release-check --no-build` and
   opens the pull request; `--dry-run` does it all here and stops before the push. By hand, that's:
   ```sh
   scripts/changelog.sh preview X.Y.Z   # the section, as it will read: read it
   $EDITOR release-notes/X.Y.Z.md       # the notes, from it
   scripts/changelog.sh release X.Y.Z   # writes it into CHANGELOG.md, deletes the entries
   scripts/release-check.sh X.Y.Z       # says it's ready, or lists what isn't
   ```
   [Before the release commit](#before-the-release-commit) says what's checked. Run the
   [candidate](#before-tagging) on it, then merge it with `just merge`.
2. **The tag,** on that commit once it's on `main` and CI passed on it. `just release X.Y.Z`,
   Brian's, tags `main`'s head and pushes it:
   ```sh
   git fetch origin && git tag vX.Y.Z <the release commit> && git push origin vX.Y.Z
   ```
   The release workflow starts. In a few minutes it has uploaded the release to Central, had it
   validated, and made a draft release with its assets; it stops before publishing anything if CI
   didn't pass on the commit, the changelog has no `X.Y.Z` section, `release-notes/X.Y.Z.md` is
   missing or breaks its rules, or a check fails. The tests
   aren't run again, as the merge queue ran them on that very tree: the workflow builds what
   ships and checks what only a release can (the plugin API, the ids, the files on Central and the
   plugin for the portal).
3. **Read the summary** at the top of the run (`gh run watch`, or *Actions → Release*): the
   version and commit, the Central deployment, its components and files against Central's monthly
   limits, the notes, and links to the draft release and the Central Portal. Look at the draft's
   assets if you like: nobody else can see it yet.
4. **Approve once,** *Review deployments → release → Approve*, or reject to drop the deployment.
   From the approval it publishes, in order: Central (up to about half an hour), the Gradle
   plugin, the GitHub release, then the docs; then it opens `build: hold the next release to
   X.Y.Z`. That pull request starts no checks of its own, as the workflow's token opened it: read
   it as [Holding the next release](#holding-the-next-release) says, close and reopen it so CI
   runs, and merge it with `just merge`.
5. **Check release-verify.** Publishing the GitHub release starts `release-verify.yml`, which
   checks the release as a person gets it ([After a release](#after-a-release)). For `X.Y.0`, tag
   the Rust edition's `vX.Y.0` once the GitHub release is published, not before: its release
   workflow builds nothing until this release has its CLI.
6. **Check [docs.mutastic.io](https://docs.mutastic.io).** The root and `/vX.Y/` should both be
   the new release, with no banner saying the docs describe `main`. `mutastic --help` links to
   `/vX.Y/`, so it has to exist. Check the schemas are served at their `$id`s too:
   [/schemas/events/v1.json](https://docs.mutastic.io/schemas/events/v1.json).

## When a step fails

Each job says what failed in its log. Whether to fix forward depends on whether Central has
published the release:

- **Before the approval** (`tested`, `stage`, `docs`, `draft`), **or rejected:** nothing was
  published. The deployment is dropped (`stage` drops its own; `drop` the rest), and the draft and
  the tag were seen by no one. Fix the cause, delete them, and tag the fixed commit again, the same
  version:
  ```sh
  gh release delete vX.Y.Z --cleanup-tag --yes   # the draft, if there is one, and the tag
  git push origin :refs/tags/vX.Y.Z              # the tag, when there's no draft
  ```
  A failed `tested` needs no fix but a CI run that passes: run it again once one has.
- **Central publishing, or repo1 not serving it yet:** `scripts/central.sh` says which. Run the
  `publish` job again: a deployment already published isn't published twice, and it waits for
  repo1 again, for the components in `stage`'s `central.json` (Central lists them only while the
  deployment is VALIDATED). Once Central has published it, `drop` is skipped.
- **After Central published it** (the Plugin Portal, the GitHub release, the docs or the hold):
  the version is out and can't be changed, so don't delete anything. Run the failed job again
  (*Re-run failed jobs*), or do its part by hand, as 1.4.1 was finished:
  ```sh
  gh workflow run portal.yml --ref vX.Y.Z                # just release-portal X.Y.Z; approve it
  gh release edit vX.Y.Z --draft=false --latest          # the GitHub release; --latest=false for an older line
  gh workflow run release-verify.yml --ref main -f version=X.Y.Z   # just release-verify X.Y.Z
  gh workflow run docs.yml --ref main -f release=true    # just docs-redeploy: every release line
  scripts/hold-release.sh X.Y.Z                          # just release-hold X.Y.Z, from main
  ```
  If what was published is wrong, card it, fix the cause and release `X.Y.Z+1`. Should `drop` run
  here, it fails, saying the deployment is already published: that's expected.

A deployment left behind (a run cancelled before `drop`, or one the upload named no id for) is
dropped with `scripts/central.sh drop <id>`, with `MAVEN_CENTRAL_USERNAME` and
`MAVEN_CENTRAL_PASSWORD` set, or with *Drop* under *Deployments* in the Central Portal.

## The preflight

`scripts/release-preflight.sh X.Y.Z`, which `release-prepare` runs before anything else, refuses
on what would otherwise stop the release at its end, after the builds, and names the fix:

- **The environments.** `release` with no required reviewer (the Rust edition's 1.4.0 publish
  was refused so, after a 40-minute build), or `stage` or `release` deploying from anything but
  `v*` tags ([Once](#once), step 4).
- **The tag ruleset,** `release tags`, missing, or not covering `v*` or not restricting creating,
  moving and deleting a tag (step 8). While it isn't enforced it says so, and goes on.
- **The secrets,** by name: each one `release.yml` and `portal.yml` read, in the environment of
  the job that reads it, or the repository's. Their values are never read.
- **A sample built to be refused that the candidate doesn't list.** A sample new since the last
  release that a CLI test expects refused (the usage exit, or a `run-failed` event) and that
  `candidate-run.sh` doesn't name in `refused_as_built` or `fails_on_its_own`, as 1.4.0's seven
  were (#259). One refused only on the candidate's machine, as `gradle-no-launcher` is, no test
  shows.
- **The every-key `mutastic.yaml`** the last release kept lacking a key the Configuration
  guide's every-key example has ([Holding the next release](#holding-the-next-release)).

It reads GitHub through `gh` and this tree, and writes nothing: `sh scripts/release-preflight.sh
X.Y.Z` runs it alone. `scripts/test-release-prepare.sh` tests it against a stand-in for `gh`,
and runs the release commit's body through the commit-msg hook.

## Before the release commit

The build already fails on a moved mutant id, a break in the plugin API and a break in the events
format ([Compatibility](docs/src/content/docs/reference/compatibility.mdx)).
`scripts/release-check.sh X.Y.Z` (`just release-check X.Y.Z`) checks what a release needs beyond
that, all at once, and lists what's wrong: the changelog's rules, the ids, the Rust docs pin and
the shared pages' stamps, and the files on Central. It writes nothing tracked and publishes
nothing, so run it as often as you like; CI runs it on the release pull request too, the part
that needs no build in Commits and the ids and Central in CI's merge queue run, and the release
workflow runs the ids and Central again on the tag. What it can't judge is left to you:

- **Scores.** Read the *Scoring changes* and *Score corrections* that
  `scripts/changelog.sh preview` prints, the entries waiting in `changes/`. A patch release
  (`X.Y.Z+1`) may have score corrections, which only drop mutants that could never run, such as
  code the build never compiles counted by mistake, or that no test reached: read each, and
  hold the patch back if one could lower a score, add a mutant or fail a run that passed. It
  has no scoring changes: anything else that moves a score (an operator into or out of the
  default set, a filter that skips more or less, a change to timeouts, mutants newly found)
  waits for a minor release. A minor release's notes say which scores move, and how.
  `release-check` fails a patch with a scoring change, and a release with no entries at all.
- **Ids.** When `release-check` says `./gradlew :mutastic-cli:exportIds` changed
  `src/test/ids/ids.tsv`, it's an operator new since the last release: read the diff and commit
  it, so its ids are held from this release on.
- **The Rust edition.** From 1.0.0 the editions release each minor version together, Java
  published first, then Rust tagged: for `X.Y.0`, the Rust edition's release commit is on its
  `main` (`RELEASING.md` in `mutastic/mutastic-rs`), and its tag waits for this release, as the
  native `mutastic X.Y.z` runs the newest Java `X.Y.*`. A patch (`X.Y.Z+1`) may ship alone:
  everyone on the native `X.Y.*` gets it within a day, once its GitHub release is published.
  Until then, the native `mutastic` keeps running the patch it has.
- **The Rust docs pin.** The docs a release deploys show the Rust edition's pages from
  `docs/rust-edition.json` as it is at that tag, for as long as that release line is published,
  so move the pin before tagging, not after. For `X.Y.0`: once the Rust edition's release commit
  (`chore(release): version X.Y.0`) is on its `main`, move the pin to it:
  ```sh
  scripts/docs-pin-rust.sh <commit>   # the release commit's hash, or a mutastic-rs branch or tag
  ```
  `just release-prepare X.Y.0 <commit>` runs it in the release commit, and `just docs-pin-rust
  <commit>` on its own.
  It sets `commit` to that commit's full hash and `version` to what its `Cargo.toml` says (its
  tag comes after this release is published, so the pin names the commit, and the docs build
  checks the two agree). Then it stamps again each shared page whose mutastic-rs source changed
  since its stamp, the pages `scripts/check-editions.mjs` names, which would otherwise stop the
  release's docs build (`just docs-stamp <page>…` stamps one again by hand, and `just
  docs-compare` lists where the editions' captured output differs). A stamp says the page is up
  to date, so bring each page it lists up to date with the Rust edition, from the diff it prints,
  before you commit. Commit the pin, the stamps and the pages with `main` green; `release-check`
  fails while the pin isn't an `X.Y.*` or a stamp is stale. The Rust edition's `vX.Y.0` is tagged
  only once this release's GitHub release is published: its release workflow builds nothing until
  then, as the native `mutastic X.Y.0` would find nothing to run.
- **Files on Central.** Central counts every file against a monthly limit
  ([Usage](https://central.sonatype.com/publishing/usage)). `checkCentralFiles` keeps a release
  small enough for four a month, and `release-check` runs it. The summary you approve from says
  this release's files and how many releases this month already had; look at the usage before a
  second release in a month.

The changelog's section for the release is its full record. Each entry since the last release is a
file in `changes/` ([changes/README.md](changes/README.md)), so pull requests don't conflict over
`CHANGELOG.md`; `scripts/changelog.sh release X.Y.Z` gathers them as `## X.Y.Z (D Mon YYYY)`,
dated today, and deletes the files. Edit the section if it needs it, a paragraph above a section's
entries or one at the top: only a commit with the `release` scope may edit `CHANGELOG.md`. The
GitHub release's notes are `release-notes/X.Y.Z.md` instead, then a link to the section
([Release notes](#release-notes)), and a tag whose commit lacks either stops before anything is
uploaded.

## Release notes

The changelog is the complete record: every change, said plainly and exactly. The release notes are
what a developer reads on the release's page: the few changes they'll feel, said warmly. So they're
written for each release, as `release-notes/X.Y.Z.md` in the release commit, and the release
publishes that file, never the changelog's section. `scripts/changelog.sh notes X.Y.Z` prints them,
with a link to the changelog's section after, and fails when the file is missing, has no item, or
names a pull request, an issue or a decision by number; `scripts/changelog.sh check` holds every
file in `release-notes/` to the same.

Write them from the changelog's section (`scripts/changelog.sh preview X.Y.Z`), for someone who
uses mutastic and has never seen this repository:

- **Benefit first, for something new.** Say what the reader can now do, not how it works, and vary
  the voice: "Now you can …", "Meet …", "Your failing test now …".
- **Before and after, for a fix.** "Previously …; now …".
- **Only shipped bugs.** A fix is in the notes only if its bug was in a release someone could
  install. A bug made and fixed between two releases gets no line, so compare with the release
  before this one, not with `main` last week.
- **Curated, not complete.** The changes a reader will feel, the most felt first; the changelog has
  the rest. Leave out what only someone working on mutastic sees.
- **Plain words.** No file names, issue or pull request numbers, decision numbers, contract ids or
  card names. Name a type, setting or command where the reader needs it to use the change.
- **Warm and short.** Each item is a bold headline of a few words, then one or two sentences. An
  optional sentence above the items can say what the release is about.

The same change, in both registers:

Changelog, `changes/fixes/a-catch-is-described-by-one-failure.md`:

```markdown
- **A catch is described by one failure.** When several cases of a parameterized test failed, a
  `mutant-finished` event named the first failing case with `caughtCase` and `caughtInput`, but
  gave the last one's exception and origin as `caughtWith` and `failureOrigin`: an assertion's
  catch could read as an `ArithmeticException` in the test. Every field now comes from the first
  failure, the case it names.
```

Release notes, `release-notes/X.Y.Z.md`:

```markdown
- **One catch, one story.** Previously, when several cases of a parameterized test failed, a
  `mutant-finished` event could name one case but another's exception; now every field describes
  the first failure.
```

## Holding the next release

From 1.0.0 on, each release holds the next to it: its plugin API, events format, rules files,
`mutastic.yaml` and command line. Once Central has the release, the release workflow runs, on a
branch from `main`, `scripts/hold-release.sh X.Y.Z` (which refuses until X.Y.Z's mutastic-api jar
is on Central), and opens its pull request, `build: hold the next release to X.Y.Z`. To run it by
hand, on a branch from `main`:
```sh
scripts/hold-release.sh X.Y.Z   # just release-hold X.Y.Z
```
It sets `lastStableRelease` in `gradle.properties` to X.Y.Z, so `checkApiCompatibility`
compares the plugin API with its jar, and keeps its schemas, rules files, `mutastic.yaml` files
and `commands.json`, as the tag `vX.Y.Z` has them, in place of the last release's, so
`SchemaCompatibilityTest`, `RulesFileFormatTest`, `ConfigurationFormatTest` and
`CommandLineCompatibilityTest` compare with them
([Schemas and stability](docs/src/content/docs/reference/schemas.mdx) says what counts as
breaking). Then it runs `exportIds`, which writes each rules file's and `mutastic.yaml`'s
`.read` beside it. Running it again changes nothing.

The every-key `mutastic.yaml` is the last release's, with any key this one added: the script
copies the last release's and lists the schema's keys it doesn't use, marking those new since
the last release, and the pull request shows that list. A key this release added goes in before
its release commit, though: the preflight refuses while the kept files lack a key the
Configuration guide's every-key example has, so add it to the last release's file as the guide
has it, and run `just ids` for its `.read`. The hold then keeps it. Should one still be listed,
add it as #183 did for 1.3.0, and run the script again for its `.read`, on the pull request's
branch.
`scripts/test-hold-release.sh`, in CI's build job, checks the script still writes #183's tree.
Until a release does, a field added since the last one can still change or go.

## Before tagging

Run the candidate: the CLI built from the release commit, over a share of every sample's mutants
(`scripts/candidate-run.sh`, a few minutes). It fails when a run crashes (`internal`), can't run
(`run-failed`), or finds the tests fail without any mutant, outside the samples built to. Run it on
the release's branch, or locally:
```sh
gh workflow run candidate-run.yml --ref <branch>
scripts/candidate-run.sh             # --of=N for a smaller share, or name samples to run
```
`just candidate` runs the script here, with the same arguments: the machine that prepared the
release commit checks it, and `gh workflow run` covers a branch from anywhere.
Don't tag a candidate that fails: its run's summary and artifact say which sample, and how.

## After a release

`release-verify.yml` checks the release as a person gets it, on Linux, macOS and Windows, with
nothing cached: the CLI's zip against its SHA256SUMS, GitHub's record of each asset and the release
workflow's attestation of it, the Maven plugin from Central, and the Gradle plugin through the
Plugin Portal, each on `samples/pricing`, where it must print the score line `PricingSampleTest`
expects. The release workflow starts it once it has published the GitHub release, and it waits up
to an hour for Central's mirrors and the Plugin Portal; a release published by hand starts it too,
waiting up to four hours. Look at it in *Actions*; to check a release again, or once a wait ran
out:
```sh
gh workflow run release-verify.yml -f version=X.Y.Z   # just release-verify X.Y.Z
```
A failure's summary says what failed and where. Central can't change or remove a version, so fix
forward: card it, fix the cause, release `X.Y.Z+1`.

## Checking a download

`SHA256SUMS` is made beside the archives, so a file swapped along with it still matches. Each
asset of every release after 1.3.1 (the CLI's zip and tar, `SHA256SUMS` and the SBOM,
`mutastic-X.Y.Z.cdx.json`) is also attested: GitHub's signed record that the release workflow built
it, at the release's tag. Check one with the GitHub CLI:
```sh
gh attestation verify mutastic-X.Y.Z.zip --repo mutastic/mutastic
```
`--signer-workflow mutastic/mutastic/.github/workflows/release.yml --source-ref refs/tags/vX.Y.Z`
holds it to that workflow and tag, as `release-verify.yml` does, and `--predicate-type
https://cyclonedx.org/bom` checks the archive's SBOM attestation instead: the SBOM says what the
release is made of.

### Signing keys

Every file on Central has a signature beside it (`.asc`), made by one of two keys, both RSA 4096
and named *mutastic releases*:

| Releases | Key | Fingerprint |
| --- | --- | --- |
| Up to 1.4.0, signed in the `release` environment, after the approval | `6C90C775` | `82C8 2AD0 4E45 4401 57C9 A2D3 006D 7D63 6C90 C775` |
| From the release after 1.4.0, signed in the `stage` environment, before the approval | `0E561074` (*stage*) | `EF11 63F9 50BC 135D B832 65A7 AB5A 3DE4 0E56 1074` |

The stage key's public part is on [keyserver.ubuntu.com](https://keyserver.ubuntu.com) and
[keys.openpgp.org](https://keys.openpgp.org), where Central checks it. To check a file:
```sh
gpg --keyserver keyserver.ubuntu.com --recv-keys EF1163F950BC135DB83265A7AB5A3DE40E561074
gpg --verify mutastic-api-X.Y.Z.jar.asc mutastic-api-X.Y.Z.jar
```
