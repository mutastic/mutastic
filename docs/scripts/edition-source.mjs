// Where an edition's docs are read from when the site is built: its `docs` in EDITIONS
// (src/edition-pages.mjs). Each edition but the home one has a pin, a file in docs/ naming the
// release the published site shows, by its commit, and its version, which a file at that commit
// has to say, so a pin can't name a commit of another release.
//
// Which docs are read, with the Rust edition's names (MUTASTIC_RS_DOCS, rust-edition.json, mutastic-rs):
//   <env>=<dir>                that docs/ folder, e.g. a checkout being edited.
//   <env>=pinned               the release the pin names, fetched by its commit.
//   <env>=                     (empty) none: the section is off.
//   unset, a local build       ~/Code/<checkout>/docs when it's there, else the pinned release.
//   unset, a release or CI     the pinned release, only once the pin says "publish": true. Until
//   build (DOCS_VERSION)       then the published site has no section for the edition.
//
// The pin travels with each release's docs: a release line is rebuilt from its own tag, so it
// shows the edition's release it was published with. Move it with each of the edition's releases.
import { execFileSync } from 'node:child_process';
import { existsSync, mkdirSync, readFileSync, rmSync } from 'node:fs';
import { homedir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { editionById } from '../src/edition-table.mjs';

const here = fileURLToPath(new URL('../', import.meta.url));

/** The edition's `docs`, or a problem thrown when it has none. */
function docsOf(edition, table) {
  const docs = editionById(edition, table)?.docs;
  if (docs === undefined) throw new Error(`the edition '${edition}' has no docs to read in EDITIONS (src/edition-pages.mjs)`);
  return docs;
}

/** The edition's pin file, `docs/rust-edition.json`, as a path, and as the docs say it. */
export function pinFile(edition, table = undefined, root = here) {
  const { pin } = docsOf(edition, table);
  return { file: join(root, pin), name: `docs/${pin}` };
}

/** What the edition's pin says, or undefined when there's no pin. */
export function readPin(edition, table = undefined, root = here) {
  const { file } = pinFile(edition, table, root);
  return existsSync(file) ? JSON.parse(readFileSync(file, 'utf8')) : undefined;
}

/** The release the edition's pin names, `1.4.0`, or undefined when there's no pin. */
export function pinnedVersion(edition, table = undefined, root = here) {
  return readPin(edition, table, root)?.version;
}

/** The pinned release's docs/ folder, fetched by its commit the first time it's needed. */
export function pinned(edition, table = undefined, root = here) {
  const docs = docsOf(edition, table);
  const { name } = pinFile(edition, table, root);
  const pin = readPin(edition, table, root);
  if (!/^[0-9a-f]{40}$/.test(pin?.commit ?? '')) {
    throw new Error(`${name}'s commit is '${pin?.commit}', not a commit's full hash`);
  }
  const into = join(root, 'node_modules', '.cache', docs.checkout, pin.commit);
  if (!existsSync(join(into, 'docs', 'README.md'))) {
    rmSync(into, { recursive: true, force: true });
    mkdirSync(into, { recursive: true });
    const git = (...args) => execFileSync('git', ['-c', 'advice.detachedHead=false', '-C', into, ...args]);
    git('init', '--quiet');
    git('fetch', '--quiet', '--depth', '1', pin.repository, pin.commit);
    git('checkout', '--quiet', 'FETCH_HEAD');
    console.log(`[${docs.loader.replace(/\.mjs$/, '')}] fetched ${docs.checkout} ${pin.version} at ${pin.commit}`);
  }
  const said = readFileSync(join(into, docs.version.file), 'utf8').match(new RegExp(docs.version.match, 'm'))?.groups?.version;
  if (said !== pin.version) {
    throw new Error(`${name} pins ${pin.version} at ${pin.commit}, whose ${docs.version.file} is ${said}`);
  }
  return join(into, 'docs');
}

/** The edition's docs folder to read, or undefined when there's none. */
export function source(edition, table = undefined, root = here) {
  const docs = docsOf(edition, table);
  const named = process.env[docs.env];
  if (named === '') return undefined;
  if (named === 'pinned') return pinned(edition, table, root);
  if (named !== undefined) return named.replace(/^~(?=\/|$)/, homedir());
  const pin = readPin(edition, table, root);
  if (process.env.DOCS_VERSION) return pin?.publish === true ? pinned(edition, table, root) : undefined;
  const local = join(homedir(), 'Code', docs.checkout, 'docs');
  if (existsSync(join(local, 'README.md'))) return local;
  return pin === undefined ? undefined : pinned(edition, table, root);
}
