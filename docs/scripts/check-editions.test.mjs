// The docs' edition table and its checks, and the proof that the table takes another edition
// cleanly: a dummy `swift` edition (test data here, never shipped) joins with its entry in
// EDITIONS, a column in the rows it has a page for and rows of its own, and no other edition's
// entry or column is edited, nor any code.
//
//   node --test docs/scripts/check-editions.test.mjs
import assert from 'node:assert/strict';
import { mkdirSync, mkdtempSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';
import { awaits, counterpart, editionOf, listed, SHIPPED, switchLinks, topicRows } from '../src/edition-table.mjs';
import { editionProblems, homePages, tableProblems } from './check-editions.mjs';
import { load } from './contract.mjs';
import { pinFile, pinnedVersion, source } from './edition-source.mjs';

const copy = (value) => JSON.parse(JSON.stringify(value));

/** `table` with no edition `id`: its entry, its column, its rows and what waits for it taken out. */
function without(table, id) {
  const next = copy(table);
  next.editions = next.editions.filter((edition) => edition.id !== id);
  next.pages = next.pages
    .filter((row) => row.only !== id)
    .map(({ [id]: _, awaiting, stands, ...row }) => {
      const { [id]: page, ...otherStands } = stands ?? {};
      if (stands !== undefined) row.stands = otherStands;
      const others = [awaiting ?? []].flat().filter((entry) => entry.edition !== id);
      return others.length === 0 ? row : { ...row, awaiting: others.length === 1 ? others[0] : others };
    });
  return next;
}

/** The table as it was before Blood joined. */
const beforeBlood = without(SHIPPED, 'blood');

/**
 * The Java and Rust editions as they were before Swift joined: the table before Blood with
 * Swift taken out. The dummy Swift below joins it as a third edition, as the real one did.
 */
const shipped = without(beforeBlood, 'swift');

/** Swift's entry: everything a third edition is asked for, and nothing else. */
const swiftEdition = {
  id: 'swift',
  label: 'Swift',
  sub: 'SwiftPM',
  root: 'swift',
  docs: {
    pin: 'swift-edition.json',
    env: 'MUTASTIC_SWIFT_DOCS',
    checkout: 'mutastic-swift',
    version: { file: 'VERSION', match: '^(?<version>\\S+)$' },
    loader: 'swift-docs.mjs',
  },
};

/** Swift's column: its page in some rows of the topics already there, by the Java page. */
const swiftColumn = {
  '': 'swift',
  'getting-started/install': 'swift/install',
  'concepts/operators': 'swift/operators',
  'reference/run': 'swift/reference/run',
  'reference/explain': 'swift/reference/explain',
};
/** The rows whose Swift page comes with Swift's next release, by the Java page. */
const swiftAwaiting = { 'reference/explain': '1.5.0' };

/** The shipped table with Swift added as a new edition adds itself. */
function withSwift(table = shipped) {
  const next = copy(table);
  next.editions.push(copy(swiftEdition));
  for (const row of next.pages) {
    if (row.only !== undefined || !Object.hasOwn(swiftColumn, row.java ?? '-')) continue;
    row.swift = swiftColumn[row.java];
    if (Object.hasOwn(swiftAwaiting, row.java)) row.awaiting = [...[row.awaiting ?? []].flat(), { edition: 'swift', release: swiftAwaiting[row.java] }];
  }
  // Swift's own: a page on Xcode, whose nearest Java page is install's.
  next.pages.push({ only: 'swift', swift: 'swift/xcode', java: 'getting-started/install' });
  return next;
}

/** Every page each edition's column names, as its docs would have them. */
function pagesOf(table, id) {
  return new Set(topicRows(table).map((row) => row[id]).filter((page) => page !== undefined && !page.endsWith('/*')));
}

/** The contract with a Swift binding: Rust's, with Swift's own captures. */
function contractWithSwift() {
  const contract = load();
  contract.editions.swift = { ...copy(contract.editions.rust), name: 'Swift', captures: 'docs/output' };
  return contract;
}

/** The contract as it was before Swift had a binding. */
function contractWithoutSwift() {
  const contract = load();
  delete contract.editions.swift;
  return contract;
}

/** Each edition's docs as a loader returns them, with every page the table names. */
function loadedFor(table, ids) {
  return Object.fromEntries(
    ids.map((id) => [id, { pages: pagesOf(table, id), unplaced: [], shared: [], unlisted: [], awaiting: [], dir: undefined }]),
  );
}

test('the shipped table reads', () => {
  assert.deepEqual(tableProblems(), []);
  assert.deepEqual(tableProblems(shipped), []);
  assert.deepEqual(
    SHIPPED.editions.map((edition) => edition.id),
    ['java', 'rust', 'swift', 'blood'],
  );
});

test('Swift joined with its entry and its column, and no Java or Rust entry or column edited', () => {
  const before = shipped;
  assert.deepEqual(beforeBlood.editions.slice(0, 2), before.editions);
  const kept = beforeBlood.pages.filter((row) => row.only !== 'swift');
  assert.equal(kept.length, before.pages.length);
  kept.forEach((row, at) => {
    const { swift, awaiting, stands, ...rest } = row;
    const { awaiting: was, stands: stood, ...then } = before.pages[at];
    assert.deepEqual(rest, then, `the row ${JSON.stringify(row)} gains only Swift's column`);
    const { swift: _, ...otherStands } = stands ?? {};
    assert.deepEqual(stands && otherStands, stood, `the row ${JSON.stringify(row)} stands for nothing new but Swift's`);
    assert.deepEqual(
      [awaiting ?? []].flat().filter((entry) => entry.edition !== 'swift'),
      [was ?? []].flat(),
      `the row ${JSON.stringify(row)} awaits nothing new but Swift`,
    );
  });
  // Every Java and Rust page's switch goes where it went, with Swift in the build or not.
  const paths = [...pagesOf(before, 'java'), ...pagesOf(before, 'rust'), 'guides/kotlin', 'rust/operators/casts', 'concepts/results', 'agents'];
  for (const path of paths) {
    const then = switchLinks(path, '/', ['java', 'rust'], before);
    assert.deepEqual(switchLinks(path, '/', ['java', 'rust'], beforeBlood), then, path);
    const { swift, ...rest } = switchLinks(path, '/', ['java', 'rust', 'swift'], beforeBlood);
    assert.deepEqual(rest, then, path);
  }
  const links = (path) => switchLinks(path, '/', ['java', 'rust', 'swift'], beforeBlood);
  assert.deepEqual(links('swift/operators/iterators'), {
    java: { href: '/concepts/operators/streams/' },
    rust: { href: '/rust/operators/iterators/' },
    swift: { href: '/swift/operators/iterators/' },
  });
  assert.equal(links('swift/concepts/xcode').java.href, '/getting-started/install/');
  assert.equal(links('rust/operators/control').swift.note, 'The Swift edition has no page on this topic: this opens its overview.');
  assert.equal(links('concepts/results').swift.href, '/concepts/results/');
});

test('Blood joined with its entry and its column, and no other entry or column edited', () => {
  assert.deepEqual(SHIPPED.editions.slice(0, 3), beforeBlood.editions);
  const paths = ['java', 'rust', 'swift'].flatMap((id) => [...pagesOf(beforeBlood, id)]);
  for (const path of [...paths, 'guides/kotlin', 'rust/operators/casts', 'concepts/results', 'agents']) {
    const { blood, ...rest } = switchLinks(path, '/', ['java', 'rust', 'swift', 'blood']);
    assert.deepEqual(rest, switchLinks(path, '/', ['java', 'rust', 'swift'], beforeBlood), path);
  }
  const links = (path) => switchLinks(path, '/', ['java', 'rust', 'swift', 'blood']);
  assert.equal(links('rust/operators/iterators').blood.href, '/blood/operators/iterators/');
  assert.equal(links('blood/differences').java.href, '/');
  assert.equal(links('concepts/results').blood.href, '/concepts/results/');
  assert.equal(links('reference/errors').blood.note, 'The Blood edition has no page on this topic: this opens its overview.');
});

test("Swift's pages line up with the table, and its shared pages wait for its release", async () => {
  const home = await homePages();
  const pinned = (id) => ({ rust: '1.4.0', swift: '1.5.0' })[id];
  const loaded = loadedFor(SHIPPED, ['rust', 'swift']);
  // The shared pages the table says still wait for Swift's side; every other has it.
  const waiting = SHIPPED.pages.filter((row) => row.shared && awaits(row, 'swift'));
  assert.ok(waiting.length < SHIPPED.pages.filter((row) => row.shared).length);
  loaded.swift.awaiting = waiting.map((row) => row.shared);
  const check = (more = {}) => editionProblems(loaded, SHIPPED, { home, pinned, ...more });
  assert.deepEqual(await check(), []);
  // A shared page no longer waiting for Swift's side names the Swift pages it was written from.
  if (waiting.length > 0) {
    const first = waiting[0].shared;
    loaded.swift.awaiting = waiting.map((row) => row.shared).filter((page) => page !== first);
    assert.deepEqual(await check(), [
      `the shared page '/${first}/' names no Swift sources in src/swift-shared-sources.json`,
    ]);
    loaded.swift.awaiting = waiting.map((row) => row.shared);
  }
  // Swift's captures are compared through its binding, as every edition's are.
  assert.deepEqual(await check({ contract: contractWithoutSwift() }), [
    'the Swift edition (EDITIONS in src/edition-pages.mjs) has no binding in public/contract/v1.json',
  ]);
  // Once Swift's pin moves on, every shared page waiting for it says to take its awaiting out.
  const moved = await check({ pinned: (id) => (id === 'swift' ? '1.5.1' : '1.4.0') });
  assert.equal(moved.length, waiting.length, moved.join('\n'));
});

test('the switch goes where the two editions always went', () => {
  const links = (path) => switchLinks(path, '/', ['java', 'rust']);
  assert.deepEqual(links('getting-started/install'), { java: { href: '/getting-started/install/' }, rust: { href: '/rust/install/' } });
  assert.deepEqual(links('rust/install'), { java: { href: '/getting-started/install/' }, rust: { href: '/rust/install/' } });
  // One way: Rust's editions page goes to Java's install, which comes back to Rust's install.
  assert.equal(links('rust/editions').java.href, '/getting-started/install/');
  assert.equal(counterpart('getting-started/install', 'java', 'rust'), 'rust/install');
  // A Rust operator family with no row of its own opens Java's operators page.
  assert.equal(links('rust/operators/casts').java.href, '/concepts/operators/');
  assert.equal(links('rust/operators/iterators').java.href, '/concepts/operators/streams/');
  // No counterpart: the other edition's overview, saying so.
  assert.deepEqual(links('guides/kotlin').rust, {
    href: '/rust/',
    note: 'The Rust edition has no page on this topic: this opens its overview.',
  });
  assert.equal(links('rust/concepts/unsafe').java.href, '/');
  // A shared concept stays put; an agents' page opens each edition's overview.
  assert.deepEqual(links('concepts/results'), { java: { href: '/concepts/results/' }, rust: { href: '/concepts/results/' } });
  assert.deepEqual(links('agents'), { java: { href: '/' }, rust: { href: '/rust/' } });
  assert.equal(editionOf('rust'), 'rust');
  assert.equal(editionOf('rustacean'), 'java');
});

test('a third edition is an entry and a column, with no other edition entry or column edited', () => {
  const table = withSwift();
  assert.deepEqual(tableProblems(table), []);
  assert.deepEqual(table.editions.slice(0, shipped.editions.length), shipped.editions, 'the editions already there');
  shipped.pages.forEach((row, at) => {
    const { swift, awaiting, ...rest } = table.pages[at];
    assert.deepEqual(rest, row, `the row ${JSON.stringify(row)} gains only Swift's column`);
    const others = [awaiting ?? []].flat().filter((entry) => entry.edition !== 'swift');
    assert.deepEqual(others, [row.awaiting ?? []].flat(), `the row ${JSON.stringify(row)} awaits nothing new but Swift`);
  });
  // Every page's Java and Rust sides go where they went, with or without Swift in the build.
  const paths = [...pagesOf(shipped, 'java'), ...pagesOf(shipped, 'rust'), 'guides/kotlin', 'rust/operators/casts', 'concepts/results', 'agents'];
  for (const path of paths) {
    const before = switchLinks(path, '/', ['java', 'rust'], shipped);
    assert.deepEqual(switchLinks(path, '/', ['java', 'rust'], table), before, path);
    const { swift, ...rest } = switchLinks(path, '/', ['java', 'rust', 'swift'], table);
    assert.deepEqual(rest, before, path);
  }
  // And Swift's side goes to its page, or its overview.
  const links = (path) => switchLinks(path, '/', ['java', 'rust', 'swift'], table);
  assert.equal(links('rust/install').swift.href, '/swift/install/');
  assert.deepEqual(links('swift/install'), {
    java: { href: '/getting-started/install/' },
    rust: { href: '/rust/install/' },
    swift: { href: '/swift/install/' },
  });
  assert.equal(links('swift/xcode').java.href, '/getting-started/install/');
  assert.equal(links('swift/xcode').rust.note, 'The Rust edition has no page on this topic: this opens its overview.');
  assert.equal(links('guides/kotlin').swift.href, '/swift/');
  // While Swift's explain page waits for its release, the switch doesn't open it.
  assert.equal(links('reference/explain').swift.href, '/swift/');
  assert.equal(links('reference/explain').rust.href, '/rust/reference/explain/');
  assert.equal(listed(table.editions.map((edition) => edition.label)), 'Java, Rust and Swift');
});

test('the checks hold every edition, Swift with no edit to them', async () => {
  const table = withSwift();
  const home = await homePages(table);
  const contract = contractWithSwift();
  const pinned = (id) => ({ rust: '1.4.0', swift: '1.5.0' })[id];
  const check = (loaded, more = {}) => editionProblems(loaded, table, { home, contract, pinned, ...more });
  const loaded = loadedFor(table, ['rust', 'swift']);
  // Swift's explain page isn't in its docs yet, and isn't asked for.
  loaded.swift.pages.delete('swift/reference/explain');
  assert.deepEqual(await check(loaded), []);

  loaded.swift.pages.delete('swift/install');
  loaded.swift.unplaced = ['swift/new-page'];
  const found = await check(loaded);
  assert.ok(
    found.includes("the Swift page '/swift/install' (paired with '/getting-started/install' and '/rust/install' in src/edition-pages.mjs) doesn't exist"),
    found.join('\n'),
  );
  assert.ok(found.includes("the Swift page '/swift/new-page' has no place in the Swift sidebar: add it to LAYOUT in scripts/swift-docs.mjs"), found.join('\n'));

  // Once Swift's pin moves on, the awaiting row says to take it out.
  const moved = await check(loadedFor(table, ['rust', 'swift']), { pinned: (id) => (id === 'swift' ? '1.5.1' : '1.4.0') });
  assert.deepEqual(moved, [
    "'/reference/explain' waits in src/edition-pages.mjs for '/swift/reference/explain' in the Swift release after 1.5.0, and the pin is 1.5.1 now: take its awaiting out",
  ]);

  // Without Swift's docs in the build, its column isn't asked for.
  assert.deepEqual(await check(loadedFor(table, ['rust'])), []);

  // Without a binding in the contract, Swift doesn't join.
  const unbound = await check(loadedFor(table, ['rust']), { contract: contractWithoutSwift() });
  assert.deepEqual(unbound, ['the Swift edition (EDITIONS in src/edition-pages.mjs) has no binding in public/contract/v1.json']);
});

test("each edition's captures are compared with the reference's", async () => {
  const table = withSwift();
  const docs = mkdtempSync(join(tmpdir(), 'swift-docs-'));
  mkdirSync(join(docs, 'output'), { recursive: true });
  const loaded = loadedFor(table, ['rust', 'swift']);
  loaded.swift.dir = docs;
  const found = await editionProblems(loaded, table, { home: await homePages(table), contract: contractWithSwift(), pinned: () => '1.5.0' });
  assert.ok(found.length > 0 && found.every((p) => /^the scenario \S+ has no capture to pair: swift /.test(p)), found.join('\n'));
});

test('a row the table cannot be read by fails', () => {
  const table = copy(shipped);
  table.pages.push(
    { java: 'guides/kotlin', kotlin: 'kotlin/guide' },
    { java: 'getting-started/install', rust: 'rust/elsewhere' },
    { only: 'swift', java: 'a', rust: 'b' },
    { java: 'c/*', rust: 'd' },
    { java: 'e', rust: 'f', awaiting: { edition: 'rust' } },
    { shared: 'concepts/results' },
  );
  const found = tableProblems(table);
  const has = (start) => assert.ok(found.some((p) => p.includes(start)), `${start}\n${found.join('\n')}`);
  has("has a column 'kotlin', which isn't an edition in EDITIONS");
  has("the java page '/getting-started/install' leads from two rows");
  has("is swift's only, and has no column for it");
  has("has the pattern 'c/*' for java");
  has('awaits rust with no release');
  has("the shared page '/concepts/results' has two rows");
});

test("an edition's docs are read from its own pin, or the folder its variable names", () => {
  const table = withSwift();
  const root = mkdtempSync(join(tmpdir(), 'swift-pin-'));
  assert.equal(pinnedVersion('swift', table, root), undefined);
  writeFileSync(join(root, 'swift-edition.json'), JSON.stringify({ repository: 'x', version: '1.5.0', commit: 'a'.repeat(40), publish: false }));
  assert.equal(pinnedVersion('swift', table, root), '1.5.0');
  assert.equal(pinFile('swift', table, root).name, 'docs/swift-edition.json');
  assert.equal(pinFile('rust').name, 'docs/rust-edition.json');
  const was = process.env.MUTASTIC_SWIFT_DOCS;
  try {
    process.env.MUTASTIC_SWIFT_DOCS = '/somewhere/docs';
    assert.equal(source('swift', table, root), '/somewhere/docs');
    process.env.MUTASTIC_SWIFT_DOCS = '';
    assert.equal(source('swift', table, root), undefined);
  } finally {
    if (was === undefined) delete process.env.MUTASTIC_SWIFT_DOCS;
    else process.env.MUTASTIC_SWIFT_DOCS = was;
  }
  assert.throws(() => source('java'), /has no docs to read/);
});
