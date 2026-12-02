// Fails when a snippet on a docs page would need scrolling right. Starlight's code area fits about
// 80 columns on a desktop, so a line over 80 in a fenced block a page writes by hand (code,
// configuration, a command) fails, naming the page, its line and how wide it is.
//
// Output is looser: what a tool prints is shown as it prints it. A fenced block of output (`text`,
// `ansi`, `plaintext` or no language) and a capture a page shows (`<Code code={…} />` of a file in
// src/data/output/, or an edition's `<RustOutput>` or `<SwiftOutput>` when its captures are in
// src/data/<edition>/captures/) are listed when a line is over 80, and never fail.
//
// A line that can't break, a schema's address the YAML language server reads from one line, say,
// or a test as mutastic writes it, is kept wide by a marker on the line before its block, saying
// why: `{/* wide: <why> */}`. Its lines over 80 are listed with the reason, and never fail.
//
// An edition's pages, written under src/content/docs/<root>/ from its pinned docs when the site is
// built (scripts/edition-docs.mjs, which leaves a `.written-by-*` file in the folder), can't be
// changed here: their snippets over 80 are listed, to fix in the edition's repository, and never
// fail.
//
//   node scripts/check-widths.mjs    every page under src/content/docs; exits 1 on a snippet
import { existsSync, readdirSync, readFileSync } from 'node:fs';
import { join, relative, sep } from 'node:path';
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
 * Each fenced block of a page's text: its language, whether it's output, why it's kept wide when
 * a `{/* wide: … *\/}` marker on the line before says so, and each line with its number in the
 * page, its indentation (the fence's, which a list item adds) taken off.
 */
export function fencedBlocks(text) {
  const blocks = [];
  let open;
  let previous;
  text.split('\n').forEach((line, index) => {
    const fence = line.match(/^(?<indent>\s*)(?<marks>`{3,}|~{3,})(?<info>.*)$/);
    if (open === undefined) {
      if (fence) {
        const language = fence.groups.info.trim().split(/\s+/)[0].replace(/[{}]/g, '');
        const wide = previous?.match(/^\s*\{\/\* wide: (?<why>.+?) \*\/\}\s*$/)?.groups.why;
        open = { ...fence.groups, language, output: OUTPUT.has(language), wide, lines: [] };
      }
      previous = line;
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

/**
 * What's over the limit on one page: `snippets`, which fail; `outputs` and `kept`, kept wide by a
 * marker, which are listed; and `edition`, an edition's page's snippets, listed to fix in its
 * repository. `edition` is the edition's folder when the page is one of its pages.
 */
export function widthsOf(
  page,
  text,
  read = (file) => (existsSync(file) ? readFileSync(file, 'utf8') : undefined),
  edition = undefined,
) {
  const snippets = [];
  const outputs = [];
  const kept = [];
  const pinned = [];
  for (const block of fencedBlocks(text)) {
    for (const line of block.lines) {
      const wide = columns(line.text);
      if (wide <= LIMIT) continue;
      const shown = `${page}:${line.number}: ${wide} columns: ${line.text}`;
      if (block.output) outputs.push(shown);
      else if (block.wide !== undefined) kept.push(`${shown}\n      kept wide: ${block.wide}`);
      else if (edition !== undefined) pinned.push(shown);
      else snippets.push(shown);
    }
  }
  for (const file of capturesOf(text)) {
    const capture = read(join(docs, file));
    capture?.split('\n').forEach((line, index) => {
      const wide = columns(line);
      if (wide > LIMIT) outputs.push(`${page}: ${file}:${index + 1}: ${wide} columns`);
    });
  }
  return { snippets, outputs, kept, edition: pinned };
}

/** The edition's folder a page is in, `rust`, when its loader wrote it there, or undefined. */
export function editionOf(content, path) {
  const [root] = relative(content, path).split(sep);
  const folder = join(content, root);
  if (root === relative(content, path) || !existsSync(folder)) return undefined;
  return readdirSync(folder).some((name) => name.startsWith('.written-by-')) ? root : undefined;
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
  const kept = [];
  const edition = [];
  for (const path of pages(content).sort()) {
    const page = relative(content, path);
    const found = widthsOf(page, readFileSync(path, 'utf8'), undefined, editionOf(content, path));
    snippets.push(...found.snippets);
    outputs.push(...found.outputs);
    kept.push(...found.kept);
    edition.push(...found.edition);
  }
  if (outputs.length > 0) {
    console.log(`[check-widths] ${outputs.length} lines of output over ${LIMIT} columns, shown as printed:`);
    for (const line of outputs) console.log(`  ${line}`);
  }
  if (kept.length > 0) {
    console.log(`[check-widths] ${kept.length} snippet lines over ${LIMIT} columns, kept wide by a marker:`);
    for (const line of kept) console.log(`  ${line}`);
  }
  if (edition.length > 0) {
    console.log(
      `[check-widths] ${edition.length} snippet lines over ${LIMIT} columns on an edition's pages, ` +
        "from its pinned docs: wrap them in the edition's repository, and move the pin",
    );
    for (const line of edition) console.log(`  ${line}`);
  }
  if (snippets.length > 0) {
    console.error(`[check-widths] ${snippets.length} snippet lines over ${LIMIT} columns: wrap each to ${LIMIT}`);
    for (const line of snippets) console.error(`  ${line}`);
    process.exit(1);
  }
  console.log(`[check-widths] every snippet fits ${LIMIT} columns`);
}
