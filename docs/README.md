# docs.mutastic.io

mutastic's documentation: [Astro Starlight](https://starlight.astro.build), deployed to
Cloudflare Pages. From the repository's root:

```sh
just setup       # once: the site's packages (npm ci), and the commit message hook
just docs-dev    # http://localhost:4321, reloading as you edit
just docs-build  # dist/, as deployed
```

## Where the content comes from

- **Guides and concepts** are Markdown in `src/content/docs/`.
- **The command reference** (`src/pages/reference/`) is written from `src/data/commands.json`,
  which the CLI's own declarations produce, the same ones `mutastic --help` prints. After changing
  an option or a command, regenerate it:

  ```sh
  just docs-output
  ```

  `just check` fails while the committed file and the code disagree.
- **The output the docs show** (`src/data/output/`) is mutastic's own, on the pricing sample:
  `DocsOutputTest` fails while it differs from what the CLI prints. After changing what a command
  prints, write it again, with the same `just docs-output`.

  A file named for a command (`explain.ansi`) appears on that command's reference page.
- **Every command the docs show is checked**: `DocsCommandsTest` parses each `mutastic …`,
  `mvn …mutastic:…` and `./gradlew …mutastic…` line in a code block, so a page can't show an option
  the CLI doesn't take.
- **The Rust, Swift and Blood pages** come from each edition's repository, at the release
  `rust-edition.json`, `swift-edition.json` and `blood-edition.json` pin. A nightly sweep (`scripts/docs-lag.mjs`, run by
  `.github/workflows/docs-lag.yml`) keeps one issue, labelled `docs-lag`, open while a pin is behind
  its edition's latest release or a published API reference doesn't serve for it, and closes it
  once nothing lags.
- **Coding agents** get `/llms.txt`, `/llms-full.txt` and `/llms-small.txt`.

Code is set in JetBrains Mono with its ligatures off: these pages are about telling `>=` from `>`.

The site counts its page views with Umami, cookie-free, only on docs.mutastic.io itself and never
from a browser that sends Do Not Track (`astro.config.mjs`). The Privacy page
(`src/content/docs/privacy.md`, linked under every page's footer) tells readers what that records,
so a change to what's recorded changes it too.

## Versions

Every recent release's docs stay published, each built from its own tag:
`docs.mutastic.io/` is the latest release, `docs.mutastic.io/v0.3/` the newest 0.3 release, kept for
the last five release lines. `docs.mutastic.io/v1/` redirects to the newest 1.x line's, and so on
for each major version, written into `_redirects` with the rest so it moves at each release. `scripts/build-versions.mjs` builds them all at each release; older
releases show a banner pointing at the latest, a version switcher sits beside the title, and only
the latest at the root is indexed. A release's `mutastic --help` links to its own line's docs.

The build is told which release it is through `DOCS_BASE`, `DOCS_VERSION`, `DOCS_LATEST` and
`DOCS_VERSIONS` (see `astro.config.mjs`). Keep those four as they are: each release's docs are
rebuilt from its tag with them for as long as it's published.

## Deploying

`.github/workflows/docs.yml` builds the site on every change. docs.mutastic.io describes the latest
release, so the release workflow (`release.yml`) builds it from the release's tag before the
release is approved, and deploys it to the Pages project's production branch, `release`, once the
release is out; `gh workflow run docs.yml --ref main -f release=true` deploys it again. main and
each pull request deploy to preview addresses of their own (`main.mutastic-docs.pages.dev`), since
main documents what isn't released yet.

It deploys once these exist; the vault's *Mutastic hosting and DNS setup* has the whole checklist:

1. **A Cloudflare Pages project** named `mutastic-docs`, whose production branch is `release`:
   ```sh
   npx wrangler pages project create mutastic-docs --production-branch=release
   ```
2. **Two repository secrets**: `CLOUDFLARE_ACCOUNT_ID` (on the account's overview page), and
   `CLOUDFLARE_API_TOKEN`, a token with the *Cloudflare Pages: Edit* permission.
   ```sh
   gh secret set CLOUDFLARE_ACCOUNT_ID --repo mutastic/mutastic
   gh secret set CLOUDFLARE_API_TOKEN --repo mutastic/mutastic
   ```
3. **The domain**: add `docs.mutastic.io` under the project's *Custom domains* first, then its
   DNS record. In that order: a record pointing at a project that doesn't know the domain yet gives
   a 522 error.
