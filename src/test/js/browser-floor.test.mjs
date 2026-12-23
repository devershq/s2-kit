// 배포 JS·CSS 가 지원 브라우저 하한(README: Chrome·Edge 80, Firefox 74, Safari 13.1)보다 늦게 나온 DOM·CSS 기능에 기대지 않는지 확인한다.
// ES2020 시험(es2020.test.mjs)은 JS 언어만 본다. 있는지 확인하고 쓰거나 없어도 괜찮은 줄은 같은 줄 주석에 "하한 예외" 와 이유를 적는다.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import { join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = fileURLToPath(new URL('../../main/resources/META-INF/resources/s2-kit', import.meta.url));

/** 정규식, 이름(처음 지원한 버전). 새로 쓰려는 기능이 하한보다 늦으면 여기에 더한다 */
const JS = [
  [/(?<!\bS2Util)\.replaceChildren\(/, 'Element#replaceChildren (Chrome 86, Firefox 78, Safari 14)'],
  [/\.requestSubmit\(/, 'form.requestSubmit (Firefox 75, Safari 16)'],
  [/\.(showPopover|hidePopover|togglePopover)\(/, 'popover (Chrome 114)'],
  [/\.checkVisibility\(/, 'Element#checkVisibility (Chrome 105)'],
  [/\.inert\b/, 'inert (Chrome 102)'],
  [/\bAbortSignal\.(timeout|any|abort)\(/, 'AbortSignal statics (Chrome 93)'],
  [/addEventListener\([^;]*\bsignal\b/, 'addEventListener signal (Chrome 90, Safari 15)'],
  [/matchMedia\([^)]*\)\s*\.addEventListener\(/, 'MediaQueryList#addEventListener (Safari 14)'],
  [/\brequestIdleCallback\(/, 'requestIdleCallback (Safari 없음)'],
  [/\bOffscreenCanvas\b/, 'OffscreenCanvas (Safari 16.4)']
];
const CSS = [
  [/(?<![\w-])(row-|column-)?gap\s*:/, 'flex gap (Chrome 84, Safari 14.1) — margin 을 쓴다'],
  [/(?<![\w-])inset(-block|-inline)?\s*:/, 'inset (Chrome 87, Safari 14.1)'],
  [/(?<![\w-])aspect-ratio\s*:/, 'aspect-ratio (Chrome 88, Safari 15)'],
  [/:(has|is|where|focus-visible)\b/, ':has·:is·:where·:focus-visible (Chrome 86 이후)'],
  [/\d(dvh|svh|lvh|cqw|cqi)\b/, 'dvh 등 새 단위 (Chrome 105 이후)'],
  [/@(layer|container|property)\b|\bcolor-mix\(/, '@layer·@container·color-mix (Chrome 85 이후)']
];

/** 주석을 빼고(줄 수는 그대로) 걸리는 줄을 "파일:줄 이름" 으로 모은다 */
const findLate = (name, text, rules) => {
  const lines = text.split('\n');
  const code = text.replace(/\/\*[\s\S]*?\*\//g, (comment) => comment.replace(/[^\n]/g, ' ')).split('\n');
  return code.flatMap((line, i) => {
    if (lines[i].includes('하한 예외')) return [];
    const plain = name.endsWith('.js') ? line.replace(/(^|[^:\\])\/\/.*$/, '$1') : line;
    return rules.filter(([re]) => re.test(plain)).map(([, feature]) => `${name}:${i + 1} ${feature}`);
  });
};
const files = (dir) => readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
  if (entry.isDirectory()) return entry.name === 'vendor' ? [] : files(join(dir, entry.name)); // 묶음은 크롬 80 에서 직접 돌려 본다(verify-legacy.mjs)
  return [join(dir, entry.name)];
});

for (const [ext, rules] of [['.js', JS], ['.css', CSS]]) {
  test(`shipped ${ext} files use nothing newer than the oldest supported browsers`, () => {
    const targets = files(root).filter((file) => file.endsWith(ext));
    assert.ok(targets.length > 0);
    assert.deepEqual(targets.flatMap((file) => findLate(relative(root, file), readFileSync(file, 'utf8'), rules)), []);
  });
}

test('the check finds late features outside comments and skips marked lines', () => {
  assert.deepEqual(findLate('x.js', '// a.replaceChildren()\nS2Util.replaceChildren(a);\nhost.replaceChildren();', JS).map((f) => f.split(' ')[0]), ['x.js:3']);
  assert.deepEqual(findLate('x.css', '/* gap: 1px */\n.a { gap: 1rem; }\n.b { gap: 1rem; } /* 하한 예외: 없어도 됨 */', CSS).map((f) => f.split(' ')[0]), ['x.css:2']);
});
