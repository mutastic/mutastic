// The width check (scripts/check-widths.mjs): a snippet over 80 columns fails, naming its page and
// line; output over 80 is listed and never fails.
//
//   node --test docs/scripts/check-widths.test.mjs
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { columns, capturesOf, fencedBlocks, LIMIT, widthsOf } from './check-widths.mjs';

const wide = 'x'.repeat(LIMIT + 1);
const fits = 'x'.repeat(LIMIT);

test('a snippet line over the limit fails, with its page and line', () => {
  const page = ['# A page', '', '```yaml', fits, wide, '```'].join('\n');
  assert.deepEqual(widthsOf('guides/a.mdx', page, () => undefined), {
    snippets: [`guides/a.mdx:5: ${LIMIT + 1} columns: ${wide}`],
    outputs: [],
  });
});

test('output over the limit is listed and never fails', () => {
  for (const fence of ['```', '```text', '```ansi', '```plaintext']) {
    const { snippets, outputs } = widthsOf('a.mdx', [fence, wide, '```'].join('\n'), () => undefined);
    assert.deepEqual(snippets, [], fence);
    assert.equal(outputs.length, 1, fence);
  }
});

test("a list item's indentation and colour escapes don't count", () => {
  const page = ['1. Run it:', '', '   ```sh', `   ${fits}`, '   ```'].join('\n');
  assert.deepEqual(widthsOf('a.mdx', page, () => undefined).snippets, []);
  assert.equal(columns(`\x1b[1;31m${fits}\x1b[0m`), LIMIT);
});

test('a longer fence holds a shorter one, and only a bare fence closes it', () => {
  const blocks = fencedBlocks(['````md', '```sh', 'inner', '```', '````'].join('\n'));
  assert.equal(blocks.length, 1);
  assert.deepEqual(
    blocks[0].lines.map((line) => line.text),
    ['```sh', 'inner', '```'],
  );
});

test("a page's captures are listed, its own and its editions'", () => {
  const page = [
    "import run from '../../../data/output/run.ansi?raw';",
    '<RustOutput name="concepts/run-live" />',
    '<SwiftOutput name="running/format-brief" />',
  ].join('\n');
  assert.deepEqual(capturesOf(page), [
    'src/data/output/run.ansi',
    'src/data/rust/captures/concepts/run-live.ansi',
    'src/data/swift/captures/running/format-brief.ansi',
  ]);
  const read = (file) => (file.endsWith('run.ansi') ? `ok\n${wide}\n` : undefined);
  assert.deepEqual(widthsOf('a.mdx', page, read), {
    snippets: [],
    outputs: [`a.mdx: src/data/output/run.ansi:2: ${LIMIT + 1} columns`],
  });
});
