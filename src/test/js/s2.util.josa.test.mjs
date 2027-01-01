/*
 * 조사 선택이 자바(S2StringUtil.appendJosa)와 같은지 시험 (node --test). 사례 파일은 자바 시험 JosaCasesTest 와 함께 쓴다.
 */
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

import { S2Util } from '../../main/resources/META-INF/resources/s2-kit/js/s2.util.js';

const { words, josa } = JSON.parse(readFileSync(new URL('../resources/josa-cases.json', import.meta.url), 'utf8'));

test('josa choice matches the cases shared with Java', () => {
  Object.values(words).forEach((group, i) => {
    for (const word of group) {
      for (const [forms, expected] of Object.entries(josa)) {
        for (const form of forms.split('/')) {
          assert.equal(S2Util.appendJosa(word, form), word.trim() + expected[i], `${word} + ${form}`);
        }
      }
    }
  });
});

test('every josa in the table is in the shared cases', () => {
  const shared = Object.keys(josa).flatMap((forms) => forms.split('/'));
  assert.deepEqual(Object.keys(S2Util._JOSA_RULES).filter((form) => !shared.includes(form)), []);
});
