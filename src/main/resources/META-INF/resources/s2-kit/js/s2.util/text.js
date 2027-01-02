/**
 * S2 Kit Library
 *
 * Copyright 2020 - 2027 devers2 (이승수, Daejeon, Korea)
 * Contact: eseungsu.dev@gmail.com
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * For more information, please see the LICENSE file in the root directory.
 */
import { S2Util } from '../s2.util.js';

/*
 * s2.util.js 의 내부 조각 — 글자 처리: 조사, 바이트 길이, HTML 이스케이프, 이름 표기 변환.
 * 화면에서는 이 파일이 아니라 s2.util.js 의 S2Util 을 불러 쓴다(이 파일은 s2.util.js 가 S2Util 에 합친다).
 * S2Util 은 함수가 불릴 때만 쓴다: 이 파일이 실행되는 시점에는 아직 만들어지지 않았다.
 */

/** Entities for S2Util.escapeHtml | escapeHtml 용 엔티티 */
const HTML_ESCAPES = {
  '&': '&amp;',
  '<': '&lt;',
  '>': '&gt;',
  '"': '&quot;',
  "'": '&#39;',
  '/': '&#x2F;',
  '`': '&#x60;',
  '=': '&#x3D;'
};

/** Entities for S2Util.unescapeHtml | HTML_ESCAPES의 키와 값을 반전하여 자동 생성 */
const HTML_UNESCAPES = Object.fromEntries(
  Object.entries(HTML_ESCAPES).map(([char, entity]) => [entity, char])
);

/** HTML escape regex patterns | escape/unescape 용 사전 컴파일 정규식 */
const REGEX_ESCAPE_BASIC = /[&<>"']/g;
const REGEX_ESCAPE_STRICT = /[&<>"'`=/]/g;
const REGEX_UNESCAPE = new RegExp(Object.values(HTML_ESCAPES).join('|'), 'g');

/**
 * 조사 규칙 룩업 맵. Java S2StringUtil의 JOSA_RULES와 동일.
 * batchim: 받침 있을 때 조사, noBatchim: 받침 없을 때 조사,
 * rieulSpecial: ㄹ 받침 예외 적용 여부, dualForm: 판별 불가 시 병기형
 */
const JOSA_RULES = (() => {
  const r = (b, n, rieul, dual) => ({
    batchim: b,
    noBatchim: n,
    rieulSpecial: !!rieul,
    dualForm: dual
  });
  const rules = {};
  let rule;

  rule = r('을', '를', false, '을(를)');
  rules['을'] = rule;
  rules['를'] = rule;
  rule = r('이', '가', false, '이(가)');
  rules['이'] = rule;
  rules['가'] = rule;
  rule = r('은', '는', false, '은(는)');
  rules['은'] = rule;
  rules['는'] = rule;
  rule = r('과', '와', false, '과(와)');
  rules['과'] = rule;
  rules['와'] = rule;
  rule = r('으로', '로', true, '(으)로');
  rules['으로'] = rule;
  rules['로'] = rule;
  rule = r('으로부터', '로부터', true, '(으)로부터');
  rules['으로부터'] = rule;
  rules['로부터'] = rule;
  rule = r('이나', '나', false, '(이)나');
  rules['이나'] = rule;
  rules['나'] = rule;
  rule = r('이란', '란', false, '(이)란');
  rules['이란'] = rule;
  rules['란'] = rule;
  rule = r('아', '야', false, '아(야)');
  rules['아'] = rule;
  rules['야'] = rule;
  rule = r('이어', '여', false, '이어(여)');
  rules['이어'] = rule;
  rules['여'] = rule;
  rule = r('이에', '예', false, '이에(예)');
  rules['이에'] = rule;
  rules['예'] = rule;
  rule = r('이며', '며', false, '(이)며');
  rules['이며'] = rule;
  rules['며'] = rule;
  rule = r('이든', '든', false, '(이)든');
  rules['이든'] = rule;
  rules['든'] = rule;
  rule = r('이라', '라', false, '(이)라');
  rules['이라'] = rule;
  rules['라'] = rule;
  rule = r('이라고', '라고', false, '(이)라고');
  rules['이라고'] = rule;
  rules['라고'] = rule;
  rule = r('이랑', '랑', false, '(이)랑');
  rules['이랑'] = rule;
  rules['랑'] = rule;
  rule = r('의', '의', false, '의');
  rules['의'] = rule;

  return Object.freeze(rules);
})();

/**
 * 빗금으로 적은 조사 쌍('이/가', '로/으로')의 규칙. 빗금이 없으면 undefined.
 * 표에 없는 쌍은 '이'·'으' 가 더 붙은 쪽을 받침 뒤의 형태로 본다(이라는/라는, 으로서/로서).
 */
const pairRule = (josa) => {
  const slashIdx = josa.indexOf('/');
  if (slashIdx === -1) return undefined;
  const first = josa.substring(0, slashIdx);
  const second = josa.substring(slashIdx + 1);
  const known = JOSA_RULES[first];
  if (known && known === JOSA_RULES[second]) return known;

  const firstIsBatchim = first.endsWith(second) || (!second.endsWith(first) && S2Util.hasBatchim(first));
  const batchim = firstIsBatchim ? first : second;
  return {
    batchim,
    noBatchim: firstIsBatchim ? second : first,
    rieulSpecial: batchim.startsWith('으'),
    dualForm: josa
  };
};

/*
 * 영어로 끝나는 말의 읽는 소리를 철자로 짐작하는 표. Java S2StringUtil 과 같아야 한다(사례: src/test/resources/josa-cases.json).
 */

/** 철자로 짐작하면 틀리는 흔한 낱말 → 한글로 읽은 끝 글자. 대문자(APP)도 글자 이름이 아니라 낱말로 읽는다 */
const ENGLISH_IRREGULARS = new Map([
  ['app', '앱'],
  ['web', '웹'],
  ['up', '업'],
  ['talk', '톡'],
  ['template', '릿'],
  ['check', '크'],
  ['hub', '브'],
  ['github', '브'],
  ['bit', '트'],
  ['theme', '마'],
  ['zip', '집'],
  ['net', '넷'],
  ['ldap', '댑'],
  ['jar', '자'],
  ['war', '워'],
  ['big', '빅'],
  ['bag', '백'],
  ['postech', '텍'],
  ['kitech', '텍']
]);

/** 숫자 뒤에서 이름으로 읽는 단위: 그램(5kg, 그룹 1), 미터(30cm), 리터(500mL) */
const METRIC_UNIT = /[0-9] ?[ckmn\u00B5\u03BC]?(?:(g)|m|[lL])$/;

/** 네 글자 이하 대문자라도 약어가 아니라 낱말로 읽는 철자: NAME, FILE, TYPE, USER */
const UPPERCASE_WORD = /(?:[aeiouy][lmn]e|type|..[eo]r)$/;

/**
 * 한글로 적을 때 받침('ㄹ' 제외)이 되는 끝소리: team·phone·spring·climb, block·book·layout·prototype, tab·music·map, chat·tiktok.
 * 끝의 t·k 앞에 모음이 둘이면 받침이 없다(sheet → 시트). 뒤돌아보기((?<!…))는 사파리 16.4 부터라 앞 글자를 직접 맞춘다.
 */
const ENGLISH_BATCHIM = /(?:[mn]e?|ng|mb|ck|ook|out|type|[aeiou](?:b|c|pp?)|(?:^|[^aeiou])[aeiou](?:tt?|k))$/;

const isUpperEnglish = (char) => char >= 'A' && char <= 'Z';
const isEnglish = (char) => (char >= 'a' && char <= 'z') || isUpperEnglish(char);

/**
 * 영문자로 끝나는 말을 한글로 읽은 끝 글자를 철자로 짐작한다. 받침 유무와 'ㄹ' 여부만 쓰이므로, 낱말마다의 실제 글자 대신
 * 끝소리의 종류가 같은 글자(받침 없음 '이', 'ㄹ' '엘', 그 밖의 받침 '엔')를 돌려준다.
 */
const guessEnglishReading = (word) => {
  const unit = METRIC_UNIT.exec(word);
  if (unit) return unit[1] ? '램' : '터';

  // 마지막 낱말만 본다: myAPI → API, documentId → Id, e-mail → mail
  let start = word.length - 1;
  const upper = isUpperEnglish(word[start]);
  while (start > 0 && isEnglish(word[start - 1]) && isUpperEnglish(word[start - 1]) === upper) start--;
  if (!upper && start > 0 && isUpperEnglish(word[start - 1])) start--;
  const last = word.substring(start).toLowerCase();

  const irregular = ENGLISH_IRREGULARS.get(last);
  if (irregular) return irregular;

  // 글자 이름으로 읽는 말: 두 글자 이하(ID, js), 네 글자 이하 대문자(API, HTML), 모음이 없는 말(pdf)
  if (last.length <= 2 || (upper && last.length <= 4 && !UPPERCASE_WORD.test(last)) || !/[aeiouy]/.test(last)) {
    if (/[lr]$/.test(last)) return '엘'; // 엘, 알
    return /[mn]$/.test(last) ? '엔' : '이'; // 엠, 엔
  }

  if (/le?$/.test(last)) return '엘'; // email, file
  return ENGLISH_BATCHIM.test(last) ? '엔' : '이';
};

/** 낱말 끝 글자의 정보 (조사를 고를 때 쓴다) */
const lastCharOf = (word, trimmedWord, guessEnglish) => {
  let char = word.charAt(word.length - 1);
  // 끝소리가 같은 한글로 바꿔, 받침과 'ㄹ' 예외를 한글과 똑같이 판별한다
  if (guessEnglish && isEnglish(char)) char = guessEnglishReading(word);
  else if (guessEnglish && char === '%') char = '트'; // 퍼센트로 읽든 프로로 읽든 받침이 없다
  const charCode = char.charCodeAt(0);
  return {
    char,
    charCode,
    isKorean: charCode >= 0xac00 && charCode <= 0xd7a3,
    isNumber: char >= '0' && char <= '9',
    trimmedWord
  };
};

export const textPart = {
  _JOSA_RULES: JOSA_RULES,

  /**
   * 조사 선택의 사이트 전체 기본값. 시작할 때 한 번 바꾼다. 호출에 적은 값이 우선한다.
   * guessEnglish: 영어나 % 로 끝나는 말 뒤의 조사도 읽는 소리를 철자로 짐작해 고를지(기본 false → 병기형 'API은(는)').
   * 짐작이라 외래어 100개 중 3개쯤 틀린다. 서버 문구는 따로 켠다: Java S2StringUtil.setGuessEnglishJosa(true).
   *
   * @example
   * S2Util.josaDefaults.guessEnglish = true; // 'API는', 'URL은', 'Google로', '100%는'
   */
  josaDefaults: { guessEnglish: false },

  /**
   * 조사 결합을 위해 기준이 되는 마지막 음절/문자를 추출한다.
   *
   * [국립국어원 어문 규범 및 문장부호 처리 원칙]
   * 1. 앞뒤 공백을 trim 처리한다.
   *
   * 2. 닫는 인용부호로 끝나는 경우:
   *    - 대상: 큰따옴표(" ”), 작은따옴표(' ’), 홑낫표(「」), 겹낫표(『』), 홑화살괄호(〈〉, <>), 겹화살괄호(《》)
   *    - 원리: 인용부호는 대화, 인용구뿐만 아니라 책의 제목, 법률/규정명, 소제목, 고유명사, 강조어를 감쌉니다.
   *      문법적으로 부호 내부의 내용 전체가 하나의 주된 체언(단어/명사구)으로 기능하므로,
   *      부호 바깥이 아닌 '부호 내부의 마지막 글자'의 받침을 기준으로 조사를 결정합니다.
   *      (예: "수박"을, '사과'를, 「개인정보 처리방침」을, 『연구 가이드』를, 〈프로젝트 계획서〉를, 《삼국유사》를)
   *
   * 3. 닫는 괄호로 끝나는 경우:
   *    - 대상: 소괄호((), （）), 대괄호([], ［］), 중괄호({}, ｛｝), 렌티큘러 괄호(【】), 귀괄호(〔〕)
   *    - 원리: 괄호는 앞말에 대한 부가·보충 설명을 덧붙이는 부호입니다.
   *      국립국어원 문법 규범에 따라 문장의 주된 뼈대가 되는 핵심 체언은 괄호 안의 부연 설명이 아니라
   *      '괄호 앞의 본말(주요 명사)'입니다. 따라서 1순위로 '괄호 앞 단어의 마지막 글자'를 기준으로 조사를 결정합니다.
   *      (괄호 생략 검증: 괄호 부분을 통째로 들어내도 문장이 문법적으로 성립해야 함.
   *       예: "수임인(이승수)을" → "수임인을"[O] vs "수임인(이승수)를" → "수임인를"[X 비문]
   *       예: "프로젝트 명(영어)을" → "프로젝트 명을"[O], "사용자(홍길동)를" → "사용자를"[O])
   *    - 예외: 괄호 앞 단어가 전혀 없는 경우 (예: "[공지사항]", "(안내)", "(주)")
   *      문자열 자체가 괄호로 시작할 때는 괄호 안의 내용이 주된 명사이므로 예외적으로 '괄호 내부의 마지막 글자'를 기준으로 판별합니다.
   *      (예: "[공지사항]이", "[안내]가", "(작성 중)을")
   *
   * 4. 일반 단어인 경우: 마지막 글자 기준
   *
   * @param {string} text 확인할 문자열
   * @param {boolean} [guessEnglish = false] 영어·% 를 읽는 소리가 같은 한글로 바꿀지
   * @returns {object|null} { char, charCode, isKorean, isNumber, trimmedWord }
   */
  _resolveTargetChar(text, guessEnglish = false) {
    if (!text || typeof text !== 'string' || !text.trim()) return null;
    const trimmed = text.trim();
    const lastCh = trimmed.charAt(trimmed.length - 1);

    let isQuote = false;
    let openIdx = -1;

    switch (lastCh) {
      // === 인용부호 (Quotes / Title Marks) ===
      // 내용 전체가 하나의 고유명사/작품명/강조어이므로 '부호 안쪽의 마지막 글자' 기준
      case '"':
      case '\u201D': // ”
        isQuote = true;
        openIdx = Math.max(
          trimmed.lastIndexOf('"', trimmed.length - 2),
          trimmed.lastIndexOf('\u201C') // “
        );
        break;
      case "'":
      case '\u2019': // ’
        isQuote = true;
        openIdx = Math.max(
          trimmed.lastIndexOf("'", trimmed.length - 2),
          trimmed.lastIndexOf('\u2018') // ‘
        );
        break;
      case '\u300D': // 」
        isQuote = true;
        openIdx = trimmed.lastIndexOf('\u300C'); // 「
        break;
      case '\u300F': // 』
        isQuote = true;
        openIdx = trimmed.lastIndexOf('\u300E'); // 『
        break;
      case '\u3009': // 〉
        isQuote = true;
        openIdx = trimmed.lastIndexOf('\u3008'); // 〈
        break;
      case '>':
        isQuote = true;
        openIdx = trimmed.lastIndexOf('<');
        break;
      case '\u300B': // 》
        isQuote = true;
        openIdx = trimmed.lastIndexOf('\u300A'); // 《
        break;

      // === 괄호부호 (Parentheses / Brackets) ===
      // 앞말에 대한 부가 설명이므로 '괄호 앞 본말' 기준 (단, 앞말 없을 때만 안쪽 기준)
      case ')':
      case '\uFF09': // ）
        openIdx = Math.max(trimmed.lastIndexOf('('), trimmed.lastIndexOf('\uFF08'));
        break;
      case ']':
      case '\uFF3D': // ］
        openIdx = Math.max(trimmed.lastIndexOf('['), trimmed.lastIndexOf('\uFF3B'));
        break;
      case '}':
      case '\uFF5D': // ｝
        openIdx = Math.max(trimmed.lastIndexOf('{'), trimmed.lastIndexOf('\uFF5B'));
        break;
      case '\u3011': // 】
        openIdx = trimmed.lastIndexOf('\u3010'); // 【
        break;
      case '\u3015': // 〕
        openIdx = trimmed.lastIndexOf('\u3014'); // 〔
        break;
      default:
        break;
    }

    if (openIdx !== -1 && openIdx < trimmed.length - 1) {
      const inside = trimmed.substring(openIdx + 1, trimmed.length - 1).trim();
      const before = trimmed.substring(0, openIdx).trim();

      // 인용부호: 부호 안쪽의 마지막 글자 우선 (안이 비었으면 앞말 검사)
      // 괄호부호: 괄호 앞의 본말 우선 (앞말 없을 때만 안쪽 글자 검사)
      const word = isQuote ? inside || before : before || inside;
      if (word) return lastCharOf(word, trimmed, guessEnglish);
    }

    // 일반 단어
    return lastCharOf(trimmed, trimmed, guessEnglish);
  },

  hasBatchim(text) {
    const target = S2Util._resolveTargetChar(text);
    if (!target || (!target.isKorean && !target.isNumber)) return false;
    if (target.isKorean) return (target.charCode - 0xac00) % 28 > 0;
    if (target.isNumber) return '013678'.indexOf(target.char) !== -1;
    return false;
  },

  /**
   * 단어 뒤에 붙을 한국어 조사를 마지막 글자의 받침 유무에 따라 자동으로 완성하여 결합한다.
   * Java S2StringUtil.appendJosa()와 동일한 로직의 JavaScript 포팅.
   *
   * @param {string} word 대상 단어
   * @param {string} josa 적용할 조사. 하나만 적어도 되고('이'), 쌍으로 적어도 된다('이/가')
   * @param {boolean} [guessEnglish = josaDefaults.guessEnglish] 영어·% 뒤의 조사도 고를지. false 면 병기형('API은(는)')
   * @returns {string} 조사가 결합된 문자열
   */
  appendJosa(word, josa, guessEnglish = S2Util.josaDefaults.guessEnglish) {
    if (
      !word ||
      typeof word !== 'string' ||
      !word.trim() ||
      !josa ||
      typeof josa !== 'string' ||
      !josa.trim()
    ) {
      return word;
    }

    const target = S2Util._resolveTargetChar(word, guessEnglish);
    const trimmed = target ? target.trimmedWord : word.trim();
    const rule = JOSA_RULES[josa] ?? pairRule(josa);

    if (target && (target.isKorean || target.isNumber)) {
      const wordHasBatchim = target.isKorean
        ? (target.charCode - 0xac00) % 28 > 0
        : '013678'.indexOf(target.char) !== -1;

      if (rule) {
        let targetJosa = wordHasBatchim ? rule.batchim : rule.noBatchim;

        if (rule.rieulSpecial && wordHasBatchim) {
          const isRieul = target.isKorean
            ? (target.charCode - 0xac00) % 28 === 8
            : target.char === '1' || target.char === '7' || target.char === '8';
          if (isRieul) {
            targetJosa = rule.noBatchim;
          }
        }

        return trimmed + targetJosa;
      }

      return trimmed + josa;
    }

    // 판별 불가(영문/특수문자 등): 대괄호 없이 단어 뒤에 바로 병기형 결합
    const dualForm = rule ? rule.dualForm : josa;
    return trimmed + dualForm;
  },

  /**
   * 메시지 템플릿의 인덱스({0}) 및 조사 자동 완성 구문({0|이}, {0|을}, {0|은}, {0|로} 등)을 분석하여 값을 치환한다.
   * Java S2StringUtil.formatMessage()의 JavaScript 포팅.
   *
   * 이 호출만 영어 뒤의 조사를 고를지 정하려면 true·false 를 맨 앞에 적는다: formatMessage(true, '{0|로} 로그인', 'Google').
   *
   * @param {string} template 템플릿 문자열
   * @param {...*} args 치환할 인자들
   * @returns {string} 치환된 문자열
   */
  formatMessage(template, ...args) {
    let guessEnglish; // undefined 면 appendJosa 가 기본값을 쓴다
    if (typeof template === 'boolean') {
      guessEnglish = template;
      template = args.shift();
    }
    if (!template || typeof template !== 'string' || args.length === 0) {
      return template;
    }
    return template.replace(/\{(\d+)(?:\|([^}]+))?\}/g, (match, indexStr, josaPattern) => {
      const index = parseInt(indexStr, 10);
      if (index >= args.length) return match;
      const value = args[index] == null ? '' : String(args[index]);
      if (josaPattern && josaPattern.trim()) {
        return S2Util.appendJosa(value, josaPattern.trim(), guessEnglish);
      }
      return value;
    });
  },

  replaceJosa(template, ...args) {
    return S2Util.formatMessage(template, ...args);
  },

  /**
   * 문자열의 바이트 수를 센다.
   *
   * @param {string} value - 셀 문자열
   * @param {'EUC-KR'|'UTF-8'} [charset = S2Util.byteCharset] - 계산 방식 ('EUC-KR': ASCII 밖 2바이트, 'UTF-8': 실제 UTF-8 길이)
   * @returns {number} 바이트 수
   *
   * @example
   * S2Util.byteLength('가a', 'UTF-8');  // 4
   * S2Util.byteLength('가a', 'EUC-KR'); // 3
   */
  byteLength(value, charset = S2Util.byteCharset) {
    let bytes = 0;
    for (const ch of String(value ?? '')) {
      bytes += S2Util._charBytes(ch.codePointAt(0), charset);
    }
    return bytes;
  },

  /**
   * 문자열을 바이트 수 안에서 자른다. 글자 중간(서로게이트 쌍 포함)에서 자르지 않는다.
   *
   * @param {string} value - 자를 문자열
   * @param {number} maxBytes - 최대 바이트 수
   * @param {'EUC-KR'|'UTF-8'} [charset = S2Util.byteCharset] - 계산 방식
   * @returns {string} 잘린 문자열 (넘지 않으면 그대로)
   *
   * @example
   * S2Util.truncateBytes('가나다', 7, 'UTF-8'); // '가나'
   */
  truncateBytes(value, maxBytes, charset = S2Util.byteCharset) {
    const text = String(value ?? '');
    let bytes = 0;
    let end = 0;
    for (const ch of text) {
      bytes += S2Util._charBytes(ch.codePointAt(0), charset);
      if (bytes > maxBytes) {
        return text.slice(0, end);
      }
      end += ch.length;
    }
    return text;
  },

  /**
   * @private
   * 한 글자(코드 포인트)의 바이트 수.
   */
  _charBytes(codePoint, charset) {
    if (String(charset).toUpperCase().replace('_', '-') === 'UTF-8') {
      if (codePoint < 0x80) return 1;
      if (codePoint < 0x800) return 2;
      if (codePoint < 0x10000) return 3;
      return 4;
    }
    return codePoint > 127 ? 2 : 1;
  },
  /**
   * HTML 특수문자를 엔티티로 변환한다. 신뢰할 수 없는 값을 HTML 문자열에 넣을 때 사용한다.
   * 기본적으로 일반적인 XSS 공격을 방어하는 5개 특수문자(&, <, >, ", ')를 변환하며,
   * strict 가 true 인 경우 속성값/템플릿 리터럴 주입 방어를 위한 /, `, = 까지 포함하여 총 8개 문자를 변환한다.
   *
   * @param {*} value - 이스케이프할 값 (null/undefined 는 빈 문자열)
   * @param {boolean} [strict = false] - true 이면 슬래시(/), 백틱(`), 등호(=)까지 포함하여 엄격하게 변환
   * @returns {string} 이스케이프된 문자열
   *
   * @example
   * S2Util.escapeHtml('<img src="x" onerror="alert(1)">'); // → '&lt;img src=&quot;x&quot; onerror=&quot;alert(1)&quot;&gt;'
   * S2Util.escapeHtml('a / b = c', true); // → 'a &#x2F; b &#x3D; c'
   */
  escapeHtml(value, strict = false) {
    if (value === null || value === undefined) {
      return '';
    }
    const regex = strict ? REGEX_ESCAPE_STRICT : REGEX_ESCAPE_BASIC;
    return String(value).replace(regex, (ch) => HTML_ESCAPES[ch]);
  },
  /**
   * HTML 엔티티를 특수문자로 역변환한다.
   *
   * @param {*} value - 역변환할 값 (null/undefined 는 빈 문자열)
   * @returns {string} 역변환된 문자열
   *
   * @example
   * S2Util.unescapeHtml('&lt;img&gt;'); // → '<img>'
   * S2Util.unescapeHtml('a &#x2F; b &#x3D; c'); // → 'a / b = c'
   */
  unescapeHtml(value) {
    if (value === null || value === undefined) {
      return '';
    }
    return String(value).replace(REGEX_UNESCAPE, (entity) => HTML_UNESCAPES[entity]);
  },
  /**
   * 주어진 숫자에 천 단위 구분 기호(쉼표)를 추가하여 문자열로 반환한다. 소수부에는 넣지 않으며, null·undefined 는 빈 문자열이다.
   *
   * @param {number|string} number - 쉼표를 추가할 숫자 또는 숫자형 문자열.
   * @returns {string} - 쉼표가 추가된 문자열.
   */
  comma(number) {
    if (number === null || number === undefined) {
      return '';
    }
    return number
      .toString()
      .replace(/(\.\d+)|\B(?=(\d{3})+(?!\d))/g, (match, fraction) => fraction || ',');
  },
  /**
   * @private
   * 문자열의 첫 글자를 대문자로 변환하고 나머지는 소문자로 유지한다.
   * @param {string} part 변환할 문자열 부분
   * @returns {string} 첫 글자가 대문자인 문자열
   */
  _capitalizeFirstLetter(part) {
    if (!part) return '';
    // toLowerCase()를 붙여서 단어가 "HeLlO"일 경우 "Hello"가 되도록 변경한다.
    return part.charAt(0).toUpperCase() + part.slice(1).toLowerCase();
  },
  /**
   * 입력 문자열을 PascalCase 형식으로 변환한다. (모든 단어의 첫 글자를 대문자로)
   * 예: "hello_world", "helloWorld", "hello-world" → "HelloWorld"
   *
   * @param {string} input 변환할 문자열
   * @returns {string} PascalCase 문자열. 입력이 null 또는 빈 문자열이면 빈 문자열 반환
   */
  toPascalCase(input) {
    if (!input || typeof input !== 'string' || !input.trim()) {
      return '';
    }

    // 1. camelCase 경계 처리 및 분리
    const parts = input
      .trim()
      // 소문자 뒤에 대문자가 오는 경우 사이에 공백을 삽입하여 단어를 분리
      .replace(/([a-z0-9])([A-Z])/g, '$1 $2')
      // 공백, 언더바, 하이픈 기준으로 분리
      .split(/[\s_-]+/)
      .filter((part) => part); // 빈 문자열 필터링

    // 2. 모든 단어를 _capitalizeFirstLetter 헬퍼 함수를 사용하여 변환 후 결합
    // 이때, this를 사용하여 객체 내부의 _capitalizeFirstLetter 메서드를 참조한다.
    return parts.map((part) => S2Util._capitalizeFirstLetter(part)).join('');
  },
  /**
   * 입력 문자열을 camelCase 형식으로 변환한다. (첫 단어는 소문자, 이후 단어의 첫 글자는 대문자로)
   * 예: "Hello_World", "HelloWorld", "hello-world" → "helloWorld"
   *
   * @param {string} input 변환할 문자열
   * @returns {string} camelCase 문자열. 입력이 null 또는 빈 문자열이면 빈 문자열 반환
   */
  toCamelCase(input) {
    // toPascalCase 메서드를 참조할 때도 S2Util을 사용한다.
    const pascalCase = S2Util.toPascalCase(input);

    if (!pascalCase) {
      return '';
    }

    // 첫 글자를 소문자로 변환
    return pascalCase.charAt(0).toLowerCase() + pascalCase.substring(1);
  },
  /**
   * 입력 문자열을 snake_case 형식으로 변환한다. (모두 소문자, 단어 구분은 언더스코어 '_')
   * 예: "helloWorld", "Hello-World" → "hello_world"
   *
   * @param {string} input 변환할 문자열
   * @returns {string} snake_case 문자열. 입력이 null 또는 빈 문자열이면 빈 문자열 반환
   */
  toSnakeCase(input) {
    if (!input || typeof input !== 'string' || !input.trim()) {
      return '';
    }

    return (
      input
        .trim()
        // camelCase/PascalCase 경계 처리 (대문자 앞에 언더바 삽입)
        .replace(/([a-z0-9])([A-Z])/g, '$1_$2')
        .toLowerCase()
        // 공백이나 하이픈을 언더바로 변경하고 중복 언더바 제거
        .replace(/[\s-]+/g, '_')
        .replace(/_+/g, '_')
        .replace(/^_+|_+$/g, '')
    ); // 앞뒤 언더바 제거
  },
  /**
   * 입력 문자열을 kebab-case 형식으로 변환한다. (모두 소문자, 단어 구분은 하이픈 '-')
   * 예: "helloWorld", "Hello_World" → "hello-world"
   *
   * @param {string} input 변환할 문자열
   * @returns {string} kebab-case 문자열. 입력이 null 또는 빈 문자열이면 빈 문자열 반환
   */
  toKebabCase(input) {
    if (!input || typeof input !== 'string' || !input.trim()) {
      return '';
    }

    return (
      input
        .trim()
        // camelCase/PascalCase 경계 처리 (대문자 앞에 하이픈 삽입)
        .replace(/([a-z0-9])([A-Z])/g, '$1-$2')
        .toLowerCase()
        // 공백이나 언더바를 하이픈으로 변경하고 중복 하이픈 제거
        .replace(/[\s_]+/g, '-')
        .replace(/-+/g, '-')
        .replace(/^-+|-+$/g, '')
    ); // 앞뒤 하이픈 제거
  },
  /**
   * 바이트(Byte) 값을 B, KB, MB, GB, TB, PB로 자동 변환하고 단위 정보를 반환한다.
   *
   * @param {number} bytes - 변환할 파일 크기 (바이트 단위).
   * @returns {{value: number, unit: string, formattedValue: string}}
   * - value: 변환된 숫자 값 (Number, toFixed 적용).
   * - unit: 적용된 단위 문자열 ('B', 'KB', 'MB', 'GB', 'TB', 'PB').
   * - formattedValue: 로케일(ko-KR)이 적용된 최종 표시 문자열 (String, 쉼표 포함).
   */
  formatBytes(bytes) {
    const KB_IN_BYTES = 1024;
    const MB_IN_BYTES = 1024 * KB_IN_BYTES;
    const GB_IN_BYTES = 1024 * MB_IN_BYTES;
    const TB_IN_BYTES = 1024 * GB_IN_BYTES;
    const PB_IN_BYTES = 1024 * TB_IN_BYTES;

    const FILE_SIZE_UNITS = {
      B: 'B',
      KB: 'KB',
      MB: 'MB',
      GB: 'GB',
      TB: 'TB',
      PB: 'PB'
    };

    let value;
    let unit;

    if (!bytes || bytes <= 0) {
      value = 0;
      unit = FILE_SIZE_UNITS.B;
    } else if (bytes >= PB_IN_BYTES) {
      value = parseFloat((bytes / PB_IN_BYTES).toFixed(2));
      unit = FILE_SIZE_UNITS.PB;
    } else if (bytes >= TB_IN_BYTES) {
      value = parseFloat((bytes / TB_IN_BYTES).toFixed(2));
      unit = FILE_SIZE_UNITS.TB;
    } else if (bytes >= GB_IN_BYTES) {
      value = parseFloat((bytes / GB_IN_BYTES).toFixed(2));
      unit = FILE_SIZE_UNITS.GB;
    } else if (bytes >= MB_IN_BYTES) {
      value = parseFloat((bytes / MB_IN_BYTES).toFixed(2));
      unit = FILE_SIZE_UNITS.MB;
    } else if (bytes >= KB_IN_BYTES) {
      value = parseFloat((bytes / KB_IN_BYTES).toFixed(1)); // KB는 소수점 1자리
      unit = FILE_SIZE_UNITS.KB;
    } else {
      value = bytes;
      unit = FILE_SIZE_UNITS.B;
    }

    // B 단위일 경우 소수점 없이 정수로 표시, 그 외 단위는 소수점을 포함하여 표시 (최대 2자리)
    const formattedValue = value.toLocaleString('ko-KR', {
      maximumFractionDigits: unit === FILE_SIZE_UNITS.B ? 0 : 2
    });

    return {
      value: value,
      unit: unit,
      formattedValue: formattedValue
    };
  }
};
