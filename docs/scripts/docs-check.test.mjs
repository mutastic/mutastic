// docs-check's requirements, each on a made-up repository, and the verdict an edition's deviations
// give.
//
//   node --test docs/scripts/docs-check.test.mjs
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { check, CHECKED, fences, headings, latest, outputProblems, verdict } from './docs-check.mjs';
import { load } from './contract.mjs';

const shipped = load();
const copy = (value) => JSON.parse(JSON.stringify(value));
const requirement = (id) => shipped.docs.requirements.find((r) => r.id === id);

const README = `# mutastic for Zig

## What it looks like

<!-- output: readme/card -->
\`\`\`text
  ✗ MISSED  no test checks discount()
\`\`\`

## Install

See the [docs](https://docs.mutastic.io/zig/) and the [reference](https://example.com/zig/1.5.0/).

## Status

The [changelog](CHANGELOG.md).

## Contributing

[CONTRIBUTING.md](CONTRIBUTING.md), [SECURITY.md](SECURITY.md).

## Licence
`;

/** A repository with every file the contract asks for, and what Zig's block names, as given. */
function repository(overrides = {}) {
  const files = Object.fromEntries(requirement('D1').files.map((file) => [file, '']));
  Object.assign(files, {
    'README.md': README,
    'CONTRIBUTING.md': requirement('D4').headings.map((heading) => `## ${heading}\n`).join('\n'),
    'CHANGELOG.md': '# Changelog\n\n## Unreleased\n\n## 1.5.0 (2026-12-01)\n',
    'docs/output/readme/card.ansi': ' \x1b[41m ✗ MISSED \x1b[0m no test checks discount()   \n    ┌─ src/pricing.zig:3\n',
    'build.zig': 'missing_doc_comment',
    '.github/workflows/ci.yml': 'zig build docs',
    ...overrides,
  });
  const pages = (folder) =>
    Object.keys(files)
      .filter((file) => file.startsWith(`${folder}/`) && file.endsWith('.md') && files[file] !== undefined)
      .sort();
  return { read: (file) => files[file] ?? undefined, pages, latest: '1.5.0' };
}

/** The shipped contract with a Zig binding whose docs block names each place. */
function withZig(deviations = {}) {
  const contract = copy(shipped);
  contract.editions.zig = {
    ...copy(contract.editions.rust),
    name: 'Zig',
    captures: 'docs/output',
    docs: {
      site: 'https://docs.mutastic.io/zig/',
      lint: { file: 'build.zig', has: ['missing_doc_comment'] },
      referenceBuild: { file: '.github/workflows/ci.yml', has: ['zig build docs'] },
      reference: 'https://example.com/zig/{version}/',
      deviations,
    },
  };
  return contract;
}

test('a repository with everything holds every requirement', () => {
  const found = check(withZig(), 'zig', repository());
  for (const id of CHECKED) assert.deepEqual(found[id], [], id);
});

test("headings and blocks are read outside code, a fence's language with them", () => {
  const text = '## One\n\n```sh\n## not a heading\n```\n\n### Two ###\n';
  assert.deepEqual(headings(text), ['One', 'Two']);
  assert.deepEqual(fences(text), [{ language: 'sh', line: 3, above: '## One', lines: ['## not a heading'] }]);
});

test('D1 names each file that is missing', () => {
  const found = check(withZig(), 'zig', repository({ 'SECURITY.md': undefined, 'CITATION.cff': undefined }));
  assert.deepEqual(found.D1, ["there's no SECURITY.md", "there's no CITATION.cff"]);
});

test("D2 asks for each heading and link, the edition's site and reference filled in", () => {
  const readme = README.replace('## Status', '## How far it is').replace('https://docs.mutastic.io/zig/', 'https://docs.mutastic.io/');
  assert.deepEqual(check(withZig(), 'zig', repository({ 'README.md': readme })).D2, [
    'README.md has no heading "Status"',
    "README.md doesn't link https://docs.mutastic.io/zig/",
  ]);
  const without = withZig({ D7: { kind: 'engine', does: 'publishes no library' } });
  delete without.editions.zig.docs.reference;
  const unlinked = README.replace('https://example.com/zig/1.5.0/', 'CHANGELOG.md');
  assert.deepEqual(check(without, 'zig', repository({ 'README.md': unlinked })).D2, [], 'an edition with no reference links none');
});

test("D3 holds a text block to lines of its capture, colour out, and fails one that isn't", () => {
  const read = repository().read;
  assert.deepEqual(outputProblems('docs/output', 'README.md', README, read), []);
  const stale = README.replace('no test checks discount()', 'no test checks price()');
  assert.deepEqual(outputProblems('docs/output', 'README.md', stale, read), ["README.md's output readme/card (line 6) isn't what docs/output/readme/card.ansi has: copy it from there"]);
  const unmarked = README.replace('<!-- output: readme/card -->\n', '');
  assert.deepEqual(outputProblems('docs/output', 'README.md', unmarked, read), ["README.md's text block at line 5 has no <!-- output: NAME --> marker above it"]);
  const elsewhere = README.replace('readme/card', 'readme/gone');
  assert.deepEqual(outputProblems('docs/output', 'README.md', elsewhere, read), ["README.md's output readme/gone (line 6) has no capture, docs/output/readme/gone.ansi or .txt"]);
});

test("D3 holds a docs page's marked blocks too, where the edition names its pages, and leaves its other text blocks", () => {
  const page = '# Getting started\n\n```text\n[mutastic]\nthreshold = 80\n```\n\n<!-- output: readme/card -->\n<!-- wide: a card -->\n```text\n  ✗ MISSED  no test checks price()\n```\n';
  const contract = withZig();
  assert.deepEqual(check(contract, 'zig', repository({ 'docs/getting-started.md': page })).D3, [], 'no pages named, none read');
  contract.editions.zig.docs.pages = 'docs';
  assert.deepEqual(check(contract, 'zig', repository({ 'docs/getting-started.md': page })).D3, [
    "docs/getting-started.md's output readme/card (line 10) isn't what docs/output/readme/card.ansi has: copy it from there",
  ]);
  const held = page.replace('price()', 'discount()');
  assert.deepEqual(check(contract, 'zig', repository({ 'docs/getting-started.md': held })).D3, []);
});

test("D4 asks for CONTRIBUTING's headings in order, the edition's own between them", () => {
  const wanted = requirement('D4').headings;
  const own = [wanted[0], 'Releases', ...wanted.slice(1)].map((heading) => `## ${heading}\n`).join('\n');
  assert.deepEqual(check(withZig(), 'zig', repository({ 'CONTRIBUTING.md': own })).D4, []);
  const swapped = [wanted[1], wanted[0], ...wanted.slice(2)].map((heading) => `## ${heading}\n`).join('\n');
  assert.match(check(withZig(), 'zig', repository({ 'CONTRIBUTING.md': swapped })).D4[0], /aren't in the contract's order/);
});

test("D5 asks for Unreleased and the latest tag's section", () => {
  assert.equal(latest(['v1.4.9', 'v1.5.0', '1.10.0', 'nightly', '']), '1.10.0');
  const repo = { ...repository(), latest: '1.5.1' };
  assert.deepEqual(check(withZig(), 'zig', repo).D5, ['CHANGELOG.md has no section for the latest release, 1.5.1: merge the release branch back']);
});

test('D6 finds the lint and the reference build where the block names them', () => {
  assert.deepEqual(check(withZig(), 'zig', repository({ 'build.zig': '' })).D6, ["build.zig doesn't have missing_doc_comment (the doc comment lint)"]);
});

test('the verdict fails a requirement with no deviation, and lists a pending or an engine one', () => {
  const found = check(withZig(), 'zig', repository({ 'SECURITY.md': undefined, 'build.zig': '' }));
  const failing = verdict(withZig(), 'zig', found);
  assert.equal(failing.failed, true);
  assert.ok(failing.lines.includes("docs-check: D1 doesn't hold: there's no SECURITY.md"));
  const pending = { kind: 'pending', issue: 'https://github.com/mutastic/mutastic/issues/1', target: '1.6.0' };
  const kept = verdict(withZig({ D1: pending, D6: { kind: 'engine', does: 'publishes no library' } }), 'zig', found);
  assert.equal(kept.failed, false);
  assert.ok(kept.lines.includes("docs-check: D1 is pending for 1.6.0 (https://github.com/mutastic/mutastic/issues/1): there's no SECURITY.md"));
  assert.ok(kept.lines.includes('docs-check: D6 is kept for good (engine): publishes no library'));
  const holds = verdict(withZig({ D2: pending }), 'zig', check(withZig(), 'zig', repository()));
  assert.ok(holds.lines.some((line) => /^docs-check: D2 is pending .*and holds now: take it out of editions\.zig\.docs\.deviations$/.test(line)));
  assert.ok(holds.lines.includes('docs-check: D8 is owed, checked elsewhere'));
});

test("every shipped edition's block names what the checks read, or keeps a deviation saying why", () => {
  for (const [name, binding] of Object.entries(shipped.editions)) {
    assert.ok(binding.docs.site.startsWith('https://docs.mutastic.io/'), name);
    const found = check(shipped, name, { read: () => undefined, pages: () => [], latest: undefined });
    assert.equal(Object.keys(found).join(), CHECKED.join(), name);
  }
});
