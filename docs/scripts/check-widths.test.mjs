// The width check (scripts/check-widths.mjs): a snippet over 80 columns fails, naming its page and
// line, an edition's page's too; output over 80 and a block a marker keeps wide are listed and
// never fail.
//
//   node --test docs/scripts/check-widths.test.mjs
import assert from 'node:assert/strict';
import { mkdirSync, mkdtempSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';
import { columns, capturesOf, editionOf, fencedBlocks, LIMIT, widthsOf } from './check-widths.mjs';

const wide = 'x'.repeat(LIMIT + 1);
const fits = 'x'.repeat(LIMIT);

test('a snippet line over the limit fails, with its page and line', () => {
  const page = ['# A page', '', '```yaml', fits, wide, '```'].join('\n');
  assert.deepEqual(widthsOf('guides/a.mdx', page, () => undefined), {
    snippets: [`guides/a.mdx:5: ${LIMIT + 1} columns: ${wide}`],
    outputs: [],
    kept: [],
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
    kept: [],
  });
});

test('a marker on the line before a block keeps it wide, listed with why', () => {
  const page = ['{/* wide: it reads one line */}', '```yaml', wide, '```', '', '```yaml', wide, '```'];
  const { snippets, kept } = widthsOf('a.mdx', page.join('\n'), () => undefined);
  assert.deepEqual(kept, [`a.mdx:3: ${LIMIT + 1} columns: ${wide}\n      kept wide: it reads one line`]);
  assert.deepEqual(snippets, [`a.mdx:7: ${LIMIT + 1} columns: ${wide}`]);
});

test("an edition's Markdown keeps a block wide with its own comment", () => {
  const page = ['<!-- wide: it reads one line -->', '```yaml', wide, '```'];
  const { snippets, kept } = widthsOf('rust/a.md', page.join('\n'), () => undefined, 'rust');
  assert.deepEqual(kept, [`rust/a.md:3: ${LIMIT + 1} columns: ${wide}\n      kept wide: it reads one line`]);
  assert.deepEqual(snippets, []);
});

test("an edition's page fails too, named as the edition's", () => {
  const page = ['```rust', wide, '```'].join('\n');
  assert.deepEqual(widthsOf('rust/a.md', page, () => undefined, 'rust'), {
    snippets: [`rust/a.md:2: ${LIMIT + 1} columns: ${wide} (the rust edition's: wrap it there, then move the pin)`],
    outputs: [],
    kept: [],
  });
});

test("an edition's page is one in a folder its loader wrote", () => {
  const content = mkdtempSync(join(tmpdir(), 'widths-'));
  for (const folder of ['rust', 'guides']) mkdirSync(join(content, folder));
  writeFileSync(join(content, 'rust', '.written-by-rust-docs'), '');
  assert.equal(editionOf(content, join(content, 'rust', 'a.md')), 'rust');
  assert.equal(editionOf(content, join(content, 'guides', 'a.mdx')), undefined);
  assert.equal(editionOf(content, join(content, 'index.mdx')), undefined);
});
