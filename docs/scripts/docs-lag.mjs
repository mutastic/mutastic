// Whether docs.mutastic.io lags behind an edition's release. Nothing else notices when the Rust or
// Swift edition releases and the site still shows the release before, as both did for a week in
// December 2026. So this runs every night (.github/workflows/docs-lag.yml, through
// scripts/docs-lag.sh), which opens one issue while anything lags, keeps it up to date, and closes
// it once nothing does. Two things are checked:
//
// - each edition's pin of its docs (docs/rust-edition.json, docs/swift-edition.json) names its
//   repository's latest release, so the site shows what that release brought;
// - each edition's API reference serves for its latest release, at its `docs.reference` in the
//   contract (decision 84), unless the edition keeps a deviation for it there: one pending is
//   listed with its issue, not counted, as the contract already says when it comes.
//
// It reads GitHub through `gh`, signed in (GH_TOKEN in a workflow), and the references over HTTPS.
// It prints what it found, and with `--markdown FILE` writes it there for the issue. It exits 0
// when nothing lags, 1 when something does, and 2 when it couldn't tell.
//
//   node docs/scripts/docs-lag.mjs [--markdown FILE]
import { execFileSync } from 'node:child_process';
import { readFileSync, realpathSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { EDITIONS } from '../src/edition-pages.mjs';

const docs = join(dirname(fileURLToPath(import.meta.url)), '..');

/** `1.5.4` from a tag `v1.5.4`. */
export const version = (tag) => tag.replace(/^v/, '');

/** `mutastic/mutastic-rs` from `https://github.com/mutastic/mutastic-rs.git`. */
export const slug = (repository) => repository.replace(/^https:\/\/github\.com\//, '').replace(/\.git$/, '');

/**
 * What lags, from what was read: `pins` (each pinned edition's pin file and the version it names),
 * `latest` (each edition's latest release tag), the contract's `editions`, and `serves`, whether
 * each reference URL answered 200. Each finding is a line for the issue; `pending` lists the
 * references the contract has yet to publish.
 */
export function lag({ pins, latest, editions, serves }) {
  const findings = [];
  const pending = [];
  for (const [edition, { file, pinned }] of Object.entries(pins)) {
    const tag = latest[edition];
    if (pinned !== version(tag)) {
      findings.push(`docs/${file} pins ${edition}'s ${pinned}, but its latest release is ${tag}: pin that release's commit, and stamp the shared pages whose sources changed.`);
    }
  }
  for (const [edition, tag] of Object.entries(latest)) {
    const { reference, deviations = {} } = editions[edition]?.docs ?? {};
    const deviation = deviations.D7;
    if (deviation?.kind === 'pending') {
      pending.push(`${edition}'s API reference is pending in the contract for ${deviation.target} (${deviation.issue}), so it isn't checked.`);
    } else if (reference && !deviation) {
      const url = reference.replace('{version}', version(tag));
      if (!serves[url]) findings.push(`${edition}'s API reference for ${tag} doesn't serve: ${url}`);
    }
  }
  return { findings, pending };
}

/** The report, in Markdown, for the issue and the log. */
export function report({ findings, pending }) {
  const lines = findings.length > 0 ? ['The docs lag behind a release:', '', ...findings.map((line) => `- ${line}`)] : ['Nothing lags.'];
  if (pending.length > 0) lines.push('', 'Not checked:', '', ...pending.map((line) => `- ${line}`));
  return `${lines.join('\n')}\n`;
}

const gh = (path, query) => execFileSync('gh', ['api', path, '-q', query], { encoding: 'utf8' }).trim();

/** Whether `url` answers 200, following redirects, asked twice before it's taken as not. */
async function answers(url) {
  for (let attempt = 0; attempt < 2; attempt++) {
    try {
      const response = await fetch(url, { redirect: 'follow', signal: AbortSignal.timeout(30_000) });
      if (response.status === 200) return true;
    } catch {
      // Asked again below, then taken as not serving.
    }
  }
  return false;
}

async function main(args) {
  const markdown = args.includes('--markdown') ? args[args.indexOf('--markdown') + 1] : undefined;
  const read = (path) => JSON.parse(readFileSync(join(docs, path), 'utf8'));
  const { editions } = read('public/contract/v1.json');
  const latest = {};
  for (const [edition, { repository }] of Object.entries(editions)) {
    latest[edition] = gh(`repos/${slug(repository)}/releases/latest`, '.tag_name');
  }
  const pins = {};
  for (const { id, docs: from } of EDITIONS) {
    if (from?.pin) pins[id] = { file: from.pin, pinned: read(from.pin).version };
  }
  const serves = {};
  for (const [edition, tag] of Object.entries(latest)) {
    const reference = editions[edition].docs?.reference;
    if (reference && !editions[edition].docs.deviations?.D7) {
      const url = reference.replace('{version}', version(tag));
      serves[url] = await answers(url);
    }
  }
  const found = lag({ pins, latest, editions, serves });
  const text = report(found);
  process.stdout.write(text);
  if (markdown) writeFileSync(markdown, text);
  return found.findings.length > 0 ? 1 : 0;
}

// Compared as real paths: run from a temporary folder on macOS, /var is /private/var.
if (process.argv[1] && realpathSync(process.argv[1]) === realpathSync(fileURLToPath(import.meta.url))) {
  main(process.argv.slice(2)).then(
    (code) => process.exit(code),
    (error) => {
      console.error(`docs-lag: couldn't tell: ${error.message}`);
      process.exit(2);
    },
  );
}
