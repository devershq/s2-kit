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
import { S2Util } from '../s2.util.js';

/*
 * s2.util.js 의 내부 조각 — 알림창·확인창·모달·토스트.
 * 화면에서는 이 파일이 아니라 s2.util.js 의 S2Util 을 불러 쓴다(이 파일은 s2.util.js 가 S2Util 에 합친다).
 * S2Util 은 함수가 불릴 때만 쓴다: 이 파일이 실행되는 시점에는 아직 만들어지지 않았다.
 */

/** 토스트마다 창 열림·닫힘을 지켜보는 MutationObserver(S2Util._placeToast) — 토스트를 지울 때(hideToast) 끊는다 */
const TOAST_OBSERVERS = new WeakMap();
/** 토스트에서 포인터·포커스가 벗어난 뒤 다시 기다리는 최소 시간(밀리초) — 남은 시간이 거의 없어도 바로 사라지지 않게 */
const TOAST_RESUME_MIN_MS = 1500;
/** 떠 있는 알림·확인 창(연 차례대로, 마지막이 맨 위)과, 그동안 모달 dialog 의 열림·닫힘·지워짐을 지켜보는 MutationObserver(S2Util._placeDialog) */
const OPEN_DIALOGS = [];
let dialogObserver = null;

export const dialogPart = {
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
    S2Util._forgetDialog(el);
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

  /**
   * @private
   * 알림·확인 창을 붙인다. 모달 `<dialog>` 가 열려 있으면 그 안에 — 밖에 두면 z-index 와 상관없이 가려지고 눌리지도 않는데
   * 키보드 Enter 는 받아서, 보지 못한 확인 창이 "확인" 으로 처리된다. 없으면 body 에 붙인다.
   * 떠 있는 동안 dialog 가 열리거나 닫히거나 지워지면 따라 옮긴다(함께 사라져 답을 못 받는 일이 없게).
   *
   * @param {HTMLElement} el - 붙일 창(#alert·#confirm)
   * @returns {void}
   */
  _placeDialog(el) {
    S2Util._rehostDialogs(); // 먼저 뜬 창이 아직 다른 곳에 있으면 같은 곳으로 모은다 — 문서 순서가 곧 위아래 순서(_isTopDialog)
    (S2Util._topModalDialog() || document.body).appendChild(el);
    OPEN_DIALOGS.push(el);
    if (!dialogObserver && typeof MutationObserver === 'function') {
      dialogObserver = new MutationObserver((records) => {
        // 요소가 붙고 지워지는 알림은 잦으므로, 떠 있는 창이 dialog 와 함께 떨어져 나갔을 때만 다룬다
        if (records.some((record) => record.type === 'attributes') || OPEN_DIALOGS.some((open) => !open.isConnected)) {
          S2Util._rehostDialogs();
        }
      });
      dialogObserver.observe(document.documentElement, {
        attributes: true,
        attributeFilter: ['open'],
        childList: true,
        subtree: true
      });
    }
  },

  /**
   * @private
   * 떠 있는 알림·확인 창을 지금의 맨 위 모달 dialog(없으면 body)로 차례를 지켜 옮긴다. 옮겼으면 맨 위 창의 확인 버튼에 포커스를 준다.
   *
   * @returns {void}
   */
  _rehostDialogs() {
    if (OPEN_DIALOGS.length === 0) {
      return;
    }
    const host = S2Util._topModalDialog() || document.body;
    let moved = false;
    OPEN_DIALOGS.slice().forEach((el) => {
      if (!el.parentNode) {
        S2Util._forgetDialog(el); // 페이지가 이 창만 직접 지웠다
      } else if (el.parentNode !== host) {
        // 나타나는 움직임을 다시 하지 않게
        el.style.animation = 'none';
        if (el.firstElementChild) {
          el.firstElementChild.style.animation = 'none';
        }
        host.appendChild(el);
        moved = true;
      }
    });
    if (moved) {
      OPEN_DIALOGS[OPEN_DIALOGS.length - 1].querySelector('#alert-button, #confirm-button2')?.focus();
    }
  },

  /**
   * @private
   * 닫힌 알림·확인 창을 목록에서 빼고, 남은 창이 없으면 지켜보기를 끝낸다.
   *
   * @param {HTMLElement} el - 닫힌 창
   * @returns {void}
   */
  _forgetDialog(el) {
    const index = OPEN_DIALOGS.indexOf(el);
    if (index > -1) {
      OPEN_DIALOGS.splice(index, 1);
    }
    if (OPEN_DIALOGS.length === 0 && dialogObserver) {
      dialogObserver.disconnect();
      dialogObserver = null;
    }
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

      S2Util._placeDialog(alertDiv);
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
    if (dialog.isConnected === false) {
      return false; // 페이지가 지운 창이 Enter 를 "확인" 으로 받지 않게
    }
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

      S2Util._placeDialog(confirmDiv);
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
   * @param {number} [option.zIndex] - 이 모달만의 겹침 순서. 화면의 다른 요소에 가려질 때만 준다 — 높이면 모달 안에서 연 달력·선택 목록(body 에 붙는 것)이
   *   모달 뒤로 숨을 수 있다. 모든 모달은 CSS 변수 `--s2-z-modal`(기본 3000)로 바꾼다.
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
            if (option.zIndex !== undefined && option.zIndex !== null) {
              node.style.zIndex = option.zIndex;
            }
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
  }
};
