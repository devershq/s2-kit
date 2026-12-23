// 배포 CSS 의 겹침 순서와 "움직임 줄이기" 규칙의 순서 — 값은 소비자가 --s2-z-* 로 바꿀 수 있어야 한다
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

const cssDir = fileURLToPath(new URL('../../main/resources/META-INF/resources/s2-kit/css', import.meta.url));
const read = (name) => readFileSync(join(cssDir, name), 'utf8').replace(/\/\*[\s\S]*?\*\//g, '');
const util = read('s2.util.css');

/** z-index: var(--s2-z-이름, 기본값) 의 기본값 */
const layer = (css, name) => Number(css.match(new RegExp(`z-index:\\s*var\\(--s2-z-${name},\\s*(\\d+)\\)`))?.[1]);

test('loading covers the page and modals, and alerts and toasts stay above loading', () => {
  const [modal, loading, dialog, toast] = [
    layer(util, 'modal'), layer(read('s2.loading.css'), 'loading'), layer(util, 'dialog'), layer(util, 'toast')
  ];
  assert.ok(modal < loading && loading < dialog && dialog < toast, `${modal} < ${loading} < ${dialog} < ${toast}`);
  // 가려진 확인 창도 Enter 를 받으므로 화면의 웬만한 요소보다 위에 두고, 그 위로 올릴 자리는 조금 남긴다
  assert.ok(dialog > 999999999 && toast < 2147483647, 'near the browser maximum, with a little room above');
  assert.ok(loading > 999999999, 'loading blocks the whole page');
  assert.ok(modal <= 3000, 'date pickers and select lists opened inside a modal sit in body at 3001-99999 and must stay above it');
});

test('reduced motion turns the alert box animation off', () => {
  // 우선순위가 같으므로 뒤에 온 규칙이 이긴다
  const animated = util.indexOf('animation: s2-dialog-pop-in');
  const reduced = util.lastIndexOf('@media (prefers-reduced-motion: reduce)');
  assert.ok(animated > 0 && reduced > animated);
  assert.match(util.slice(reduced), /#confirm\.s2 > div[\s\S]*?animation: none/);
});

test('reduced motion stops the moving loading shapes but keeps them visible', () => {
  const css = read('s2.loading.css');
  const reduced = css.slice(css.lastIndexOf('@media (prefers-reduced-motion: reduce)'));
  assert.ok(css.lastIndexOf('animation: hex4') < css.length - reduced.length, 'comes after the rules it overrides');
  for (const hex of ['hex1', 'hex2', 'hex3', 'hex4']) assert.match(reduced, new RegExp(`\\.hexagon\\.${hex}\\b`));
  assert.match(reduced, /animation: none;\s*opacity: 1;/);
});
