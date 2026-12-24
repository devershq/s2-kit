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

/**
 * Horizontal swipe between items (next / previous page) that leaves vertical scrolling alone. The element follows the finger and,
 * past a threshold, slides out and calls {@code onSwipe}; otherwise it springs back. Where there is nothing in that direction
 * ({@code canSwipe} returns false) it only moves a little and returns.
 * <p>
 * A swipe is not started when: it begins near the left/right screen edge (the system back gesture on iPhone and Android), the
 * movement is not clearly horizontal, a dialog is open, the touch starts inside an input, an {@code ignore} element or a horizontally
 * scrollable area (carousels), or text is selected. Optional arrow keys do the same. Optional {@code wheel} takes a horizontal
 * two-finger trackpad swipe (horizontal wheel) anywhere on the page and blocks the browser's back/forward swipe meanwhile; mouse
 * drags are not taken (they select text), so plain-wheel mouse users need keys or buttons.
 * <p>
 * After {@code onSwipe} the element stays slid out (with {@code data-s2-swiping} set) while the next page loads, so the old page
 * does not come back before the new one shows. It returns only when the page is shown again (back button, another tab) or after
 * {@code restoreDelay} if nothing replaced the page.
 * <p>
 * Optional {@code peek} returns an element that slides in beside the moving element while dragging (a preview of the next / previous
 * item, like a native pager). The element should be fixed and invisible by default (for example {@code visibility: hidden}); while
 * shown it gets inline {@code visibility}, {@code transform} and the custom properties {@code --s2-peek-top}, {@code --s2-peek-left},
 * {@code --s2-peek-width} (the moving element's box in px) to place itself, and on a swipe it slides in fully and stays until the page
 * changes. Only {@code transform} changes per frame.
 * <p><b>[한국어 설명]</b></p>
 * 세로 스크롤은 그대로 두고 옆으로 밀어 다음·이전 항목(페이지)으로 가는 손짓. 요소가 손가락을 따라 움직이다가 문턱을 넘으면 밀려 나가며
 * {@code onSwipe} 를 부르고, 넘지 않으면 제자리로 돌아온다. 그 방향에 갈 곳이 없으면({@code canSwipe} 가 false) 조금만 밀렸다 돌아온다.
 * <p>
 * 다음 경우에는 시작하지 않는다: 화면 왼쪽·오른쪽 가장자리에서 시작(아이폰·안드로이드의 뒤로 가기 손짓), 가로 움직임이 확실하지 않음, 열린 대화상자,
 * 입력칸·{@code ignore} 요소·옆으로 스크롤되는 영역(카드 넘기기) 안에서 시작, 글자를 고르는 중. 화살표 키도 같이 쓸 수 있다.
 * {@code wheel} 을 켜면 페이지 어디서든 트랙패드 두 손가락 가로 밀기(가로 휠)도 받고, 그동안 브라우저의 앞·뒤 이동 손짓은 막는다.
 * 마우스 끌기는 받지 않는다(글자 고르기와 겹침) — 가로 휠이 없는 마우스는 키나 버튼으로.
 * <p>
 * {@code onSwipe} 뒤에는 다음 페이지가 올 때까지 밀려 나간 채로 둔다({@code data-s2-swiping} 속성 — 로딩 표시용). 옛 화면이 다시 보였다가
 * 바뀌지 않게 하려는 것이다. 화면이 다시 보일 때(뒤로 가기·다른 탭에서 돌아옴)나 {@code restoreDelay} 가 지나도 페이지가 그대로일 때만 제자리로 온다.
 * <p>
 * {@code peek} 을 주면 끄는 동안 움직이는 요소 옆에 그 방향의 미리 보기 요소가 붙어 같이 들어온다(앱의 페이지 넘기기처럼). 미리 보기 요소는
 * fixed 로 두고 평소에는 보이지 않게(예: {@code visibility: hidden}) 한다. 보이는 동안 인라인 {@code visibility}·{@code transform} 과
 * 자리를 잡을 CSS 변수 {@code --s2-peek-top}·{@code --s2-peek-left}·{@code --s2-peek-width}(움직이는 요소의 상자, px)를 받고,
 * 넘어가면 화면을 다 덮을 때까지 들어와 페이지가 바뀔 때까지 남는다. 끄는 동안 바뀌는 것은 {@code transform} 뿐이다.
 *
 * @example
 * <script type="module">
 *     import { S2Swipe } from '/s2-kit/js/s2.swipe.js';
 *     const swipe = S2Swipe.attach(document.querySelector('main'), {
 *         canSwipe: (dir) => Boolean(dir === 'next' ? nextUrl : prevUrl),
 *         onSwipe: (dir) => { location.href = dir === 'next' ? nextUrl : prevUrl; },
 *         keys: true,
 *         wheel: true,
 *         peek: (dir) => document.querySelector(`[data-peek="${dir}"]`)
 *     });
 *     // swipe.destroy();
 * </script>
 */

const DEFAULTS = {
  /** 화면 양쪽 가장자리에서 이 거리(px) 안에서 시작한 밀기는 받지 않음 */
  edge: 24,
  /** 가로로 판정하기 전에 움직여야 하는 거리(px) */
  minDistance: 12,
  /** 가로 움직임이 세로의 몇 배여야 가로로 보는지 */
  ratio: 1.5,
  /** 요소 폭에 대한 비율 — 이만큼 밀면 넘어감 */
  threshold: 0.25,
  /** 빠르게 튕기면(px/ms) 짧아도 넘어감 */
  flickVelocity: 0.5,
  /** 튕길 때도 최소 이만큼(px)은 밀어야 함 */
  flickDistance: 40,
  /** 이 안에서 시작하면 무시 */
  ignore: 'input, textarea, select, [contenteditable=""], [contenteditable="true"], [data-s2-swipe-ignore]',
  /** 화살표 키(←·→)로도 넘김 */
  keys: false,
  /** 트랙패드 두 손가락 가로 밀기(가로 휠)도 받음 */
  wheel: false,
  /** 가로 휠로 이만큼(px) 밀면 넘어감 */
  wheelDistance: 150,
  /** 휠 입력이 이만큼(ms) 끊기면 한 번의 밀기가 끝난 것으로 봄(관성 스크롤 포함) */
  wheelIdle: 160,
  /** 밀려 나가는 효과 시간(ms) */
  duration: 180,
  /** 밀려 나가는 효과를 기다리지 않고 곧바로 onSwipe — 페이지 이동이면 효과가 도는 동안 다음 페이지를 받는다(효과 시간만큼 빨라짐) */
  immediate: false,
  /** 넘긴 뒤 이 시간(ms)이 지나도 같은 페이지면 제자리로(새 창·취소·내려받기 등 — 다음 페이지가 느려도 옛 화면이 먼저 다시 보이지 않을 만큼 길게) */
  restoreDelay: 5000
};

/**
 * Which axis a movement is on, or {@code null} while it is still too small to tell.
 * <p><b>[한국어 설명]</b></p>
 * 움직임이 어느 축인지. 아직 작아서 알 수 없으면 {@code null}.
 *
 * @param {number} dx 가로 이동(px)
 * @param {number} dy 세로 이동(px)
 * @param {{minDistance?: number, ratio?: number}} [options]
 * @returns {'x' | 'y' | null}
 */
const axis = (dx, dy, options = {}) => {
  const minDistance = options.minDistance ?? DEFAULTS.minDistance;
  const ratio = options.ratio ?? DEFAULTS.ratio;
  const ax = Math.abs(dx);
  const ay = Math.abs(dy);
  if (ax < minDistance && ay < minDistance) {
    return null;
  }
  return ax >= ay * ratio ? 'x' : 'y';
};

/**
 * Direction of a horizontal movement: moving the finger left goes to the next item.
 * <p><b>[한국어 설명]</b></p>
 * 가로 이동의 방향 — 손가락을 왼쪽으로 밀면 다음.
 *
 * @param {number} dx 가로 이동(px)
 * @returns {'next' | 'prev'}
 */
const direction = (dx) => (dx < 0 ? 'next' : 'prev');

/**
 * How far the element should move for a finger movement: 1:1 when the direction is allowed, a short resisting pull otherwise.
 * <p><b>[한국어 설명]</b></p>
 * 손가락 이동에 맞춰 요소를 옮길 거리. 갈 수 있는 방향이면 그대로, 아니면 짧게 버티며 따라옴.
 *
 * @param {number} dx 가로 이동(px)
 * @param {boolean} allowed 그 방향으로 갈 수 있는지
 * @returns {number}
 */
const offset = (dx, allowed) => {
  if (allowed) {
    return dx;
  }
  const pull = Math.min(Math.abs(dx) / 4, 48);
  return dx < 0 ? -pull : pull;
};

/**
 * Whether a released swipe goes through: far enough, or a fast flick.
 * <p><b>[한국어 설명]</b></p>
 * 손을 뗀 밀기가 넘어가는지 — 충분히 밀었거나 빠르게 튕겼으면.
 *
 * @param {number} dx 가로 이동(px)
 * @param {number} velocity 마지막 속도(px/ms, 절댓값)
 * @param {number} width 요소 폭(px)
 * @param {{threshold?: number, flickVelocity?: number, flickDistance?: number}} [options]
 * @returns {boolean}
 */
const commits = (dx, velocity, width, options = {}) => {
  const threshold = options.threshold ?? DEFAULTS.threshold;
  const flickVelocity = options.flickVelocity ?? DEFAULTS.flickVelocity;
  const flickDistance = options.flickDistance ?? DEFAULTS.flickDistance;
  const ax = Math.abs(dx);
  return ax >= width * threshold || (velocity >= flickVelocity && ax >= flickDistance);
};

/**
 * Horizontal / vertical distance of a wheel event in px, signed like a finger movement (two fingers moving left → negative x).
 * <p><b>[한국어 설명]</b></p>
 * 휠 이벤트의 가로·세로 거리(px). 손가락 이동과 같은 부호(두 손가락을 왼쪽으로 → x 음수). 줄·페이지 단위도 px 로 바꾼다.
 *
 * @param {{deltaX: number, deltaY: number, deltaMode?: number}} event
 * @param {number} [pageWidth] 페이지 단위(deltaMode 2)일 때 한 쪽의 폭
 * @returns {{dx: number, dy: number}}
 */
const wheelDelta = (event, pageWidth = 800) => {
  const unit = event.deltaMode === 1 ? 16 : event.deltaMode === 2 ? pageWidth : 1;
  return { dx: -event.deltaX * unit, dy: -event.deltaY * unit };
};

/** 시작 지점과 요소 사이에 옆으로 스크롤되는 영역이 있는지(root 가 null 이면 문서 끝까지) */
const insideHorizontalScroller = (target, root) => {
  for (let node = target; node && node !== root && node.nodeType === 1; node = node.parentElement) {
    if (node.scrollWidth > node.clientWidth + 1) {
      const overflow = getComputedStyle(node).overflowX;
      if (overflow === 'auto' || overflow === 'scroll') {
        return true;
      }
    }
  }
  return false;
};

/** 손짓을 받을 영역이 창에 가려져 있는지 — 열린 dialog 이거나, 이 영역을 담고 있지 않은 S2Util 의 알림·확인·모달 창 */
const hasOpenDialog = (area) =>
  document.querySelector('dialog[open]') !== null ||
  Array.prototype.some.call(document.querySelectorAll('#alert.s2, #confirm.s2, .s2-modal'), (el) => !el.contains(area));

const hasSelection = () => {
  const selection = typeof window.getSelection === 'function' ? window.getSelection() : null;
  return Boolean(selection && !selection.isCollapsed && String(selection).length > 0);
};

const reducedMotion = () => typeof window.matchMedia === 'function' && window.matchMedia('(prefers-reduced-motion: reduce)').matches;

/**
 * Starts listening on an element.
 * <p><b>[한국어 설명]</b></p>
 * 요소에 손짓을 붙인다.
 *
 * @param {HTMLElement} element 손가락을 따라 움직일 요소(보통 본문)
 * @param {object} options
 * @param {(dir: 'next' | 'prev') => void} options.onSwipe 넘어갈 때(보통 주소 이동)
 * @param {(dir: 'next' | 'prev') => boolean} [options.canSwipe] 그 방향에 갈 곳이 있는지(기본 늘 true)
 * @param {number} [options.edge] 가장자리 무시 폭(px, 기본 24)
 * @param {number} [options.threshold] 넘어가는 비율(기본 0.25)
 * @param {string} [options.ignore] 이 선택자 안에서 시작하면 무시
 * @param {boolean} [options.keys] 화살표 키도 받음(기본 false)
 * @param {boolean} [options.wheel] 트랙패드 가로 밀기(가로 휠)도 받음 — 페이지 전체에서(기본 false)
 * @param {number} [options.wheelDistance] 가로 휠로 넘어가는 거리(px, 기본 150)
 * @param {boolean} [options.immediate] 효과를 기다리지 않고 곧바로 onSwipe(페이지 이동일 때, 기본 false)
 * @param {number} [options.restoreDelay] 넘긴 뒤 같은 페이지에 남았을 때 제자리로 오기까지(ms, 기본 5000)
 * @param {(dir: 'next' | 'prev') => (HTMLElement | null)} [options.peek] 끄는 동안 옆에서 따라 들어올 미리 보기 요소(없으면 null)
 * @param {HTMLElement} [options.area] 손짓을 받을 영역(기본은 element) — 움직이는 요소보다 넓게 받을 때(예: 탭 줄과 목록 아래 빈 곳까지 받고 목록만 움직임).
 *        element 를 감싸는 요소여야 한다
 * @param {(drag: {progress: number, settling: boolean}) => void} [options.onDrag] 요소가 움직일 때마다 — progress 는 요소 폭에 대한 이동 비율
 *        (왼쪽으로 밀면 음수, 다음으로 넘어가면 -1, 이전이면 1, 제자리면 0). settling 이 true 면 손을 뗀 뒤 효과로 그 자리까지 가는 중
 *        (돌아오기·밀려 나가기 — 같은 duration 으로 따라 움직이면 된다). 탭 표시처럼 다른 요소를 손가락에 맞춰 움직일 때 쓴다
 * @returns {{destroy: () => void, go: (dir: 'next' | 'prev') => void, restore: () => void}}
 */
const attach = (element, options) => {
  const o = Object.assign({}, DEFAULTS, options);
  const area = o.area || element;
  const can = (dir) => (typeof o.canSwipe === 'function' ? Boolean(o.canSwipe(dir)) : true);
  let start = null;
  let busy = false;
  /** 넘긴 뒤 다음 페이지를 기다리는 중이면 제자리로 돌릴 타이머 */
  let leaving = 0;
  let sliding = 0; // 밀려 나가는 효과가 끝나면 onSwipe 를 부르는 타이머

  // ── 미리 보기(peek) — 끄는 방향의 요소를 움직이는 요소 바로 옆(±폭)에 두고 같은 거리만큼 옮긴다.
  // 자리(CSS 변수)는 보이기 시작할 때 한 번만 정하고, 프레임마다는 transform 만 바꾼다(레이아웃 없이 합성만) ──
  /** 지금 보이는 미리 보기 {dir, el, base} */
  let shown = null;
  /** 숨기는 효과가 끝나면 지울 타이머 — 같은 요소를 곧바로 다시 보이면 취소 */
  const hideTimers = new WeakMap();
  /** 이번 손짓에서 미리 보기가 없던 방향 — 프레임마다 peek·matchMedia 를 다시 부르지 않게(손짓을 새로 시작하면 지움) */
  let peekMissing = null;
  const clearPeek = (el) => {
    hideTimers.delete(el);
    el.style.transition = '';
    el.style.transform = '';
    el.style.visibility = '';
  };
  const hidePeek = (animate) => {
    const s = shown;
    shown = null;
    if (!s) {
      return;
    }
    if (animate && !reducedMotion()) {
      s.el.style.transition = `transform ${o.duration}ms ease-out`;
      s.el.style.transform = `translate3d(${s.base}px, 0, 0)`;
      hideTimers.set(s.el, setTimeout(() => clearPeek(s.el), o.duration));
    } else {
      clearTimeout(hideTimers.get(s.el));
      clearPeek(s.el);
    }
  };
  /** 그 방향 미리 보기를 옆에 둔다 — 새로 보였으면 fresh(곧바로 효과를 줄 때 시작 자리를 먼저 그려야 함) */
  const showPeek = (dir) => {
    if (shown && shown.dir === dir) {
      return shown;
    }
    hidePeek(false);
    if (typeof o.peek !== 'function' || peekMissing === dir) {
      return null;
    }
    const el = reducedMotion() ? null : o.peek(dir);
    if (!el) {
      peekMissing = dir;
      return null;
    }
    clearTimeout(hideTimers.get(el));
    hideTimers.delete(el);
    const rect = element.getBoundingClientRect();
    const width = rect.width || window.innerWidth;
    const base = dir === 'next' ? width : -width;
    el.style.setProperty('--s2-peek-top', `${rect.top || 0}px`);
    el.style.setProperty('--s2-peek-left', `${rect.left || 0}px`);
    el.style.setProperty('--s2-peek-width', `${width}px`);
    el.style.transition = '';
    el.style.transform = `translate3d(${base}px, 0, 0)`;
    el.style.visibility = 'visible';
    shown = { dir, el, base, fresh: true };
    return shown;
  };

  /**
   * 손가락(휠) 이동 dx 만큼 요소와 미리 보기를 옮긴다.
   * 가로로 판정하기까지 움직인 거리(minDistance)는 빼고 옮긴다 — 판정되는 순간 그만큼 한 번에 튀지 않고 0 에서 출발하게.
   * 넘길지는 여전히 실제 이동으로 정한다(commits·wheelDistance).
   */
  /** onDrag 로 이동 비율을 알린다 */
  const report = (progress, settling) => {
    if (typeof o.onDrag === 'function') {
      o.onDrag({ progress, settling });
    }
  };

  const follow = (rawDx) => {
    const dx = Math.sign(rawDx) * Math.max(Math.abs(rawDx) - o.minDistance, 0);
    const dir = direction(dx);
    const allowed = can(dir);
    const moved = offset(dx, allowed);
    if (typeof o.onDrag === 'function') {
      // 폭은 요소를 옮기기 전에 읽는다(쓰기 뒤 읽기로 레이아웃을 한 번 더 강제하지 않게)
      report(moved / (element.getBoundingClientRect().width || window.innerWidth), false);
    }
    // 미리 보기 자리는 요소를 옮기기 전에 읽는다 — 옮긴 뒤에 읽으면 이동분만큼 어긋나고, 쓰기 뒤 읽기라 레이아웃을 한 번 더 강제한다
    const s = allowed && dx !== 0 ? showPeek(dir) : null;
    if (!s) {
      hidePeek(false);
    }
    element.style.transform = `translate3d(${moved}px, 0, 0)`;
    if (s) {
      s.fresh = false;
      s.el.style.transform = `translate3d(${s.base + moved}px, 0, 0)`;
    }
  };

  const reset = (animate) => {
    element.style.transition = animate && !reducedMotion() ? `transform ${o.duration}ms ease-out` : '';
    element.style.transform = '';
    report(0, animate && !reducedMotion());
    if (animate) {
      setTimeout(() => { element.style.transition = ''; }, o.duration);
    }
    hidePeek(animate);
  };

  // 넘긴 뒤 같은 페이지에 남은 경우 — 다시 밀 수 있게 제자리로
  const restore = () => {
    clearTimeout(leaving);
    leaving = 0;
    busy = false;
    element.removeAttribute('data-s2-swiping');
    reset(false);
  };

  const go = (dir) => {
    if (busy || !can(dir)) {
      return;
    }
    busy = true;
    if (reducedMotion()) {
      o.onSwipe(dir);
      busy = false;
      return;
    }
    const width = element.getBoundingClientRect().width || window.innerWidth;
    const peek = showPeek(dir);
    if (peek && peek.fresh) {
      void peek.el.offsetWidth; // 키·버튼으로 넘길 때 — 옆 자리를 먼저 그려야 거기서부터 들어온다
    }
    element.style.transition = `transform ${o.duration}ms ease-in`;
    element.style.transform = `translate3d(${dir === 'next' ? -width : width}px, 0, 0)`;
    report(dir === 'next' ? -1 : 1, true);
    if (peek) {
      peek.el.style.transition = `transform ${o.duration}ms ease-in`;
      peek.el.style.transform = 'translate3d(0, 0, 0)';
    }
    element.setAttribute('data-s2-swiping', dir);
    if (o.immediate) {
      o.onSwipe(dir);
    }
    sliding = setTimeout(() => {
      if (!o.immediate) {
        o.onSwipe(dir);
      }
      // 다음 페이지가 그려질 때까지 밀린 채로 둔다 — 곧바로 되돌리면 느린 망에서 옛 화면이 다시 보였다가 바뀐다.
      // 같은 페이지에 남는 경우(새 창·취소)는 restoreDelay 뒤나 화면이 다시 보일 때(onShow·onVisible) 제자리로
      leaving = setTimeout(restore, o.restoreDelay);
    }, o.duration);
  };

  const onStart = (event) => {
    start = null;
    if (busy || event.touches.length !== 1) {
      return;
    }
    const touch = event.touches[0];
    const target = event.target;
    if (touch.clientX < o.edge || touch.clientX > window.innerWidth - o.edge) {
      return;
    }
    if ((target.closest && target.closest(o.ignore)) || hasOpenDialog(area) || hasSelection() || insideHorizontalScroller(target, area)) {
      return;
    }
    start = { x: touch.clientX, y: touch.clientY, axis: null, dx: 0, lastX: touch.clientX, lastT: event.timeStamp, velocity: 0 };
    peekMissing = null;
  };

  const onMove = (event) => {
    if (!start || event.touches.length !== 1) {
      return;
    }
    const touch = event.touches[0];
    const dx = touch.clientX - start.x;
    if (start.axis === null) {
      start.axis = axis(dx, touch.clientY - start.y, o);
      if (start.axis === 'y') {
        start = null; // 세로 스크롤 — 이번 손짓은 끝까지 손대지 않는다
        return;
      }
      if (start.axis === null) {
        return;
      }
      element.style.transition = '';
    }
    const dt = event.timeStamp - start.lastT;
    if (dt > 0) {
      start.velocity = Math.abs(touch.clientX - start.lastX) / dt;
    }
    start.lastX = touch.clientX;
    start.lastT = event.timeStamp;
    start.dx = dx;
    follow(dx);
  };

  const onEnd = () => {
    if (!start || start.axis !== 'x') {
      start = null;
      return;
    }
    const dir = direction(start.dx);
    const width = element.getBoundingClientRect().width || window.innerWidth;
    const ok = can(dir) && commits(start.dx, start.velocity, width, o);
    start = null;
    if (ok) {
      go(dir);
    } else {
      reset(true);
    }
  };

  const onKey = (event) => {
    if (event.defaultPrevented || event.altKey || event.ctrlKey || event.metaKey || event.shiftKey) {
      return;
    }
    if (event.key !== 'ArrowLeft' && event.key !== 'ArrowRight') {
      return;
    }
    const target = event.target;
    if ((target && target.closest && target.closest(o.ignore)) || hasOpenDialog(area)) {
      return;
    }
    const dir = event.key === 'ArrowRight' ? 'next' : 'prev';
    peekMissing = null;
    if (can(dir)) {
      event.preventDefault();
      go(dir);
    }
  };

  // 트랙패드 가로 밀기 — 휠 입력이 wheelIdle 동안 끊길 때까지를 한 번의 밀기로 본다(관성으로 이어지는 입력 포함).
  // 처음 움직임으로 축을 정하고(세로면 그 밀기는 끝까지 손대지 않음), 가로면 요소가 따라오다 wheelDistance 를 넘으면 넘어간다.
  let wheel = null;
  const endWheel = () => {
    const w = wheel;
    wheel = null;
    if (w && w.axis === 'x' && !w.done) {
      reset(true);
    }
  };
  const onWheel = (event) => {
    if (event.ctrlKey) {
      return; // 트랙패드 오므리기(확대)
    }
    if (!wheel) {
      const target = event.target;
      const skip = busy || (target && target.closest && target.closest(o.ignore)) || hasOpenDialog(area) || insideHorizontalScroller(target, null);
      wheel = { axis: skip ? 'y' : null, dx: 0, dy: 0, done: false, timer: 0 };
      peekMissing = null;
    }
    clearTimeout(wheel.timer);
    wheel.timer = setTimeout(endWheel, o.wheelIdle);
    if (wheel.axis === 'y') {
      return;
    }
    if (wheel.done) {
      event.preventDefault(); // 넘긴 뒤 남은 관성 — 브라우저 앞·뒤 이동으로 번지지 않게
      return;
    }
    const delta = wheelDelta(event, window.innerWidth);
    wheel.dx += delta.dx;
    wheel.dy += delta.dy;
    if (wheel.axis === null) {
      wheel.axis = axis(wheel.dx, wheel.dy, o);
      if (wheel.axis !== 'x') {
        return;
      }
      element.style.transition = '';
    }
    event.preventDefault();
    const dir = direction(wheel.dx);
    if (can(dir) && Math.abs(wheel.dx) >= o.wheelDistance) {
      wheel.done = true;
      go(dir);
      return;
    }
    follow(wheel.dx);
  };

  // 뒤로 가기로 돌아온 화면(bfcache)이 밀려 나간 채로 남지 않게
  const onShow = () => restore();
  // 넘기기가 새 탭으로 열려 이 탭이 가려졌다가 돌아온 경우
  const onVisible = () => {
    if (leaving && document.visibilityState === 'visible') {
      restore();
    }
  };

  area.addEventListener('touchstart', onStart, { passive: true });
  area.addEventListener('touchmove', onMove, { passive: true });
  area.addEventListener('touchend', onEnd);
  area.addEventListener('touchcancel', onEnd);
  window.addEventListener('pageshow', onShow);
  document.addEventListener('visibilitychange', onVisible);
  if (o.keys) {
    document.addEventListener('keydown', onKey);
  }
  if (o.wheel) {
    document.addEventListener('wheel', onWheel, { passive: false });
  }
  return {
    /** 손짓을 떼어 낸다 */
    destroy() {
      area.removeEventListener('touchstart', onStart);
      area.removeEventListener('touchmove', onMove);
      area.removeEventListener('touchend', onEnd);
      area.removeEventListener('touchcancel', onEnd);
      window.removeEventListener('pageshow', onShow);
      document.removeEventListener('visibilitychange', onVisible);
      document.removeEventListener('keydown', onKey);
      document.removeEventListener('wheel', onWheel);
      if (wheel) {
        clearTimeout(wheel.timer);
        wheel = null;
      }
      clearTimeout(sliding); // 밀려 나가는 중에 떼어 내면 onSwipe 를 부르지 않는다
      restore();
    },
    /** 코드로 넘김(버튼 등) — 같은 효과로 */
    go,
    /**
     * 넘긴 뒤 같은 화면에서 내용만 바꿨을 때(목록 바꿔 끼우기 등) 곧바로 제자리로 — 효과 없이 돌려 놓으므로 들어오는 효과는 부르는 쪽이 준다.
     * 페이지를 옮기는 경우에는 부르지 않는다(옛 화면이 다시 보임)
     */
    restore
  };
};

export const S2Swipe = Object.freeze({ attach, axis, direction, offset, commits, wheelDelta });
