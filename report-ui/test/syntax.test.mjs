// The page's tokenizer, run on its own: each edition's sources are coloured, Swift's as the
// others are.
//
//   node --test report-ui/test/
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { describe, test } from 'node:test';
import { fileURLToPath } from 'node:url';

const HERE = fileURLToPath(new URL('.', import.meta.url));
const ROOT = join(HERE, '..', '..');

// The script's syntax section, from its heading to the next one.
function syntax() {
  const js = readFileSync(join(HERE, '..', 'src', 'report.js'), 'utf8');
  const from = js.indexOf('// ---------- syntax ----------');
  const to = js.indexOf('// ----------', from + 1);
  assert.ok(from >= 0 && to > from, 'report.js has a syntax section');
  const dict = () => Object.create(null);
  return new Function('dict', `${js.slice(from, to)}\nreturn { KW, LEX, langOf, tokens };`)(dict);
}
const { KW, LEX, langOf, tokens } = syntax();

// The pieces of `src` in class `cls`.
function pieces(src, lang, cls) {
  return tokens(src, lang).flat().filter(([c]) => c === cls).map(([, t]) => t);
}

describe('every edition in the parity contract', () => {
  const editions = JSON.parse(readFileSync(join(ROOT, 'docs', 'public', 'contract', 'v1.json'), 'utf8')).editions;

  test('has its sources coloured', () => {
    assert.ok(Object.keys(editions).length >= 3);
    for (const [edition, { sources }] of Object.entries(editions)) {
      assert.ok(sources.extensions.length > 0, `${edition} names its source extensions`);
      for (const ext of sources.extensions) {
        const lang = langOf(`Source.${ext}`);
        assert.ok(lang, `the ${edition} edition's .${ext} files have a language`);
        assert.ok(KW[lang], `${lang} has keywords`);
        assert.ok(LEX[lang], `${lang} has a lexer`);
      }
    }
  });
});

describe('Swift', () => {
  test('is the language of a .swift file', () => {
    assert.equal(langOf('Sources/Pricing/Pricing.swift'), 'swift');
  });

  test('colours a function with guard', () => {
    const src = 'func price(_ total: Int) -> Int {\n    guard total >= 100 else { return total }\n    return total - total / 10\n}';
    assert.deepEqual(pieces(src, 'swift', 'tk-kw'), ['func', 'guard', 'else', 'return', 'return']);
    assert.deepEqual(pieces(src, 'swift', 'tk-ty'), ['Int', 'Int']);
    assert.deepEqual(pieces(src, 'swift', 'tk-num'), ['100', '10']);
  });

  test('colours a string with \\(…) in it whole, quotes inside included', () => {
    const src = 'let s = "total \\(total) for \\(name ?? "nobody")" + x';
    assert.deepEqual(pieces(src, 'swift', 'tk-str'), ['"total \\(total) for \\(name ?? "nobody")"']);
    assert.deepEqual(tokens(src, 'swift').at(-1).at(-1), ['', ' + x']);
  });

  test('colours a multi-line string on each of its lines', () => {
    const src = 'let s = """\n    one "quoted"\n    two\n    """\nlet t = 1';
    const lines = tokens(src, 'swift');
    assert.deepEqual(lines[1], [['tk-str', '    one "quoted"']]);
    assert.deepEqual(lines[3], [['tk-str', '    """']]);
    assert.deepEqual(lines[4][0], ['tk-kw', 'let']);
  });

  test('colours a raw string to its closing quote and hash', () => {
    const src = 'let r = #"a "b" \\d"# + "c"';
    assert.deepEqual(pieces(src, 'swift', 'tk-str'), ['#"a "b" \\d"#', '"c"']);
  });

  test('colours attributes, directives and macros', () => {
    const src = '@MainActor\n@Test("adds") func adds() {\n#if DEBUG\n    #expect(add(1, 2) == 3)\n#elseif os(Linux)\n#else\n#endif\n}';
    assert.deepEqual(pieces(src, 'swift', 'tk-an'), ['@MainActor', '@Test']);
    assert.deepEqual(pieces(src, 'swift', 'tk-kw'), ['func', '#if', '#elseif', '#else', '#endif']);
    assert.deepEqual(pieces(src, 'swift', 'tk-mc'), ['#expect']);
    assert.deepEqual(pieces(src, 'swift', 'tk-str'), ['"adds"']);
  });

  test('colours nested block comments whole', () => {
    const src = '/* one /* two */ still */ let x = 1_000_000';
    assert.deepEqual(pieces(src, 'swift', 'tk-com'), ['/* one /* two */ still */']);
    assert.deepEqual(pieces(src, 'swift', 'tk-num'), ['1_000_000']);
  });

  test('reads a name in backticks as a plain name', () => {
    const src = 'case `default`: return self';
    assert.deepEqual(pieces(src, 'swift', 'tk-kw'), ['case', 'return', 'self']);
    assert.match(tokens(src, 'swift')[0].filter(([c]) => c === '').map(([, t]) => t).join(''), /`default`/);
  });

  test('colours every character once, and leaves none out', () => {
    const src = 'struct Cart { var items: [Item] = []; let 🍐 = "\\u{1F350}" }\n/* open';
    assert.equal(tokens(src, 'swift').map((l) => l.map(([, t]) => t).join('')).join('\n'), src);
  });
});

describe('a language the page does not know', () => {
  test('is shown uncoloured', () => {
    assert.equal(langOf('build.gradle'), null);
    assert.deepEqual(tokens('a b', null), [[['', 'a b']]]);
  });
});

describe('Blood', () => {
  test('is the language of a .blood file', () => {
    assert.equal(langOf('pkg/shop/price.blood'), 'blood');
  });

  test('colours a function with what it needs and how it fails', () => {
    const src = 'pub fn price(total: i64) -> i64 fails { Free } {\n    if total < 1_00 { fail Free { at: 0 } }\n    return total\n}';
    assert.deepEqual(pieces(src, 'blood', 'tk-kw'), ['pub', 'fn', 'fails', 'if', 'fail', 'return']);
    assert.deepEqual(pieces(src, 'blood', 'tk-ty'), ['Free', 'Free']);
    assert.deepEqual(pieces(src, 'blood', 'tk-num'), ['1_00', '0']);
  });

  test('colours a string with ${…} in it whole, strings and braces inside included', () => {
    const src = 'let s = "a ${f("}", P { x: 1 })} $$ \\" $b" + x';
    assert.deepEqual(pieces(src, 'blood', 'tk-str'), ['"a ${f("}", P { x: 1 })} $$ \\" $b"']);
    assert.deepEqual(tokens(src, 'blood').at(-1).at(-1), ['', ' + x']);
  });

  test('leaves ${ alone in bytes and C strings, which have no holes', () => {
    const src = 'f(b"${", c"$x")';
    assert.deepEqual(pieces(src, 'blood', 'tk-str'), ['b"${"', 'c"$x"']);
  });

  test('colours block and raw strings on each of their lines', () => {
    const src = 'let s = """\n    one "quoted"\n    """\nlet r = r#"a "b"\n\\"# + \'\\n\'';
    const lines = tokens(src, 'blood');
    assert.deepEqual(lines[1], [['tk-str', '    one "quoted"']]);
    assert.deepEqual(lines[2], [['tk-str', '    """']]);
    assert.deepEqual(lines[3][0], ['tk-kw', 'let']);
    assert.deepEqual(lines[4], [['tk-str', '\\"#'], ['', ' + '], ['tk-str', "'\\n'"]]);
  });

  test('stops an unfinished string at the end of its line', () => {
    assert.deepEqual(tokens('"a ${b\nlet', 'blood'), [[['tk-str', '"a ${b']], [['tk-kw', 'let']]]);
  });

  test('colours comments, attributes and raw names', () => {
    const src = '/// Adds.\n@derive(Copy) fn r#fn() {} // a "note"\nlet a = b / c';
    assert.deepEqual(pieces(src, 'blood', 'tk-com'), ['/// Adds.', '// a "note"']);
    assert.deepEqual(pieces(src, 'blood', 'tk-an'), ['@derive']);
    assert.deepEqual(pieces(src, 'blood', 'tk-kw'), ['fn', 'let']);
  });
});
