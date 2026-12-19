// The nightly docs-lag sweep's judgement, on what it would have read.
//
//   node --test docs/scripts/docs-lag.test.mjs
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { lag, report, slug, version } from './docs-lag.mjs';

const EDITIONS = {
  java: { docs: { site: 'https://docs.mutastic.io/', reference: 'https://docs.mutastic.io/reference/api/', deviations: {} } },
  rust: { docs: { site: 'https://docs.mutastic.io/rust/', reference: 'https://docs.rs/cargo-mutastic/{version}/mutastic/', deviations: {} } },
  swift: { docs: { site: 'https://docs.mutastic.io/swift/', deviations: { D7: { kind: 'engine', does: 'publishes no library' } } } },
};

const CAUGHT_UP = {
  pins: { rust: { file: 'rust-edition.json', pinned: '1.5.4' }, swift: { file: 'swift-edition.json', pinned: '1.5.5' } },
  latest: { java: 'v1.5.3', rust: 'v1.5.4', swift: 'v1.5.5' },
  editions: EDITIONS,
  serves: { 'https://docs.mutastic.io/reference/api/': true, 'https://docs.rs/cargo-mutastic/1.5.4/mutastic/': true },
};

test("a tag is its version without the v, and a repository its owner and name", () => {
  assert.equal(version('v1.5.4'), '1.5.4');
  assert.equal(slug('https://github.com/mutastic/mutastic-rs.git'), 'mutastic/mutastic-rs');
  assert.equal(slug('https://github.com/mutastic/mutastic'), 'mutastic/mutastic');
});

test('nothing lags when every pin names its latest release and every reference serves', () => {
  assert.deepEqual(lag(CAUGHT_UP), { findings: [], pending: [] });
  assert.equal(report(lag(CAUGHT_UP)), 'Nothing lags.\n');
});

test("a pin before its edition's latest release lags", () => {
  const found = lag({ ...CAUGHT_UP, latest: { ...CAUGHT_UP.latest, rust: 'v1.5.5' } });
  assert.equal(found.findings.length, 2, found.findings.join('\n'));
  assert.match(found.findings[0], /^docs\/rust-edition\.json pins rust's 1\.5\.4, but its latest release is v1\.5\.5/);
  assert.match(found.findings[1], /^rust's API reference for v1\.5\.5 doesn't serve: https:\/\/docs\.rs\/cargo-mutastic\/1\.5\.5\/mutastic\/$/);
});

test("a reference kept for good isn't asked for, and a pending one is listed, not counted", () => {
  const pending = { kind: 'pending', issue: 'https://github.com/mutastic/mutastic/issues/1', target: '1.6.0' };
  const editions = { ...EDITIONS, rust: { docs: { ...EDITIONS.rust.docs, deviations: { D7: pending } } } };
  const found = lag({ ...CAUGHT_UP, editions, serves: { 'https://docs.mutastic.io/reference/api/': true } });
  assert.deepEqual(found.findings, []);
  assert.deepEqual(found.pending, ["rust's API reference is pending in the contract for 1.6.0 (https://github.com/mutastic/mutastic/issues/1), so it isn't checked."]);
  assert.match(report(found), /^Nothing lags\.\n\nNot checked:\n\n- rust's/);
});
