// The search's edition tabs, on the site as built: node --test scripts/search-tabs.test.mjs, from
// docs/ after the build. A search hit in an edition tab that isn't showing opens that tab, says
// so, and keeps the reader's edition (Search.astro). It searches and opens a result in the
// Chromium the pinned Playwright names, so another script that puts the tabs back fails it too.
// It finds its own page and word, an edition tab's word nothing showing has, so an edit to a page
// doesn't break it.
import assert from 'node:assert/strict';
import { existsSync, readFileSync, readdirSync } from 'node:fs';
import { createServer } from 'node:http';
import { extname, join, sep } from 'node:path';
import { after, before, test } from 'node:test';
import { fileURLToPath } from 'node:url';
import { chromium } from 'playwright';

const DIST = fileURLToPath(new URL('../dist/', import.meta.url));
const STORED = 'starlight-synced-tabs__edition';
const TABS = 'main starlight-tabs[data-sync-key="edition"]';
const TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript',
  '.css': 'text/css',
  '.json': 'application/json',
  '.svg': 'image/svg+xml',
  '.wasm': 'application/wasm',
};

let server;
let base;
let browser;

/** Serves dist/ as the host does: a folder's index.html, and 404.html for what isn't there. */
function serve(request, response) {
  const path = decodeURIComponent(new URL(request.url, 'http://localhost').pathname);
  const file = join(DIST, path, path.endsWith('/') ? 'index.html' : '');
  const found = file.startsWith(DIST) && existsSync(file) && !file.endsWith(sep);
  response.writeHead(found ? 200 : 404, {
    'content-type': TYPES[extname(found ? file : '.html')] ?? 'application/octet-stream',
  });
  response.end(readFileSync(found ? file : join(DIST, '404.html')));
}

/**
 * Every built page with edition tabs and the sidebar's edition switch, which keeps the same choice,
 * as the path it's served at, the shortest first.
 */
function tabbedPages() {
  const pages = readdirSync(DIST, { recursive: true })
    .filter((name) => name.endsWith(`${sep}index.html`) || name === 'index.html')
    .filter((name) => !/^v\d/.test(name))
    .filter((name) => {
      const html = readFileSync(join(DIST, name), 'utf8');
      return html.includes('data-sync-key="edition"') && html.includes('class="edition-switch');
    })
    .map((name) => `/${name.replace(/index\.html$/, '').split(sep).join('/')}`);
  return pages.sort((one, other) => one.length - other.length || one.localeCompare(other));
}

before(async () => {
  assert.ok(existsSync(join(DIST, 'pagefind')), `no site with a search index in ${DIST}: build it first`);
  server = createServer(serve);
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  base = `http://127.0.0.1:${server.address().port}`;
  browser = await chromium.launch();
});

after(async () => {
  await browser?.close();
  server?.close();
});

/** A page with `stored` kept as the reader's edition, at `path`. */
async function opened(path, stored) {
  const page = await browser.newPage();
  await page.goto(`${base}/`);
  if (stored !== undefined) await page.evaluate(([key, label]) => localStorage.setItem(key, label), [STORED, stored]);
  await page.goto(`${base}${path}`);
  return page;
}

/**
 * Words on the page as it opens that only a hidden edition tab has, and the tab showing beside
 * them: long names, which the search finds few pages for.
 */
async function hiddenWords(page) {
  return page.evaluate((tabs) => {
    const showing = document.querySelector('main').innerText.toLowerCase();
    for (const group of document.querySelectorAll(tabs)) {
      const labels = [...group.querySelectorAll(':scope > .tablist-wrapper [role="tab"]')].map((tab) =>
        tab.textContent.trim(),
      );
      const panels = [...group.querySelectorAll(':scope > [role="tabpanel"]')];
      const shown = panels.findIndex((panel) => !panel.hidden);
      const words = panels
        .filter((panel) => panel.hidden)
        .flatMap((panel) => panel.textContent.match(/\b[A-Za-z_][A-Za-z0-9_]{9,}\b/g) ?? [])
        .filter((word) => !showing.includes(word.toLowerCase()));
      // Names first, `snake_case` or `camelCase`, which few pages have.
      const named = (word) => (/_|[a-z][A-Z]/.test(word) ? 0 : 1);
      const ranked = [...new Set(words)].sort((one, other) => named(one) - named(other));
      if (ranked.length > 0) return { words: ranked, label: labels[shown] };
    }
    return { words: [], label: undefined };
  }, TABS);
}

/** A tabbed page, a word only its hidden tab has that the search finds it by, and the tab shown. */
async function aHiddenHit() {
  for (const path of tabbedPages().slice(0, 20)) {
    const page = await opened(path, undefined);
    const { words, label } = await hiddenWords(page);
    for (const word of words.slice(0, 8)) {
      const found = await page.evaluate(async ([text, at]) => {
        const pagefind = await import('/pagefind/pagefind.js');
        const { results } = await pagefind.search(text);
        const urls = await Promise.all(results.slice(0, 5).map(async (result) => (await result.data()).url));
        return urls.some((url) => url.replace(/#.*$/, '') === at);
      }, [word, path]);
      if (found) {
        await page.close();
        return { path, word, label };
      }
    }
    await page.close();
  }
  assert.fail('no tabbed page has a word only a hidden edition tab has that the search finds');
}

let hit;

test('a result whose match is in a hidden edition tab opens that tab, and says so', async () => {
  hit ??= await aHiddenHit();
  const page = await opened('/', hit.label);
  await page.click('button[data-open-modal]');
  await page.fill('.pagefind-ui__search-input', hit.word);
  const result = page.locator(`a.pagefind-ui__result-link[href="${hit.path}"]`).first();
  await result.waitFor();
  await Promise.all([page.waitForURL((url) => url.pathname === hit.path), result.click()]);
  const shown = await page.evaluate(
    ([tabs, word]) =>
      [...document.querySelectorAll(`${tabs} > [role="tabpanel"]`)].some(
        (panel) => !panel.hidden && panel.getClientRects().length > 0 && panel.textContent.includes(word),
      ),
    [TABS, hit.word],
  );
  assert.ok(shown, `${hit.word} on ${hit.path} stays in a hidden tab`);
  const note = await page.locator('.search-tab-note').textContent();
  assert.match(note, new RegExp(`where your search found it\\. Your edition is still ${hit.label}\\.$`));
  assert.equal(await page.evaluate((key) => localStorage.getItem(key), STORED), hit.label);
  await page.close();
});

test('choosing a tab after a search puts the note away', async () => {
  hit ??= await aHiddenHit();
  const page = await opened(`${hit.path}?pagefind-highlight=${hit.word.toLowerCase()}`, hit.label);
  await page.locator('.search-tab-note').waitFor({ timeout: 5000 });
  await page.locator(`${TABS} [role="tab"]`, { hasText: hit.label }).first().click();
  assert.equal(await page.locator('.search-tab-note').count(), 0);
  await page.close();
});

test('a match in the tab showing changes nothing', async () => {
  hit ??= await aHiddenHit();
  const page = await opened(hit.path, hit.label);
  const word = await page.evaluate((tabs) => {
    const panels = [...document.querySelectorAll(`${tabs} > [role="tabpanel"]`)];
    const hidden = panels.filter((panel) => panel.hidden).map((panel) => panel.textContent.toLowerCase());
    const shown = panels.find((panel) => !panel.hidden).textContent.match(/[A-Za-z]{4,}/g);
    return shown.find((word) => !hidden.some((text) => text.includes(word.toLowerCase())));
  }, TABS);
  const before = await page.evaluate((tabs) => document.querySelector(`${tabs} [aria-selected="true"]`).textContent, TABS);
  await page.goto(`${base}${hit.path}?pagefind-highlight=${word.toLowerCase()}`);
  const after = await page.evaluate((tabs) => document.querySelector(`${tabs} [aria-selected="true"]`).textContent, TABS);
  assert.equal(after, before);
  assert.equal(await page.locator('.search-tab-note').count(), 0);
  await page.close();
});
