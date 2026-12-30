// The contract's tooling, and the proof that it takes another edition cleanly: a dummy `zig`
// edition (test data here, never shipped) joins with a binding block, a fixture's capture, a pin
// and its own differences, and no shared entry is edited.
//
//   node --test docs/scripts/contract.test.mjs
import assert from 'node:assert/strict';
import { mkdirSync, mkdtempSync, readdirSync, readFileSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';
import { captureProblems, mask, masks, readMapping } from './compare-captures.mjs';
import { differencesOf, docsProblems, editions, implementedProblems, load, newest, problems, prune, releaseProblems } from './contract.mjs';

const shipped = load();
const copy = (value) => JSON.parse(JSON.stringify(value));

/** A fourth edition's binding block, Zig's: everything another language is asked for, and nothing else. */
function zigBinding(contract) {
  const slots = contract.differences.filter((d) => d.each === true).map((d) => d.id);
  return {
    name: 'Zig',
    repository: 'https://github.com/mutastic/mutastic-zig',
    contract: { reads: 'pin', pins: 'contract/pins' },
    selector: { unit: 'a step of build.zig', slot: '[--step=STEP]', difference: 'N1' },
    buildTools: ['zig build'],
    sources: { languages: ['Zig'], extensions: ['zig'] },
    testLibraries: ['zig test'],
    fixture: 'fixtures/pricing',
    subdir: 'src',
    captures: 'docs/output',
    masks: {
      toolchain: 'Zig [\\d.]+',
      work: '.zig-cache/mutastic',
      unit: 'Files',
      level: 'source',
      tests: '\\w+_test',
      failed: 'failed',
      function: 'function',
      code: ['test "', 'fn ', 'const ', 'pub ', '@import'],
    },
    // Decision 12: a new edition uses the generic names.
    errorNames: Object.fromEntries(contract.errorPairs.map(({ code }) => [code, code])),
    arid: {
      'mutastic:output': { reasons: ['arid: only writes output'], example: 'std.debug.print("saved {d}", .{id});' },
    },
    twins: ['A returned comparison made `true` or `false` by two operators.'],
    ids: { file: 'src/pricing.zig', from: 'total >= 100', to: 'total\n        >= // the threshold\n        100' },
    says: Object.fromEntries(slots.map((id) => [id, `Zig's way for ${id}`])),
    docs: {
      site: 'https://docs.mutastic.io/zig/',
      lint: { file: 'build.zig', has: ['missing_doc_comment'] },
      referenceBuild: { file: '.github/workflows/ci.yml', has: ['zig build docs'] },
      reference: 'https://mutastic.github.io/mutastic-zig/{version}/',
      deviations: { D3: { kind: 'pending', issue: 'https://github.com/mutastic/mutastic-zig/issues/2', target: '1.6.0' } },
    },
  };
}

/** Zig's own differences: what it deviates in, each naming only zig. */
const zigDifferences = [
  {
    id: 'Z1',
    editions: { zig: { kind: 'engine' } },
    surface: 'command line',
    summary: '`--target=TRIPLE`',
    reason: "Zig's cross-compilation targets.",
    items: ['option:--target', 'takes:*:--target'],
  },
  {
    id: 'Z2',
    editions: { zig: { kind: 'pending', issue: 'https://github.com/mutastic/mutastic-zig/issues/1', target: '1.6.0' } },
    surface: 'human output',
    summary: 'The `Arid audit` row',
    items: ['row:Arid audit'],
  },
];

/** The shipped contract with Zig added as a new edition adds itself. */
function withZig() {
  const contract = copy(shipped);
  contract.editions.zig = zigBinding(contract);
  contract.differences.push(...copy(zigDifferences));
  return contract;
}

test('the shipped contract holds', () => {
  assert.deepEqual(problems(shipped), []);
  assert.deepEqual(editions(shipped), ['java', 'rust', 'swift', 'blood']);
});

test('a new edition is a binding block and its differences, with no shared entry edited', () => {
  const contract = withZig();
  assert.deepEqual(problems(contract), []);
  for (const key of Object.keys(shipped)) {
    if (key === 'editions' || key === 'differences') continue;
    assert.deepEqual(contract[key], shipped[key], `the shared entry ${key}`);
  }
  for (const name of editions(shipped)) assert.deepEqual(contract.editions[name], shipped.editions[name], `${name}'s binding`);
  assert.deepEqual(contract.differences.slice(0, shipped.differences.length), shipped.differences, 'the differences already there');
  // Zig has every slot, its own deviations, and none of Java's, Rust's or Swift's.
  const zig = differencesOf(contract, 'zig').map((d) => d.id);
  assert.ok(zig.includes('N12') && zig.includes('Z1') && zig.includes('Z2'));
  assert.ok(!zig.includes('N2') && !zig.includes('N4') && !zig.includes('S1'), "Java's --tests-from, Rust's --unsafe and Swift's --scheme aren't Zig's");
});

test('a binding that leaves out a slot, or names what the contract lacks, fails', () => {
  const contract = withZig();
  delete contract.editions.zig.says.N12;
  contract.editions.zig.arid['mutastic:nothing-here'] = { reasons: ['arid: no'], example: 'x' };
  delete contract.editions.zig.errorNames['build-root'];
  contract.differences.push({ id: 'Z3', editions: { kotlin: { kind: 'engine' } }, surface: 'x', summary: 'x', reason: 'x' });
  const found = problems(contract);
  assert.ok(found.some((p) => p.startsWith("zig doesn't say its way for the slot N12")), found.join('\n'));
  assert.ok(found.some((p) => p.includes('mutastic:nothing-here')));
  assert.ok(found.some((p) => p.includes('errorNames has no name for build-root')));
  assert.ok(found.some((p) => p.includes("Z3 names 'kotlin'")));
});

test('a decision id used twice, or a difference citing one there is not, fails', () => {
  const contract = copy(shipped);
  const last = contract.decisions.at(-1);
  contract.decisions.push({ ...last });
  contract.differences.push({ id: 'Z9', surface: 'x', summary: 'x', reason: 'x', decision: 9999, items: [] });
  const found = problems(contract);
  assert.ok(found.includes(`the decision id ${last.id} is used twice: give the later one the next free id`), found.join('\n'));
  assert.ok(found.includes("Z9 cites decision 9999, which isn't in decisions"), found.join('\n'));
});

test('a difference id used twice fails, as two pull requests each taking the next free one would', () => {
  const contract = copy(shipped);
  const last = contract.differences.at(-1);
  contract.differences.push({ ...last });
  const found = problems(contract);
  assert.ok(found.includes(`the difference id ${last.id} is used twice: give the later one the next free id`), found.join('\n'));
});

test('no edition releases with a pending entry it has not registered', () => {
  const contract = withZig();
  assert.deepEqual(releaseProblems(contract, 'zig', '1.5.0'), []);
  assert.deepEqual(releaseProblems(contract, 'zig', '1.6.0'), [], 'a target of this release still holds');
  assert.match(releaseProblems(contract, 'zig', '1.6.1')[0], /^Z2 is pending for zig, planned for 1\.6\.0, which has gone by/);
  delete contract.differences.at(-1).editions.zig.target;
  assert.match(releaseProblems(contract, 'zig', '1.5.0')[0], /^Z2 is pending for zig and isn't registered/);
  assert.match(problems(contract).join('\n'), /Z2 is pending for zig without a target/);
  assert.match(releaseProblems(shipped, 'rust', '2.0.0')[0], /^N34 ends for rust at 2\.0\.0/);
  assert.deepEqual(releaseProblems(shipped, 'zig', '1.5.0'), ['the contract has no binding for zig']);
  assert.deepEqual(releaseProblems(shipped, 'swift', '1.5.0'), [], "Swift's pending entries are each registered for 1.5.0 or later");
});

test("an edition's docs keep a deviation only for a docs requirement, and say why one can't apply", () => {
  const contract = withZig();
  assert.deepEqual(docsProblems(contract, 'zig'), []);
  contract.editions.zig.docs.deviations.D9 = { kind: 'engine', does: 'no such thing' };
  contract.editions.zig.docs.deviations.D4 = { kind: 'engine' };
  contract.editions.zig.docs.deviations.D3.implemented = true;
  delete contract.editions.zig.docs.reference;
  assert.deepEqual(docsProblems(contract, 'zig'), [
    "D3 says zig's docs implemented it: take the deviation out instead",
    "editions.zig.docs.deviations has D9, which isn't a docs requirement",
    "D4 is kept for good for zig's docs without saying why: give it a does",
    'editions.zig.docs names no API reference, and keeps no deviation for D7: name it, or say why it has none',
  ]);
  delete contract.editions.zig.docs;
  assert.match(problems(contract).join('\n'), /editions\.zig has no docs block/);
});

test("no edition releases with a docs requirement pending past its target", () => {
  const contract = withZig();
  assert.deepEqual(releaseProblems(contract, 'zig', '1.6.0'), []);
  const found = releaseProblems(contract, 'zig', '1.6.1');
  assert.ok(found.some((problem) => /^the docs' D3 is pending for zig, planned for 1\.6\.0, which has gone by/.test(problem)), found.join('\n'));
});

test("a pin is a file of the edition's own, and the newest wins", () => {
  const root = mkdtempSync(join(tmpdir(), 'contract-pins-'));
  mkdirSync(join(root, 'contract', 'pins'), { recursive: true });
  const pin = (name, commit, position, date) =>
    writeFileSync(join(root, 'contract', 'pins', name), `${JSON.stringify({ commit: commit.repeat(40), date, position }, null, 2)}\n`);
  pin('first.json', 'a', 3, '2026-11-26T10:00:00Z');
  pin('zig-joins.json', 'b', 7, '2026-11-25T10:00:00Z');
  pin('same-place.json', 'c', 7, '2026-11-26T10:00:00Z');
  const pins = Object.fromEntries(readdirSync(join(root, 'contract', 'pins')).map((n) => [n, `{"commit":"${'d'.repeat(40)}"}`]));
  assert.throws(() => newest(pins), /needs a position/);
  assert.equal(prune(root), 'kept contract/pins/same-place.json');
  assert.deepEqual(readdirSync(join(root, 'contract', 'pins')), ['same-place.json']);
});

test("a new edition's capture is masked by its binding and compared with the reference's", () => {
  const contract = withZig();
  const m = masks(contract);
  assert.equal(mask('     Tests  3 on Zig 0.15.1 · 4 workers', m), ' tests <n> on <toolchain> · <n> worker');
  assert.equal(mask('src/pricing.zig:12:5 m855c8e3c', m), '<file> <id>');
  // Zig names its capture by the scenario (captures.json has no Zig name): Java's words, as Zig
  // would print them.
  const docs = mkdtempSync(join(tmpdir(), 'zig-docs-'));
  mkdirSync(join(docs, 'output'), { recursive: true });
  const scenarios = { samePath: [], scenarios: { 'errors-unknown-option': readMapping().scenarios['errors-unknown-option'] } };
  const java = readFileSync(new URL('../src/data/output/errors-unknown-option.ansi', import.meta.url), 'utf8');
  writeFileSync(join(docs, 'output', 'errors-unknown-option.txt'), java.replaceAll('samples/pricing', 'fixtures/pricing'));
  assert.deepEqual(captureProblems(docs, 'zig', contract, scenarios), []);
  // A Zig capture that says it otherwise fails until a difference naming zig records it.
  writeFileSync(join(docs, 'output', 'errors-unknown-option.txt'), 'mutastic: unknown option --verbose\n');
  assert.match(captureProblems(docs, 'zig', contract, scenarios)[0], /the zig capture errors-unknown-option differs from java's/);
  contract.differences.push({ id: 'Z9', editions: { zig: { kind: 'engine' } }, surface: 'errors', summary: 'x', reason: 'x', items: ['capture:errors-unknown-option'] });
  assert.deepEqual(captureProblems(docs, 'zig', contract, scenarios), []);
});

test("a pending entry an edition has implemented holds for its docs pinned before the target, not for its main", () => {
  const contract = withZig();
  const scenarios = { samePath: [], scenarios: { 'errors-unknown-option': readMapping().scenarios['errors-unknown-option'] } };
  const docs = mkdtempSync(join(tmpdir(), 'zig-docs-'));
  mkdirSync(join(docs, 'output'), { recursive: true });
  const capture = (text) => writeFileSync(join(docs, 'output', 'errors-unknown-option.txt'), text);
  const java = readFileSync(new URL('../src/data/output/errors-unknown-option.ansi', import.meta.url), 'utf8');
  const implemented = { kind: 'pending', issue: 'https://github.com/mutastic/mutastic/issues/1', target: '1.6.0', implemented: true };
  contract.differences.push({ id: 'Z9', editions: { zig: implemented }, surface: 'errors', summary: 'x', reason: 'x', items: ['capture:errors-unknown-option'] });
  assert.deepEqual(problems(contract), []);
  const check = (pinnedAt) => captureProblems(docs, 'zig', contract, scenarios, { pinnedAt });

  // Zig's 1.5.0 release, which the docs pin, still says it the old way: the entry covers it.
  capture('mutastic: unknown option --verbose\n');
  assert.deepEqual(check('1.5.0'), []);
  // Zig's main says it as the contract does now, and is held to it: the entry doesn't cover it.
  assert.match(check(undefined)[0], /the zig capture errors-unknown-option differs from java's/);
  capture(java.replaceAll('samples/pricing', 'fixtures/pricing'));
  assert.deepEqual(check(undefined), []);
  // As for any pending entry, a pinned release that already matches says so.
  assert.match(check('1.5.0')[0], /Z9 now matches for zig's capture errors-unknown-option/);
  assert.deepEqual(differencesOf(contract, 'zig').map((d) => d.id).includes('Z9'), false);
  assert.deepEqual(differencesOf(contract, 'zig', { pinnedAt: '1.5.0' }).map((d) => d.id).includes('Z9'), true);

  // Once the pin reaches the target, at the release that moves it, the entry is to come out.
  assert.deepEqual(implementedProblems(contract, 'zig', '1.5.0'), []);
  assert.deepEqual(implementedProblems(contract, 'zig', '1.6.0'), [
    "Z9 is implemented for zig, and its docs are pinned at 1.6.0, from its target 1.6.0 on: take zig out of Z9's editions, or the entry out, in public/contract/v1.json",
  ]);
  assert.deepEqual(check('1.6.0'), []);

  // Only a pending entry can be implemented.
  contract.differences.at(-1).editions.zig = { kind: 'engine', implemented: true };
  assert.deepEqual(problems(contract), ["Z9 says zig implemented it, which only a pending entry can: take implemented out"]);
});

test("each edition's work directory is masked, one that starts with a dot too, and none inside another", () => {
  const m = masks(shipped);
  assert.equal(mask('   Reports  samples/pricing/build/mutastic/mutation.json', m), ' reports <dir>/<work>/mutation.json');
  assert.equal(mask('   Reports  fixtures/pricing/target/mutastic/mutation.json', m), ' reports <dir>/<work>/mutation.json');
  assert.equal(mask('   Reports  samples/pricing/.build/mutastic/mutation.json', m), ' reports <dir>/<work>/mutation.json');
  assert.equal(mask('in my-build/mutastic and x.build/mutasticky', m), 'in my-build/mutastic and x.build/mutasticky');
});

test("a docs link is masked to its edition's section, as each edition links its own", () => {
  const m = masks(shipped);
  const line = (edition) => `= operator  mutastic/boundary · https://docs.mutastic.io/${edition}/operators/conditions/#boundary`;
  assert.equal(mask(line('rust'), m), mask(line('java'), m));
  assert.equal(mask(line('swift'), m), mask(line('java'), m));
  assert.notEqual(mask(line('guides'), m), mask(line('java'), m));
});

test("a card's starting assertion is masked, as each edition writes it in its own language", () => {
  const m = masks(shipped);
  const java = mask('      try: assertEquals(0, new Pricing().loyaltyCredit(29));', m);
  assert.equal(java, ' try: <code>');
  assert.equal(mask('      try: assert_eq!(Pricing::new().loyalty_credit(29), 0);', m), java);
  assert.equal(mask('  start with: #expect(Pricing().loyaltyCredit(total: 29) == 0)', m), ' start with: <code>');
  assert.notEqual(mask('      then: assertEquals(0, new Pricing().loyaltyCredit(29));', m), java);
});

test('a missing capture is registered only by a pending entry with a target, naming that edition', () => {
  const contract = withZig();
  const docs = mkdtempSync(join(tmpdir(), 'zig-docs-'));
  mkdirSync(join(docs, 'output'), { recursive: true });
  const scenarios = { samePath: [], scenarios: { 'errors-unknown-option': readMapping().scenarios['errors-unknown-option'] } };
  const missing = /the scenario errors-unknown-option has no capture to pair: zig errors-unknown-option/;
  assert.match(captureProblems(docs, 'zig', contract, scenarios)[0], missing);
  const waiting = { id: 'Z9', editions: { zig: { kind: 'engine' } }, surface: 'docs', summary: 'x', reason: 'x', items: ['capture:errors-unknown-option'] };
  contract.differences.push(waiting);
  assert.match(captureProblems(docs, 'zig', contract, scenarios)[0], missing, 'an engine entry leaves it failing');
  waiting.editions = { zig: { kind: 'pending', issue: 'https://github.com/mutastic/mutastic-zig/issues/2', target: '1.6.0' } };
  assert.deepEqual(captureProblems(docs, 'zig', contract, scenarios), []);
  // Once the capture comes, it's compared: the same as Java's is "now matches", as for any entry.
  const java = readFileSync(new URL('../src/data/output/errors-unknown-option.ansi', import.meta.url), 'utf8');
  writeFileSync(join(docs, 'output', 'errors-unknown-option.txt'), java.replaceAll('samples/pricing', 'fixtures/pricing'));
  assert.match(captureProblems(docs, 'zig', contract, scenarios)[0], /^Z9 now matches for zig's capture errors-unknown-option/);
});
