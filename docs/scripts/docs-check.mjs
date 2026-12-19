// The docs every edition owes, checked against its checkout: the contract's `docs` requirements D1
// to D6 (decision 84), read with the edition's own `docs` block. D7 is the release's to publish and
// D8 the docs site's build (check-editions.mjs), so they're listed here, not checked.
//
//   node docs/scripts/docs-check.mjs <edition> [--repo DIR] [--contract FILE] [--latest X.Y.Z]
//
// The repository is the working directory unless --repo names it; the contract is this
// repository's own unless --contract names one, as an edition does with the contract fetched at its
// newest pin (its scripts/docs-check.sh). D5 reads the edition's latest release from the
// repository's tags, so a checkout needs them (fetch-depth 0); --latest gives it instead.
//
// It fails on a requirement that doesn't hold and that the edition keeps no deviation for. A
// pending deviation is checked and listed, never failed on, and says when it holds, for the
// deviation to be taken out; an engine one is listed with its reason.
//
// Node with no dependencies, as contract.mjs, so an edition needs only node on its path.
import { execFileSync } from 'node:child_process';
import { existsSync, readdirSync, readFileSync, realpathSync } from 'node:fs';
import { join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = fileURLToPath(new URL('../public/contract/v1.json', import.meta.url));
const TAG = /^v?(?<version>\d+\.\d+\.\d+)$/;
const FENCE = /^(?<fence>`{3,}|~{3,})(?<info>.*)$/;
const OUTPUT = /^<!-- output: (?<name>[\w./-]+) -->$/;
const COLOUR = /\x1b\[[0-9;]*m/g;
/** The requirements this script checks; the rest are checked where the contract says. */
export const CHECKED = ['D1', 'D2', 'D3', 'D4', 'D5', 'D6'];

/** The requirement `id` of the contract's `docs` section. */
function requirement(contract, id) {
  const found = (contract.docs?.requirements ?? []).find((r) => r.id === id);
  if (!found) throw new Error(`the contract has no docs requirement ${id}`);
  return found;
}

/** `text` with `{site}` and `{reference}` filled in from the edition's `docs` block, or undefined. */
function filled(text, docs) {
  if (text.includes('{reference}') && !docs.reference) return undefined;
  return text.replaceAll('{site}', docs.site).replaceAll('{reference}', (docs.reference ?? '').split('{version}')[0]);
}

/**
 * A Markdown file read line by line: the lines outside fenced code, so a `#` in code isn't a
 * heading, and each fenced block, with its language, its lines and the line above it, blank lines
 * skipped.
 */
function markdown(text) {
  const lines = text.split('\n');
  const prose = [];
  const blocks = [];
  let open = null;
  lines.forEach((line, index) => {
    const fence = FENCE.exec(line);
    if (open) {
      const closes = fence && fence.groups.fence[0] === open.fence[0] && fence.groups.fence.length >= open.fence.length && !fence.groups.info.trim();
      if (closes) open = null;
      else open.block.lines.push(line);
    } else if (fence) {
      let above = index - 1;
      // A `<!-- wide: why -->` between a marker and its block is the site's width check's.
      while (above >= 0 && (!lines[above].trim() || lines[above].trim().startsWith('<!-- wide: '))) above--;
      const block = { language: fence.groups.info.trim().split(/\s+/)[0], line: index + 1, above: above >= 0 ? lines[above].trim() : '', lines: [] };
      blocks.push(block);
      open = { fence: fence.groups.fence, block };
    } else {
      prose.push(line);
    }
  });
  return { prose, blocks };
}

/** The headings of a Markdown file, `##` and deeper, in order, without their hashes. */
export function headings(text) {
  return markdown(text)
    .prose.map((line) => /^#{2,6}\s+(?<title>.+?)\s*#*\s*$/.exec(line)?.groups.title)
    .filter(Boolean);
}

/** The fenced blocks of a Markdown file: each one's language, line, lines and the line above it. */
export function fences(text) {
  return markdown(text).blocks;
}

/** D1: the files every edition has. */
export function filesProblems(contract, exists) {
  return requirement(contract, 'D1')
    .files.filter((file) => !exists(file))
    .map((file) => `there's no ${file}`);
}

/** D2: the README's headings and links. */
export function readmeProblems(contract, docs, readme) {
  const { headings: wanted, links } = requirement(contract, 'D2');
  const have = headings(readme);
  const found = wanted.filter((heading) => !have.includes(heading)).map((heading) => `README.md has no heading "${heading}"`);
  const targets = [...readme.matchAll(/\]\((?<target>[^)\s]+)(?:\s+"[^"]*")?\)|^\[[^\]]+\]:\s*(?<reference>\S+)|href="(?<href>[^"]+)"/gm)].map(
    (m) => m.groups.target ?? m.groups.reference ?? m.groups.href,
  );
  for (const link of links.map((link) => filled(link, docs)).filter(Boolean)) {
    if (!targets.some((target) => target === link || target.startsWith(link))) found.push(`README.md doesn't link ${link}`);
  }
  return found;
}

/** A capture's or a block's lines as a reader sees them: colour out, trailing spaces trimmed. */
function plain(lines) {
  return lines.map((line) => line.replace(COLOUR, '').trimEnd());
}

/** Whether `part` is lines of `whole`, in order and together. */
function within(part, whole) {
  if (part.length === 0) return true;
  for (let at = 0; at + part.length <= whole.length; at++) {
    if (part.every((line, offset) => line === whole[at + offset])) return true;
  }
  return false;
}

/**
 * D3 for one page: each block after an output marker is lines of its capture. In the README, which
 * shows output and little else, every `text` block needs a marker; a docs page's other text blocks
 * (a configuration file, a listing) are its own.
 */
export function outputProblems(captures, page, text, read, { everyText = page === 'README.md' } = {}) {
  const found = [];
  for (const block of fences(text)) {
    const marker = OUTPUT.exec(block.above);
    if (!marker) {
      if (everyText && block.language === 'text') found.push(`${page}'s text block at line ${block.line} has no <!-- output: NAME --> marker above it`);
      continue;
    }
    const name = marker.groups.name;
    const file = [`${name}.ansi`, `${name}.txt`].map((file) => `${captures}/${file}`).find((file) => read(file) !== undefined);
    if (!file) {
      found.push(`${page}'s output ${name} (line ${block.line}) has no capture, ${captures}/${name}.ansi or .txt`);
    } else if (!within(plain(block.lines), plain(read(file).split('\n')))) {
      found.push(`${page}'s output ${name} (line ${block.line}) isn't what ${file} has: copy it from there`);
    }
  }
  return found;
}

/** D3 for the README and, where the edition's block names its docs folder, each page in it. */
export function heldProblems(binding, repo) {
  const pages = binding.docs.pages ? repo.pages(binding.docs.pages, binding.captures) : [];
  return ['README.md', ...pages].flatMap((page) => outputProblems(binding.captures, page, repo.read(page) ?? '', repo.read));
}

/** D4: CONTRIBUTING's headings, in order, the edition's own allowed between them. */
export function contributingProblems(contract, contributing) {
  const wanted = requirement(contract, 'D4').headings;
  const have = headings(contributing);
  const found = wanted.filter((heading) => !have.includes(heading)).map((heading) => `CONTRIBUTING.md has no heading "${heading}"`);
  const order = have.filter((heading) => wanted.includes(heading));
  const expected = wanted.filter((heading) => order.includes(heading));
  if (order.join('\n') !== expected.join('\n')) found.push(`CONTRIBUTING.md's headings aren't in the contract's order: ${expected.join(', ')}`);
  return found;
}

/** The latest release among `tags`, `v1.2.3` or `1.2.3`, or undefined when there's none. */
export function latest(tags) {
  const versions = tags.map((tag) => TAG.exec(tag.trim())?.groups.version).filter(Boolean);
  const order = (a, b) => {
    const [x, y] = [a, b].map((v) => v.split('.').map(Number));
    for (let at = 0; at < 3; at++) if (x[at] !== y[at]) return x[at] - y[at];
    return 0;
  };
  return versions.sort(order).at(-1);
}

/** D5: the changelog has Unreleased and the latest release. */
export function changelogProblems(changelog, version) {
  const found = [];
  const sections = headings(changelog);
  if (!sections.includes('Unreleased')) found.push('CHANGELOG.md has no "## Unreleased" section');
  if (version === undefined) return found;
  if (!sections.some((heading) => heading.startsWith(`${version} (`))) {
    found.push(`CHANGELOG.md has no section for the latest release, ${version}: merge the release branch back`);
  }
  return found;
}

/** D6: the lint's setting and the reference build, where the edition's block names them. */
export function lintProblems(docs, read) {
  const found = [];
  for (const [what, place] of [
    ['the doc comment lint', docs.lint],
    ['the reference build', docs.referenceBuild],
  ]) {
    if (!place) {
      found.push(`the contract's docs block names no file for ${what}`);
      continue;
    }
    const text = read(place.file);
    if (text === undefined) {
      found.push(`there's no ${place.file}, where ${what} is`);
      continue;
    }
    for (const setting of place.has) if (!text.includes(setting)) found.push(`${place.file} doesn't have ${setting} (${what})`);
  }
  return found;
}

/** What doesn't hold, by requirement, for `edition` against `repo`. */
export function check(contract, edition, repo) {
  const binding = contract.editions?.[edition];
  if (!binding) throw new Error(`the contract has no binding for ${edition}`);
  const docs = binding.docs;
  if (!docs) throw new Error(`the contract's binding for ${edition} has no docs block`);
  const readme = repo.read('README.md') ?? '';
  return {
    D1: filesProblems(contract, (file) => repo.read(file) !== undefined),
    D2: readmeProblems(contract, docs, readme),
    D3: heldProblems(binding, repo),
    D4: contributingProblems(contract, repo.read('CONTRIBUTING.md') ?? ''),
    D5: changelogProblems(repo.read('CHANGELOG.md') ?? '', repo.latest),
    D6: lintProblems(docs, repo.read),
  };
}

/** The repository at `dir`: its files, read, and its latest release, from its tags unless given. */
export function repository(dir, latestRelease) {
  const read = (file) => {
    const path = join(dir, file);
    return existsSync(path) ? readFileSync(path, 'utf8') : undefined;
  };
  const tags = () => execFileSync('git', ['-C', dir, 'tag', '--list'], { encoding: 'utf8' }).split('\n');
  /** The Markdown pages under `folder`, from the repository's top, sorted, the captures left out. */
  const pages = (folder, captures) => {
    const found = [];
    const walk = (at) => {
      if (!existsSync(at)) return;
      for (const entry of readdirSync(at, { withFileTypes: true })) {
        const path = join(at, entry.name);
        const from = relative(dir, path).split('\\').join('/');
        if (entry.isDirectory()) {
          if (from !== captures) walk(path);
        } else if (entry.name.endsWith('.md')) found.push(from);
      }
    };
    walk(join(dir, folder));
    return found.sort();
  };
  return { read, pages, latest: latestRelease ?? latest(tags()) };
}

/** How a deviation reads: pending for which release and issue, or why it can't apply. */
function said(deviation) {
  return deviation.kind === 'pending' ? `pending for ${deviation.target} (${deviation.issue})` : `kept for good (${deviation.kind}): ${deviation.does}`;
}

/** The lines to print, and whether the check fails: a requirement that doesn't hold, with no deviation. */
export function verdict(contract, edition, found) {
  const deviations = contract.editions[edition].docs?.deviations ?? {};
  const lines = [];
  let failed = false;
  for (const id of CHECKED) {
    const deviation = deviations[id];
    const problems = found[id];
    if (!deviation) {
      if (problems.length === 0) lines.push(`docs-check: ${id} holds`);
      for (const problem of problems) lines.push(`docs-check: ${id} doesn't hold: ${problem}`);
      failed ||= problems.length > 0;
    } else if (deviation.kind === 'pending') {
      if (problems.length === 0) lines.push(`docs-check: ${id} is ${said(deviation)}, and holds now: take it out of editions.${edition}.docs.deviations`);
      for (const problem of problems) lines.push(`docs-check: ${id} is ${said(deviation)}: ${problem}`);
    } else {
      lines.push(`docs-check: ${id} is ${said(deviation)}`);
    }
  }
  for (const { id } of contract.docs.requirements.filter(({ id }) => !CHECKED.includes(id))) {
    const deviation = deviations[id];
    lines.push(`docs-check: ${id} is ${deviation ? said(deviation) : 'owed'}, checked elsewhere`);
  }
  return { lines, failed };
}

export function main(args) {
  const option = (name) => {
    const at = args.indexOf(name);
    return at >= 0 ? args[at + 1] : undefined;
  };
  const edition = args.find((arg, index) => !arg.startsWith('--') && !args[index - 1]?.startsWith('--'));
  if (!edition) throw new Error('usage: docs-check.mjs <edition> [--repo DIR] [--contract FILE] [--latest X.Y.Z]');
  const contract = JSON.parse(readFileSync(option('--contract') ?? HERE, 'utf8'));
  const repo = repository(option('--repo') ?? process.cwd(), option('--latest'));
  const { lines, failed } = verdict(contract, edition, check(contract, edition, repo));
  for (const line of lines) console.log(line);
  if (failed) console.error(`docs-check: ${edition}'s docs don't hold what the contract asks, and it keeps no deviation for it`);
  return failed ? 1 : 0;
}

// Run as a script, from wherever it was fetched to: a temporary directory's path can be a link
// (macOS's /var is /private/var), so the two are compared as real paths.
if (process.argv[1] && realpathSync(process.argv[1]) === realpathSync(fileURLToPath(import.meta.url))) {
  try {
    process.exitCode = main(process.argv.slice(2));
  } catch (error) {
    console.error(`docs-check: ${error.message}`);
    process.exitCode = 2;
  }
}
