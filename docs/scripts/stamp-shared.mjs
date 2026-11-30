// Records again the fingerprints of an edition's pages a shared concept was written from (its
// `sources` manifest in EDITIONS, for the Rust edition src/shared-sources.json), once the shared
// page says what they say: see scripts/shared-sources.mjs.
//
//   npm run stamp-shared                                   every shared page, the Rust edition's
//   npm run stamp-shared -- concepts/results               only that one
//   npm run stamp-shared -- --edition=swift [pages…]       another edition's
//
// It reads the edition's docs a local build reads (for Rust MUTASTIC_RS_DOCS, else
// ~/Code/mutastic-rs/docs), and records that checkout's commit with each page it stamps, for the
// next `git diff`. To add or drop a source, edit its page's "sources" in the manifest, then stamp it.
import { execFileSync } from 'node:child_process';
import { writeFileSync } from 'node:fs';
import { fingerprint, manifestPath, readManifest } from './shared-sources.mjs';
import { source } from './edition-source.mjs';
import { editionById, sharedPaths } from '../src/edition-table.mjs';

const chosen = process.argv.slice(2).find((arg) => arg.startsWith('--edition='))?.slice('--edition='.length) ?? 'rust';
const edition = editionById(chosen);
if (edition?.docs?.sources === undefined) {
  console.error(`[stamp-shared] the edition '${chosen}' has no sources manifest in EDITIONS (src/edition-pages.mjs)`);
  process.exit(1);
}
const manifestFile = manifestPath(edition.docs.sources);
const dir = source(chosen);
if (dir === undefined) {
  console.error(`[stamp-shared] no ${edition.docs.checkout} docs to read: set ${edition.docs.env} to its docs/ folder`);
  process.exit(1);
}
const git = (...args) => execFileSync('git', ['-C', dir, ...args], { encoding: 'utf8' }).trim();
let commit;
try {
  commit = git('rev-parse', 'HEAD');
} catch {
  console.warn(`[stamp-shared] ${dir} isn't in a git checkout: no commit recorded`);
}

const manifest = readManifest(edition.docs.sources);
const shared = new Set(sharedPaths());
const only = process.argv.slice(2).filter((arg) => !arg.startsWith('--edition='));
for (const page of only) {
  if (!manifest[page]) {
    console.error(`[stamp-shared] '${page}' isn't in ${edition.docs.sources}`);
    process.exit(1);
  }
}
let failed = false;
for (const [page, entry] of Object.entries(manifest)) {
  if (!shared.has(page)) {
    console.error(`[stamp-shared] '${page}' isn't a shared page (a shared row in src/edition-pages.mjs)`);
    failed = true;
    continue;
  }
  if (only.length > 0 && !only.includes(page)) continue;
  const files = [];
  for (const src of Object.keys(entry.sources)) {
    const now = fingerprint(dir, src);
    if (now === undefined) {
      console.error(`[stamp-shared] ${page}: '${src}' isn't in ${dir}`);
      failed = true;
      continue;
    }
    if (now !== entry.sources[src]) console.log(`[stamp-shared] ${page}: ${src} ${entry.sources[src] || '(new)'} → ${now}`);
    entry.sources[src] = now;
    files.push(src.split('#')[0]);
  }
  if (commit) {
    // A source changed and not committed isn't in the commit recorded: the next diff misses it.
    const dirty = git('status', '--porcelain', '--', ...new Set(files));
    if (dirty) console.warn(`[stamp-shared] ${page}: uncommitted in ${edition.docs.checkout}, so not in ${commit.slice(0, 7)}:\n${dirty}`);
  }
  entry.commit = commit ?? null;
}
if (failed) process.exit(1);
writeFileSync(manifestFile, `${JSON.stringify(manifest, null, 2)}\n`);
console.log(`[stamp-shared] stamped from ${dir}${commit ? ` at ${commit.slice(0, 7)}` : ''}`);
