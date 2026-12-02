// An edition's pages, read from its repository when the site is built, and written under
// src/content/docs/<root>/ for the build to pick up: what every edition's loader shares
// (scripts/rust-docs.mjs, scripts/swift-docs.mjs). That folder is ignored by git: the pages are
// never committed here, only the loaders. Without the pages the site is built as it always is.
//
// Which docs are read: the edition's variable (MUTASTIC_RS_DOCS, MUTASTIC_SWIFT_DOCS), a docs/
// folder or `pinned`, else the release its pin names, as scripts/edition-source.mjs reads the
// edition's `docs` in EDITIONS (src/edition-pages.mjs). The pin names the release's commit, as the
// Java edition is tagged before the others, and its version, which that commit has to say.
//
// Its commands come as data, not pages: docs/commands.json, written from the edition's CLI's own
// declarations in the Java edition's shape, with each command's captured output in
// output/commands/. They're copied to src/data/<edition>/, also ignored by git, where
// src/pages/<root>/reference/[page].astro writes a page for each command, as Java's are written.
// reference/commands.md, the same declarations as a page for GitHub, is left out: a link to it
// goes to the command's, option's or environment's place on those pages.
//
// The pages are Markdown that links to each other by relative path, with every block of captured
// output kept beside them in output/. Here each link becomes the site's URL for that page, and each
// captured block is read from output/, in the colour mutastic printed it (`.ansi`; a release
// from before colour was captured has `.txt`), and shown the way the other pages show theirs. The
// page's own copy of the block is the same output without colour, for GitHub.
//
// The concepts every edition shares (the shared rows in src/edition-pages.mjs) are the site's own
// pages, written once with edition tabs. The edition's page each stands for stays in its
// repository, for GitHub, and is left out here: a link to it goes to the shared page, and the
// edition's sidebar lists the shared page in its place. The shared pages show the edition's output
// from its captures, every block in output/, copied to src/data/<edition>/captures/ (see
// components/EditionOutput.astro), and its recorded agent sessions, sessions/*.json, copied to
// src/data/<edition>/sessions/ (see components/EditionSession.astro).
import { existsSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { dirname, join, posix } from 'node:path';
import { fileURLToPath } from 'node:url';
import { awaitingOf, editionById, sharedPaths, sharedRows } from '../src/edition-table.mjs';
import { pinnedVersion, source as sourceOf } from './edition-source.mjs';

/** The commands' reference as a page for GitHub; the site writes its own from commands.json. */
const COMMANDS_PAGE = 'reference/commands.md';

/** Every Markdown page under `dir`, as paths relative to it, captured output left out. */
function pages(dir, under = '') {
  return readdirSync(join(dir, under), { withFileTypes: true }).flatMap((entry) => {
    const path = under === '' ? entry.name : `${under}/${entry.name}`;
    if (entry.isDirectory()) return path === 'output' ? [] : pages(dir, path);
    return entry.name.endsWith('.md') && path !== COMMANDS_PAGE ? [path] : [];
  });
}

/** A captured output, `output/<name>.ansi` in colour, or `.txt` in a release from before that. */
function capture(dir, name) {
  return ['ansi', 'txt'].map((kind) => join(dir, 'output', `${name}.${kind}`)).find(existsSync);
}

/**
 * The loader of the edition `id` in EDITIONS, whose sidebar is `layout`: the same groups, in the
 * same order and under the same names, as the Java edition's in astro.config.mjs, and the same
 * label wherever a page is the same topic. Each group is `[label, [[path, text], …]]`; a path is
 * the edition's page (`concepts/ids`, '' for its overview), or a shared page by its own path from
 * the site's root (`/concepts/flaky-tests`). A page the layout doesn't list, a new one in the
 * edition's repository, is still shown, under "More", until it's given its place. `leftOut` names
 * the pages of its docs/ that aren't for readers of the site, `plan.md` say, which stay on GitHub.
 */
export function editionLoader(id, layout, { leftOut = [] } = {}) {
  const edition = editionById(id);
  const name = edition.docs.loader.replace(/\.mjs$/, '');
  const target = fileURLToPath(new URL(`../src/content/docs/${edition.root}/`, import.meta.url));
  /** Where the commands' data goes: commands.json, and each command's output in output/. */
  const data = fileURLToPath(new URL(`../src/data/${id}/`, import.meta.url));
  /** Left in the folder this writes, so it never removes a folder it didn't write. */
  const MARKER = `.written-by-${name}`;
  /** Where the section's pages are served, under the site's base. */
  const SECTION = edition.root;
  const written = (dir) => `Written from ${dir} by scripts/${name}.mjs; ignored by git.\n`;
  /** Each page of the edition's a shared page stands for, `concepts/results.md`, and the shared page's path. */
  const SHARED_PAGES = new Map(
    sharedRows()
      .filter((row) => row.stands?.[id])
      .map((row) => [`${row.stands[id]}.md`, row.shared]),
  );

  /**
   * The shared pages still waiting for this edition's side (`awaiting` it on their row in
   * src/edition-pages.mjs): the pin is still the release named, and the docs being built don't
   * have the page it stands for.
   */
  function awaitingHere(known) {
    const version = pinnedVersion(id);
    return sharedRows()
      .filter((row) => awaitingOf(row).some((entry) => entry.edition === id && entry.release === version))
      .filter((row) => !known.has(row.stands?.[id] && `${row.stands[id]}.md`))
      .map((row) => row.shared);
  }

  /** The edition's docs folder to read, or undefined when there's none. */
  function source() {
    return sourceOf(id);
  }

  /**
   * Where a link into commands.md goes on the site: `#run` to run's page, `#--report` to the option
   * on the first page that has it, `#environment` and `#exit-codes` to the environment's page.
   */
  function commandsHref(anchor, commands) {
    const page = (name) => `/${SECTION}/reference/${name}/`;
    const command = commands?.commands.find((c) => c.page === anchor);
    if (command) return page(command.page);
    const option = commands?.options.find((o) => o.name === anchor);
    const first = commands?.commands.find((c) => option?.commands.includes(c.name));
    if (first) return `${page(first.page)}#${anchor.replace(/^--/, '')}`;
    if (anchor === 'environment' || anchor === 'exit-codes') return `${page('environment')}#${anchor}`;
    return page(commands?.commands[0]?.page ?? 'environment');
  }

  /** `concepts/ids.md` → `rust/concepts/ids`; `README.md` → `rust`. */
  function slug(page) {
    const path = page.replace(/\.md$/, '').replace(/(^|\/)README$/, '');
    return path === '' ? SECTION : `${SECTION}/${path}`;
  }

  /** A link's target as the site's: other pages by their URL, docs.mutastic.io by its own path. */
  function href(target, page, known, commands) {
    const site = target.match(/^https:\/\/docs\.mutastic\.io(\/.*)?$/);
    if (site) return site[1] ?? '/';
    if (/^[a-z]+:/i.test(target) || target.startsWith('#')) return target;
    const [path, anchor] = target.split('#');
    const resolved = posix.normalize(posix.join(posix.dirname(page), path));
    if (resolved === COMMANDS_PAGE && commands) return commandsHref(anchor ?? '', commands);
    if (!known.has(resolved)) return undefined; // a file in the edition's repository, not a page
    const shared = SHARED_PAGES.get(resolved);
    if (shared) return `/${shared}/${anchor ? `#${anchor}` : ''}`;
    return `/${slug(resolved)}/${anchor ? `#${anchor}` : ''}`;
  }

  /** Markdown links, rewritten; a link to anything but a page keeps only its text. */
  function links(line, page, known, commands) {
    return line.replace(/\[((?:`[^`]*`|[^\]`])*)\]\(([^)\s]+)\)/g, (_, text, target) => {
      const to = href(target, page, known, commands);
      return to === undefined ? text : `[${text}](${to})`;
    });
  }

  /** A page as the site's: its title in front matter, links and captured output as above. */
  function convert(text, page, dir, known, commands) {
    const lines = text.split('\n');
    const heading = lines.findIndex((line) => line.startsWith('# '));
    const title = heading === -1 ? page : lines[heading].slice(2).replaceAll('`', '').trim();
    if (heading !== -1) lines.splice(heading, 1);
    const out = [];
    let fence; // the fence of the code block being copied, if any
    for (let i = 0; i < lines.length; i++) {
      const line = lines[i];
      if (fence !== undefined) {
        out.push(line);
        if (line.trim() === fence) fence = undefined;
        continue;
      }
      const captured = line.match(/^<!-- output: (\S+) -->$/);
      const opens = lines[i + 1]?.match(/^(`{3,})/);
      if (captured && opens) {
        const file = capture(dir, captured[1]);
        if (file !== undefined) {
          // The copy in output/ is what mutastic printed; the block in the page is checked against it.
          const end = lines.findIndex((l, j) => j > i + 1 && l.trim() === opens[1]);
          const body = readFileSync(file, 'utf8').replace(/\n$/, '');
          const ticks = '`'.repeat(Math.max(3, ...[...body.matchAll(/`+/g)].map((m) => m[0].length + 1)));
          out.push(`${ticks}ansi`, body, ticks);
          i = end === -1 ? lines.length : end;
          continue;
        }
      }
      const open = line.match(/^\s*(`{3,}|~{3,})/);
      if (open) fence = open[1];
      out.push(links(line, page, known, commands));
    }
    const front = ['---', `title: ${JSON.stringify(title)}`, 'editUrl: false', '---', ''];
    return { title, text: front.join('\n') + out.join('\n') };
  }

  /** The pages written from commands.json, as the Java edition's sidebar lists its own. */
  function reference(commands, base) {
    if (commands === undefined) return [];
    return [
      ...commands.commands.map((command) => ({
        label: `mutastic ${command.name}`,
        link: `${base}${SECTION}/reference/${command.page}/`,
      })),
      { label: 'Environment and exit codes', link: `${base}${SECTION}/reference/environment/` },
    ];
  }

  /** The paths of the pages written from commands.json: `rust/reference/run`. */
  function commandPages(commands) {
    if (commands === undefined) return [];
    return [...commands.commands.map((command) => command.page), 'environment'].map(
      (page) => `${SECTION}/reference/${page}`,
    );
  }

  /** The shared pages the layout lists, by their path on the site: `concepts/results`. */
  function sharedListed() {
    const listed = new Set();
    for (const [, items] of layout) {
      for (const [path] of items) {
        if (path.startsWith('/')) listed.add(path.slice(1));
        else if (SHARED_PAGES.has(`${path}.md`)) listed.add(SHARED_PAGES.get(`${path}.md`));
      }
    }
    return listed;
  }

  /**
   * The shared pages (the shared rows in src/edition-pages.mjs) the edition's sidebar doesn't list.
   * A shared page is the site's own, so nothing puts it under "More" when the layout leaves it
   * out: it's only missing.
   */
  function sharedUnlisted() {
    const listed = sharedListed();
    return sharedPaths().filter((page) => !listed.has(page));
  }

  function sidebar(known, commands, base) {
    const listed = new Set();
    const groups = layout.map(([label, items]) => {
      const pages = items
        .filter(([path]) => path.startsWith('/') || known.has(path === '' ? 'README.md' : `${path}.md`))
        .map(([path, text]) => {
          if (path.startsWith('/')) return { label: text, slug: path.slice(1) };
          const page = path === '' ? 'README.md' : `${path}.md`;
          listed.add(page);
          const shared = SHARED_PAGES.get(page);
          return { label: text, slug: shared ?? (path === '' ? SECTION : `${SECTION}/${path}`) };
        });
      return { label, items: label === 'Reference' ? [...reference(commands, base), ...pages] : pages };
    });
    const rest = [...known].filter((page) => !listed.has(page) && !SHARED_PAGES.has(page)).sort();
    if (rest.length > 0) groups.push({ label: 'More', items: rest.map(slug) });
    return {
      group: { label: edition.label, items: groups.filter((group) => group.items.length > 0) },
      unplaced: rest.map(slug),
    };
  }

  /** Removes a folder an earlier build wrote, and only one this wrote. */
  function clear(folder) {
    if (!existsSync(folder)) return;
    if (!existsSync(join(folder, MARKER))) {
      throw new Error(`${folder} wasn't written by scripts/${name}.mjs; move it before building`);
    }
    rmSync(folder, { recursive: true });
  }

  /** Copies every captured output to src/data/<edition>/captures/, at its path under output/. */
  function copyCaptures(dir, under = '') {
    const from = join(dir, 'output', under);
    if (!existsSync(from)) return;
    for (const entry of readdirSync(from, { withFileTypes: true })) {
      const path = under === '' ? entry.name : `${under}/${entry.name}`;
      if (entry.isDirectory()) copyCaptures(dir, path);
      else if (/\.(ansi|txt)$/.test(entry.name)) {
        mkdirSync(dirname(join(data, 'captures', path)), { recursive: true });
        writeFileSync(join(data, 'captures', path), readFileSync(join(from, entry.name)));
      }
    }
  }

  /** Copies each recorded agent session, sessions/<name>.json, to src/data/<edition>/sessions/. */
  function copySessions(dir) {
    const from = join(dir, 'sessions');
    if (!existsSync(from)) return;
    for (const entry of readdirSync(from, { withFileTypes: true })) {
      if (!entry.isFile() || !entry.name.endsWith('.json')) continue;
      mkdirSync(join(data, 'sessions'), { recursive: true });
      writeFileSync(join(data, 'sessions', entry.name), readFileSync(join(from, entry.name)));
    }
  }

  /** Copies commands.json and each command's captured output to src/data/<edition>/, when it's there. */
  function copyCommands(dir) {
    const file = join(dir, 'commands.json');
    if (!existsSync(file)) return undefined;
    const commands = JSON.parse(readFileSync(file, 'utf8'));
    if (commands.schema !== 'mutastic.commands/v1') {
      throw new Error(`${file} is ${commands.schema}, and this site reads mutastic.commands/v1`);
    }
    mkdirSync(join(data, 'output'), { recursive: true });
    writeFileSync(join(data, 'commands.json'), JSON.stringify(commands, null, 2));
    for (const command of commands.commands) {
      const output = capture(dir, `commands/${command.page}`);
      if (output) writeFileSync(join(data, 'output', `${command.page}.ansi`), readFileSync(output));
    }
    writeFileSync(join(data, MARKER), written(dir));
    return commands;
  }

  /**
   * Writes the edition's pages under src/content/docs/<root>/, and its commands' data and captured
   * output under src/data/<edition>/, when there are any to read, and removes what an earlier
   * build wrote when there aren't. Returns the section's sidebar group, its pages' paths, any page
   * the sidebar doesn't place, any shared page it doesn't list, any shared page still waiting for
   * the edition's side, the redirects from the edition's pages a shared page stands for, and any
   * of those its docs don't have, and the folder they were read from; or undefined when there are
   * no pages. `base` is the site's, which the commands' links start with.
   */
  function editionDocs(base = '/') {
    clear(target);
    clear(data);
    const dir = source();
    if (dir === undefined || !existsSync(join(dir, 'README.md'))) return undefined;
    const known = new Set(pages(dir).filter((page) => !leftOut.includes(page)));
    const commands = copyCommands(dir);
    if (!existsSync(join(data, MARKER))) {
      mkdirSync(data, { recursive: true });
      writeFileSync(join(data, MARKER), written(dir));
    }
    copyCaptures(dir);
    copySessions(dir);
    // Read by components/EditionAwaiting.astro and EditionTabs.astro.
    const awaiting = awaitingHere(known);
    writeFileSync(join(data, 'awaiting.json'), JSON.stringify(awaiting));
    const own = [...known].filter((page) => !SHARED_PAGES.has(page));
    for (const page of own) {
      const into = join(target, page.replace(/(^|\/)README\.md$/, '$1index.md'));
      mkdirSync(dirname(into), { recursive: true });
      writeFileSync(into, convert(readFileSync(join(dir, page), 'utf8'), page, dir, known, commands).text);
    }
    writeFileSync(join(target, MARKER), written(dir));
    console.log(`[${name}] ${own.length} ${edition.label} pages${commands ? ` and ${commands.commands.length} commands` : ''} from ${dir}`);
    const { group, unplaced } = sidebar(known, commands, base);
    // An edition's page a shared page stands for has the shared page's address, should it be linked.
    const redirects = Object.fromEntries(
      [...SHARED_PAGES].filter(([page]) => known.has(page)).map(([page, site]) => [`/${slug(page)}`, `${base}${site}/`]),
    );
    return {
      sidebar: group,
      pages: new Set([...own.map(slug), ...commandPages(commands)]),
      unplaced,
      unlisted: sharedUnlisted(),
      redirects,
      shared: [...SHARED_PAGES]
        .filter(([page, site]) => !known.has(page) && !awaiting.includes(site))
        .map(([page]) => page),
      awaiting,
      dir,
    };
  }

  return { editionDocs, source, sharedUnlisted };
}
