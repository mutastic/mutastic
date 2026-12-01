// Fails when a snippet on a docs page would need scrolling right. Starlight's code area fits about
// 80 columns on a desktop, so a line over 80 in a fenced block a page writes by hand (code,
// configuration, a command) fails, naming the page, its line and how wide it is.
//
// Output is looser: what a tool prints is shown as it prints it. A fenced block of output (`text`,
// `ansi`, `plaintext` or no language) and a capture a page shows (`<Code code={…} />` of a file in
// src/data/output/, or an edition's `<RustOutput>` or `<SwiftOutput>` when its captures are in
// src/data/<edition>/captures/) are listed when a line is over 80, and never fail.
//
//   node scripts/check-widths.mjs    every page under src/content/docs; exits 1 on a snippet
import { existsSync, readdirSync, readFileSync } from 'node:fs';
import { join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';

/** The most columns a line may take. */
export const LIMIT = 80;

/** A fenced block's languages that are output, shown as printed: listed when wide, never failed. */
const OUTPUT = new Set(['', 'text', 'ansi', 'plaintext', 'txt']);

const docs = fileURLToPath(new URL('../', import.meta.url));

/** How many columns a line takes: a column for each character, colour escapes taken out. */
export function columns(line) {
  return [...line.replace(/\x1b\[[0-9;]*m/g, '')].length;
}

/**
 * Each fenced block of a page's text: its language, whether it's output, and each line with its
 * number in the page, its indentation (the fence's, which a list item adds) taken off.
 */
export function fencedBlocks(text) {
  const blocks = [];
  let open;
  text.split('\n').forEach((line, index) => {
    const fence = line.match(/^(?<indent>\s*)(?<marks>`{3,}|~{3,})(?<info>.*)$/);
    if (open === undefined) {
      if (fence) {
        const language = fence.groups.info.trim().split(/\s+/)[0].replace(/[{}]/g, '');
        open = { ...fence.groups, language, output: OUTPUT.has(language), lines: [] };
      }
      return;
    }
    const closes =
      fence && fence.groups.marks[0] === open.marks[0] && fence.groups.marks.length >= open.marks.length
      && fence.groups.info.trim() === '';
    if (closes) {
      blocks.push(open);
      open = undefined;
      return;
    }
    const dented = line.startsWith(open.indent) ? line.slice(open.indent.length) : line.trimStart();
    open.lines.push({ number: index + 1, text: dented });
  });
  return blocks;
}

/** The captures a page shows: files of src/data/output/ it imports, and its editions' outputs. */
export function capturesOf(text) {
  const files = [...text.matchAll(/from '(?:\.\.\/)+data\/(?<file>output\/[^'?]+)(?:\?raw)?'/g)].map(
    (m) => join('src/data', m.groups.file),
  );
  for (const m of text.matchAll(/<(?<tag>Rust|Swift)Output\s+name="(?<name>[^"]+)"/g)) {
    const edition = m.groups.tag.toLowerCase();
    files.push(join('src/data', edition, 'captures', `${m.groups.name}.ansi`));
  }
  return [...new Set(files)];
}

/** What's over the limit on one page: `snippets`, which fail, and `outputs`, which are listed. */
export function widthsOf(page, text, read = (file) => (existsSync(file) ? readFileSync(file, 'utf8') : undefined)) {
  const snippets = [];
  const outputs = [];
  for (const block of fencedBlocks(text)) {
    for (const line of block.lines) {
      const wide = columns(line.text);
      if (wide > LIMIT) {
        (block.output ? outputs : snippets).push(`${page}:${line.number}: ${wide} columns: ${line.text}`);
      }
    }
  }
  for (const file of capturesOf(text)) {
    const capture = read(join(docs, file));
    capture?.split('\n').forEach((line, index) => {
      const wide = columns(line);
      if (wide > LIMIT) outputs.push(`${page}: ${file}:${index + 1}: ${wide} columns`);
    });
  }
  return { snippets, outputs };
}

function pages(dir) {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const path = join(dir, entry.name);
    if (entry.isDirectory()) return pages(path);
    return /\.mdx?$/.test(entry.name) ? [path] : [];
  });
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const content = join(docs, 'src/content/docs');
  const snippets = [];
  const outputs = [];
  for (const path of pages(content).sort()) {
    const found = widthsOf(relative(content, path), readFileSync(path, 'utf8'));
    snippets.push(...found.snippets);
    outputs.push(...found.outputs);
  }
  if (outputs.length > 0) {
    console.log(`[check-widths] ${outputs.length} lines of output over ${LIMIT} columns, shown as printed:`);
    for (const line of outputs) console.log(`  ${line}`);
  }
  if (snippets.length > 0) {
    console.error(`[check-widths] ${snippets.length} snippet lines over ${LIMIT} columns: wrap each to ${LIMIT}`);
    for (const line of snippets) console.error(`  ${line}`);
    process.exit(1);
  }
  console.log(`[check-widths] every snippet fits ${LIMIT} columns`);
}
