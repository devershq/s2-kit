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

/*
 * s2-kit 의 내부 조각 — 알림·확인 창, 토스트, 로딩을 열린 모달 `<dialog>` 위에 보이게 붙이고 따라 옮긴다.
 * 모달 dialog 는 브라우저의 맨 위 층에 떠서, 밖에 있는 요소는 z-index 와 상관없이 가려지고 눌리지도 않는다. 그래서 그 안에 붙인다.
 */

/** 떠 있는 요소(붙인 차례대로): { el, onMove, onLost } */
const FLOATING = [];
let observer = null;

/**
 * 맨 위 모달 dialog(없으면 null). 맨 위는 나중에 연 창인데 그 순서는 문서에서 알 수 없어서, 포커스가 들어 있는 모달 dialog 를 먼저 고른다
 * (showModal 은 포커스를 그 창 안으로 옮기고, 아래 창은 누를 수 없게 막힌다). 그런 창이 없으면 문서에서 마지막 모달 dialog.
 * `:modal` 을 모르는 브라우저(사파리 15.5 이하)는 열린 dialog 를 모달로 본다.
 *
 * @returns {HTMLDialogElement|null}
 */
const topModalDialog = () => {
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
};

/**
 * 떠 있는 요소를 붙일 곳 — 맨 위 모달 dialog, 없으면 body.
 *
 * @returns {HTMLElement}
 */
export const floatHost = () => topModalDialog() || document.body;

/**
 * 더 따라 옮기지 않는다(닫힐 때). 남은 요소가 없으면 지켜보기를 끝낸다.
 *
 * @param {HTMLElement} el - floatOnTop 으로 붙인 요소
 * @returns {void}
 */
export const stopFloating = (el) => {
  const index = FLOATING.findIndex((item) => item.el === el);
  if (index > -1) {
    FLOATING.splice(index, 1);
  }
  if (FLOATING.length === 0 && observer) {
    observer.disconnect();
    observer = null;
  }
};

/** 떠 있는 요소를 지금 붙일 곳으로 차례를 지켜 옮긴다 */
const rehost = () => {
  const host = FLOATING.length ? floatHost() : null;
  FLOATING.slice().forEach((item) => {
    if (!item.el.parentNode) {
      stopFloating(item.el);
      if (item.onLost) item.onLost();
    } else if (item.el.parentNode !== host) {
      host.appendChild(item.el);
      if (item.onMove) item.onMove();
    }
  });
};

/**
 * 요소를 맨 위 모달 dialog(없으면 body)에 붙이고, stopFloating 할 때까지 dialog 가 열리거나 닫히거나 지워지면 따라 옮긴다.
 *
 * @param {HTMLElement} el - 붙일 요소
 * @param {object} [on]
 * @param {function} [on.onMove] - 옮긴 뒤(나타나는 움직임을 다시 하지 않게 하기, 포커스 되돌리기 등)
 * @param {function} [on.onLost] - 페이지가 이 요소를 직접 지웠을 때
 * @returns {void}
 */
export const floatOnTop = (el, { onMove, onLost } = {}) => {
  rehost(); // 먼저 뜬 것이 아직 다른 곳에 있으면 같은 곳으로 모은다 — 문서 순서가 곧 위아래 순서
  floatHost().appendChild(el);
  FLOATING.push({ el, onMove, onLost });
  if (observer || typeof MutationObserver !== 'function') {
    return;
  }
  observer = new MutationObserver((records) => {
    // 요소가 붙고 지워지는 알림은 잦으므로, 떠 있는 요소가 문서에서 떨어져 나갔을 때만 다룬다
    if (records.some((record) => record.type === 'attributes') || FLOATING.some((item) => !item.el.isConnected)) {
      rehost();
    }
  });
  observer.observe(document.documentElement, {
    attributes: true,
    attributeFilter: ['open'],
    childList: true,
    subtree: true
  });
};
