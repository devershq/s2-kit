// 배포되는 CSS 의 길이는 rem — 브라우저·화면 글자 크기 설정을 따르게. px 는 3px 이하(선 굵기·미세 보정)와 같은 줄 주석에 "px 유지" 가 있는 줄만
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

const cssDir = fileURLToPath(new URL('../../main/resources/META-INF/resources/s2-kit/css', import.meta.url));

/** 주석을 빼고(줄 수는 그대로) 3px 를 넘는 px 를 "파일:줄 값" 으로 모은다 */
const findPx = (name, text) => {
  const lines = text.split('\n');
  const code = text.replace(/\/\*[\s\S]*?\*\//g, (comment) => comment.replace(/[^\n]/g, ' ')).split('\n');
  const found = [];
  code.forEach((line, i) => {
    if (lines[i].includes('px 유지')) return;
    for (const match of line.matchAll(/(?<![\w.-])(\d+(?:\.\d+)?)px\b/g)) {
      if (Number(match[1]) > 3) found.push(`${name}:${i + 1} ${match[0]}`);
    }
  });
  return found;
};

test('css lengths over 3px use rem', () => {
  const files = readdirSync(cssDir).filter((name) => name.endsWith('.css'));
  assert.ok(files.length > 0);
  const found = files.flatMap((name) => findPx(name, readFileSync(join(cssDir, name), 'utf8')));
  assert.deepEqual(found, []);
});

test('the check finds px over 3 outside comments and skips kept lines', () => {
  const sample = '/* 12px 설명 */\n.a { padding: 4px; border: 1px solid; }\n.b { width: 320px; } /* px 유지 */\n.c { margin: 0.5rem; }';
  assert.deepEqual(findPx('x.css', sample), ['x.css:2 4px']);
});
