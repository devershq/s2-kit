/**
 * S2 Kit Library
 *
 * Copyright 2020 - 2026 devers2 (이승수, Daejeon, Korea)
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
import { S2Date } from './s2.date.js';
import { hideS2Loading, showS2Loading } from './s2.loading.js';

/**
 * 템플릿 리터럴(다중 라인 문자열)에서 들여쓰기를 제거
 *
 * @returns {string} 들여쓰기가 제거된 문자열
 */
// 프로토타입 확장은 비열거(enumerable:false)로 등록하여 부작용 최소화
if (typeof String.prototype.dedent !== 'function') {
  Object.defineProperty(String.prototype, 'dedent', {
    value: function () {
      // !!s2!! this 가 문자열 객체(String Object)를 참조 하도록 정규 함수를 사용하여야 한다. (화살표 함수 사용시 this 바인딩 문제 발생)
      const lines = this.split('\n');
      const nonBlankLines = lines.filter((line) => line.trim());

      if (nonBlankLines.length === 0) {
        return this.trim();
      }

      const minIndent = Math.min(...nonBlankLines.map((line) => line.match(/^(\s*)/)[0].length));

      return lines
        .map((line) => line.slice(minIndent))
        .join('\n')
        .trim();
    },
    writable: true,
    configurable: true,
    enumerable: false
  });
}

/**
 * @fileoverview S2Util은 클라이언트 측에서 자주 사용되는 다양한 유틸리티 함수(Utility Functions)를 제공하는 라이브러리 객체이다.
 * 주로 DOM 조작, 템플릿 처리, AJAX 요청(fetch), 로컬 스토리지 관리, 푸시 알림 구독 등 웹 애플리케이션 개발에 필수적인 기능을 포함한다.
 *
 * 이 객체는 ES 모듈로 export 되어 사용된다.
 * ES2015(ES6) 이상의 환경에서 사용 가능하며 export/import 구문을 통해 모듈로서 활용할 수 있다.
 * (그에 따라 <script type="module">을 지원하지 않는 구형 브라우저(대략 2018년 5월 이전)에서는 사용이 제한될 수 있다.)
 * ※ document.querySelector('.create-article-btn')?.addEventListener('click', () => {}); 처럼 옵셔널 체이닝 연산자(?.)도 ES2020 이상에서 지원하여 사용 안함
 *
 * @version 1.0.0
 * @author devers2 (Daejeon, Korea)
 *
 * @exports S2Util
 *
 * @example
 * 1. S2Util 사용 예시:
 * <script type="module">
 *     import { S2Util } from './js/s2.util.js'; // Thymeleaf: import { S2Util } from '[[@{/js/s2.util.js}]]'
 *     S2Util.alert('Hello, S2Util!');
 *     ...
 * </script>
 *
 * 2. initializeS2DomEvents 함수와 같이 사용 예시:
 * <script type="module">
 *     import { S2Util, initializeS2DomEvents } from './js/s2.util.js';
 *     document.addEventListener('DOMContentLoaded', initializeS2DomEvents);
 *     S2Util.alert('Hello, S2Util!');
 *     ...
 * </script>
 */

// S2Util.fetch()의 예약 설정 키(CONFIG_KEYS)별 기대 타입 검증기.
// 값이 예상 타입과 명백히 다르면(예: timeout에 객체가 들어옴), 실제 데이터 필드명이 예약 키와 우연히
// 겹쳐 요청에서 제외되었을 가능성이 있다는 신호로 보고 콘솔 경고를 남긴다. (완벽한 충돌 탐지는 불가능)
const CONFIG_VALUE_VALIDATORS = {
  method: (v) => v === undefined || v === null || v === '' || typeof v === 'string',
  dataType: (v) => v === undefined || v === null || v === '' || typeof v === 'string',
  responseType: (v) => v === undefined || v === null || v === '' || typeof v === 'string',
  disableDefaultErrorHandler: (v) =>
    v === undefined ||
    v === null ||
    v === '' ||
    typeof v === 'boolean' ||
    v === 'true' ||
    v === 'false',
  showOverlay: (v) =>
    v === undefined ||
    v === null ||
    v === '' ||
    typeof v === 'boolean' ||
    v === 'true' ||
    v === 'false',
  hideLoading: (v) =>
    v === undefined ||
    v === null ||
    v === '' ||
    typeof v === 'boolean' ||
    v === 'true' ||
    v === 'false',
  ignoreStatus: (v) =>
    v === undefined ||
    v === null ||
    v === '' ||
    typeof v === 'boolean' ||
    v === 'true' ||
    v === 'false',
  timeout: (v) => v === undefined || v === null || v === '' || (typeof v !== 'object' && !isNaN(v)),
  headers: (v) => v === undefined || v === null || v === '' || (typeof v === 'object' && !Array.isArray(v))
};

// S2Util.fetch()의 responseType으로 인식되는 값 목록. 이 목록에 없는 값이 들어오면 JSON으로 처리하되 콘솔에 경고를 남긴다.
const KNOWN_RESPONSE_TYPES = ['JSON', 'BLOB', 'HTML', 'TEXT', 'ARRAY_BUFFER', 'FORM_DATA'];

/**
 * Replaces {{=key}} with the raw values as plain text (for option values and labels) | {{=key}}를 값 그대로 텍스트로 치환
 * @private
 */
const fillText = (pattern, data) =>
  pattern.replace(/{{[=-]([^}]+)}}/g, (match, key) => {
    const value = data ? data[key] : undefined;
    return value || value === 0 ? String(value) : '';
  });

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
  rule = r('의', '의', false, '의');
  rules['의'] = rule;

  return Object.freeze(rules);
})();

/** 토스트마다 창 열림·닫힘을 지켜보는 MutationObserver(S2Util._placeToast) — 토스트를 지울 때(hideToast) 끊는다 */
const TOAST_OBSERVERS = new WeakMap();
/** 토스트에서 포인터·포커스가 벗어난 뒤 다시 기다리는 최소 시간(밀리초) — 남은 시간이 거의 없어도 바로 사라지지 않게 */
const TOAST_RESUME_MIN_MS = 1500;

export const S2Util = {
  _JOSA_RULES: JOSA_RULES,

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
   * @returns {object|null} { char, charCode, isKorean, isNumber, trimmedWord }
   */
  _resolveTargetChar(text) {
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

      if (isQuote) {
        // 인용부호: 부호 안쪽의 마지막 글자 우선 (안이 비었으면 앞말 검사)
        if (inside.length > 0) {
          const insideLastChar = inside.charCodeAt(inside.length - 1);
          const insideLastCh = inside.charAt(inside.length - 1);
          const isKorean = insideLastChar >= 0xac00 && insideLastChar <= 0xd7a3;
          const isNumber = insideLastCh >= '0' && insideLastCh <= '9';
          return {
            char: insideLastCh,
            charCode: insideLastChar,
            isKorean: isKorean,
            isNumber: isNumber,
            trimmedWord: trimmed
          };
        }
        if (before.length > 0) {
          const beforeLastChar = before.charCodeAt(before.length - 1);
          const beforeLastCh = before.charAt(before.length - 1);
          const isKorean = beforeLastChar >= 0xac00 && beforeLastChar <= 0xd7a3;
          const isNumber = beforeLastCh >= '0' && beforeLastCh <= '9';
          return {
            char: beforeLastCh,
            charCode: beforeLastChar,
            isKorean: isKorean,
            isNumber: isNumber,
            trimmedWord: trimmed
          };
        }
      } else {
        // 괄호부호: 괄호 앞의 본말 우선 (앞말 없을 때만 안쪽 글자 검사)
        if (before.length > 0) {
          const beforeLastChar = before.charCodeAt(before.length - 1);
          const beforeLastCh = before.charAt(before.length - 1);
          const isKorean = beforeLastChar >= 0xac00 && beforeLastChar <= 0xd7a3;
          const isNumber = beforeLastCh >= '0' && beforeLastCh <= '9';
          return {
            char: beforeLastCh,
            charCode: beforeLastChar,
            isKorean: isKorean,
            isNumber: isNumber,
            trimmedWord: trimmed
          };
        } else if (inside.length > 0) {
          const insideLastChar = inside.charCodeAt(inside.length - 1);
          const insideLastCh = inside.charAt(inside.length - 1);
          const isKorean = insideLastChar >= 0xac00 && insideLastChar <= 0xd7a3;
          const isNumber = insideLastCh >= '0' && insideLastCh <= '9';
          return {
            char: insideLastCh,
            charCode: insideLastChar,
            isKorean: isKorean,
            isNumber: isNumber,
            trimmedWord: trimmed
          };
        }
      }
    }

    // 일반 단어
    const lastChar = trimmed.charCodeAt(trimmed.length - 1);
    const ch = trimmed.charAt(trimmed.length - 1);
    const isKorean = lastChar >= 0xac00 && lastChar <= 0xd7a3;
    const isNumber = ch >= '0' && ch <= '9';
    return {
      char: ch,
      charCode: lastChar,
      isKorean: isKorean,
      isNumber: isNumber,
      trimmedWord: trimmed
    };
  },

  /**
   * 문자에 한글 받침(종성)이 있는지 확인한다.
   * 현대 한글 유니코드(AC00~D7A3) 공식에 따라 종성 인덱스를 계산하여 판별.
   * 숫자(0~9)의 경우 받침이 있는 숫자(0,1,3,6,7,8)를 별도로 처리.
   *
   * @param {string} text 확인할 문자열
   * @returns {boolean} 받침이 있으면 true
   */
  /**
   * Content-Disposition 헤더에서 파일명을 꺼낸다. RFC 5987 의 `filename*=UTF-8''...`를 먼저 쓰고, 없으면 `filename=`을
   * 쓴다. (s2-kit 서버는 `filename="___.pdf"; filename*=UTF-8''%ED%95%9C.pdf` 처럼 ASCII 대체 이름과 함께 보내므로,
   * `filename=`을 먼저 읽으면 한글 파일명이 밑줄로 저장된다.)
   *
   * @param {string} contentDisposition - Content-Disposition 헤더 값
   * @returns {string} 파일명 (없으면 빈 문자열)
   *
   * @example
   * S2Util.getContentDispositionFilename("attachment; filename=\"__.pdf\"; filename*=UTF-8''%ED%95%9C.pdf"); // '한.pdf'
   */
  getContentDispositionFilename(contentDisposition) {
    if (!contentDisposition || typeof contentDisposition !== 'string') {
      return '';
    }
    const extended = /filename\*\s*=\s*([^']*)'[^']*'([^;]+)/i.exec(contentDisposition);
    if (extended) {
      try {
        return decodeURIComponent(extended[2].trim().replace(/^"|"$/g, ''));
      } catch {
        // 잘못된 퍼센트 인코딩이면 filename= 을 쓴다
      }
    }
    const plain = /filename\s*=\s*(?:"((?:\\.|[^"\\])*)"|([^;]*))/i.exec(contentDisposition);
    if (!plain) {
      return '';
    }
    const name = plain[1] !== undefined ? plain[1].replace(/\\(.)/g, '$1') : plain[2].trim();
    try {
      // 퍼센트 인코딩한 이름을 filename= 에 넣는 서버도 있어 풀어 본다 (예전 동작 유지)
      return decodeURIComponent(name);
    } catch {
      return name;
    }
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
   * @param {string} josa 적용할 조사
   * @returns {string} 조사가 결합된 문자열
   */
  appendJosa(word, josa) {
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

    const target = S2Util._resolveTargetChar(word);
    const trimmed = target ? target.trimmedWord : word.trim();
    const rule = JOSA_RULES[josa];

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

      const slashIdx = josa.indexOf('/');
      if (slashIdx !== -1) {
        const first = josa.substring(0, slashIdx);
        const second = josa.substring(slashIdx + 1);
        const firstHasBatchim = S2Util.hasBatchim(first);
        const picked = wordHasBatchim
          ? firstHasBatchim
            ? first
            : second
          : firstHasBatchim
            ? second
            : first;
        return trimmed + picked;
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
   * @param {string} template 템플릿 문자열
   * @param {...*} args 치환할 인자들
   * @returns {string} 치환된 문자열
   */
  formatMessage(template, ...args) {
    if (!template || typeof template !== 'string' || args.length === 0) {
      return template;
    }
    return template.replace(/\{(\d+)(?:\|([^}]+))?\}/g, (match, indexStr, josaPattern) => {
      const index = parseInt(indexStr, 10);
      if (index >= args.length) return match;
      const value = args[index] == null ? '' : String(args[index]);
      if (josaPattern && josaPattern.trim()) {
        return S2Util.appendJosa(value, josaPattern.trim());
      }
      return value;
    });
  },

  replaceJosa(template, ...args) {
    return S2Util.formatMessage(template, ...args);
  },
  /**
   * S2Util 내부 디버그 로그(예: fetch 요청 시작/종료 시각) 출력 여부.
   * 기본값은 false이며, 운영 환경 콘솔을 깨끗하게 유지한다. 필요할 때만 true로 켜서 사용한다.
   *
   * @example
   * S2Util.debug = true; // 이후 S2Util.fetch() 호출 시 시작/종료 로그가 콘솔에 출력된다.
   */
  debug: false,

  /**
   * `S2Util.fetch` 가 401(인증 필요) 응답을 받았을 때 이동할 로그인 페이지 주소. 기본값은 '/login' 이다.
   * 컨텍스트 경로가 있거나 로그인 주소가 다르면 앱 초기화 때 바꾼다.
   *
   * @example
   * S2Util.loginUrl = '/app/member/login.do';
   */
  loginUrl: '/login',

  /**
   * `maxByte` 속성의 바이트 계산 방식 기본값. 'EUC-KR'(기본값, 한글 등 ASCII 밖의 문자 2바이트) 또는 'UTF-8'(한글 3바이트,
   * 이모지 4바이트). DB 컬럼이 UTF-8 이면 'UTF-8' 로 두어야 실제 저장 크기와 맞는다. 요소의 `byteCharset` 속성이 우선한다.
   *
   * @example
   * S2Util.byteCharset = 'UTF-8';                        // 전체
   * // <input type="text" maxByte="100" byteCharset="UTF-8">  // 요소별
   */
  byteCharset: 'EUC-KR',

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
   * 요소에 메시지를 채운다. 문자열은 텍스트로 넣고 줄바꿈(\n)은 <br>로 바꾼다. HTML 이 필요하면 Node(요소, DocumentFragment)를 넘긴다.
   *
   * @private
   * @param {Element} element - 메시지를 넣을 요소
   * @param {string|Node} message - 텍스트 또는 Node
   */
  setMessage(element, message) {
    if (message instanceof Node) {
      element.appendChild(message);
      return;
    }
    String(message ?? '')
      .split(/\r?\n/)
      .forEach((line, index) => {
        if (index > 0) {
          element.appendChild(document.createElement('br'));
        }
        element.appendChild(document.createTextNode(line));
      });
  },
  /**
   * 대상 DOM 요소의 모든 자식 노드를 안전하게 삭제하거나, 주어진 새로운 노드들로 한 번에 대체한다.
   *
   * 이 유틸리티는 일부 레거시 환경에서 지원하지 않을 수 있는 **네이티브 Element.replaceChildren (ES2021)** 메서드를
   * 안전하게 대체하기 위해 설계되었다. 이를 통해 target.innerHTML = '';와 같은 파괴적인 DOM 조작 대신
   * DOM 노드의 이벤트 리스너 파괴 위험 없이 자식 노드를 처리한다.
   * * 두 번째 인자가 없고 options.isAppend를 true로 설정하지 않는다면, 기존 자식을 모두 삭제하여 안전하게 초기화하는 역할을 수행한다.
   *
   * @typedef {object} ReplaceChildrenOptions
   * @property {boolean} [isAppend = false] - 기존 대상 요소의 자식 노드를 삭제하지 않고 유지할지 여부. true: 기존 자식 뒤에 새로운 노드가 추가(append 모드), false: 기존 자식을 모두 삭제하고 새로운 노드로 대체(replace 모드)
   * @property {function(Node, number): void} [onNodeReady = null] - 각 새 노드(Node 객체)가 DocumentFragment에 추가되기 직전에 실행되는 콜백 함수 (주로 이벤트 리스너 바인딩, 속성 추가 등 DOM 삽입 전 최종 작업을 수행하는 데 사용된다.)
   *
   * @param {Element|string} target - 자식을 대체할 대상 DOM 요소 또는 CSS 선택자 문자열.
   * @param {Array<Element|string|DocumentFragment>|Element|string|DocumentFragment} [newChildren = []] - 대상의 새로운 자식으로 삽입할 노드(Element), DocumentFragment, 또는 HTML 문자열/노드 배열.
   * @param {ReplaceChildrenOptions} [options = {}] - 옵션 객체
   * @returns {Element|null} - 자식이 대체된 대상 DOM 요소 (target)를 반환한다.
   */
  replaceChildren(target, newChildren = [], options = {}) {
    const defaultOptions = {
      isAppend: false, // 기본값: 기존 자식을 지운다 (replace)
      onNodeReady: null
    };
    const finalOptions = { ...defaultOptions, ...options };

    // 대상 DOM 요소 확보
    const targetEl = typeof target === 'string' ? document.querySelector(target) : target;

    if (!targetEl || !(targetEl instanceof Element)) {
      console.error('replaceChildren: 유효한 DOM 요소를 찾을 수 없습니다. 대상:', target);
      return null;
    }

    const nodesToInsert = [];

    // 인자 처리: 새로운 자식 노드 배열 생성
    if (newChildren) {
      // 단일 값이면 배열로 만든다
      if (!Array.isArray(newChildren)) {
        newChildren = [newChildren];
      }

      newChildren.forEach((child) => {
        if (child instanceof Element || child instanceof DocumentFragment) {
          // DOM 노드나 Fragment는 그대로 추가한다
          nodesToInsert.push(child);
        } else if (typeof child === 'string') {
          // HTML 문자열이면 임시 컨테이너를 이용해 DOM 객체로 안전하게 변환한다
          nodesToInsert.push(...S2Util.createNodeFragment(child));
        } else {
          // 그 외 값(숫자 등)은 TextNode 로 변환하여 추가한다
          nodesToInsert.push(document.createTextNode(String(child)));
        }
      });
    }

    {
      /*
       * [ES Module 환경에서 안전한 DOM 삽입]
       * !!s2!! 기존 DOM 구조를 파괴하지 않기 위해 임시 컨테이너(tempContainer)를 생성한 후 HTML을 삽입한다.
       * document.body.innerHTML += modalHTML; 와 같은 직접적인 innerHTML 조작은 대입 연산자(=)든 덧셈 대입 연산자(+=)든
       * 해당 요소(여기서는 body 전체)의 내부 DOM 구조를 문자열로 대체하여 기존에 바인딩된 모든 이벤트 리스너를 제거하므로 사용하지 않는다.
       * 대신, appendChild()를 사용하여 기존 DOM 트리를 파괴하지 않고 새로운 요소만 안전하게 추가한다.
       */
      // !!s2!! 메모리에만 존재하는 DocumentFragment를 활용한 최종 노드 준비 (성능 최적화)
      const fragment = document.createDocumentFragment();
      // !!s2!! 삽입할 노드들을 실제 DOM이 아닌 fragment에 추가 (리플로우 방지)
      nodesToInsert.forEach((node, index) => {
        if (typeof finalOptions.onNodeReady === 'function') {
          // Node가 준비되었을 때 콜백에 현재 노드와 인덱스를 전달하여 필요한 이벤트 바인딩 및 추가 작업을 수행할 수 있도록 한다.
          finalOptions.onNodeReady(node, index);
        }
        fragment.appendChild(node);
      });

      if (!finalOptions.isAppend) {
        // 기존 자식 노드를 모두 안전하게 삭제한다.
        while (targetEl.firstChild) {
          targetEl.removeChild(targetEl.firstChild);
        }
      }

      // !!s2!! fragment의 내용을 appendChild로 한 번에 추가한다. (최적화, DocumentFragment를 사용하여 단 한 번의 DOM 조작으로 삽입한다.)
      targetEl.appendChild(fragment);
    }

    return targetEl;
  },
  /**
   * HTML 문자열을 파싱하여 DOM 노드 배열을 생성한다.
   *
   * @param {string} htmlString - 파싱할 HTML 문자열 (예: '<tr><td>...</td></tr>')
   * @returns {Node[]} Node 객체의 배열
   */
  createNodeFragment(htmlString) {
    // 유효성 검사 및 문자열 정리
    if (typeof htmlString !== 'string') {
      return [];
    }
    const trimmedHtml = htmlString.trim();
    if (trimmedHtml.length === 0) {
      return [];
    }

    // 첫 태그 이름으로 감쌀 부모를 정한다. (앞 글자만 보면 thead 가 th 로, link 가 li 로 잡힌다)
    const firstTag = /^<([a-z][a-z0-9]*)/i.exec(trimmedHtml);
    const tagName = firstTag ? firstTag[1].toLowerCase() : '';

    let containerHtml;
    let extractionSelector;

    // DOMParser 사용을 위해 비표준 태그를 보정한다. (테이블 파편화 문제 해결)
    if (['thead', 'tbody', 'tfoot', 'caption', 'colgroup'].includes(tagName)) {
      containerHtml = `<table>${trimmedHtml}</table>`;
      extractionSelector = 'table';
    } else if (tagName === 'col') {
      containerHtml = `<table><colgroup>${trimmedHtml}</colgroup></table>`;
      extractionSelector = 'table > colgroup';
    } else if (tagName === 'tr') {
      containerHtml = `<table><tbody>${trimmedHtml}</tbody></table>`;
      extractionSelector = 'table > tbody';
    } else if (tagName === 'td' || tagName === 'th') {
      containerHtml = `<table><tbody><tr>${trimmedHtml}</tr></tbody></table>`;
      extractionSelector = 'table > tbody > tr';
    } else if (tagName === 'li') {
      containerHtml = `<ul>${trimmedHtml}</ul>`;
      extractionSelector = 'ul';
    } else {
      containerHtml = `<div>${trimmedHtml}</div>`;
      extractionSelector = 'div';
    }

    // DOMParser 생성 (XSS 방지를 위해 innerHTML 대신 DOMParser 사용)
    const parser = new DOMParser();
    const parsedDocument = parser.parseFromString(containerHtml, 'text/html');
    const container = parsedDocument.querySelector(extractionSelector);

    if (container) {
      // 텍스트 노드 포함하되, 공백만 있는 텍스트 노드는 제외
      return Array.from(container.childNodes).filter(
        (n) => !(n.nodeType === Node.TEXT_NODE && !n.textContent.trim())
      );
    }

    return [];
  },
  /**
   * 자바스크립트의 기본 fetch API를 활용하여 다양한 요청 처리
   *
   * @typedef {object} FetchConfig
   * @property {'GET'|'POST'|'PUT'|'PATCH'|'DELETE'} [method = 'GET'] 요청 메서드. POST/PUT/PATCH는 body에 데이터가 실리고, 그 외(GET/DELETE 등)는 쿼리스트링으로 변환된다.
   * @property {'JSON'|'FORM'} [dataType] 요청 본문(body) 데이터 타입. 'JSON'일 경우 Content-Type: application/json 설정 및 서버 Controller 에서 @RequestBody 로 처리.
   * @property {'JSON'|'BLOB'|'HTML'|'TEXT'|'ARRAY_BUFFER'|'FORM_DATA'} [responseType = 'JSON'] 응답 데이터 타입.
   * JSON: 텍스트로 받은 뒤 JSON이면 파싱, 아니면 문자열 그대로. BLOB: 파일 다운로드(자동으로 다운로드 트리거). HTML/TEXT: 파싱 없이 순수 텍스트.
   * ARRAY_BUFFER: 다운로드 없이 바이너리를 ArrayBuffer로(이미지 미리보기, base64 인코딩 등 메모리 처리용). FORM_DATA: multipart 응답 파싱.
   * 인식할 수 없는 값이 들어오면 JSON으로 처리하되 콘솔에 경고를 남긴다.
   * @property {boolean} [disableDefaultErrorHandler = false] 오류 발생 시 기본 오류 핸들링 처리(alert, confirm 등) 비활성화 여부
   * @property {number} [timeout = 600000] 응답 대기 시간 (밀리초). 기본 10분(600000ms).
   * @property {boolean} [showOverlay = false] 응답 대기 로딩 오버레이 표시 여부
   * @property {boolean} [hideLoading = false] 응답 대기 로딩 표시 숨김 여부
   * @property {boolean} [ignoreStatus = false] 응답 JSON 의 최상위 status 를 처리 결과로 보지 않을지 여부. 기본은 status(문자열이면 그 값, 객체면 status.result)가
   * 'SUCCESS' 가 아니면 실패로 처리하므로, status 가 업무 데이터인 응답(예: { status: 'ACTIVE' })을 받을 때 true 로 지정한다.
   * @property {object} [headers] 요청에 추가할 커스텀 HTTP 헤더(예: Authorization). 내부 기본 헤더(X-S2-Request, Content-Type)와 병합되며, 동일한 키가 있으면 이 값으로 덮어쓴다.
   *
   * ⚠️ 위 속성명(method, dataType, responseType, disableDefaultErrorHandler, timeout, showOverlay, hideLoading, ignoreStatus, headers)은
   * fetch 동작 제어를 위해 예약되어 있으므로, param에 이 이름과 동일한 실제 데이터 필드를 담으면 요청 설정값으로 해석되어
   * 서버로 전송되는 데이터에서 제외된다. 실제 데이터에 이 이름이 필요하다면 서버 측 필드명을 다르게 지정해야 한다.
   *
   * @param {string} url 요청을 보낼 서버 엔드포인트 URL
   * @param {object|FormData|string} param 요청 설정값(FetchConfig의 속성)과 서버로 전송할 데이터가 담긴 객체 (JSON, FormData, 또는 QueryString 형태).
   * 이 함수는 param(및 FormData)을 직접 변형하지 않고 내부적으로 복사하여 사용하므로, 호출 후에도 원본을 안전하게 재사용할 수 있다.
   * @param {function(any): void} [success] 요청 성공 시 호출될 콜백 함수. 응답 데이터(JSON/HTML, BLOB 다운로드 시에는 undefined)를 인자로 받는다.
   * @param {function(Error): void} [fail] 요청 실패 시(HTTP 오류, 타임아웃, 서버 커스텀 오류 등) 호출될 콜백 함수. Error 객체를 인자로 받는다.
   * @returns {Promise<any|void>} 요청이 성공하면 응답 데이터(JSON/HTML, BLOB 다운로드 시에는 undefined)로 resolve 되고, 실패하면 Error 로 reject 되는 Promise.
   * success/fail 콜백을 사용하는 기존 방식과 함께, 반환된 Promise를 이용한 .then/.catch 체이닝 방식 및 async/await 방식도 동일한 Promise를 기반으로 모두 사용할 수 있다.
   * (콜백 방식 사용 시 처리되지 않은 Promise 거부로 인한 콘솔 경고가 발생하지 않도록 내부적으로 처리된다.)
   * 반환된 Promise에는 진행 중인 요청을 중도에 취소할 수 있는 abort() 메서드가 함께 붙어있다(예: req.abort()).
   *
   * @example
   * // 1. 콜백 방식
   * S2Util.fetch('/api/users', { method: 'GET' }, function (data) {
   *   console.log('조회 성공:', data);
   * }, function (error) {
   *   console.error('조회 실패:', error);
   * });
   *
   * // 2. Promise 체이닝 방식 (.then/.catch)
   * S2Util.fetch('/api/users', { method: 'GET' })
   *   .then(function (data) {
   *     console.log('조회 성공:', data);
   *   })
   *   .catch(function (error) {
   *     console.error('조회 실패:', error);
   *   });
   *
   * // 3. Promise async/await 방식
   * try {
   *   const data = await S2Util.fetch('/api/users', { method: 'GET' });
   *   console.log('조회 성공:', data);
   * } catch (error) {
   *   console.error('조회 실패:', error);
   * }
   *
   * // 4. 요청 취소 (예: 검색어 입력 시 이전 요청 취소)
   * let lastRequest;
   * function search(keyword) {
   *   if (lastRequest) {
   *     lastRequest.abort();
   *   }
   *   lastRequest = S2Util.fetch('/api/search', { method: 'GET', keyword: keyword });
   *   return lastRequest;
   * }
   *
   * // 5. 커스텀 헤더 추가
   * S2Util.fetch('/api/users', { method: 'GET', headers: { Authorization: 'Bearer ' + token } });
   */
  fetch(url, param, success, fail) {
    if (S2Util.debug) {
      console.debug('fetch start:', new Date());
    }
    const option = {
      headers: {
        'X-S2-Request': 's2-fetch'
      }
    };

    // fetch() 전용 설정 키(FormData/JSON/QueryString 매개변수에서 분리되어 fetch 동작을 제어하는 값들)
    const CONFIG_KEYS = [
      'method',
      'dataType',
      'responseType',
      'disableDefaultErrorHandler',
      'timeout',
      'showOverlay',
      'hideLoading',
      'ignoreStatus',
      'headers'
    ];

    let paramType = '';
    let method = 'GET';
    let dataType = '';
    let responseType = 'JSON';
    const config = {};

    if (S2Util.isFormData(param)) {
      paramType = 'FormData';
      // 호출자가 전달한 원본 FormData를 변형하지 않도록 복사본을 만들어 사용한다.
      const paramCopy = new FormData();
      param.forEach((value, key) => paramCopy.append(key, value));
      param = paramCopy;

      CONFIG_KEYS.forEach((key) => {
        config[key] = param.get(key);
        param.delete(key);
      });
    } else if (S2Util.isJSON(param)) {
      paramType = 'JSON';
      // 호출자가 전달한 원본 객체를 변형하지 않도록 얕은 복사본을 만들어 사용한다.
      // (원본이 배열이면 복사본도 배열로 유지해야 이후 JSON.stringify 결과 형태가 원본과 동일하게 유지된다.)
      param = Array.isArray(param) ? [...param] : { ...param };

      CONFIG_KEYS.forEach((key) => {
        config[key] = param[key];
        delete param[key];
      });
    } else if (S2Util.isQueryString(param)) {
      paramType = 'QueryString';
      CONFIG_KEYS.forEach((key) => {
        config[key] = S2Util.getQueryStringParameter(param, key);
        param = S2Util.removeQueryStringParameter(param, key);
      });
      param = param.trim();
    }

    // 예약 키(CONFIG_KEYS)에 기대 타입과 명백히 다른 값이 들어온 경우, 설정이 아니라 실제 데이터 필드명이
    // 우연히 겹쳐 요청에서 제외되었을 가능성을 개발자가 알아챌 수 있도록 경고한다.
    // (예: method 필드에 문자열이 들어오면 실제 요청 메서드인지 데이터인지 구분할 수 없어 완벽하게 잡아내지는 못한다.)
    Object.keys(CONFIG_VALUE_VALIDATORS).forEach((key) => {
      if (!CONFIG_VALUE_VALIDATORS[key](config[key])) {
        console.warn(
          `S2Util.fetch: '${key}'는 요청 동작 제어를 위해 예약된 이름입니다. 전달된 값(${JSON.stringify(config[key])})의 타입이 예상과 달라, ` +
            `서버로 보내려던 데이터 필드가 이 이름과 겹쳐 요청에서 제외되었을 가능성이 있습니다. 실제 데이터라면 다른 필드명을 사용하세요.`
        );
      }
    });

    if (typeof config.method === 'string' && config.method.trim()) {
      method = config.method.toUpperCase();
    }
    if (typeof config.dataType === 'string' && config.dataType.trim()) {
      dataType = config.dataType.toUpperCase();
    }
    if (typeof config.responseType === 'string' && config.responseType.trim()) {
      responseType = config.responseType.toUpperCase();
    }

    const disableDefaultErrorHandler = config.disableDefaultErrorHandler;
    const timeout = config.timeout;
    const showOverlay = config.showOverlay;
    const hideLoading = config.hideLoading;
    const ignoreStatus = config.ignoreStatus === true || config.ignoreStatus === 'true';
    const customHeaders = config.headers;

    // 타임아웃 설정 (param.timeout 이 없다면 기본 10분)
    let controller;
    let timeoutId;
    let timedOut = false;
    if (typeof AbortController !== 'undefined') {
      controller = new AbortController();
      option.signal = controller.signal;
      timeoutId = setTimeout(
        () => {
          timedOut = true;
          controller.abort();
        },
        timeout && !isNaN(timeout) ? timeout : 10 * 60 * 1000
      );
    }

    switch (method) {
      case 'POST':
      case 'PUT':
      case 'PATCH':
        if (dataType === 'JSON') {
          // JSON 데이터를 전달하는 경우
          // 서버 Controller 에서 @RequestBody 로 처리
          option['headers']['Content-Type'] = 'application/json';
        } else {
          // 파일 업로드(multipart/form-data)를 포함한 그 외의 경우
          // 서버 Controller 에서 @RequestParam / @RequestPart / @ModelAttribute / MultipartHttpServletRequest 로 처리
        }

        switch (paramType) {
          case 'FormData':
            if (!param.keys().next().done) {
              option['body'] =
                dataType === 'JSON' ? JSON.stringify(S2Util.formDataToJson(param)) : param;
            }
            break;
          case 'JSON':
            option['body'] =
              dataType === 'JSON' ? JSON.stringify(param) : S2Util.jsonToFormData(param);
            break;
          case 'QueryString':
            if (param) {
              // 문자열 그대로 보내면 text/plain 이 되어 서버가 매개변수로 읽지 못한다
              const params = new URLSearchParams(param);
              option['body'] =
                dataType === 'JSON' ? JSON.stringify(S2Util._entriesToJson(params)) : params;
            }
            break;
        }
        break;
      default:
        switch (paramType) {
          case 'FormData':
            if (!param.keys().next().done) {
              url = S2Util.jsonToQueryString(S2Util.formDataToJson(param), url);
            }
            break;
          case 'JSON':
            if (Object.keys(param).length > 0) {
              url = S2Util.jsonToQueryString(param, url);
            }
            break;
          case 'QueryString':
            if (param) {
              // '#' 뒤(해시)에 붙으면 서버로 가지 않으므로 그 앞에 넣는다
              const hashIdx = url.indexOf('#');
              const hash = hashIdx > -1 ? url.substring(hashIdx) : '';
              url = hashIdx > -1 ? url.substring(0, hashIdx) : url;
              if (url.indexOf('?') !== -1) {
                url += param.startsWith('&') ? param : `&${param}`;
              } else {
                url += param.startsWith('?') ? param : `?${param}`;
              }
              url += hash;
            }
            break;
        }
        break;
    }

    if (customHeaders && typeof customHeaders === 'object') {
      // 커스텀 헤더(예: Authorization)를 병합한다. 동일한 키가 있으면 커스텀 헤더 값으로 덮어쓴다.
      Object.assign(option['headers'], customHeaders);
    }

    option['method'] = method;

    let loadingToken;
    if (hideLoading !== true && hideLoading !== 'true') {
      loadingToken = showS2Loading({ showOverlay: showOverlay });
    }

    const requestPromise = fetch(url, option)
      .then((response) => {
        if (!response.ok) {
          // HTTP 상태 코드가 2xx 범위가 아닌 경우 오류
          return response.text().then((errorData) => {
            // 서버에서 전송한 오류 메시지 포함
            const error = new Error(`HTTP error! status: ${response.status}`);
            error.status = response.status;
            error.statusText = response.statusText;
            try {
              if (S2Util.isJSON(errorData)) {
                const jsonErrorData =
                  typeof errorData === 'string' ? JSON.parse(errorData) : errorData;
                error.body = jsonErrorData;

                if (jsonErrorData.error) {
                  error.error = jsonErrorData.error;
                }
                if (jsonErrorData.message) {
                  error.message = jsonErrorData.message;
                } else if (jsonErrorData.detail) {
                  // RFC 9457 ProblemDetail(Spring ProblemDetail 등)의 사람이 읽을 설명
                  error.message = jsonErrorData.detail;
                }

                if (!error.error && !error.message) {
                  // 확인되는 메시지가 없을 때 전체 JSON 문자열을 메시지로 사용한다.
                  error.message = JSON.stringify(jsonErrorData);
                }
              } else {
                error.message = errorData;
              }
            } catch {
              // if parsing fails, keep raw text
              error.message = errorData;
            }
            throw error;
          });
        }

        const result = {
          type: responseType
        };

        if (result.type && !KNOWN_RESPONSE_TYPES.includes(result.type)) {
          console.warn(
            `S2Util.fetch: 인식할 수 없는 responseType '${result.type}' 입니다. JSON으로 처리합니다. 지원되는 값: ${KNOWN_RESPONSE_TYPES.join(', ')}`
          );
        }

        switch (result.type) {
          case 'BLOB': {
            let filename = '';

            const contentDisposition = response.headers.get('Content-Disposition');
            if (contentDisposition) {
              filename = S2Util.getContentDispositionFilename(contentDisposition);
            }

            result['data'] = response.blob();
            result['filename'] = filename;
            break;
          }
          case 'HTML':
          case 'TEXT':
            result['data'] = response.text();
            break;
          case 'ARRAY_BUFFER':
            result['data'] = response.arrayBuffer();
            break;
          case 'FORM_DATA':
            result['data'] = response.formData();
            break;
          case 'JSON':
          default:
            result['data'] = response.text().then((text) => {
              // 텍스트로 먼저 받고 내용이 있을 때만 파싱
              return text && S2Util.isJSON(text) && typeof text === 'string'
                ? JSON.parse(text)
                : text;
            });
            break;
        }

        return result;
      })
      .then((result) => {
        if (result.type === 'BLOB') {
          return result.data.then((data) => {
            const url = window.URL.createObjectURL(data);
            const link = document.createElement('a');
            link.href = url;
            link.download = result.filename || 'downloadFile';
            document.body.appendChild(link);
            link.click();
            document.body.removeChild(link);
            window.URL.revokeObjectURL(url);

            if (success && typeof success === 'function') {
              success();
            }
            return undefined;
          });
        }

        return result.data.then((data) => {
          if (!data) {
            // 데이터가 없는 경우(Void 응답)도 성공으로 처리
            if (success && typeof success === 'function') {
              success();
            }
            return undefined;
          }

          if (S2Util.isJSON(data)) {
            let ok = true;
            if (!ignoreStatus && Object.prototype.hasOwnProperty.call(data, 'status')) {
              if (typeof data.status === 'string') {
                ok = data.status === 'SUCCESS';
              } else if (S2Util.isJSON(data.status)) {
                ok = data.status.result === 'SUCCESS';
              }
            }

            if (!ok) {
              const error = new Error('Result error!');
              error.status = data.status;
              error.message =
                S2Util.isJSON(data.status) && data.status.message
                  ? data.status.message
                  : data.message || '오류가 발생했습니다.';
              throw error;
            }
          }

          if (success && typeof success === 'function') {
            success(data);
          }
          return data;
        });
      })
      .then((data) => {
        // .finally (ES2018) 대체
        if (hideLoading !== true && hideLoading !== 'true') {
          hideS2Loading(loadingToken);
        }
        if (timeoutId) {
          clearTimeout(timeoutId); // 완료 시 타임아웃 해제
        }
        if (S2Util.debug) {
          console.debug('fetch end:', new Date());
        }
        return data;
      })
      .catch((error) => {
        if (disableDefaultErrorHandler !== true && disableDefaultErrorHandler !== 'true') {
          if (error.name === 'AbortError') {
            S2Util.showToast(timedOut ? '요청 시간이 초과되었습니다.' : '요청이 취소되었습니다.');
          } else if (
            typeof error.message === 'string' &&
            (error.message.startsWith('S2Exception:') ||
              error.message.startsWith('S2RuntimeException:'))
          ) {
            S2Util.showToast(error.message);
          } else if (error.status === 401) {
            S2Util.confirm('인증이 필요합니다.\n로그인 페이지로 이동하시겠습니까?', function () {
              // 로그인 페이지로 리다이렉트 등 추가 처리 가능 (주소는 S2Util.loginUrl 로 바꿀 수 있다)
              location.href = S2Util.loginUrl || '/login';
            });
          } else if (error.status === 403) {
            S2Util.showToast('접근 권한이 없습니다.');
          } else {
            let errorMessage = error.error;
            if (!errorMessage) {
              errorMessage = error.message ? error.message : error.body;
            }
            S2Util.showToast(
              errorMessage && errorMessage.length < 100 ? errorMessage : '오류가 발생했습니다.'
            );
          }
        }

        if (fail && typeof fail === 'function') {
          fail(error);
        }

        {
          // .finally (ES2018) 대체
          if (hideLoading !== true && hideLoading !== 'true') {
            hideS2Loading(loadingToken);
          }
          if (timeoutId) {
            clearTimeout(timeoutId); // 완료 시 타임아웃 해제
          }
          if (S2Util.debug) {
            console.debug('fetch end:', new Date());
          }
          throw error;
        }
      });

    // 콜백 방식(success/fail)만 사용하고 반환된 Promise를 사용하지 않는 기존 호출부에서
    // 'Uncaught (in promise)' 콘솔 경고가 발생하지 않도록 별도의 no-op catch를 붙여둔다.
    // (requestPromise 자체는 그대로 반환되므로, 호출부에서 await/then/catch로 정상적으로 사용할 수 있다.)
    requestPromise.catch(() => {});

    // 반환된 Promise에 진행 중인 요청을 취소할 수 있는 abort() 메서드를 부여한다.
    requestPromise.abort = () => {
      if (controller) {
        controller.abort();
      }
    };

    return requestPromise;
  },
  /**
   * HTML 문자열 또는 템플릿 ID를 받아 데이터를 치환하여 HTML을 생성한다.
   *
   * @param {string} targetTemplate 템플릿으로 사용할 HTML 문자열 또는 해당 HTML이 담긴 템플릿(<script> 태그/요소) ID
   * @param {Object|Object[]} data 템플릿에 치환할 데이터. 단일 객체이거나, 반복 처리할 객체 배열
   * {{=key}}는 값을 HTML 이스케이프하여 넣는다(XSS 방지). 값이 신뢰할 수 있는 HTML 이면 {{-key}}로 그대로 넣는다.
   * @returns {string} - 데이터가 치환되고 조건부 속성(if/else)이 처리된 최종 HTML 문자열.
   *
   * @example
   * 1. HTML 템플릿 예시
   * <script id="template_id" type="text/template">
   *     <div if="isKey">{{=key}}</div>
   *     <div else="isKey">{{=key2}}</div>
   * </script>
   *
   * 2. 단일 객체 치환 및 조건부 처리
   * S2Util.template('template_id', {key: 'Value', isValid: true});
   *
   * 3. 데이터 배열 반복 처리
   * S2Util.template('template_id', [{key: 'A'}, {key: 'B'}]);
   *
   * ex1: S2Util.template('You Are So {{=key}}.', {key: 'Beautiful'}); → 'You Are So Beautiful.'
   * ex2: S2Util.template('You Are So {{=key}}.', [{key: 'Beautiful'}, {key: 'Sweet'}]); → 'You Are So Beautiful.You Are So Sweet.'
   * ex3: S2Util.template('You Are So {{=key}}.', {}); → 'You Are So'
   * ex4: S2Util.template('You Are So {{=key}}.', null); → ''
   * ex5: S2Util.template('You Are So <span if="isLove">{{=key}}</span><span else="isLove">{{=key2}}</span>.', {isLove: true, key: 'Beautiful', key2: 'Ordinary'});
   *      → 'You Are So <span>Beautiful</span>.'
   * ex6: S2Util.template('You Are So <span if="isLove">{{=key}}</span><span else="isLove">{{=key2}}</span>.', {isLove: false, key: 'Beautiful', key2: 'Ordinary'});
   *      → 'You Are So <span>Ordinary</span>.'
   */
  template(targetTemplate, data) {
    let resultHtml = '';
    let template = document.getElementById(targetTemplate)
      ? document.getElementById(targetTemplate).innerHTML
      : targetTemplate;
    const propsArr = data && Array.isArray(data) ? data : [data];

    if (template) {
      template = template.replace(/^[\s\uFEFF\xA0]+|[\s\uFEFF\xA0]+$/g, ''); // trim
      if (propsArr && Array.isArray(propsArr) && propsArr.length > 0) {
        propsArr.forEach((props) => {
          if (props && props instanceof Object) {
            let replacedHtml = template;

            // 템플릿 변수 치환
            // 한 번에 치환한다. 키마다 차례로 치환하면 앞 값에 들어 있던 '{{-다른키}}' 가 다음 차례에 다른 필드의 (이스케이프하지
            // 않은) 원본 값으로 바뀐다. 데이터에 없는 키는 그대로 두어 아래에서 경고 후 지운다.
            const keys = new Set();
            for (const key in props) {
              keys.add(key);
            }
            // A function replacement keeps "$&" etc. in values literal | 함수로 치환해야 값의 "$&" 등이 패턴으로 해석되지 않음
            replacedHtml = replacedHtml.replace(/{{([=-])([^}]+)}}/g, (match, mode, key) => {
              if (!keys.has(key)) {
                return match;
              }
              const value = props[key];
              const text = value || value === 0 ? value : '';
              return mode === '=' ? S2Util.escapeHtml(text) : String(text);
            });

            const trimmedHtml = replacedHtml.trim();
            const htmlPrefix = trimmedHtml
              .substring(0, Math.min(trimmedHtml.length, 7))
              .toLowerCase();

            const resultContainer = document.createElement(
              htmlPrefix.startsWith('<tr') ? 'tbody' : 'div'
            );
            S2Util.replaceChildren(resultContainer, trimmedHtml);

            const elements = resultContainer.querySelectorAll('[if], [else]');
            elements.forEach((element) => {
              if (element.hasAttribute('if')) {
                // if 속성에 공백으로 2개 이상의 속성을 줄수도 있음
                const conditionAttributes = element.getAttribute('if').split(/\s+/);
                let validCount = 0;

                for (const conditionAttribute of conditionAttributes) {
                  validCount += props[conditionAttribute] ? 1 : 0;
                }

                if (conditionAttributes.length > 0 && conditionAttributes.length === validCount) {
                  element.removeAttribute('if');
                } else {
                  element.remove();
                }
              }

              if (element.hasAttribute('else')) {
                // else 속성에 공백으로 2개 이상의 속성을 줄수도 있음
                const conditionAttributes = element.getAttribute('else').split(/\s+/);
                let validCount = 0;

                for (const conditionAttribute of conditionAttributes) {
                  validCount += !props[conditionAttribute] ? 1 : 0;
                }

                if (conditionAttributes.length > 0 && conditionAttributes.length === validCount) {
                  element.removeAttribute('else');
                } else {
                  element.remove();
                }
              }
            });

            resultHtml += resultContainer.innerHTML;
          }
        });
      }
    }
    // props에 매칭되지 않아 남아있는 {{=key}}는 빈 문자열로 치환한다. 다만 오타를 조용히 숨기지 않도록,
    // 매칭되지 않은 플레이스홀더가 있었다면 어떤 key인지 콘솔에 경고로 남긴다.
    const unmatchedKeys = resultHtml.match(/{{[=-]([^}}]+)}}/g);
    if (unmatchedKeys) {
      const uniqueUnmatchedKeys = [
        ...new Set(unmatchedKeys.map((placeholder) => placeholder.replace(/^{{[=-]|}}$/g, '')))
      ];
      console.warn(
        `S2Util.template: 다음 플레이스홀더가 데이터와 매칭되지 않아 빈 문자열로 치환되었습니다(오타 여부를 확인하세요): ${uniqueUnmatchedKeys.join(', ')}`
      );
    }

    return resultHtml.replace(/({{[=-]([^}}]+)}})/g, '');
  },
  /**
   * 데이터를 기반으로 <select> 요소의 <option> 목록을 동적으로 생성한다.
   *
   * @typedef {object} OptionConfig
   * @property {string|HTMLElement} target - <select> 태그의 CSS 선택자(selector) 또는 DOM 요소 객체. (필수)
   * @property {Array<Object>|Object} items - <option>을 생성하는 데 사용할 데이터 배열 또는 단일 객체. (필수)
   * @property {string} itemValue - <option>의 `value` 속성으로 사용될 데이터 필드 이름 또는 템플릿 문자열 (예: 'fieldName' 또는 '{{=fieldName1}}.{{=fieldName2}}'). (필수)
   * @property {string} [itemLabel] - <option>의 표시 텍스트로 사용될 데이터 필드 이름 또는 템플릿 문자열. (생략 가능)
   * @property {string|number|null} [initVal] - 생성 후 <select>에 초기 값으로 설정할 값. (생략 가능)
   * @property {string|null} [clear = null] - <option>을 제거하는 기준. null이면 모든 <option> 제거, 문자열이면 해당 CSS 선택자(selector)에 해당하는 <option>만 제거. (기본값: null)
   *
   * @param {OptionConfig} option - 옵션 설정을 담고 있는 객체.
   * @returns {void}
   */
  options(option) {
    if (!option) {
      return;
    }
    const target =
      typeof option.target === 'string' ? document.querySelector(option.target) : option.target;
    if (target) {
      if (!option.clear) {
        while (target.firstChild) {
          target.removeChild(target.firstChild);
        }
      } else if (typeof option.clear === 'string') {
        const elementsToRemove = target.querySelectorAll(option.clear);
        elementsToRemove.forEach((el) => el.remove());
      }

      if (option.items && option.itemValue) {
        if (!Array.isArray(option.items)) {
          option.items = [option.items];
        }

        const optionElements = option.items.map((item) => {
          const itemValue = String(option.itemValue);
          const itemLabel = String(option.itemLabel);

          // 값 및 레이블 계산 로직 (기존 로직 유지)
          // Plain text, not HTML: value and textContent must not get "&amp;" | HTML 이 아닌 텍스트로 치환 ("&amp;" 방지)
          const value = itemValue.match(/{{=([^}}]+)}}/)
            ? fillText(itemValue, item)
            : item[itemValue];
          const label =
            itemLabel && itemLabel.match(/{{=([^}}]+)}}/)
              ? fillText(itemLabel, item)
              : item[itemLabel];

          // <option> 요소 생성
          const optionElement = document.createElement('option');
          // 0 은 값이 있는 것으로 본다
          optionElement.value = value || value === 0 ? value : '';
          optionElement.textContent = label || label === 0 ? label : value;

          // S2Util.replaceChildren에 전달할 Node 객체 배열로 반환
          return optionElement;
        });

        S2Util.replaceChildren(target, optionElements, { isAppend: true });

        if (option.initVal || option.initVal === 0) {
          target.value = option.initVal;
        }
      }
    }
  },
  /**
   * 주어진 데이터가 유효한 JSON 문자열이거나, JSON 객체/배열인지 확인한다.
   * (HTMLFormElement와 같이 JSON으로 변환할 수 없는 일부 객체는 제외)
   *
   * @param {*} data 검증할 데이터
   * @returns {boolean} 데이터가 유효한 JSON 문자열이거나 객체/배열이면 true, 아니면 false.
   */
  isJSON(data) {
    if (!data || Object.prototype.toString.call(data) === '[object HTMLFormElement]') {
      return false;
    } else {
      try {
        let jsonString = data;
        if (typeof jsonString !== 'string') {
          jsonString = JSON.stringify(jsonString);
        }
        JSON.parse(jsonString);
        return true;
      } catch {
        return false;
      }
    }
  },
  /**
   * 주어진 데이터가 유효한 배열인지 확인한다.
   * (null 또는 undefined를 안전하게 처리)
   *
   * @param {*} data - 검증할 데이터.
   * @returns {boolean} - 데이터가 배열이면 true, 아니면 false.
   */
  isArray(data) {
    return data && Array.isArray(data);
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
   * 페이징 정보를 기반으로 HTML 페이지네이션 마크업을 생성한다.
   *
   * @typedef {object} PaginationInfo
   * @property {number} firstPageNoOnPageList - 현재 페이지 목록(블록)의 첫 번째 페이지 번호.
   * @property {number} lastPageNoOnPageList - 현재 페이지 목록(블록)의 마지막 페이지 번호.
   * @property {number} lastPageNo - 전체 페이지의 마지막 페이지 번호 (총 페이지 수).
   * @property {number} pageNo - 현재 페이지 번호.
   *
   * @param {PaginationInfo} paginationInfo - 페이징 처리에 필요한 정보 객체.
   * @param {string} jsFunction - 페이지 이동 시 호출할 자바스크립트 함수명 (예: 'fn_selectList').
   * @param {Array<string|number>|string|number} [jsParams] - 페이지 처리 함수에 추가로 전달할 매개변수 (페이지 번호는 함수 내부에서 자동으로 추가됨).
   * @returns {string} - `<ul class="pagination">...</ul>` 형태의 HTML 페이지네이션 마크업 문자열.
   */
  pagination(paginationInfo, jsFunction, jsParams) {
    if (!/^[A-Za-z_$][\w$]*(\.[A-Za-z_$][\w$]*)*$/.test(String(jsFunction))) {
      throw new Error(
        `S2Util.pagination: jsFunction 은 JavaScript 함수 이름이어야 합니다: ${jsFunction}`
      );
    }
    let pagination = '';
    let functionParamString = '';

    if (jsParams || jsParams === 0) {
      if (!Array.isArray(jsParams)) {
        jsParams = [jsParams];
      }
      for (const param of jsParams) {
        // Numbers stay numbers; anything else becomes an escaped string literal | 숫자는 그대로, 그 외는 이스케이프된 문자열 리터럴
        const literal =
          typeof param === 'number' && Number.isFinite(param)
            ? String(param)
            : JSON.stringify(String(param));
        functionParamString += `${S2Util.escapeHtml(literal)}, `;
      }
    }

    const firstPageNoOnPageList = Number(paginationInfo['firstPageNoOnPageList']);
    const lastPageNoOnPageList = Number(paginationInfo['lastPageNoOnPageList']);

    if (firstPageNoOnPageList > 1) {
      pagination += `<li class="paginate_button prev"><a href="#" onclick="${jsFunction}(${functionParamString + (firstPageNoOnPageList - 1)}); return false;"><i class="fa fa-chevron-left"></i></a></li>`;
    }
    for (let pageNo = firstPageNoOnPageList; pageNo <= lastPageNoOnPageList; pageNo++) {
      if (pageNo === Number(paginationInfo.pageNo)) {
        pagination += `<li class="paginate_button active"><a href="#">${pageNo}</a></li>`;
      } else {
        pagination += `<li class="paginate_button"><a href="#" onclick="${jsFunction}(${functionParamString + pageNo}); return false;">${pageNo}</a></li>`;
      }
    }
    if (lastPageNoOnPageList < paginationInfo['lastPageNo']) {
      pagination += `<li class="paginate_button next"><a href="#" onclick="${jsFunction}(${functionParamString + (lastPageNoOnPageList + 1)}); return false;"><i class="fa fa-chevron-right"></i></a></li>`;
    }

    return `<ul class="pagination pagination-xs">${pagination}</ul>`;
  },
  /**
   * Pagination 의 Record 번호를 계산한다.
   * (페이징된 목록에서 주어진 현재 페이지의 레코드 번호를 기준으로, 데이터베이스 상의 레코드의 실제 순번(전체 목록 기준)을 계산하여 반환한다)
   *
   * @typedef {object} PaginationRecordInfo
   * @property {number} totalRecordCount - 전체 레코드 수.
   * @property {number} pageUnit - 한 페이지당 표시되는 레코드 수.
   * @property {number} pageNo - 현재 페이지 번호.
   *
   * @param {PaginationRecordInfo} paginationInfo - 레코드 순번 계산에 필요한 정보 객체.
   * @param {number} recordNoPerPage - 현재 페이지 목록 내에서의 레코드 순번 (1부터 시작).
   * @param {'ASC'|'DESC'} [order = 'ASC'] - 정렬 순서. 'ASC' (오름차순) 또는 'DESC' (내림차순).
   * @returns {number} - 전체 목록을 기준으로 계산된 레코드의 실제 순번.
   */
  paginationRecordNo(paginationInfo, recordNoPerPage, order) {
    let resultRecordNo = 0;
    if (paginationInfo) {
      const totalRecordCount = paginationInfo['totalRecordCount'];
      const pageUnit = paginationInfo.pageUnit;
      const pageNo = paginationInfo.pageNo;
      let vOrder = (order || '').toUpperCase();

      if (vOrder !== 'ASC' && vOrder !== 'DESC') {
        vOrder = 'ASC';
      }

      if (vOrder === 'DESC') {
        resultRecordNo = totalRecordCount + 1 - ((pageNo - 1) * pageUnit + recordNoPerPage);
      } else {
        resultRecordNo = (pageNo - 1) * pageUnit + recordNoPerPage;
      }
    }
    return resultRecordNo;
  },
  /**
   * 테이블의 헤더에서 정렬 조건을 가져온다.
   * (테이블 헤더(`<th>`) 요소의 시각적 정렬 아이콘(fa-sort-up/fa-sort-down) 상태를 분석하여, 서버 전송용 ORDER BY 쿼리 문자열을 생성한다)
   *
   * @param {string} selector - 정렬 정보를 담고 있는 테이블의 컨테이너를 가리키는 CSS 선택자 (예: '#listTable').
   * @param {string} [defaultOrderBy] - 정렬 조건이 없을 경우 사용할 기본 ORDER BY 문자열 (예: 'column_name ASC').
   * @returns {string} - 'column_name ASC, another_column DESC' 형태의 ORDER BY 문자열.
   */
  getThOrderBy(selector, defaultOrderBy) {
    let orderBy = '';

    document.querySelectorAll(`${selector} [sort-nm]`).forEach((header) => {
      const sortNm = header.getAttribute('sort-nm');
      const sortIcon = header.querySelector('.fas.fa-sort');

      if (sortIcon) {
        let direction = '';

        if (sortIcon.classList.contains('fa-sort-up')) {
          direction = 'ASC';
        } else if (sortIcon.classList.contains('fa-sort-down')) {
          direction = 'DESC';
        }

        if (sortNm && direction) {
          if (orderBy) {
            orderBy += ', ';
          }
          orderBy += `${sortNm} ${direction}`;
        }
      }
    });

    if (!orderBy && defaultOrderBy) {
      orderBy = defaultOrderBy;
    }

    return orderBy;
  },
  /**
   * 주어진 키와 값 쌍을 로컬 스토리지(localStorage)에 저장한다.
   * (로컬 스토리지 접근이 불가능하거나 실패할 경우 (예: 용량 초과, 사생활 보호 모드), 해당 데이터를 30일 만료 기한의 쿠키로 대체 저장한다.)
   *
   * @param {string} key - 저장할 데이터의 키.
   * @param {string|number|boolean} value - 저장할 데이터 값.
   * @returns {void}
   */
  setLocalStorage(key, value) {
    try {
      localStorage.setItem(key, value);
    } catch {
      const d = new Date();
      d.setTime(d.getTime() + 30 * 24 * 60 * 60 * 1000);
      const expires = `expires=${d.toUTCString()}`;

      document.cookie = `${key}=${encodeURIComponent(value)};${expires};path=/;`;
    }
  },
  /**
   * 주어진 키에 해당하는 값을 로컬 스토리지(localStorage)에서 조회한다.
   * - localStorage 조회에 실패하면 (예: 접근 불가, 사생활 보호 모드), 쿠키에서 대체 조회한다.
   * - 쿠키에서 조회된 값은 decodeURIComponent()를 사용하여 안전하게 디코딩된다.
   *
   * @param {string} key - 조회할 데이터의 키.
   * @returns {string|null} - 조회된 데이터 문자열. 키가 없거나 스토리지에 접근할 수 없으면 빈 문자열 또는 null이 반환될 수 있습니다. (localStorage는 키가 없을 때 null 반환)
   */
  getLocalStorage(key) {
    let value = '';
    try {
      value = localStorage.getItem(key);
    } catch {
      const cookie = `; ${document.cookie}`;
      const parts = cookie.split(`; ${key}=`);
      // setLocalStorage 가 쿠키에 인코딩해 저장하므로 풀어서 돌려준다
      if (parts.length === 2) value = decodeURIComponent(parts.pop().split(';').shift());
    }
    return value;
  },
  /**
   * 주어진 키에 해당하는 데이터를 로컬 스토리지(localStorage)에서 제거한다.
   * (localStorage 접근이 불가능하거나 실패할 경우, 해당 키의 쿠키를 만료시켜 제거한다.)
   *
   * @param {string} key - 제거할 데이터의 키.
   * @returns {void}
   */
  removeLocalStorage(key) {
    try {
      localStorage.removeItem(key);
    } catch {
      const d = new Date();
      d.setTime(d.getTime() - 1);
      const expires = `expires=${d.toUTCString()}`;

      document.cookie = `${key}=;${expires};path=/;`;
    }
  },
  /**
   * 지정된 DOM 요소 내에 's2ActForm' 이름의 숨겨진 폼(form)을 생성하거나 재설정하고 액션 전송을 준비한다.
   * 매개변수 객체(param)의 속성들과 CSRF 토큰을 hidden 필드로 폼에 추가한다.
   *
   * @param {object} target - 폼이 생성될 대상 DOM 객체 (예: window.document, iframe의 document).
   * @param {object} [param] - 폼에 hidden 필드로 추가될 매개변수 객체. method 속성으로 form의 method를 지정할 수 있다.
   * @returns {HTMLFormElement} - 생성되거나 재설정된 폼(form) 요소.
   */
  prepareActionForm(target, param) {
    if (target['s2ActForm']) {
      // 기존에 폼이 존재한다면 삭제
      const delForm = target.getElementsByName('s2ActForm')[0];
      delForm.parentNode.removeChild(delForm);
    }

    // 새로운 폼 생성
    const actionFormElement = target.createElement('form');
    actionFormElement.setAttribute('method', param && param.method ? param.method : 'post');
    actionFormElement.setAttribute('name', 's2ActForm');
    actionFormElement.style.display = 'none';
    target.body.appendChild(actionFormElement);

    // 매개변수 설정
    if (param && typeof param === 'object') {
      for (const paramKey in param) {
        // method는 위에서 이미 setAttribute로 폼에 반영했다. actionFormElement['method']는 hidden input이 아니라
        // 폼의 네이티브 method 문자열 속성이므로, 여기서 그대로 처리하면 문자열에 .value를 대입하려다 TypeError가 발생한다.
        if (paramKey === 'method') {
          continue;
        }

        const paramVal = param[paramKey];

        // 0·false 도 보낸다 (null·undefined 만 뺀다). 입력칸은 항상 새로 만든다: form[이름]으로 찾으면 action·name·target·id
        // 같은 폼 자체 속성과 겹쳐 값이 사라지고, submit 은 form.submit() 을 가린다.
        if (paramVal !== undefined && paramVal !== null) {
          const s2Field = target.createElement('input');
          s2Field.setAttribute('type', 'hidden');
          s2Field.setAttribute('name', paramKey);
          s2Field.value = paramVal;
          actionFormElement.appendChild(s2Field);
        }
      }
    }

    {
      // CSRF TOKEN 설정
      const csrfKey = S2Util.getLocalStorage('s2CsrfTokenKey');
      const csrfValue = S2Util.getLocalStorage('s2CsrfTokenValue');

      if (csrfKey && csrfValue) {
        let s2Field = actionFormElement.elements.namedItem(csrfKey);
        if (!s2Field) {
          s2Field = target.createElement('input');
          s2Field.setAttribute('type', 'hidden');
          s2Field.setAttribute('name', csrfKey);
          actionFormElement.appendChild(s2Field);
        }

        s2Field.value = csrfValue;
      }
    }

    return actionFormElement;
  },
  /**
   * CSRF 토큰과 매개변수를 포함하는 숨겨진 폼을 준비하고, 해당 폼을 POST 방식으로 전송하여 페이지 이동을 수행한다.
   * prepareActionForm에서 반환된 폼 요소를 사용해 action URL을 설정하고 submit 한다.
   *
   * @param {string} url - 이동할 대상 URL. URL에 포함된 커스텀 인코딩 문자열(!q, !n, !e)을 표준 URL 문자열(?, &, =)로 복원하여 적용한다.
   * @param {object} [param] - 폼에 hidden 필드로 추가될 매개변수 객체.
   * @param {Window} [pTarget = window] - 폼 전송이 일어날 대상 window 객체 (예: iframe의 window 객체). 생략 시 현재 window를 대상으로 한다.
   * @returns {void}
   */
  goPage(url, param, pTarget) {
    // CSRF 토큰 적용 페이지 이동
    const target = pTarget ? pTarget.document : document;

    if (url) {
      const actionFormElement = S2Util.prepareActionForm(target, param);

      // action·submit 이라는 이름의 입력칸이 폼 속성을 가려도 동작하도록 원래 속성·메서드를 직접 쓴다
      actionFormElement.setAttribute(
        'action',
        url.replace(/!q/g, '?').replace(/!n/g, '&').replace(/!e/g, '=')
      );
      const FormElement = (target.defaultView && target.defaultView.HTMLFormElement) || HTMLFormElement;
      FormElement.prototype.submit.call(actionFormElement);
      try {
        target.focus();
      } catch (e) {
        if (window.console) {
          console.error(e);
        }
      }
    }
  },
  /**
   * 주어진 폼(form) 요소의 모든 입력 필드에 설정된 HTML 속성(required, length, dataType, mask 등)을 기반으로 유효성 검사를 수행한다.
   *
   * @deprecated 서버와 같은 규칙으로 검증하려면 s2-validator 의 `S2Validator`(s2.validator.js)를 사용한다. 이 함수는 HTML 속성 기반
   * 검증으로, 서버 규칙과 연결되지 않는다. 기존 화면 호환을 위해 남겨 둔다.
   * 유효성 검사에서 문제가 발견되면 false를 반환하고, 오류 메시지 배열을 S2Util.alert를 통해 사용자에게 보여준다.
   *
   * @param {string|HTMLFormElement} form - 검사할 폼을 나타내는 CSS 선택자 문자열 또는 실제 form DOM 요소.
   * @returns {boolean} - 폼의 모든 필드가 유효하면 true, 하나라도 유효하지 않으면 false.
   *
   * @requires S2Date
   * @requires S2Util.setFormErrorMessage
   * @requires S2Util.alert
   *
   * @example
   * S2Util.validate('#myForm'); // myForm ID를 가진 폼 검사
   * S2Util.validate(document.getElementById('myForm')); // 폼 요소 직접 전달
   */
  validate(form) {
    // Form element 가져오기
    const formElement = typeof form === 'string' ? document.querySelector(form) : form;
    let valid = true;
    const messageArr = [];

    if (formElement) {
      // 조사 자동 선택 헬퍼: title에 appendJosa를 적용하고 suffix를 자연스럽게 결합한다.
      const _josa = (title, josa, suffix) => {
        if (!title) return suffix || '';
        if (!suffix) return title;
        if (!/[가-힣]/.test(suffix)) {
          return `${title}${suffix.startsWith(' ') ? suffix : ' ' + suffix}`;
        }
        const cleanSuffix = suffix.replace(/^(?:은\(는\)|이\(가\)|을\(를\)|\(으\)로)\s*/, ' ');
        return `${S2Util.appendJosa(title, josa)}${cleanSuffix}`;
      };
      const errMsaSuf1 = window.g_errMsaSuf1 || '은(는) 필수 항목입니다.';
      const errMsaSuf2 = window.g_errMsaSuf2 || '은(는) 유효하지 않은 값입니다.';

      formElement.querySelectorAll(`[data-form-error]`).forEach((element) => {
        element.textContent = '';
      });

      // 모든 input, select, textarea 요소 선택
      const elements = formElement.querySelectorAll('input, select, textarea');

      elements.forEach((element) => {
        // no-validate="true" 상위 요소 확인
        if (element.closest('[no-validate="true"]')) {
          return;
        }

        const checkList = [];

        if (element.hasAttribute('required')) checkList.push('required');
        if (element.hasAttribute('length')) checkList.push('length');
        if (element.hasAttribute('maxlength')) checkList.push('maxlength');
        if (element.hasAttribute('minlength')) checkList.push('minlength');
        if (element.hasAttribute('minValue')) checkList.push('minValue');
        if (element.hasAttribute('mask')) checkList.push('mask');
        if (element.hasAttribute('dataType')) checkList.push('dataType');
        if (element.hasAttribute('group')) checkList.push('group');

        if (checkList.length > 0) {
          for (const check of checkList) {
            const type = element.type;
            const datepickerElement = formElement.querySelector(
              `.datepicker[name="${element.getAttribute('name')}_text"]`
            );
            const title =
              element.getAttribute('title') ||
              (datepickerElement && datepickerElement.getAttribute('title'));
            let checkValid = true;
            let checkMessage = '';

            switch (check) {
              case 'required':
                if (type === 'checkbox') {
                  const checkedBoxes = formElement.querySelectorAll(
                    `[type=checkbox][name="${element.name}"]:checked`
                  );
                  if (checkedBoxes.length === 0) {
                    checkValid = false;
                  }
                } else if (type === 'radio') {
                  const checkedRadios = formElement.querySelectorAll(
                    `[type=radio][name="${element.name}"]:checked`
                  );
                  if (checkedRadios.length === 0) {
                    checkValid = false;
                  }
                } else if (!element.value.trim()) {
                  checkValid = false;
                }

                if (!checkValid) {
                  valid = false;
                  checkMessage = _josa(title, '은', errMsaSuf1);
                  S2Util.setFormErrorMessage(
                    checkMessage,
                    formElement.querySelector(`[data-form-error="${element.name}"]`),
                    messageArr
                  );
                }
                break;

              case 'length':
              case 'maxlength':
              case 'minlength': {
                const length = Number(element.getAttribute(check).replace(/[^0-9]/g, ''));
                if (length) {
                  if (type === 'checkbox') {
                    const checkedCount = formElement.querySelectorAll(
                      `[type=checkbox][name="${element.name}"]:checked`
                    ).length;
                    if (check === 'length' && length !== checkedCount) {
                      checkValid = false;
                      checkMessage = _josa(title, '은', ` ${length}개를 선택해야 합니다.`);
                    } else if (check === 'maxlength' && length < checkedCount) {
                      checkValid = false;
                      checkMessage = _josa(title, '은', ` ${length}개를 초과할 수 없습니다.`);
                    } else if (check === 'minlength' && length > checkedCount) {
                      checkValid = false;
                      checkMessage = _josa(title, '은', ` ${length}개 미만일 수 없습니다.`);
                    }
                  } else {
                    const valueLength = element.value.trim().length;
                    if (valueLength === 0) {
                      // 빈 값은 required 가 맡는다 (선택 입력칸을 비워 둘 수 있게)
                    } else if (check === 'length' && length !== valueLength) {
                      checkValid = false;
                      checkMessage = _josa(title, '은', ` ${length}자리를 입력해야 합니다.`);
                    } else if (check === 'maxlength' && length < valueLength) {
                      checkValid = false;
                      checkMessage = _josa(title, '은', ` ${length}자리를 초과할 수 없습니다.`);
                    } else if (check === 'minlength' && length > valueLength) {
                      checkValid = false;
                      checkMessage = _josa(title, '은', ` ${length}자리 미만일 수 없습니다.`);
                    }
                  }

                  if (!checkValid) {
                    valid = false;
                    S2Util.setFormErrorMessage(
                      checkMessage,
                      formElement.querySelector(`[data-form-error="${element.name}"]`),
                      messageArr
                    );
                  }
                }
                break;
              }

              case 'minValue': {
                // 0·음수·소수·쉼표 표기를 받는다 (예전에는 숫자만 남겨 0 이면 검사하지 않고 '-5' 를 5 로 읽었다)
                const minValueText = String(element.getAttribute(check) || '').replace(/,/g, '').trim();
                const minValue = minValueText === '' ? NaN : Number(minValueText);
                if (!isNaN(minValue)) {
                  let value = '$undefined';

                  switch (type) {
                    case 'checkbox':
                      break;
                    case 'radio': {
                      const checkedRadio = formElement.querySelector(
                        `[type=radio][name="${element.name}"]:checked`
                      );
                      if (checkedRadio) value = checkedRadio.value;
                      break;
                    }
                    default:
                      value = element.value;
                      break;
                  }

                  // 빈 값은 required 가 맡는다. 숫자로 바꿔 비교하고, 숫자가 아니면 최솟값을 만족하지 못한 것으로 본다
                  const valueText = value === '$undefined' ? '' : String(value).replace(/,/g, '').trim();
                  const numberValue = Number(valueText);
                  if (valueText !== '' && (isNaN(numberValue) || numberValue < minValue)) {
                    valid = false;
                    checkMessage = _josa(title, '은', ` ${minValue}보다 적을수 없습니다.`);
                    S2Util.setFormErrorMessage(
                      checkMessage,
                      formElement.querySelector(`[data-form-error="${element.name}"]`),
                      messageArr
                    );
                  }
                }
                break;
              }
              case 'mask': {
                const value = element.value;
                let mask = element.getAttribute(check);

                switch (mask) {
                  case 'CHK_NUMBER':
                    mask = /^[0-9]*$/;
                    break;
                  case 'CHK_TEXT_INTACT':
                    // 텍스트(숫자/특문 제외)
                    mask = /^[가-힣a-zA-Z]*$/;
                    break;
                  case 'CHK_TEXT_COMBINE':
                    // 특수문자 제외 텍스트
                    // eslint-disable-next-line no-useless-escape
                    mask = /^[가-힣a-zA-Z0-9\s\-\(\)\,\.]*$/;
                    break;
                  case 'CHK_MPHONE_NO':
                    // 휴대전화번호
                    mask = /^01([016789]?)[-]([0-9]{3,4})[-]([0-9]{4})$/;
                    break;
                  case 'CHK_TEL_NO':
                    // 전화번호
                    mask = /^([0-9]{2,4})[-]([0-9]{3,4})[-]([0-9]{3,4})$/;
                    break;
                  case 'CHK_FAX_NO':
                    // 팩스번호
                    mask = /^([0-9])*[-]([0-9])*[-]([0-9])*$/;
                    break;
                  case 'CHK_LOGIN_ID':
                    // 로그인 ID
                    mask = /^[a-zA-Z0-9]*$/;
                    break;
                  case 'CHK_PASSWORD':
                    // 비밀번호
                    mask = /^(?=.*[0-9])(?=.*[!@#$%^&*])(?=.*[a-zA-Z]).{9,16}$/;
                    break;
                  case 'CHK_PASSWORD_ANSWR':
                    // 비밀번호 찾기 질문 답변
                    mask = /^[가-힣a-zA-Z0-9\s]*$/;
                    break;
                  case 'CHK_EMAIL':
                    // 이메일 (4자 이상 도메인(.info 등)과 name+tag 형식도 허용)
                    mask = /^[\w.+-]+@[\w-]+(\.[\w-]+)*\.[A-Za-z]{2,}$/;
                    break;
                  default:
                    // 직접 쓴 정규식 문자열. 정규식이 아니거나 없는 CHK_ 이름이면 검사하지 않는다
                    if (mask) {
                      try {
                        if (mask.startsWith('CHK_')) {
                          throw new Error('unknown mask name');
                        }
                        mask = new RegExp(mask);
                      } catch (e) {
                        console.warn(`S2Util.validate: mask '${mask}' 를 쓸 수 없어 검사하지 않습니다.`, e);
                        mask = null;
                      }
                    }
                    break;
                }

                if (mask) {
                  if (value && !mask.test(value)) {
                    valid = false;
                    checkMessage = `[${title}]${errMsaSuf2}`;
                    S2Util.setFormErrorMessage(
                      checkMessage,
                      formElement.querySelector(`[data-form-error="${element.name}"]`),
                      messageArr
                    );
                  }
                }
                break;
              }
              case 'dataType': {
                const dataTypeInfo = String(element.getAttribute(check)).split(':');
                const dataType = dataTypeInfo[0];

                switch (dataType) {
                  case 'date':
                    switch (type) {
                      case 'checkbox':
                        break;
                      case 'radio':
                        break;
                      default: {
                        const startDateVal = element.value;
                        if (!startDateVal.trim()) {
                          break; // 비어있으면 required가 처리
                        }

                        const startDateString = String(startDateVal).replace(/[^0-9]/g, '');
                        let s2StartDate;
                        let errMsg = '';

                        // 길이에 따라 S2Date 객체 생성
                        if (startDateString.length === 8) {
                          s2StartDate = S2Date(startDateString, 'YYYYMMDD');
                        } else if (startDateString.length === 6) {
                          s2StartDate = S2Date(startDateString, 'YYYYMM');
                        } else {
                          s2StartDate = S2Date(null); // Invalid Date 객체 생성 (NaN)
                          errMsg = '날짜형식이 올바르지 않습니다.'; // 6자리 또는 8자리가 아님
                        }

                        // S2Date.isValid()로 오버플로우 등 모든 유효성 검사
                        if (errMsg === '' && !s2StartDate.isValid()) {
                          errMsg = '잘못된 날짜입니다.'; // 예: 20250230
                        }

                        if (errMsg) {
                          checkValid = false;
                          checkMessage = _josa(title, '은', ` ${errMsg}`);
                        } else {
                          // 날짜 범위 (start/end) 검사
                          if (dataTypeInfo[1] && dataTypeInfo[1].indexOf('start') === 0) {
                            const endDateElement = formElement.querySelector(
                              `[dataType="date:end${dataTypeInfo[1].replace('start', '')}"]`
                            );

                            if (endDateElement) {
                              const endDateValue = endDateElement.value;
                              const endDateString = String(endDateValue).replace(/[^0-9]/g, '');
                              let s2EndDate;

                              if (endDateString.length === 8)
                                s2EndDate = S2Date(endDateString, 'YYYYMMDD');
                              else if (endDateString.length === 6)
                                s2EndDate = S2Date(endDateString, 'YYYYMM');

                              // endDate가 비어있지 않고, (s2EndDate가 생성되었고) 유효하며, 시작일이 종료일보다 늦을 때
                              if (
                                endDateValue.trim() &&
                                s2EndDate &&
                                s2EndDate.isValid() &&
                                s2StartDate.toDate() > s2EndDate.toDate()
                              ) {
                                checkValid = false;
                                checkMessage = _josa(
                                  endDateElement.getAttribute('title'),
                                  '은',
                                  ` ${title}보다 빠를수 없습니다.`
                                );
                              }
                            }
                          }
                        }

                        if (!checkValid) {
                          valid = false;
                          S2Util.setFormErrorMessage(
                            checkMessage,
                            formElement.querySelector(`[data-form-error="${element.name}"]`),
                            messageArr
                          );
                        }
                        break;
                      }
                    }
                    break;
                }
                break;
              }
              case 'group': {
                let chkVal = element.value;
                let chkFlag = true;
                const groupNmList = String(element.getAttribute(check)).split(',');
                let emptyGroupNm = '';

                if (!chkVal) {
                  chkFlag = false;
                  emptyGroupNm = element.getAttribute('name');
                }

                for (const groupNm of groupNmList) {
                  const groupElement = formElement.querySelector(`[name="${groupNm}"]`);
                  const groupVal = groupElement ? groupElement.value : null;

                  if (groupVal) {
                    chkVal += groupVal;
                  } else if (!emptyGroupNm) {
                    chkFlag = false;
                    emptyGroupNm = groupNm;
                  }
                }

                if (chkVal && !chkFlag) {
                  valid = false;
                  const emptyElement = formElement.querySelector(`[name="${emptyGroupNm}"]`);
                  checkMessage = `[${emptyElement ? emptyElement.getAttribute('title') : ''}] 항목을 입력해주세요.`;
                  S2Util.setFormErrorMessage(
                    checkMessage,
                    formElement.querySelector(`[data-form-error="${element.name}"]`),
                    messageArr
                  );
                }
                break;
              }
            }
          }
        }
      });
    }

    if (!valid && messageArr.length) {
      // 같은 이름의 체크박스·라디오는 요소마다 검사되므로 같은 메시지가 여러 번 쌓인다
      S2Util.alert([...new Set(messageArr)].join('\n'));
    }

    return valid;
  },
  /**
   * 유효성 검사 오류 메시지를 처리한다.
   * 오류 메시지 출력 영역(errArea)이 있으면 그곳에 메시지를 직접 표시하고,
   * 없으면 오류 메시지를 배열(messageArr)에 추가하여 나중에 일괄 처리할 수 있도록 준비한다.
   *
   * @param {string} errMessage - 폼 유효성 검사 중 발생한 오류 메시지 문자열.
   * @param {HTMLElement} [errArea] - 오류 메시지를 직접 표시할 DOM 요소 (예: <span data-form-error="field_name"></span>).
   * @param {string[]} messageArr - 모든 오류 메시지를 수집할 배열.
   * @returns {void}
   *
   * @example
   * 1. 특정 영역에 오류 메시지 표시
   * const errorSpan = document.querySelector('[data-form-error="name"]');
   * S2Util.setFormErrorMessage('[이름]은(는) 필수 항목 입니다.', errorSpan, []);
   *
   * 2. 오류 메시지 배열에 추가 (errArea가 null이거나 없는 경우)
   * const allErrors = [];
   * S2Util.setFormErrorMessage('[제목]은(는) 필수 항목 입니다.', null, allErrors);
   * allErrors -> ['[제목]은(는) 필수 항목 입니다.']
   */
  setFormErrorMessage(errMessage, errArea, messageArr) {
    if (errMessage && Array.isArray(messageArr)) {
      if (errArea) {
        errArea.textContent = errMessage;
      } else {
        messageArr.push(errMessage);
      }
    }
  },
  /**
   * 주어진 데이터의 정확한 자바스크립트 데이터 유형을 추론하여 반환한다.
   * 원시 타입 외에도 jQuery 객체, DOM 요소, JSON 객체/문자열 등 복합적인 타입을 상세하게 구분한다.
   *
   * @param {*} data - 유형을 확인할 데이터.
   * @returns {{type: string, detailType: string}} - 데이터의 주 유형(type)과 상세 유형(detailType)을 담은 객체.
   * * @example
   * S2Util.getDataType({a:1});        // {type: 'json', detailType: 'object'}
   * S2Util.getDataType('{"a":1}');    // {type: 'json', detailType: 'string'}
   * S2Util.getDataType(document.body);// {type: 'object', detailType: ''} (일반 DOM 요소는 object로 간주)
   * S2Util.getDataType(function(){}); // {type: 'function', detailType: ''}
   */
  s2DataType(data) {
    let type = '';
    let detailType = '';

    if (data != null) {
      try {
        // Object.prototype.toString.call 로 클래스명을 확인할 때 [object Function]으로 구분하므로 먼저 확인한다.
        if (data instanceof jQuery) {
          type = 'jquery';
        }
      } catch {
        // jQuery 객체가 없다면 오류가 발생하여 확인할 수 없음
        type = '';
      }

      if (!type) {
        try {
          const className = Object.prototype.toString.call(data);
          switch (className) {
            case '[object Undefined]':
              type = 'undefined';
              break;
            case '[object Null]':
              type = 'null';
              break;
            case '[object Window]':
              type = 'window';
              break;
            case '[object HTMLDocument]':
              type = 'document';
              break;
            case '[object HTMLFormElement]':
              type = 'form';
              break;
            case '[object FormData]':
              type = 'formData';
              break;
            case '[object Function]':
              type = 'function';
              break;
            case '[object Array]':
              type = 'array';
              break;
            case '[object Boolean]':
              type = 'boolean';
              break;
            case '[object Number]':
              type = 'number';
              break;
            case '[object Object]':
            case '[object String]':
              detailType = typeof data;

              try {
                let chkData = null;

                if (detailType === 'object') {
                  // JSON 객체로 추정하며 JSON.parse 까지 성공하면 JSON 객체로 확정 {type: 'json', detailType: 'object'}
                  chkData = JSON.stringify(data);
                } else if (detailType === 'string') {
                  // JSON 문자열로 추정하며 JSON.parse 까지 성공하면 JSON 문자열로 확정 {type: 'json', detailType: 'string'}
                  chkData = data;
                }

                if (chkData) {
                  // JSON.parse 가 성공하면 JSON 타입이다.
                  JSON.parse(chkData);
                  type = 'json';
                }
              } catch {
                // JSON.parse 가 실패하면 detailType 이(typeof 값) type 이 되고 detailType 은 초기화 한다.
                type = detailType;
                detailType = '';
              }
              break;
          }
        } catch {
          type = '';
        }
      }
    }

    return {
      type: type ? type : typeof data,
      detailType: type ? detailType : ''
    };
  },
  /**
   * 주어진 매개변수가 HTML 폼 데이터(FormData) 객체인지 확인한다.
   *
   * @param {*} param - 검사할 대상 매개변수.
   * @returns {boolean} - 매개변수가 FormData 객체이면 true, 아니면 false.
   *
   * @example
   * const data = new FormData();
   * S2Util.isFormData(data); // true 반환
   * S2Util.isFormData({});   // false 반환
   */
  isFormData(param) {
    return param instanceof FormData;
  },
  /**
   * 주어진 HTML 폼(form) 요소의 모든 입력 필드 값을 읽어 JSON 객체로 직렬화하여 반환한다.
   * 폼이 유효한 DOM Form Element인 경우에만 작동하며, 내부적으로 FormData와 S2Util.formDataToJson을 사용한다.
   *
   * @param {HTMLFormElement} form - 직렬화할 대상 폼 DOM 요소.
   * @returns {object} - 폼 필드들이 키-값 쌍으로 포함된 JSON 객체. 폼이 유효하지 않으면 빈 객체({})를 반환한다.
   *
   * @requires S2Util.formDataToJson
   *
   * @example
   * <form id="dataForm"><input name="id" value="user123"></form>
   * const formElement = document.getElementById('dataForm');
   * S2Util.serializeFormToJson(formElement); // {id: 'user123'} 반환
   */
  serializeFormToJson(form) {
    if (form && form.nodeName === 'FORM') {
      return S2Util.formDataToJson(new FormData(form));
    }
    return {};
  },
  /**
   * FormData 객체(폼 데이터를 key/value 쌍으로 가진 객체)를 일반 JSON 객체로 변환한다.
   * 동일한 key(name)을 가진 필드가 여러 개 있을 경우 (예: 체크박스), 해당 key의 value를 배열로 묶어 처리한다.
   *
   * @param {FormData} formData - 변환할 대상 FormData 객체.
   * @returns {object} - FormData의 내용이 변환된 JSON 객체. 유효한 FormData가 아니면 빈 객체({})를 반환한다.
   *
   * @requires S2Util.isFormData
   *
   * @example
   * FormData에 {id: 'u1', role: 'admin', role: 'user'}가 있다면
   * const json = S2Util.formDataToJson(formData);
   * {id: 'u1', role: ['admin', 'user']} 반환
   */
  formDataToJson(formData) {
    return S2Util.isFormData(formData) ? S2Util._entriesToJson(formData) : {};
  },
  /**
   * @private
   * FormData·URLSearchParams 의 항목을 객체로 바꾼다. 같은 키가 여러 번 나오면 배열로 묶는다(빈 문자열도 값으로 센다).
   * @param {FormData|URLSearchParams} entries 변환할 항목
   * @returns {object} 변환된 객체
   */
  _entriesToJson(entries) {
    const json = {};
    entries.forEach((value, key) => {
      if (Object.prototype.hasOwnProperty.call(json, key)) {
        if (!Array.isArray(json[key])) json[key] = [json[key]];
        json[key].push(value);
      } else {
        json[key] = value;
      }
    });
    return json;
  },
  /**
   * 주어진 JSON 객체 또는 JSON 문자열을 FormData 객체로 변환한다.
   * JSON 값이 배열일 경우, FormData에 동일한 키(name)로 값을 반복하여 추가함으로써 멀티 파트 데이터 형식에 대응한다.
   * null·undefined 는 넣지 않는다 (넣으면 'null'·'undefined' 라는 글자로 전송됨).
   *
   * @param {object|string} json - FormData로 변환할 대상 JSON 객체 또는 JSON 문자열.
   * @returns {FormData} - 변환된 FormData 객체. 유효한 JSON이 아니거나 변환에 실패하면 빈 FormData 객체를 반환한다.
   *
   * @requires S2Util.isJSON
   *
   * @example
   * JSON 객체 예시
   * const json = {id: 'user1', roles: ['admin', 'user']};
   * const formData = S2Util.jsonToFormData(json);
   * formData는 'id=user1', 'roles=admin', 'roles=user'를 포함한다.
   */
  jsonToFormData(json) {
    const formData = new FormData();
    let parsedJson = json;
    if (S2Util.isJSON(json)) {
      if (typeof json === 'string') {
        parsedJson = JSON.parse(json);
      }

      for (const [key, value] of Object.entries(parsedJson)) {
        (Array.isArray(value) ? value : [value]).forEach((item) => {
          if (item !== null && item !== undefined) {
            formData.append(key, item);
          }
        });
      }
    }
    return formData;
  },
  /**
   * 주어진 문자열이 유효한 쿼리 문자열 형식(예: 'a=1&b=2' 또는 '?a=1&b=2')인지 확인한다.
   * 내부적으로 URLSearchParams를 사용하여 실제 쿼리 매개변수로 파싱될 수 있는지 검증한다.
   *
   * @param {string} param - 검사할 대상 문자열.
   * @returns {boolean} - 유효한 쿼리 매개변수가 포함되어 있으면 true, 아니면 false.
   *
   * @example
   * S2Util.isQueryString('a=1&b=2');      // true 반환
   * S2Util.isQueryString('?name=gemini'); // true 반환
   * S2Util.isQueryString('a&b=');         // (파싱 결과에 따라) true 반환
   * S2Util.isQueryString('invalid string'); // false 반환 (에러 발생 혹은 파싱 결과 없음)
   */
  isQueryString(param) {
    try {
      const query = param.startsWith('?') ? param : `?${param}`;
      const params = new URLSearchParams(query);
      return params.toString().length > 0;
    } catch {
      return false;
    }
  },
  /**
   * 주어진 쿼리 문자열에서 특정 키(key)에 해당하는 값을 가져온다.
   * 쿼리 문자열은 '?'로 시작해도 되고 생략되어도 상관없다.
   * 값이 없을 경우 빈 문자열('')을, 값이 하나일 경우 해당 문자열을, 값이 두 개 이상일 경우 문자열 배열을 반환한다.
   *
   * @param {string} queryString - 파싱할 쿼리 문자열 (예: 'a=1&b=2' 또는 '?a=1&b=2').
   * @param {string} key - 가져오려는 값의 키 이름.
   * @returns {string|string[]|string} - 키에 해당하는 값. (값이 없으면 빈 문자열, 하나면 문자열, 여러 개면 배열)
   *
   * @example
   * S2Util.getQueryStringParameter('a=1&b=2', 'a');      // '1' 반환
   * S2Util.getQueryStringParameter('a=1&a=2&c=3', 'a');  // ['1', '2'] 반환
   * S2Util.getQueryStringParameter('a=1', 'b');          // '' 반환
   */
  getQueryStringParameter(queryString, key) {
    if (!queryString || !key) {
      return queryString;
    }

    const cleanQuery = queryString.startsWith('?') ? queryString.slice(1) : queryString;
    const params = new URLSearchParams(cleanQuery);
    const values = params.getAll(key); // 모든 값 배열로 가져오기

    if (values.length === 0) return ''; // 값 없으면 빈 문자열
    if (values.length === 1) return values[0]; // 값이 하나면 문자열 반환
    return values; // 값이 두 개 이상이면 배열 반환
  },
  /**
   * 주어진 쿼리 문자열에서 특정 키(key)와 그에 해당하는 모든 값을 제거한다.
   * 쿼리 문자열의 시작에 '?'가 있어도 상관없다. 제거 후에는 '?' 없이 순수한 쿼리 문자열만 반환한다.
   *
   * @param {string} queryString - 매개변수를 제거할 원본 쿼리 문자열 (예: 'a=1&b=2&a=3').
   * @param {string} key - 제거하려는 대상 매개변수의 키 이름.
   * @returns {string} - 키가 제거된 새로운 쿼리 문자열. (예: 'b=2')
   *
   * @example
   * S2Util.removeQueryStringParameter('?page=1&id=10&page=2', 'page'); // 'id=10' 반환
   * S2Util.removeQueryStringParameter('a=1&b=2', 'c'); // 'a=1&b=2' 반환
   */
  removeQueryStringParameter(queryString, key) {
    if (!queryString) {
      return queryString;
    }

    const params = new URLSearchParams(
      queryString.startsWith('?') ? queryString.slice(1) : queryString
    );
    params.delete(key);
    return params.toString();
  },
  /**
   * JSON 객체의 내용을 쿼리 문자열로 변환한다.
   * 선택적으로 기존 쿼리 문자열(또는 URL)과 병합할 수 있으며,
   * JSON에 동일한 키가 있으면 기존 쿼리 문자열의 값을 덮어쓴다.
   *
   * @param {object|string} paramJSON - 쿼리 문자열로 변환할 JSON 객체 또는 JSON 문자열.
   * @param {string} [paramQueryString] - 기존 URL, 기존 쿼리 문자열 또는 이 둘을 포함하는 문자열.
   * @returns {string} - 병합/변환된 새로운 URL 또는 쿼리 문자열.
   *
   * @requires S2Util.s2DataType
   *
   * @example
   * S2Util.jsonToQueryString({a: 1, b: 2}); // 'a=1&b=2'
   * S2Util.jsonToQueryString({a: 1, b: 2}, 'test.do'); // 'test.do?a=1&b=2'
   * S2Util.jsonToQueryString({a: 1, b: 2, x: 'z'}, 'test.do?wrong&x=y'); // 'test.do?wrong=&x=z&a=1&b=2'
   */
  jsonToQueryString(paramJSON, paramQueryString) {
    let vUrl = '';
    let vQueryString = '';
    let vJSONObject = {};
    let vHash = '';

    if (paramQueryString) {
      // '#' 뒤(해시)는 떼었다가 맨 끝에 다시 붙인다 (그대로 두면 매개변수가 해시 뒤에 붙어 서버로 가지 않음)
      const hashIdx = paramQueryString.indexOf('#');
      if (hashIdx > -1) {
        vHash = paramQueryString.substring(hashIdx);
        paramQueryString = paramQueryString.substring(0, hashIdx);
      }
      const qIdx = paramQueryString.indexOf('?');
      if (qIdx > -1) {
        // 기존 문자열에 ?가 포함되어 있다면 ?를 포함한 앞부분을 url 로 처리한다.
        vUrl = paramQueryString.substring(0, qIdx);

        const vCheckString = paramQueryString.substring(qIdx + 1);
        if (vCheckString) {
          if (vCheckString.indexOf('=') > -1) {
            // 기존 문자열이 쿼리문자열이라면 새로 추가할 매개변수와 중복 키값을 확인하기 위한 변수에 담는다.
            vQueryString = vCheckString;
          } else {
            // url 뒷부분의 문자열이 키와 값 쌍으로 되어 있지 않더라도 키와 값 쌍으로 처리하기 위해 JSON 객체에 추가한다.
            vJSONObject[vCheckString] = '';
          }
        }
      } else if (/^[^/;=]*=/.test(paramQueryString)) {
        // ('=' 앞에 '/' 나 ';' 가 있으면 쿼리가 아니라 경로다. 예: '/tag/a=b', '/list;jsessionid=1')
        // 기존 문자열이 쿼리문자열이라면 새로 추가할 매개변수와 중복 키값을 확인하기 위한 변수에 담는다.
        vQueryString = paramQueryString;
      } else {
        // 기존 문자열이 쿼리문자열이 아니고 앞서 url 이 없었다면 url 로 처리한다.
        vUrl = paramQueryString;
      }
    }

    if (vQueryString) {
      // 기존 문자열에 쿼리문자열이 있다면 중복된 키값이 있을때 덮어쓰기 위해 JSON 객체로 변환한다.(이후 이때 생성한 JSON 객체에 새로 추가할 키와 값을 추가한다.)
      const params = vQueryString.split('&');
      if (params && Array.isArray(params)) {
        for (const idx in params) {
          if (!params[idx]) {
            continue;
          }
          // 첫 '=' 에서만 나누고(값에 '=' 가 있을 수 있음, 예: base64), 인코딩을 풀어 두었다가 아래에서 다시 인코딩한다
          const eqIdx = params[idx].indexOf('=');
          const paramKey = S2Util._decodeQueryComponent(
            eqIdx > -1 ? params[idx].substring(0, eqIdx) : params[idx]
          );
          const paramValue =
            eqIdx > -1 ? S2Util._decodeQueryComponent(params[idx].substring(eqIdx + 1)) : '';
          const prevValue = Object.prototype.hasOwnProperty.call(vJSONObject, paramKey)
            ? vJSONObject[paramKey]
            : undefined;
          if (prevValue !== undefined) {
            if (!Array.isArray(prevValue)) {
              vJSONObject[paramKey] = [prevValue];
            }
            vJSONObject[paramKey].push(paramValue);
          } else {
            vJSONObject[paramKey] = paramValue;
          }
        }
      }
    }

    const paramJSONType = S2Util.s2DataType(paramJSON);
    if (paramJSONType.type === 'json') {
      const paramJSONObject =
        paramJSONType.detailType === 'string' ? JSON.parse(paramJSON) : paramJSON;

      if (Object.keys(vJSONObject).length > 0) {
        // 기존 쿼리문자열로 생성한 JSON 객체가 있다면 변환할 JSON 을 추가하여 둘사이에 중복된 키값을 제거한다.
        for (const key in paramJSONObject) {
          const value = paramJSONObject[key];
          if (value !== undefined && value !== null) {
            vJSONObject[key] = value;
          }
        }
      } else {
        vJSONObject = paramJSONObject;
      }
    }

    let resultQueryString = '';
    for (const key in vJSONObject) {
      const valueArr = Array.isArray(vJSONObject[key]) ? vJSONObject[key] : [vJSONObject[key]];
      for (const idx in valueArr) {
        const value = valueArr[idx];
        // 0·false 는 보내고 null·undefined·빈 문자열만 뺀다. 키와 값은 인코딩한다 (그대로 두면 '&'·'#'·'+'·'=' 가 든
        // 값이 다른 매개변수로 쪼개지거나 잘리거나 공백이 됨)
        if (value !== undefined && value !== null && value !== '') {
          if (resultQueryString) {
            resultQueryString += '&';
          }
          resultQueryString += `${encodeURIComponent(key)}=${encodeURIComponent(value)}`;
        }
      }
    }
    return vUrl + (vUrl && resultQueryString ? '?' : '') + resultQueryString + vHash;
  },
  /**
   * @private
   * 쿼리 문자열의 한 부분을 푼다 ('+' 는 공백). 잘못된 인코딩이면 그대로 둔다.
   * @param {string} part 풀 문자열
   * @returns {string} 푼 문자열
   */
  _decodeQueryComponent(part) {
    try {
      return decodeURIComponent(part.replace(/\+/g, ' '));
    } catch {
      return part;
    }
  },
  /**
   * 쿼리 문자열(예: 'key1=value1&key2=value2')을 JSON 객체로 변환한다.
   * 쿼리 문자열의 시작에 '?'는 있어도 되고 없어도 된다.
   * 키와 값의 인코딩은 풀어서 돌려준다. '=' 가 없는 키(예: 'key')의 값은 null, 빈 값(예: 'key=')은 빈 문자열이다.
   *
   * @param {string} paramQueryString - JSON 객체로 변환할 쿼리 문자열.
   * @returns {object} - 쿼리 문자열이 변환된 JSON 객체. 유효하지 않은 입력은 빈 객체({})를 반환한다.
   *
   * @example
   * S2Util.queryStringToJson('a=1&b=2');      // {a: '1', b: '2'} 반환
   * S2Util.queryStringToJson('?name=%ED%99%8D&key=&flag'); // {name: '홍', key: '', flag: null} 반환
   */
  queryStringToJson(paramQueryString) {
    const result = {};
    if (paramQueryString && typeof paramQueryString == 'string') {
      const query = paramQueryString.startsWith('?') ? paramQueryString.slice(1) : paramQueryString;
      const params = query.split('&');
      for (const idx in params) {
        if (!params[idx]) {
          continue;
        }
        // 첫 '=' 에서만 나눈다 (값에 '=' 가 있을 수 있음)
        const eqIdx = params[idx].indexOf('=');
        const key = S2Util._decodeQueryComponent(
          eqIdx > -1 ? params[idx].substring(0, eqIdx) : params[idx]
        );
        result[key] = eqIdx > -1 ? S2Util._decodeQueryComponent(params[idx].substring(eqIdx + 1)) : null;
      }
    }
    return result;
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
   * 값 치환: 주어진 'value'가 null, undefined, 0, false, 빈 문자열('') 등의 falsy 값일 경우
   * 'defaultValue'로 치환하여 반환한다.
   *
   * @param {*} value - 치환할 대상 값.
   * @param {*} [defaultValue = ''] - value가 falsy일 경우 반환할 기본값. 기본값은 빈 문자열('')이다.
   * @returns {*} - value가 truthy이면 value를, falsy이면 defaultValue를 반환한다.
   *
   * @example
   * S2Util.cast('hello', 'default'); // 'hello' 반환
   * S2Util.cast(null, 'default');    // 'default' 반환
   * S2Util.cast(0, 100);             // 100 반환 (0은 falsy)
   * S2Util.cast(undefined);          // '' 반환 (기본값)
   */
  cast(value, defaultValue = '') {
    return value ? value : defaultValue;
  },
  /**
   * 숨겨진 iframe을 사용하여 지정된 URL로 GET 요청을 보내 파일 다운로드를 트리거한다.
   * 이전에 생성된 'hiddenIframe'을 모두 제거한 후, 새로운 iframe을 생성하여 요청을 보낸다.
   *
   * @param {string} url - 파일을 다운로드할 서버의 URL.
   * @param {object} [param] - URL 쿼리 문자열로 변환하여 요청에 추가할 JSON 형태의 매개변수 객체.
   * @returns {void}
   *
   * @requires S2Util.jsonToQueryString
   *
   * @example
   * S2Util.downloadFile('/api/download', {fileId: 10, type: 'pdf'});
   */
  downloadFile(url, param) {
    const frames = document.getElementsByName('hiddenIframe');

    if (frames != null && frames.length > 0) {
      for (let i = 0; i < frames.length; i++) {
        frames[i].parentElement.removeChild(frames[i]);
      }
    }

    const iframe = document.createElement('iframe');
    iframe.setAttribute('src', S2Util.jsonToQueryString(param, url));
    iframe.setAttribute('name', 'hiddenIframe');
    iframe.setAttribute('width', '0px');
    iframe.setAttribute('height', '0px');

    document.body.appendChild(iframe);
  },
  /**
   * Base64로 인코딩된 문자열을 ArrayBuffer 형태의 바이너리 데이터로 변환한다.
   * 이 함수는 일반적으로 파일 다운로드 또는 Blob 생성 시 필요하다.
   *
   * @param {string} base64 - Base64 인코딩된 문자열. (예: 'SGVsbG8gV29ybGQ=')
   * @returns {ArrayBuffer} - 변환된 ArrayBuffer 바이너리 데이터.
   *
   * @example
   * const base64String = 'SGVsbG8gV29ybGQ='; // "Hello World"
   * const arrayBuffer = S2Util.base64ToArrayBuffer(base64String);
   * arrayBuffer는 이제 11바이트의 ArrayBuffer 객체가 된다.
   */
  base64ToArrayBuffer(base64) {
    const binaryString = atob(base64);
    const bytes = new Uint8Array(binaryString.length);
    for (let i = 0; i < binaryString.length; i++) {
      bytes[i] = binaryString.charCodeAt(i);
    }
    return bytes.buffer;
  },
  /**
   * Base64 인코딩된 문자열을 파일명과 파일 타입을 지정하여 File 객체로 변환한다.
   * File 객체는 주로 폼 데이터(FormData)를 통해 서버로 파일을 전송할 때 사용된다.
   *
   * @param {string} base64 - Base64 인코딩된 파일 데이터 문자열. (Data URL에서 헤더(data:type/subtype;base64,)를 제외한 부분)
   * @param {string} fileName - 생성될 File 객체의 파일명.
   * @param {string} fileType - 생성될 File 객체의 MIME 타입 (예: 'image/png', 'application/pdf').
   * @returns {File} - 생성된 File 객체.
   *
   * @requires S2Util.base64ToArrayBuffer
   *
   * @example
   * const base64Data = 'iVBORw0KGgoAAAANSUhEUgA...';
   * const file = S2Util.base64ToFile(base64Data, 'image.png', 'image/png');
   * file은 File 객체로, FormData에 추가하여 업로드할 수 있다.
   */
  base64ToFile(base64, fileName, fileType) {
    return new File([S2Util.base64ToArrayBuffer(base64)], fileName, { type: fileType });
  },
  /**
   * Base64 인코딩된 문자열을 File 객체를 거쳐 Blob 객체로 변환하고, 파일 이름과 Blob 객체를 포함하는 JSON 객체를 반환한다.
   * Blob 객체는 주로 이미지 미리보기 또는 파일 다운로드를 위해 클라이언트 측 메모리에서 바이너리 데이터를 처리할 때 사용된다.
   *
   * @param {string} base64 - Base64 인코딩된 파일 데이터 문자열.
   * @param {string} fileName - 생성될 Blob에 연관된 파일명.
   * @param {string} fileType - 생성될 Blob의 MIME 타입 (예: 'image/jpeg').
   * @returns {{name: string, blob: Blob}} - 파일 이름(name)과 Blob 객체(blob)를 포함하는 객체.
   *
   * @requires S2Util.base64ToFile
   *
   * @example
   * const base64 = 'iVBORw0KGgoAAAA...';
   * const result = S2Util.base64ToBlob(base64, 'myImage.jpg', 'image/jpeg');
   * // result는 {name: 'myImage.jpg', blob: Blob} 형태가 된다.
   */
  base64ToBlob(base64, fileName, fileType) {
    const file = S2Util.base64ToFile(base64, fileName, fileType);
    return {
      name: file.name,
      blob: new Blob([file], { type: file.type })
    };
  },
  /**
   * URL 및 파일 이름 안전 Base64(Base64URL) 문자열을 Uint8Array 형태의 바이너리 데이터로 변환한다.
   * Base64URL 형식의 문자열은 일반 Base64와 달리 '+', '/' 대신 '-', '_'를 사용하며, 패딩이 생략될 수 있다.
   *
   * @param {string} base64String - 변환할 Base64URL 문자열. (패딩이 생략되어 있을 수 있음)
   * @returns {Uint8Array} - 변환된 Uint8Array 바이너리 데이터.
   *
   * @example
   * const urlBase64 = 'some-safe-string';
   * const byteArray = S2Util.urlBase64ToUint8Array(urlBase64);
   */
  urlBase64ToUint8Array(base64String) {
    const padding = '='.repeat((4 - (base64String.length % 4)) % 4);
    const base64 = (base64String + padding).replace(/-/g, '+').replace(/_/g, '/');

    const rawData = window.atob(base64);
    const outputArray = new Uint8Array(rawData.length);

    for (let i = 0; i < rawData.length; ++i) {
      outputArray[i] = rawData.charCodeAt(i);
    }
    return outputArray;
  },
  /**
   * 커스텀 DOM 기반의 alert 창을 생성하여 메시지를 표시하고, '확인' 버튼 클릭 시 콜백 함수를 실행한다.
   * 이 함수는 Promise를 반환하여 async/await 문법으로 비동기 결과를 받을 수 있으며,
   * 동시에 기존의 콜백(callback) 방식도 지원하여 하위 호환성을 유지합니다.
   *
   * @param {string|Node} message - 알림창에 표시할 메시지. 문자열은 텍스트로 표시되며(줄바꿈은 \n), HTML 이 필요하면 Node 를 넘긴다.
   * @param {function} [callback] - '확인' 버튼 클릭 시 실행할 콜백 함수.
   * @returns {Promise<void>}
   *
   * @example
   * // async/await 방식
   * await S2Util.alert('작업이 완료되었습니다.');
   * console.log('알림 확인 완료');
   *
   * // callback 방식
   * S2Util.alert('작업이 완료되었습니다.', function() {
   *   console.log('알림 확인!');
   * });
   */
  /**
   * Removes an alert/confirm window. If the stylesheet gives {@code .s2-closing} an animation (fade-out etc.) it is removed
   * when that ends, otherwise at once. Callbacks and promises do not wait for it.
   * <p><b>[한국어 설명]</b></p>
   * 알림·확인 창을 지운다. CSS 가 {@code .s2-closing} 에 움직임(서서히 사라지기 등)을 정했으면 끝난 뒤, 없으면 곧바로 지운다.
   * 콜백·Promise 는 기다리지 않는다(부른 쪽이 곧바로 이어 가게). 닫히는 동안은 다시 누르지 못하게 CSS 가 pointer-events 를 끈다.
   *
   * @param {HTMLElement} el - 지울 창(#alert·#confirm)
   */
  _dismissDialog(el) {
    if (typeof getComputedStyle !== 'function' || !el.classList) {
      el.remove();
      return;
    }
    el.classList.add('s2-closing');
    const name = getComputedStyle(el).animationName;
    if (!name || name === 'none') {
      el.remove();
      return;
    }
    let done = false;
    const finish = () => {
      if (!done) {
        done = true;
        el.remove();
      }
    };
    el.addEventListener('animationend', finish, { once: true });
    setTimeout(finish, 400); // 움직임이 끝났다는 알림이 오지 않아도(창이 가려짐 등) 남지 않게
  },

  alert(message, callback) {
    return new Promise((resolve) => {
      const alertDiv = document.createElement('div');
      alertDiv.id = 'alert';
      alertDiv.classList.add('s2');
      alertDiv.setAttribute('role', 'dialog');
      alertDiv.setAttribute('aria-modal', 'true');

      const alertElement = document.createElement('div');

      const alertWrapper = document.createElement('div');
      alertWrapper.id = 'alert-wrapper';

      const alertTitle = document.createElement('div');
      alertTitle.id = 'alert-title';

      const span = document.createElement('span');
      S2Util.setMessage(span, message);

      const alertButton = document.createElement('button');
      alertButton.id = 'alert-button';
      alertButton.type = 'button';
      alertButton.textContent = '확인';

      let settled = false;
      const closeAlert = () => {
        if (settled) {
          return;
        }
        settled = true;
        document.removeEventListener('keydown', handleAlertKeydown, true);
        S2Util._dismissDialog(alertDiv);
        if (typeof callback === 'function') {
          callback();
        }
        resolve();
      };

      const handleAlertKeydown = (event) => {
        // 여러 창이 겹쳐 있으면 맨 위 창만 처리한다 (먼저 등록된 아래 창이 키를 가로채 닫히지 않도록)
        if ((event.key !== 'Enter' && event.key !== 'Escape') || !S2Util._isTopDialog(alertDiv)) {
          return;
        }
        event.preventDefault();
        event.stopPropagation();
        event.stopImmediatePropagation();
        closeAlert();
      };

      alertButton.addEventListener('click', function () {
        closeAlert();
      });

      alertTitle.appendChild(span);
      alertWrapper.appendChild(alertTitle);
      alertWrapper.appendChild(alertButton);
      alertElement.appendChild(alertWrapper);
      alertDiv.appendChild(alertElement);

      document.body.appendChild(alertDiv);
      document.addEventListener('keydown', handleAlertKeydown, true);
      alertButton.focus();
    });
  },
  /**
   * 커스텀 DOM 기반의 confirm 창을 생성하여 사용자에게 확인 메시지를 표시한다.
   * 이 함수는 Promise를 반환하여 async/await 문법으로 비동기 결과를 받을 수 있으며,
   * 동시에 기존의 콜백(callback) 방식도 지원하여 하위 호환성을 유지합니다.
   *
   * @param {string|Node} message - 확인창에 표시할 메시지. 문자열은 텍스트로 표시되며(줄바꿈은 \n), HTML 이 필요하면 Node 를 넘긴다.
   * @param {function|object} [callback] - '확인' 버튼 클릭 시 실행할 콜백 함수. 콜백 없이 옵션만 넘기려면 이 자리에 옵션 객체를 넘겨도 된다.
   * @param {object} [option] - 확인창 설정.
   * @param {string} [option.okText = '확인'] - 확인 버튼 글자(예: '광고 끄기'). 화면 언어에 맞는 문구를 넘긴다.
   * @param {string} [option.cancelText = '취소'] - 취소 버튼 글자(예: '그대로 두기').
   * @param {boolean} [option.danger = false] - 되돌릴 수 없는 동작(지우기 등)이면 true — 확인 버튼에 `s2-danger` 를 붙인다(기본 CSS 는 빨강).
   * @returns {Promise<boolean>} - 확인 클릭 시 true, 취소 클릭 시 false.
   *
   * @example
   * // async/await 방식
   * const isConfirmed = await S2Util.confirm('정말로 삭제하시겠습니까?');
   *
   * // 버튼 글자 바꾸기
   * const off = await S2Util.confirm('광고를 끌까요?', { okText: '광고 끄기', cancelText: '그대로 두기' });
   *
   * // 되돌릴 수 없는 동작 — 확인 버튼을 위험 색으로
   * const gone = await S2Util.confirm('지운 글은 되돌릴 수 없어요', { okText: '지우기', danger: true });
   * if (isConfirmed) { ... }
   *
   * // callback 방식
   * S2Util.confirm('정말로 삭제하시겠습니까?', function() {
   *   console.log('사용자가 확인했습니다.');
   * });
   */
  /**
   * @private
   * alert·confirm 창 중 가장 나중에 붙은(맨 위) 창인지 확인한다.
   * @param {Element} dialog 확인할 창
   * @returns {boolean} 맨 위 창이면 true
   */
  _isTopDialog(dialog) {
    const dialogs = document.querySelectorAll('#alert.s2, #confirm.s2');
    return dialogs.length === 0 || dialogs[dialogs.length - 1] === dialog;
  },
  confirm(message, callback, option) {
    if (callback && typeof callback === 'object') {
      option = callback;
      callback = undefined;
    }
    option = option || {};
    const existingConfirms = Array.from(document.querySelectorAll('#confirm.s2'));
    const activeConfirm = existingConfirms.find(
      (element) => element.dataset.s2ManagedConfirm === 'true'
    );
    if (activeConfirm) {
      activeConfirm.querySelector('#confirm-button2')?.focus();
      return Promise.resolve(false);
    }
    existingConfirms.forEach((element) => element.remove());

    return new Promise((resolve) => {
      const confirmDiv = document.createElement('div');
      confirmDiv.id = 'confirm';
      confirmDiv.classList.add('s2');
      confirmDiv.dataset.s2ManagedConfirm = 'true';
      confirmDiv.setAttribute('role', 'dialog');
      confirmDiv.setAttribute('aria-modal', 'true');

      const innerDiv = document.createElement('div');

      const confirmWrapper = document.createElement('div');
      confirmWrapper.id = 'confirm-wrapper';

      const confirmTitle = document.createElement('div');
      confirmTitle.id = 'confirm-title';

      const titleSpan = document.createElement('span');
      S2Util.setMessage(titleSpan, message);

      const confirmTitleDesc = document.createElement('div');
      confirmTitleDesc.id = 'confirm-title-desc';

      const confirmButtonWrapper = document.createElement('div');
      confirmButtonWrapper.id = 'confirm-button-wrapper';

      const confirmButton1 = document.createElement('button');
      confirmButton1.id = 'confirm-button1';
      confirmButton1.type = 'button';
      confirmButton1.textContent = option.cancelText || '취소';

      const confirmButton2 = document.createElement('button');
      confirmButton2.id = 'confirm-button2';
      confirmButton2.type = 'button';
      confirmButton2.textContent = option.okText || '확인';
      if (option.danger) {
        confirmButton2.classList.add('s2-danger');
      }

      let settled = false;
      const closeConfirm = (confirmed) => {
        if (settled) {
          return;
        }
        settled = true;
        document.removeEventListener('keydown', handleConfirmKeydown, true);
        S2Util._dismissDialog(confirmDiv);
        if (confirmed && typeof callback === 'function') {
          callback();
        }
        resolve(confirmed);
      };

      const handleConfirmKeydown = (event) => {
        // 여러 창이 겹쳐 있으면 맨 위 창만 처리한다 (먼저 등록된 아래 창이 키를 가로채 닫히지 않도록)
        if ((event.key !== 'Enter' && event.key !== 'Escape') || !S2Util._isTopDialog(confirmDiv)) {
          return;
        }
        event.preventDefault();
        event.stopPropagation();
        event.stopImmediatePropagation();
        closeConfirm(event.key === 'Enter');
      };

      confirmButton1.addEventListener('click', function () {
        closeConfirm(false);
      });

      confirmButton2.addEventListener('click', function () {
        closeConfirm(true);
      });

      confirmTitle.appendChild(titleSpan);
      confirmButtonWrapper.appendChild(confirmButton1);
      confirmButtonWrapper.appendChild(confirmButton2);

      confirmWrapper.appendChild(confirmTitle);
      confirmWrapper.appendChild(confirmTitleDesc);
      confirmWrapper.appendChild(confirmButtonWrapper);

      innerDiv.appendChild(confirmWrapper);
      confirmDiv.appendChild(innerDiv);

      document.body.appendChild(confirmDiv);
      document.addEventListener('keydown', handleConfirmKeydown, true);
      confirmButton2.focus();
    });
  },
  /**
   * 주어진 HTML 내용을 담는 커스텀 모달 창을 생성하여 화면에 표시한다.
   * 모달은 body에 직접 추가되며, 여러 개의 모달을 중첩할 수 있도록 자동으로 ID를 부여한다.
   *
   * @param {string} content - 모달 본문(modal-body)에 들어갈 HTML 콘텐츠.
   * @param {object} [option] - 모달 설정 옵션 객체.
   * @param {string} [option.width = '80%'] - 모달 창의 너비 (CSS 값).
   * @param {string} [option.height = 'auto'] - 모달 창의 높이 (CSS 값).
   * @param {string} [option.title = ''] - 모달 헤더에 표시될 제목 (텍스트, HTML 이스케이프됨).
   * @param {string} [option.titleAlign = 'center'] - 제목의 텍스트 정렬 (CSS 값).
   * @param {string} [option.titleSize = '1.125rem'] - 제목의 폰트 크기 (CSS 값).
   * @param {string} [option.headerHtml = ''] - 제목 외에 헤더에 추가될 HTML 콘텐츠.
   * @param {boolean} [option.hideHeader = false] - 헤더를 숨기기.
   * @param {function} [callback] - 모달이 DOM에 추가된 후 실행될 콜백 함수. 첫 번째 인자로 모달의 셀렉터(#s2-modal-N)를 전달한다.
   * @returns {string} - 생성된 모달의 CSS 셀렉터 문자열 (예: '#s2-modal-1').
   *
   * @example
   * S2Util.showModal('<h1>내용</h1>', {title: '알림', width: '500px'}, (selector) => {
   * console.log(`${selector} 모달이 생성됨`);
   * });
   */
  showModal(content, option, callback) {
    if (!option) {
      option = {};
    }

    // 열린 모달 수 + 1 로 정하면 앞 모달을 닫은 뒤 새로 열 때 남아 있는 모달과 id 가 겹치므로 비어 있는 번호를 찾는다
    let modelNo = document.querySelectorAll('.s2-modal').length + 1;
    while (document.getElementById(`s2-modal-${modelNo}`)) {
      modelNo++;
    }
    const modalSelector = `#s2-modal-${modelNo}`;

    let modalHeader = '';
    if (!option.hideHeader) {
      modalHeader = `
        <div class="modal-header">
          <h2 class="modal-title" id="s2-modal-title-${modelNo}">${S2Util.escapeHtml(option.title)}&nbsp;</h2>
          ${option.headerHtml ? option.headerHtml : ''}
          <button class="close-button" aria-label="닫기">&times;</button>
        </div>
      `;
    }

    S2Util.replaceChildren(
      document.body,
      `
        <div id="s2-modal-${modelNo}" class="s2-modal" role="dialog" aria-modal="true" aria-labelledby="s2-modal-title-${modelNo}" aria-describedby="s2-modal-description-${modelNo}">
          <div class="modal-content" style="width: ${S2Util.escapeHtml(option.width || '80%')}; height: ${S2Util.escapeHtml(option.height || 'auto')}">
            ${modalHeader}
            ${option.hideHeader ? '<button class="close-button no-header" aria-label="닫기">&times;</button>' : ''}
            <div class="modal-body" id="s2-modal-description-${modelNo}">
              ${content}
            </div>
          </div>
        </div>
      `,
      {
        isAppend: true,
        onNodeReady: (node) => {
          if (node) {
            const closeButton = node.querySelector('.close-button');
            if (closeButton) {
              closeButton.addEventListener('click', () => {
                node.remove();
              });
            }
          }
        }
      }
    );

    if (typeof callback === 'function') {
      callback(modalSelector, option);
    }

    return modalSelector;
  },
  /**
   * 지정된 CSS 선택자를 가진 모달 창을 닫는다.
   *
   * @param {string} modalSelector - 닫을 모달의 CSS 선택자
   * @returns {void}
   */
  hideModal(modalSelector) {
    const closeModalBtn = document.querySelector(`${modalSelector} .close-button`);
    if (closeModalBtn) {
      closeModalBtn.click();
    }
  },
  /**
   * 글자를 클립보드에 복사한다(링크 복사 등).
   * 보안 연결(https·localhost)에서는 Clipboard API 를 쓰고, 아니거나 거부되면 숨은 입력칸을 골라 복사하는 방식으로 대신한다
   * (사내망 http 주소처럼 Clipboard API 가 없는 곳).
   *
   * @param {string} text - 복사할 글자
   * @returns {Promise<boolean>} 복사했으면 true
   *
   * @example
   * if (await S2Util.copyText(location.href)) S2Util.showToast('링크를 복사했어요');
   */
  copyText(text) {
    const value = String(text == null ? '' : text);
    if (navigator.clipboard && window.isSecureContext) {
      return navigator.clipboard.writeText(value).then(
        () => true,
        () => S2Util._copyWithSelection(value)
      );
    }
    return Promise.resolve(S2Util._copyWithSelection(value));
  },
  /**
   * @private
   * 숨은 입력칸에 넣고 골라 복사한다(Clipboard API 를 못 쓸 때).
   * @param {string} value 복사할 글자
   * @returns {boolean} 복사했으면 true
   */
  _copyWithSelection(value) {
    const area = document.createElement('textarea');
    area.value = value;
    area.setAttribute('readonly', '');
    area.style.cssText = 'position:fixed;top:0;left:0;opacity:0;pointer-events:none';
    document.body.appendChild(area);
    area.select();
    let copied = false;
    try {
      copied = document.execCommand('copy');
    } catch (e) {
      copied = false;
    }
    area.remove();
    return copied;
  },
  /**
   * 토스트 기본값 — showToast 에 옵션을 주지 않은 항목은 이 값을 쓴다. 사이트 전체에서 한 번 바꾸면 이후 모든 토스트에 적용된다.
   * (s2.util.js 는 모듈이라 한 페이지에서 한 번만 실행되므로, 페이지가 열릴 때 설정 코드에서 바꾼다)
   *
   * @type {{title: (string|false), delay: number, bounce: boolean, replace: boolean}}
   * @property {string|false} title - 제목 (기본 '알림'). false 면 제목 없이 본문 한 줄로 띄운다
   * @property {number} delay - 보이는 시간, 밀리초 (기본 5000)
   * @property {boolean} bounce - 내려오며 한 번 튀는 등장 효과 (기본 true)
   * @property {boolean} replace - 새 토스트를 띄울 때 떠 있던 토스트를 거둔다 (기본 false — 같은 자리에 겹쳐 가려지지 않게 하려면 true)
   *
   * @example
   * S2Util.toastDefaults.bounce = false; // 사이트 전체에서 튀지 않게 — 한 번만 켜려면 showToast(…, {bounce: true})
   * Object.assign(S2Util.toastDefaults, { title: false, replace: true }); // 제목 없는 한 줄이 기본, 새 토스트가 이전 것을 바꿈
   */
  toastDefaults: { title: '알림', delay: 5 * 1000, bounce: true, replace: false },
  /**
   * 사용자에게 간결한 알림 메시지(Toast)를 화면에 표시한다.
   * 토스트는 고유 ID가 부여되며, 일정 시간 후 자동으로 사라진다.
   *
   * @param {string|Node} message - 토스트 본문에 표시할 메시지. 문자열은 텍스트로 표시되며(줄바꿈은 \n), HTML 이 필요하면 Node 를 넘긴다.
   * @param {object} [option] - 토스트 설정 옵션 객체.
   * @param {string|false} [option.title = toastDefaults.title] - 토스트 상단에 표시될 제목 (텍스트, 기본 '알림'). false 면 제목 없이 본문 한 줄(`s2-toast--plain`).
   * @param {boolean} [option.replace = toastDefaults.replace] - true 면 떠 있던 토스트를 거두고 띄운다(같은 자리에 겹치지 않게).
   * @param {number} [option.delay = toastDefaults.delay] - 토스트가 화면에 표시될 시간(밀리초, 기본 5000).
   *   포인터를 올리거나 안쪽에 포커스가 있는 동안은 시간이 멈추고, 벗어나면 남은 시간(최소 1.5초)만큼 더 보인다 — 읽던 중이나 링크를 누르려는 순간 사라지지 않게.
   * @param {boolean} [option.bounce = toastDefaults.bounce] - 내려오며 한 번 튀는 등장 효과(기본 true). false 면 `s2-toast--no-bounce` 를 붙여 튀지 않고 내려온다(효과 모양은 CSS).
   * @param {string} [option.type = 'info'] - 종류: `info`(기본)·`success`·`warning`·`error`. `info` 가 아니면 `s2-toast--<종류>` 를 붙인다(모양은 CSS).
   *   화면 읽기 프로그램에는 `warning`·`error` 는 바로 끼어들어 읽히고(`role="alert"`), 나머지는 하던 말을 마친 뒤 읽힌다(`role="status"`). 모르는 값은 `info`.
   * @returns {void}
   *
   * @requires S2Util.uuid
   * @requires S2Util.hideToast
   *
   * @example
   * S2Util.showToast('파일 업로드가 완료되었습니다.', {title: '성공', delay: 5000});
   * S2Util.showToast('저장했어요', {bounce: false}); // 튀지 않고
   * S2Util.showToast('저장하지 못했어요', {type: 'error', delay: 4000}); // 실패 — s2-toast--error, role="alert"
   */
  showToast(message, option) {
    const toastId = S2Util.uuid();
    const settings = S2Util._toastSettings(option);
    if (settings.replace) {
      S2Util.hideToast();
    }

    const close = `<a href="#" class="fa-close close-sty02 btn-close-s2-toast" data-toast-id="${toastId}"><span class="close-btn" aria-label="닫기"></span></a>`;
    const tempContainer = document.createElement('div');
    tempContainer.innerHTML =
      settings.title === false
        ? `
            <div class="${S2Util._toastClassName(settings)}" id="${toastId}" role="${S2Util._toastRole(settings)}">
                <div class="flex-sty04">
                    <span class="toast-message"></span>
                    ${close}
                </div>
            </div>
        `
        : `
            <div class="${S2Util._toastClassName(settings)}" id="${toastId}" role="${S2Util._toastRole(settings)}">
                <div class="flex-sty04">
                    <strong class="ma-r10">${S2Util.escapeHtml(settings.title)}</strong>
                    ${close}
                </div>
                <div class="ma-t15">
                    <span class="toast-message"></span>
                </div>
            </div>
        `;

    const toastElement = tempContainer.querySelector('.s2-toast');
    S2Util.setMessage(toastElement.querySelector('.toast-message'), message);
    toastElement.querySelector('.btn-close-s2-toast').addEventListener('click', (event) => {
      event.preventDefault();
      S2Util.hideToast(event.currentTarget.dataset.toastId);
    });

    S2Util._placeToast(toastElement);
    S2Util._holdToast(toastElement, settings.delay, () => S2Util.hideToast(toastId));
  },
  /**
   * @private
   * 토스트를 delay 동안 보인 뒤 onTimeout 을 부른다. 포인터가 올라가 있거나 안쪽에 포커스가 있는 동안은 시간을 멈추고,
   * 둘 다 벗어나면 남은 시간(최소 TOAST_RESUME_MIN_MS)만큼 더 기다린다 — 읽는 중이나 링크·× 를 누르려는 순간 사라지지 않게.
   *
   * @param {Element} toastElement - 토스트 요소
   * @param {number} delay - 보이는 시간(밀리초)
   * @param {Function} onTimeout - 시간이 다 됐을 때 부를 함수(한 번)
   * @returns {void}
   */
  _holdToast(toastElement, delay, onTimeout) {
    let remaining = delay;
    let startedAt = Date.now();
    let timer = setTimeout(onTimeout, remaining);
    let hovered = false;
    let focused = false;
    const pause = () => {
      if (timer === null) return;
      clearTimeout(timer);
      timer = null;
      remaining -= Date.now() - startedAt;
    };
    const resume = () => {
      if (timer !== null || hovered || focused) return;
      remaining = Math.max(remaining, TOAST_RESUME_MIN_MS);
      startedAt = Date.now();
      timer = setTimeout(onTimeout, remaining);
    };
    toastElement.addEventListener('pointerenter', () => {
      hovered = true;
      pause();
    });
    toastElement.addEventListener('pointerleave', () => {
      hovered = false;
      resume();
    });
    toastElement.addEventListener('focusin', () => {
      focused = true;
      pause();
    });
    toastElement.addEventListener('focusout', (event) => {
      if (event.relatedTarget && toastElement.contains(event.relatedTarget)) return;
      focused = false;
      resume();
    });
  },
  /**
   * showToast 옵션에 toastDefaults 를 채운 값. 항목마다 옵션 → toastDefaults → 내장 기본값 순으로, 쓸 수 있는 첫 값을 고른다
   * (제목은 빈 문자열이 아닌 것, 시간은 숫자로 읽히는 것 — null·빈 문자열은 0 이 되어 바로 사라지므로 빼고, bounce 는 boolean).
   * 종류(type)는 기본값을 두지 않고 호출마다 정한다 — 아는 종류가 아니면 'info'.
   *
   * @param {object} [option] - showToast 의 옵션
   * @returns {{title: (string|false), delay: number, bounce: boolean, replace: boolean, type: string}}
   */
  _toastSettings(option) {
    const given = option || {};
    const defaults = S2Util.toastDefaults || {};
    const isDelay = (value) => value !== undefined && value !== null && value !== '' && !isNaN(value);
    const pick = (ok, ...values) => values.find(ok);
    return {
      // false 는 "제목 없이"라는 뜻이라 그대로 쓴다(빈 문자열·null 은 지금처럼 다음 값으로)
      title: pick((value) => value === false || !!value, given.title, defaults.title, '알림'),
      delay: pick(isDelay, given.delay, defaults.delay, 5 * 1000),
      bounce: pick((value) => typeof value === 'boolean', given.bounce, defaults.bounce, true),
      replace: pick((value) => typeof value === 'boolean', given.replace, defaults.replace, false),
      type: S2Util._toastTypes.includes(given.type) ? given.type : 'info'
    };
  },
  /** showToast 가 아는 종류 — 첫 값이 기본 */
  _toastTypes: ['info', 'success', 'warning', 'error'],
  /**
   * 토스트의 화면 읽기 역할 — 경고·실패는 바로 끼어들어 읽히게(alert), 나머지는 하던 말을 마친 뒤(status).
   *
   * @param {object} [settings] - _toastSettings 로 채운 값
   * @returns {string} role 값
   */
  _toastRole(settings) {
    return settings && (settings.type === 'warning' || settings.type === 'error') ? 'alert' : 'status';
  },
  /**
   * 토스트 요소의 클래스 — 등장 효과를 끄면(settings.bounce === false) `s2-toast--no-bounce`, 종류가 info 가 아니면 `s2-toast--<종류>` 를 더한다.
   *
   * @param {object} [settings] - _toastSettings 로 채운 값
   * @returns {string} 클래스 목록
   */
  _toastClassName(settings) {
    const type = settings && settings.type && settings.type !== 'info' && S2Util._toastTypes.includes(settings.type) ? ' s2-toast--' + settings.type : '';
    return 's2-toast toast-sty01 no-select' + (settings && settings.bounce === false ? ' s2-toast--no-bounce' : '') + type + (settings && settings.title === false ? ' s2-toast--plain' : '');
  },
  /**
   * 토스트를 열린 창에 가려지지 않는 곳에 붙인다. 모달 `<dialog>` 는 맨 위 층(top layer)에 떠서 z-index 로는 그 막 위로 올라갈 수 없고,
   * 창 밖의 요소는 브라우저가 누를 수 없게 막는다(inert). 그래서 모달 dialog 가 열려 있으면 그 안에 넣어 막 위에 보이고 닫기(×)도 눌리게 한다.
   * 토스트가 떠 있는 동안 창이 열리거나 닫히면(dialog 의 open 속성 변화) 그때 맨 위 모달 dialog(없으면 body)로 옮긴다 —
   * 화면을 그리기 전에(MutationObserver) 옮겨 깜박이지 않고, 등장 효과는 다시 돌지 않게 끈다. 지켜보기는 hideToast 가 끊는다(지우지 않고 떼어 낸 토스트는 다음 변화 때 끊김).
   * 열린 창이 없으면 body 에 붙인다(알림·확인 창보다는 CSS z-index 로 위).
   *
   * @param {HTMLElement} toastElement - 붙일 토스트 요소
   * @returns {void}
   */
  _placeToast(toastElement) {
    (S2Util._topModalDialog() || document.body).appendChild(toastElement);
    const observer = new MutationObserver(() => {
      if (!toastElement.isConnected) {
        S2Util._unwatchToast(toastElement);
        return;
      }
      const host = S2Util._topModalDialog() || document.body;
      if (toastElement.parentNode !== host) {
        toastElement.style.animation = 'none';
        host.appendChild(toastElement);
      }
    });
    observer.observe(document.documentElement, { attributes: true, attributeFilter: ['open'], subtree: true });
    TOAST_OBSERVERS.set(toastElement, observer);
  },
  /**
   * 토스트의 창 지켜보기를 끊는다(사라지기 시작하면 더 옮길 일이 없다).
   *
   * @param {HTMLElement} toastElement - 토스트 요소
   * @returns {void}
   */
  _unwatchToast(toastElement) {
    const observer = TOAST_OBSERVERS.get(toastElement);
    if (observer) {
      observer.disconnect();
      TOAST_OBSERVERS.delete(toastElement);
    }
  },
  /**
   * 맨 위 모달 dialog(없으면 null). 맨 위는 나중에 연 창인데 그 순서는 문서에서 알 수 없어서, 포커스가 들어 있는 모달 dialog 를 먼저 고른다
   * (showModal 은 포커스를 그 창 안으로 옮기고, 아래 창은 누를 수 없게 막힌다). 그런 창이 없으면 문서에서 마지막 모달 dialog.
   * `:modal` 을 모르는 브라우저(사파리 15.5 이하)는 열린 dialog 를 모달로 본다.
   *
   * @returns {HTMLDialogElement|null}
   */
  _topModalDialog() {
    const isModal = (dialog) => {
      try {
        return dialog.matches(':modal');
      } catch (e) {
        return true;
      }
    };
    const modals = Array.prototype.filter.call(document.querySelectorAll('dialog[open]'), isModal);
    const active = document.activeElement;
    const focused = active ? modals.find((dialog) => dialog.contains(active)) : null;
    return focused || modals[modals.length - 1] || null;
  },
  /**
   * 지정된 ID를 가진 토스트 알림 또는 모든 토스트 알림을 화면에서 숨기고 DOM에서 제거한다.
   * 제거 시 'fade-out' 클래스를 추가하여 CSS 트랜지션(transition)을 통한 부드러운 애니메이션 효과를 적용한다.
   *
   * @param {string} [toastId] - 제거할 대상 토스트의 고유 ID. ID를 지정하지 않으면 모든 토스트를 제거한다.
   * @returns {void}
   *
   * @example
   * // ID가 'abc-123'인 토스트 제거
   * S2Util.hideToast('abc-123');
   *
   * // 현재 활성화된 모든 토스트 제거
   * S2Util.hideToast();
   */
  hideToast(toastId) {
    const toastList = document.querySelectorAll('.s2-toast');
    if (toastList) {
      for (const toast of toastList) {
        if (toast && (!toastId || toast.id === toastId)) {
          S2Util._unwatchToast(toast);
          toast.classList.add('fade-out');
          toast.addEventListener(
            'transitionend',
            function () {
              toast.remove();
            },
            { once: true }
          );
          // 전환 효과가 없거나(동작 줄이기 설정, CSS 미적용 등) transitionend 가 오지 않아도 지운다
          setTimeout(() => toast.remove(), 1000);
        }
      }
    }
  },
  /**
   * 다음 페이지 로드 시 표시할 토스트 메시지를 sessionStorage 에 저장한다.
   *
   * @param {string|Node} message - 토스트 본문에 표시할 메시지
   * @param {object} [option] - 토스트 설정 옵션 객체
   * @returns {void}
   *
   * @example
   * S2Util.setSessionToast('저장되었습니다.');
   */
  setSessionToast(message, option) {
    try {
      sessionStorage.setItem(
        's2_pending_toast',
        JSON.stringify({ message: message, option: option })
      );
    } catch {
      // sessionStorage not available (e.g. private browsing mode)
    }
  },
  /**
   * sessionStorage 에 저장된 대기 중인 토스트 메시지를 표시하고 세션에서 삭제한다.
   *
   * @returns {void}
   *
   * @requires S2Util.showToast
   */
  showSessionToast() {
    try {
      const item = sessionStorage.getItem('s2_pending_toast');
      if (item) {
        sessionStorage.removeItem('s2_pending_toast');
        const data = JSON.parse(item);
        if (data && data.message) {
          S2Util.showToast(data.message, data.option);
        }
      }
    } catch {
      // sessionStorage not available (e.g. private browsing mode)
    }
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
  },
  /**
   * 범용 고유 식별자(UUID) 버전 4를 생성하여 반환한다.
   * 가능하다면 window.crypto.randomUUID()를 사용하고, 지원하지 않는 경우
   * 암호화적으로 안전한 난수(getRandomValues)를 사용하여 UUID v4 형식에 맞게 생성한다.
   *
   * @returns {string} - 표준 하이픈(-)으로 구분된 UUID v4 형식의 문자열 (예: 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx').
   *
   * @example
   * S2Util.uuid(); // '550e8400-e29b-41d4-a716-446655440000' 형태의 문자열 반환
   */
  uuid() {
    let uuid = '';
    try {
      const cryptoObj = typeof crypto !== 'undefined' ? crypto : window.msCrypto;

      if (cryptoObj.randomUUID) {
        uuid = cryptoObj.randomUUID();
      } else {
        const bytes = cryptoObj.getRandomValues(new Uint8Array(16));
        // UUID v4: 버전 4 (6번째 바이트 상위 4비트 0100)
        bytes[6] = (bytes[6] & 0x0f) | 0x40;
        // UUID v4: 변형 (8번째 바이트 상위 2비트 10)
        bytes[8] = (bytes[8] & 0x3f) | 0x80;
        const hex = Array.from(bytes)
          .map((b) => b.toString(16).padStart(2, '0'))
          .join('');
        uuid = `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
      }
    } catch (e) {
      console.error('UUID 생성 실패:', e);
    }
    return uuid;
  },
  /**
   * 지정된 요소(들)의 숫자를 애니메이션으로 카운트업하는 함수
   * @param {HTMLElement | HTMLElement[] | NodeList} elements - 숫자가 표시될 HTML 요소(들)
   * @param {Object} [options] - 설정 옵션
   * @param {number} [options.duration = 2000] - 애니메이션 지속 시간 (밀리초)
   * @param {string} [options.locale = 'ko-KR'] - 'ko-KR': 한국식(1,234,567), 'de-DE' 유럽식(1.234.567), 지정하지 않음: 숫자만 표시
   * @returns {Object} - 애니메이션 제어 객체 { stop: (index) => void, stopAll: () => void }
   *   - stop(index): 지정된 인덱스의 요소 애니메이션 중지
   *   - stopAll(): 모든 요소의 애니메이션 중지
   *
   * - 요소(들)의 innerText에서 숫자를 추출하여 0부터 목표값까지 부드럽게 증가.
   * - 애니메이션은 options.duration 후 자동 종료.
   * - 입력값이 유효하지 않은 경우 경고를 출력하고 0을 표시.
   *
   * @example
   * // 단일 요소 (한국식 포맷)
   * const singleElement = document.querySelector('.counter');
   * const singleCounter = S2Util.animateNumber(singleElement, { duration: 3000 }); // 3초 후 자동 종료
   *
   * // 다중 요소 (미국식 포맷)
   * const multipleElements = document.querySelectorAll('.counter');
   * const multiCounter = S2Util.animateNumber(multipleElements, {
   *   duration: 3000,
   *   locale: 'de-DE' // 유럽식 포맷
   * }); // 3초 후 자동 종료
   *
   * // 수동 중지
   * setTimeout(() => multiCounter.stop(0), 1000); // 첫 번째 요소 1초 후 중지
   * setTimeout(() => multiCounter.stopAll(), 2000); // 모든 요소 2초 후 중지
   */
  animateNumber(elements, options) {
    const defaultOptions = {
      duration: 2000,
      locale: ''
    };

    // 1. 객체 전개 구문 ({...}) 대신 Object.assign() 사용 (ES6)
    const settings = Object.assign({}, defaultOptions, options);

    // 2. 옵셔널 체이닝 (?.) 대신 명시적인 조건문 사용
    // options && Number.isFinite(options.duration) 로직으로 대체
    settings.duration =
      options && Number.isFinite(options.duration) ? options.duration : defaultOptions.duration;

    // options && typeof options.locale === 'string' 로직으로 대체
    settings.locale = options && typeof options.locale === 'string' ? options.locale : null;

    // 단일 요소를 배열로 변환
    // Array.from()은 ES6 문법입니다.
    const elementArray =
      elements instanceof NodeList
        ? Array.from(elements)
        : Array.isArray(elements)
          ? elements
          : [elements];

    // 각 요소별 애니메이션 상태 관리
    const animations = elementArray.map(() => ({ frameId: null }));

    function formatNumber(num) {
      if (settings.locale) {
        // toLocaleString은 ES1(1997)부터 존재하지만, options 객체를 받는 것은 ES2018입니다.
        // 하지만 locale 인자만 받는 기본 형태는 구형 브라우저에서도 지원될 수 있으므로 유지합니다.
        return Math.round(num).toLocaleString(settings.locale);
      }
      return Math.round(num).toString(); // 콤마 없이 숫자만
    }

    // 각 요소에 대해 애니메이션 실행
    elementArray.forEach((element, index) => {
      const targetString = element.innerText;
      const cleanedString = targetString.replace(/,/g, '');
      const target = parseInt(cleanedString, 10);

      if (!Number.isFinite(target)) {
        console.warn('유효하지 않은 숫자 형식 (요소 ' + index + '):', targetString); // 템플릿 리터럴(ES6) 대신 문자열 연결 사용
        element.innerText = '0';
        return;
      }

      const startTime = performance.now();

      // 화살표 함수는 ES6 문법이므로 유지합니다.
      const animate = function (currentTime) {
        // 함수 선언식으로 변경해도 무방하지만, const animate = (currentTime) => ... 도 ES6이므로 유지
        const elapsed = currentTime - startTime;
        const progress = Math.min(elapsed / settings.duration, 1);
        const current = target * progress;
        element.innerText = formatNumber(current);

        if (progress < 1) {
          animations[index].frameId = requestAnimationFrame(animate);
        } else {
          element.innerText = targetString; // 원본 문자열 복원
        }
      };

      animations[index].frameId = requestAnimationFrame(animate);
    });

    return {
      stop: function (index) {
        if (Number.isFinite(index) && animations[index]) {
          cancelAnimationFrame(animations[index].frameId);
        }
      },
      stopAll: function () {
        animations.forEach(function (anim) {
          // 화살표 함수 대신 function 키워드 사용 (호환성 확보)
          cancelAnimationFrame(anim.frameId);
        });
      }
    };
  }
};

/**
 * DOM 이벤트 초기화(바인딩) 함수
 *
 * @example
 * <script type="module">
 *     import { initializeS2DomEvents } from './js/s2.util.js'; // Thymeleaf 는 '[[@{/js/s2.util.js}]]' 형태로 경로 지정
 *     document.addEventListener('DOMContentLoaded', initializeS2DomEvents);
 * </script>
 */
// initializeS2DomEvents()가 여러 번 호출되어도(예: ajax로 페이지 일부를 교체한 뒤 재초기화하는 패턴)
// document/body에 위임된 전역 리스너와 XMLHttpRequest.prototype.open 패치가 중복 등록되지 않도록 막는 플래그.
let g_s2DomEventsInitialized = false;

export const initializeS2DomEvents = () => {
  if (!g_s2DomEventsInitialized) {
    g_s2DomEventsInitialized = true;

    // 세션 스토리지에 대기 중인 토스트 표시
    S2Util.showSessionToast();

    document.addEventListener('ajaxStart', () => {
      // const spinner = document.createElement('div');
      // spinner.id = 'ui-gSpinner';
      // spinner.innerHTML = '<img src="./public/images/spinner-big.gif"/>';
      // document.body.appendChild(spinner);
    });

    document.addEventListener('ajaxStop', () => {
      // const spinner = document.getElementById('ui-gSpinner');
      // if (spinner) {
      //     spinner.remove();
      // }

      if (window.eGovUnitTop) {
        // 세션만료 남은시간을 초기화한다.
        window.eGovUnitTop.latestTime = window.eGovUnitTop.getCookie('egovLatestServerTime');
        window.eGovUnitTop.expireTime = window.eGovUnitTop.getCookie('egovExpireSessionTime');
        window.eGovUnitTop.init();
      }
    });

    // 기존 XMLHttpRequest 오픈 메서드를 저장
    const originalOpen = XMLHttpRequest.prototype.open;

    // AJAX 이벤트를 트리거하는 함수
    const triggerAjaxEvent = (eventType) => {
      const event = new Event(eventType);
      document.dispatchEvent(event);
    };

    // XMLHttpRequest 오픈 메서드 재정의
    XMLHttpRequest.prototype.open = function (...args) {
      this.addEventListener('loadstart', () => triggerAjaxEvent('ajaxStart'));
      this.addEventListener('loadend', () => triggerAjaxEvent('ajaxStop'));
      originalOpen.apply(this, args);
    };
  }

  // initializeS2DomEvents()가 다시 호출되어(예: ajax로 페이지 일부를 교체한 뒤 재초기화) 이미 처리된 요소를
  // 다시 순회하더라도, 같은 종류의 리스너가 그 요소에 중복으로 붙지 않도록 요소별로 바인딩 여부를 기록한다.
  const bindKeyupOnce = (element, flagName, listener) => {
    const datasetKey = `s2Bound${flagName}`;
    if (element.dataset[datasetKey] === 'true') {
      return;
    }
    element.dataset[datasetKey] = 'true';
    element.addEventListener('keyup', listener);
  };

  document.querySelectorAll('[sch-enter]').forEach((element) => {
    if (element.dataset.s2SchEnterBound === 'true') {
      return;
    }
    element.dataset.s2SchEnterBound = 'true';

    element.addEventListener('keydown', function (e) {
      if (e.key === 'Enter') {
        // [sch-enter] 요소에서 Enter 키를 누르면 기본 동작을 방지
        e.preventDefault();
      }
    });

    if (element.type !== 'hidden' && element.type !== 'button') {
      element.addEventListener('keyup', function (e) {
        if (!element.hasAttribute('readonly') && e.key === 'Enter') {
          const optionArr = element.getAttribute('sch-enter').split(':');
          const functionName = optionArr[0];

          if (window[functionName] && typeof window[functionName] === 'function') {
            window[functionName](...optionArr.slice(1));
          }
          e.preventDefault();
        }
      });
    }
  });

  // input:text[alphabetNumber] 요소 입력 정규화
  document.querySelectorAll('input[type="text"][alphabetNumber]').forEach((element) => {
    bindKeyupOnce(element, 'AlphabetNumber', () => {
      element.value = element.value.replace(/[^a-zA-Z0-9:_.-]/gi, '');
    });
  });

  // input:text[alphabetOnly] 요소 입력 정규화
  document.querySelectorAll('input[type="text"][alphabetOnly]').forEach((element) => {
    bindKeyupOnce(element, 'AlphabetOnly', () => {
      element.value = element.value.replace(/[^a-zA-Z:_]/gi, '');
    });
  });

  // input:text[toLowerCase] 요소 소문자로 변환
  document.querySelectorAll('input[type="text"][toLowerCase]').forEach((element) => {
    bindKeyupOnce(element, 'ToLowerCase', () => {
      element.value = element.value.toLowerCase();
    });
  });

  // input:text[toUpperCase] 요소 대문자로 변환
  document.querySelectorAll('input[type="text"][toUpperCase]').forEach((element) => {
    bindKeyupOnce(element, 'ToUpperCase', () => {
      element.value = element.value.toUpperCase();
    });
  });

  // input:text[numberOnly] 요소 숫자로만 변환
  document.querySelectorAll('input[type="text"][numberOnly]').forEach((element) => {
    bindKeyupOnce(element, 'NumberOnly', () => {
      if (element.getAttribute('numberOnly') === 'comma') {
        element.value = S2Util.comma(element.value.replace(/[^0-9]/gi, ''));
      } else {
        element.value = element.value.replace(/[^0-9]/gi, '');
      }
    });
  });

  // input:text[engOnly] 요소 입력 정규화
  document.querySelectorAll('input[type="text"][engOnly]').forEach((element) => {
    bindKeyupOnce(element, 'EngOnly', () => {
      element.value = element.value.replace(/[^a-zA-Z0-9\s]/gi, '');
    });
  });

  // input:text[datetime] 요소 입력 정규화
  document.querySelectorAll('input[type="text"][datetime]').forEach((element) => {
    bindKeyupOnce(element, 'Datetime', () => {
      element.value = element.value.replace(/[^0-9:-]/gi, '');
    });
  });

  // input:text[phoneNumber] 요소 입력 정규화
  document.querySelectorAll('input[type="text"][phoneNumber]').forEach((element) => {
    bindKeyupOnce(element, 'PhoneNumber', () => {
      element.value = element.value.replace(/[^0-9-]/gi, '');
    });
  });

  // input:text[maxByte] 요소 입력 바이트 수 제한
  document.querySelectorAll('input[type="text"][maxByte]').forEach((element) => {
    bindKeyupOnce(element, 'MaxByte', () => {
      const maxByte = Number(element.getAttribute('maxByte'));
      if (maxByte && !isNaN(maxByte) && maxByte > 0) {
        // 계산 방식: 요소의 byteCharset 속성 > S2Util.byteCharset (기본 EUC-KR: ASCII 밖 2바이트)
        const charset = element.getAttribute('byteCharset') || S2Util.byteCharset;
        const truncated = S2Util.truncateBytes(element.value, maxByte, charset);
        if (truncated !== element.value) {
          element.value = truncated;
        }
      }
    });
  });

  // 목록 테이블 헤더 정렬
  document.querySelectorAll('[sort-nm]').forEach((header) => {
    // '>' 로 시작하는 선택자는 querySelector 에서 문법 오류(예외)이므로 :scope 를 쓴다. innerHTML += 는 헤더 안의 다른
    // 요소를 다시 만들어 붙어 있던 이벤트를 잃게 하므로 끝에 덧붙인다.
    if (!header.querySelector(':scope > .fas.fa-sort')) {
      header.insertAdjacentHTML('beforeend', '<i class="fas fa-sort"></i>');
    }

    if (header.dataset.s2SortBound === 'true') {
      // initializeS2DomEvents()가 다시 호출되어도 같은 헤더에 클릭 리스너가 중복 등록되지 않도록 방지한다.
      return;
    }
    header.dataset.s2SortBound = 'true';

    header.addEventListener('click', () => {
      const table = header.closest('table');
      if (table && table.querySelectorAll('tbody tr').length <= 1) {
        return;
      }

      const thisSortNm = header.getAttribute('sort-nm');
      const thisSortFnNm = header.getAttribute('sort-fn-nm');
      const sortIcon = header.querySelector('.fas.fa-sort');

      if (sortIcon) {
        if (!sortIcon.classList.contains('fa-sort-up')) {
          sortIcon.classList.add('fa-sort-up');
          sortIcon.classList.remove('fa-sort-down');
        } else {
          sortIcon.classList.add('fa-sort-down');
          sortIcon.classList.remove('fa-sort-up');
        }
      }

      header
        .closest('thead')
        .querySelectorAll('[sort-nm]')
        .forEach((otherHeader) => {
          if (otherHeader.getAttribute('sort-nm') !== thisSortNm) {
            const otherSortIcon = otherHeader.querySelector('.fas.fa-sort');
            if (otherSortIcon) {
              otherSortIcon.classList.remove('fa-sort-up', 'fa-sort-down');
            }
          }
        });

      if (thisSortFnNm && typeof window[thisSortFnNm] === 'function') {
        window[thisSortFnNm](header);
      }
    });
  });
};
