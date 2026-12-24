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
import { hideS2Loading, showS2Loading } from './s2.loading.js';
import { dataPart } from './s2.util/data.js';
import { dialogPart } from './s2.util/dialog.js';
import { textPart } from './s2.util/text.js';
import { validatePart } from './s2.util/validate.js';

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

/** JSON 글자를 한 번만 파싱한다. JSON 이 아니면 undefined */
const parseJSON = (text) => {
  try {
    return JSON.parse(text);
  } catch {
    return undefined;
  }
};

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

export const S2Util = {
  // 내부 조각을 합친다 (나눈 것은 파일뿐이고, 쓰는 쪽은 모두 S2Util 의 함수로 부른다)
  ...textPart,
  ...dataPart,
  ...dialogPart,
  ...validatePart,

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
        if (child instanceof Element || child instanceof DocumentFragment || (child && typeof child === 'object' && child.nodeType)) {
          // DOM 노드(글자 노드 포함)나 Fragment는 그대로 추가한다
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

    if (typeof param === 'string') {
      // JSON 문자열은 객체로 바꿔 다룬다 (그대로 펼치면 글자 단위로 쪼개진다)
      const parsed = parseJSON(param);
      if (parsed !== null && typeof parsed === 'object') {
        param = parsed;
      }
    }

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
    } else if (typeof param !== 'string' && S2Util.isJSON(param)) {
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

    // success 콜백에서 난 오류. 요청은 성공했으므로 요청 실패로 다루지 않는다(알림·fail 호출 없이 콘솔에 남기고 Promise 만 거부)
    let callbackError;
    let callbackFailed = false;
    const succeed = (...args) => {
      if (success && typeof success === 'function') {
        try {
          success(...args);
        } catch (error) {
          callbackFailed = true;
          callbackError = error;
          console.error('S2Util.fetch: success 콜백에서 오류가 발생했습니다.', error);
          throw error;
        }
      }
    };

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
              const parsed = text ? parseJSON(text) : undefined;
              return parsed === undefined ? text : parsed;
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

            succeed();
            return undefined;
          });
        }

        return result.data.then((data) => {
          if (data === undefined || data === null || data === '') {
            // 데이터가 없는 경우(Void 응답)도 성공으로 처리 (false·0 은 데이터다)
            succeed();
            return undefined;
          }

          if (typeof data === 'object') {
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

          succeed(data);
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
        const requestFailed = !(callbackFailed && error === callbackError);
        if (requestFailed && disableDefaultErrorHandler !== true && disableDefaultErrorHandler !== 'true') {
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

        if (requestFailed && fail && typeof fail === 'function') {
          try {
            fail(error);
          } catch (failError) {
            // 여기서 멈추면 아래의 로딩 표시 닫기·타이머 해제가 빠진다
            console.error('S2Util.fetch: fail 콜백에서 오류가 발생했습니다.', failError);
          }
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
    // 모달 대화상자가 떠 있으면 그 밖의 요소는 고를 수 없으므로 대화상자 안에 넣는다
    const active = document.activeElement;
    const dialogs = document.querySelectorAll('dialog[open]');
    const host =
      (active && active.closest && active.closest('dialog[open]')) || dialogs[dialogs.length - 1] || document.body;
    host.appendChild(area);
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

    // 이미 리스너를 붙인 객체. 같은 XMLHttpRequest 를 open() 으로 다시 써도 리스너가 쌓이지 않게 한다
    const watched = new WeakSet();

    // XMLHttpRequest 오픈 메서드 재정의
    XMLHttpRequest.prototype.open = function (...args) {
      if (!watched.has(this)) {
        watched.add(this);
        this.addEventListener('loadstart', () => triggerAjaxEvent('ajaxStart'));
        this.addEventListener('loadend', () => triggerAjaxEvent('ajaxStop'));
      }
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
