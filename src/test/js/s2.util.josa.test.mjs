/*
 * 조사 선택이 자바(S2StringUtil.appendJosa)와 같은지 시험 (node --test). 사례 파일은 자바 시험 JosaCasesTest 와 함께 쓴다.
 */
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

import { S2Util } from '../../main/resources/META-INF/resources/s2-kit/js/s2.util.js';

const { words, englishWords, josa } = JSON.parse(readFileSync(new URL('../resources/josa-cases.json', import.meta.url), 'utf8'));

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

test('josa after English matches the cases shared with Java, only when asked', () => {
  Object.values(englishWords).forEach((group, i) => {
    for (const word of group) {
      for (const [forms, expected] of Object.entries(josa)) {
        for (const form of forms.split('/')) {
          assert.equal(S2Util.appendJosa(word, form, true), word + expected[i], `${word} + ${form}`);
          assert.equal(S2Util.appendJosa(word, form), word + expected[3], `${word} + ${form} (off)`);
        }
      }
    }
  });
});

test('josaDefaults.guessEnglish is the default, and a value passed to the call wins', () => {
  S2Util.josaDefaults.guessEnglish = true;
  try {
    assert.equal(S2Util.appendJosa('API', '은/는'), 'API는');
    assert.equal(S2Util.appendJosa('API', '은', false), 'API은(는)');
    assert.equal(S2Util.formatMessage('{0|로} 로그인', 'Google'), 'Google로 로그인');
    assert.equal(S2Util.replaceJosa('{0|은}', 'URL'), 'URL은');
    assert.equal(S2Util.formatMessage(false, '{0|은}', 'URL'), 'URL은(는)');
  } finally {
    S2Util.josaDefaults.guessEnglish = false;
  }
  assert.equal(S2Util.formatMessage('{0|은}', 'URL'), 'URL은(는)');
  assert.equal(S2Util.formatMessage(true, '{0|은} {1}', 'URL', true), 'URL은 true');
  assert.equal(S2Util.formatMessage(true, '{0|은}'), '{0|은}');
});

test('% has no batchim, other symbols and scripts keep the dual form', () => {
  assert.equal(S2Util.appendJosa('100%', '은', true), '100%는');
  assert.equal(S2Util.appendJosa('50%', '로', true), '50%로');
  assert.equal(S2Util.appendJosa('100%', '은'), '100%은(는)');
  for (const word of ['C++', '50℃', '東京', 'caf\u00E9']) {
    assert.equal(S2Util.appendJosa(word, '은', true), `${word}은(는)`);
  }
});

test('every josa in the table is in the shared cases', () => {
  const shared = Object.keys(josa).flatMap((forms) => forms.split('/'));
  assert.deepEqual(Object.keys(S2Util._JOSA_RULES).filter((form) => !shared.includes(form)), []);
});
