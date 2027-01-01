# Working on mutastic

mutastic is a mutation-testing tool for Java. Read the [README](README.md) for what it does and
[ARCHITECTURE.md](ARCHITECTURE.md) for how it's built. This file is the conventions the code is held to, and why. Most are enforced by
the build; the rest are judgement, written down so they're designed around rather than met as a
build failure.

Use `just <verb>`: `just --list` shows them. Run `just check` before a pull request; `just ci` is
what CI runs, each job a recipe in the `ci` group. Call `./gradlew` directly only when no recipe
exists. The words are the same in mutastic-rs, so a command learned here works there.

Releases go through the `release` recipes, in [RELEASING.md](RELEASING.md)'s order. An agent may
run `release-prepare`, `release-check`, `release-verify`, `release-hold` and `candidate`;
`release`, `release-portal` and `docs-redeploy` publish, and are Brian's alone.

## Build

```sh
just setup        # once per clone: the commit message hook, and the docs site's packages
just check        # compile, Error Prone and NullAway, format, Checkstyle, a doc comment on every
                  # public declaration, tests, ArchUnit, and the branch-coverage floor (65%,
                  # target 85%)
just fmt          # format the code
just test -p mutastic-cli --tests '*CommandTest'  # one module's unit tests, or one class's
just integration  # the integration tests: workers, builds, the samples end to end
just coverage     # build/reports/jacoco/coverageReport/html, over every module's tests
just lock         # after changing a version: rewrites gradle.lockfile
just docs-output  # after changing an option, a command or what one prints: the docs'
                  # reference and the output they show
just cards        # after changing a card's words: every card on the samples; read the diff
just ids          # after a new operator: the kept ids; read the diff
just run          # builds the mutastic command, then runs it on samples/pricing; a
                  # command and arguments go after it: just run explain m855c8e3c
just bench        # how long mutastic takes, scenario by scenario; --slow for a larger project
```

The engine runs on JDK 25 (the ClassFile API); the worker is built for 17, the oldest JDK a
project under test can use. Gradle downloads both.

### Test tiers

A test that starts a process or waits on the clock costs the same on every run, and a mutation
run pays it again for each mutant the test reaches. So the tests are in two tiers, by what they
do, not by what they're for.

A **unit** test, in a module's `src/test/java`:

- starts no child process: no test worker, Gradle or Maven build, `java` or `git`;
- opens no network connection;
- never sleeps or waits on the wall clock: no `Thread.sleep`, timed park or timed `wait`, and no
  fixture run through a launcher that does;
- reads checked-in test resources and fixtures, and writes only under a temporary folder or the
  build directory, caches included. So the engine's fixture tests are unit tests.

Every other test is an **integration** test, in the module's `src/integrationTest/java`: the
CLI's end-to-end tests on the samples, most of all. What a test calls counts as its own: one that
calls a helper that starts a process is an integration test. `UnitTierTest` (`config/tiers`), in
every module's unit suite, holds each to that. It follows the calls each unit test class can make,
through mutastic's own code, and fails naming the test and the path to the first process,
connection or wait it reaches. A class whose tests are mostly unit can be split in two, the tests
unchanged. `just test` runs the unit tier, `just integration` the integration tier, and `just
check` and CI run both; coverage counts both. The api's nightly mutation run takes both tiers
(`--suite=allTests`), as it took all its tests before the split.

## Code conventions

Formatting follows the [Google Java Style Guide](https://google.github.io/styleguide/javaguide.html),
applied by google-java-format through Spotless: that is the spec, not taste.

1. Every warning fails the build. A warning nobody acts on hides the next one.
2. One formatter, pinned to an exact version. Layout is not a conversation.
3. A snippet must stand alone. Code is read without its imports or its file — in a review, a
   chat, an article. Prefer the form that survives being torn out.
4. Limits are set where the code already is, then held. A limit above the code is one you have
   already failed.
5. When something exceeds a limit, split it and name the pieces. Do not raise the bar, and
   never lower a floor (coverage, score) to make a build pass: fix what moved it.
6. A check earns its place by finding something worth fixing. Turn it on, run it over
   everything, delete it if it found nothing.
7. When you reject a rule, write the reason beside the rule — not in a suppressions file.
8. Name and structure carefully; let the formatter handle whitespace. Identifiers and shape
   change what a reader and a model understand. Indentation changes neither.
9. Boundaries are asserted in tests, not described in comments.
10. A test that skips when its inputs are missing has checked nothing. Let the everyday task
    skip; make CI run one that fails.
11. A line should read as a sentence. Name locals for what they hold. Use `var` when the
    right-hand side names the type, and keep the type when the declaration is the only place
    it's said.
12. Name what you'd otherwise repeat or imply. A call made three times becomes a local. A stream
    of three or more stages inside a bigger method becomes a private method named for what it
    returns.
13. Say what the collection is. `contains` followed by `add` means a `Set`: use `LinkedHashSet`
    for order, and declare `SequencedSet` when callers only iterate.
14. Name every regex group, including the ones nothing reads back. Never read a group by number.
15. One concern per type. Caching, prefixing or retrying wraps the thing it adds to (`X` and
    `CachingX`) instead of being folded into it.
16. Commits follow Conventional Commits and 42/72: `type(scope): subject` in at most 42
    characters, imperative and lower case; a blank line; then a body wrapped at 72 that says why.
    The diff already says what.

    The types are `feat`, `fix`, `docs`, `test`, `refactor`, `perf`, `build`, `ci`, `chore` and
    `revert`, with `!` or a `BREAKING CHANGE:` footer for a breaking change. The scope, optional, is
    the module or area: `engine`, `worker`, `cli`, `report`, `api`, `plugins`, `gradle`, `maven`,
    `samples`, `docs`, `ci` or `release`. [Commit messages](CONTRIBUTING.md#commit-messages) has
    examples from this log. `.githooks/commit-msg` checks each message (`just setup` turns it
    on), and CI checks every new commit. Commits before 9 Nov 2026 use the older style and are
    never reworded.

    A pull request's title becomes its squash merge's subject with " (#<number>)" added, so keep
    it to 44 characters (43 from #100); CI checks it. Merge with `just merge <number>
    [body-file]` (`.githooks/merge-pr`), never `gh pr merge` by hand: it checks the whole
    message, body wrapped at 72, and once CI is green adds the pull request to the merge queue,
    which lands it only if it still passes merged with the latest main. It returns once queued; `--wait` waits for it to
    land (run it in the background, as the queue can take an hour), and prints the commit. The
    queue takes the body from the pull request's description, which merge-pr sets: don't edit
    it after. See [Commit messages](CONTRIBUTING.md#commit-messages).

## mutastic's own rules

- **Output never names other mutation tools.** Cards, `explain`, help text and rule files
  describe operators in mutastic's own terms. Comparisons belong in code comments and notes. The
  one exception is data a format's consumers key on, such as the mutator names in
  `mutations.xml`, with a comment saying why.
- **A command the output offers exists.** Per-mutant commands come from `MutantCommand`, and
  `MutantCommandTest` checks each one parses; add a command to both sides or neither.
- **Ids never change.** A mutant's fingerprint is its class, method, site and replacement. A new
  operator, filter or output must not move an existing id. An arid rule's id (`mutastic:waits`,
  in `io.mutastic.api.AridRule` and the contract's `arid`) is named in users' `mutastic.yaml` and
  in the docs' anchors, so it never changes either.
- **A false catch is worse than a miss.** Anything that can make a mutant look caught when the
  tests didn't catch it (a flaky test, a port clash, a mutant that doesn't load) is treated as
  not caught, and said so.
- **A card says what its mutant does.** People and agents both act on a card's words, so a wrong
  one costs an agent's tokens, or a wrong ignore, as well as trust. `CardTruthTest` writes each
  condition card's claim into the source and checks the mutant behaves as that source does, for
  every shape javac compiles a condition to: a new way of saying a condition, or a new shape the
  engine reads, goes in its fixture. `CardsTest` keeps every card on the samples, so a change to
  their words is a reviewed diff.
- **A truth test runs once for every mutant it reaches.** The Nightly reruns it for most of the
  engine's scanning code, so what it costs is multiplied by a thousand, and every class it loads
  makes each later class swap dearer. Compile with `Javac`, in one call with every variant, never
  per variant or through a `@TempDir`; give each variant a name from `Javac.nameFor`, so one that
  hasn't changed isn't compiled again; run a class through `Kept`, so one whose bytes or text
  have been seen isn't loaded or run again; keep only what depends on nothing but that text or
  those bytes, never the cards or a mutant's bytes themselves, which must come from the code under
  test; a claim about one method needs only that method in its variant; run each mutant's class
  once, however many claims are made about it; and find a fixture's mutants once in a test.
- **Check claims against real projects,** not only the samples: the bugs that mattered were found
  there.
- **The changelog is files until a release.** An entry is `changes/<section>/<slug>.md`, the
  entry exactly as `CHANGELOG.md` will show it ([changes/README.md](changes/README.md)); never edit
  `CHANGELOG.md` outside a `chore(release)` commit. A change that adds mutants to the default set
  moves scores, so it needs a `changes/scoring-changes/` entry, and waits for a minor release. One
  that only drops mutants that could never run or that no test reached, so a score can only
  rise, is a `changes/score-corrections/` entry, and a patch may have it.
