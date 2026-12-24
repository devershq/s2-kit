/*
 * S2Swipe 시험 (node --test). 판정 함수는 그대로, attach 는 요소·문서·창의 이벤트만 흉내 낸다.
 */
import { test } from 'node:test';
import assert from 'node:assert/strict';

const windowHandlers = {};
const docHandlers = {};
let openDialog = false;
let reduced = true;
globalThis.window = {
  innerWidth: 400,
  addEventListener: (type, handler) => { windowHandlers[type] = handler; },
  removeEventListener: (type) => { delete windowHandlers[type]; },
  matchMedia: () => ({ matches: reduced }), // 기본은 동작 줄이기 — 효과 없이 바로 넘어가 시험이 기다리지 않는다
  getSelection: () => ({ isCollapsed: true, toString: () => '' })
};
/** 떠 있는 S2Util 알림·확인·모달 창 */
let s2Windows = [];
globalThis.document = {
  visibilityState: 'visible',
  querySelector: (selector) => (selector === 'dialog[open]' && openDialog ? {} : null),
  querySelectorAll: () => s2Windows,
  addEventListener: (type, handler) => { docHandlers[type] = handler; },
  removeEventListener: (type) => { delete docHandlers[type]; }
};
globalThis.getComputedStyle = (node) => ({ overflowX: node.overflowX || 'visible' });

const { S2Swipe } = await import('../../main/resources/META-INF/resources/s2-kit/js/s2.swipe.js');

/** 손짓을 받을 요소 흉내 */
const fakeElement = () => {
  const handlers = {};
  const attrs = {};
  return {
    handlers,
    attrs,
    style: {},
    setAttribute: (name, value) => { attrs[name] = value; },
    removeAttribute: (name) => { delete attrs[name]; },
    nodeType: 1,
    parentElement: null,
    scrollWidth: 400,
    clientWidth: 400,
    addEventListener: (type, handler) => { handlers[type] = handler; },
    removeEventListener: (type) => { delete handlers[type]; },
    getBoundingClientRect: () => ({ width: 400 }),
    closest: () => null
  };
};

const touch = (x, y, target, timeStamp) => ({ touches: [{ clientX: x, clientY: y }], target, timeStamp });

/** (x0,y0) 에서 (x1,y1) 까지 한 번에 민다 */
const drag = (el, from, to, target = el) => {
  el.handlers.touchstart(touch(from[0], from[1], target, 0));
  el.handlers.touchmove(touch((from[0] + to[0]) / 2, (from[1] + to[1]) / 2, target, 100));
  el.handlers.touchmove(touch(to[0], to[1], target, 200));
  el.handlers.touchend({ touches: [] });
};

test('axis waits for enough movement, then needs a clear horizontal lead', () => {
  assert.equal(S2Swipe.axis(5, 3), null);
  assert.equal(S2Swipe.axis(30, 10), 'x');
  assert.equal(S2Swipe.axis(-30, 25), 'y');
  assert.equal(S2Swipe.axis(0, 20), 'y');
});

test('direction and resisting offset', () => {
  assert.equal(S2Swipe.direction(-10), 'next');
  assert.equal(S2Swipe.direction(10), 'prev');
  assert.equal(S2Swipe.offset(-120, true), -120);
  assert.equal(S2Swipe.offset(-120, false), -30);
  assert.equal(S2Swipe.offset(400, false), 48);
});

test('commits on distance or on a fast flick', () => {
  assert.equal(S2Swipe.commits(-100, 0.1, 400), true);
  assert.equal(S2Swipe.commits(-60, 0.1, 400), false);
  assert.equal(S2Swipe.commits(-60, 0.8, 400), true);
  assert.equal(S2Swipe.commits(-20, 2, 400), false);
});

test('swiping left goes next, right goes prev, only where allowed', () => {
  const el = fakeElement();
  const seen = [];
  const swipe = S2Swipe.attach(el, { onSwipe: (d) => seen.push(d), canSwipe: (d) => d === 'next' });
  drag(el, [300, 200], [100, 210]);
  drag(el, [100, 200], [300, 205]); // prev 는 막힘 — 제자리로
  assert.deepEqual(seen, ['next']);
  assert.equal(el.style.transform, '');
  swipe.destroy();
});

test('ignores touches, arrow keys and the wheel while an S2Util alert, confirm or modal covers the element', () => {
  const el = fakeElement();
  const seen = [];
  const swipe = S2Swipe.attach(el, { onSwipe: (d) => seen.push(d), keys: true, wheel: true, immediate: true });
  const tryAll = () => {
    drag(el, [300, 200], [100, 200]);
    docHandlers.keydown({ key: 'ArrowRight', target: el, preventDefault() {} });
    for (let i = 0; i < 4; i++) docHandlers.wheel({ deltaX: 60, deltaY: 0, deltaMode: 0, target: el, preventDefault() {} });
  };
  s2Windows = [{ contains: () => false }];
  tryAll();
  assert.deepEqual(seen, []);
  s2Windows = [{ contains: (node) => node === el }]; // 모달 안에 둔 요소는 그 모달이 떠 있어도 넘긴다
  docHandlers.keydown({ key: 'ArrowRight', target: el, preventDefault() {} });
  assert.deepEqual(seen, ['next']);
  s2Windows = [];
  swipe.destroy();
});

test('ignores vertical scrolls, screen edges, open dialogs and ignored areas', () => {
  const el = fakeElement();
  const seen = [];
  S2Swipe.attach(el, { onSwipe: (d) => seen.push(d) });
  drag(el, [200, 100], [190, 300]);      // 세로
  drag(el, [10, 200], [300, 200]);       // 왼쪽 가장자리에서 시작
  drag(el, [395, 200], [100, 200]);      // 오른쪽 가장자리
  openDialog = true;
  drag(el, [300, 200], [100, 200]);
  openDialog = false;
  const input = Object.assign(fakeElement(), { closest: () => ({}) });
  drag(el, [300, 200], [100, 200], input);
  const carousel = Object.assign(fakeElement(), { scrollWidth: 900, clientWidth: 400, overflowX: 'auto', parentElement: el });
  drag(el, [300, 200], [100, 200], carousel);
  assert.deepEqual(seen, []);
  drag(el, [300, 200], [100, 200]);
  assert.deepEqual(seen, ['next']);
});

test('arrow keys when enabled, not with modifiers or inside inputs', () => {
  const el = fakeElement();
  const seen = [];
  const swipe = S2Swipe.attach(el, { onSwipe: (d) => seen.push(d), keys: true });
  const key = (k, extra = {}) => {
    const event = Object.assign({ key: k, target: { closest: () => null }, preventDefault() { this.prevented = true; } }, extra);
    docHandlers.keydown(event);
    return event;
  };
  assert.equal(key('ArrowRight').prevented, true);
  key('ArrowLeft');
  key('ArrowLeft', { altKey: true });
  key('ArrowLeft', { target: { closest: () => ({}) } });
  key('Enter');
  assert.deepEqual(seen, ['next', 'prev']);
  swipe.destroy();
  assert.equal(docHandlers.keydown, undefined);
});

test('wheelDelta turns lines and pages into px with finger signs', () => {
  assert.deepEqual(S2Swipe.wheelDelta({ deltaX: 30, deltaY: -10 }), { dx: -30, dy: 10 });
  assert.deepEqual(S2Swipe.wheelDelta({ deltaX: 2, deltaY: 0, deltaMode: 1 }), { dx: -32, dy: -0 });
  assert.deepEqual(S2Swipe.wheelDelta({ deltaX: -1, deltaY: 0, deltaMode: 2 }, 500), { dx: 500, dy: -0 });
});

test('trackpad horizontal swipe when enabled — once per gesture, not vertical, pinch or blocked ways', async () => {
  const el = fakeElement();
  const seen = [];
  const swipe = S2Swipe.attach(el, { onSwipe: (d) => seen.push(d), canSwipe: (d) => d === 'next', wheel: true, wheelIdle: 20 });
  const target = { closest: () => null, nodeType: 1, parentElement: null, scrollWidth: 0, clientWidth: 0 };
  const wheel = (deltaX, deltaY, extra = {}) => {
    const event = Object.assign({ deltaX, deltaY, target, preventDefault() { this.prevented = true; } }, extra);
    docHandlers.wheel(event);
    return event;
  };
  const idle = () => new Promise((resolve) => setTimeout(resolve, 40));

  wheel(2, 30); wheel(60, 40); wheel(200, 0);      // 세로로 시작 — 그 밀기는 끝까지 무시
  await idle();
  wheel(100, 0, { ctrlKey: true });                 // 오므리기(확대)
  await idle();
  const first = wheel(40, 2);                       // 가로로 판정 — 브라우저 앞·뒤 이동을 막는다
  assert.equal(first.prevented, true);
  wheel(80, 0);
  assert.notEqual(el.style.transform, '');          // 요소가 따라온다
  wheel(80, 0);                                     // 150px 넘음 — 다음
  assert.equal(wheel(80, 0).prevented, true);       // 남은 관성은 막기만 하고 두 번 넘기지 않는다
  assert.deepEqual(seen, ['next']);
  await idle();
  wheel(-100, 0); wheel(-100, 0);                   // 이전은 막힘 — 조금 밀렸다 제자리로
  await idle();
  assert.deepEqual(seen, ['next']);
  assert.equal(el.style.transform, '');
  swipe.destroy();
  assert.equal(docHandlers.wheel, undefined);
});

test('after a swipe the element stays out while the next page loads, and comes back only if the page stays', async () => {
  reduced = false;
  try {
    const el = fakeElement();
    const seen = [];
    const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
    const swipe = S2Swipe.attach(el, { onSwipe: (d) => seen.push(d), duration: 10, restoreDelay: 60 });
    drag(el, [300, 200], [100, 210]);
    assert.equal(el.attrs['data-s2-swiping'], 'next');
    await wait(40);                                    // 넘김(onSwipe) 뒤 — 옛 화면을 되돌리지 않는다
    assert.deepEqual(seen, ['next']);
    assert.match(el.style.transform, /-400px/);
    drag(el, [300, 200], [100, 210]);                  // 기다리는 동안 다시 밀어도 두 번 넘기지 않는다
    assert.deepEqual(seen, ['next']);
    await wait(60);                                    // restoreDelay 가 지나도 같은 페이지 — 제자리로
    assert.equal(el.style.transform, '');
    assert.equal(el.attrs['data-s2-swiping'], undefined);

    drag(el, [100, 200], [300, 205]);
    await wait(30);
    assert.deepEqual(seen, ['next', 'prev']);
    windowHandlers.pageshow();                         // 뒤로 가기로 돌아온 화면 — 곧바로 제자리로
    assert.equal(el.style.transform, '');
    assert.equal(el.attrs['data-s2-swiping'], undefined);
    swipe.destroy();
    assert.equal(docHandlers.visibilitychange, undefined);
  } finally {
    reduced = true;
  }
});

test('immediate calls onSwipe as the slide starts, not after it', () => {
  reduced = false;
  try {
    const el = fakeElement();
    const seen = [];
    const swipe = S2Swipe.attach(el, { onSwipe: (d) => seen.push(d), duration: 50, immediate: true });
    drag(el, [300, 200], [100, 210]);
    assert.deepEqual(seen, ['next']);                  // 효과(50ms)를 기다리지 않음
    assert.equal(el.attrs['data-s2-swiping'], 'next');
    swipe.destroy();
  } finally {
    reduced = true;
  }
});

/** 미리 보기 요소 흉내 — 인라인 style 과 CSS 변수만 */
const fakePeek = () => {
  const vars = {};
  return { vars, style: { setProperty: (name, value) => { vars[name] = value; } }, offsetWidth: 400 };
};

test('peek follows the finger beside the element, only where allowed, and goes back on a short drag', async () => {
  reduced = false;
  try {
    const el = fakeElement();
    el.getBoundingClientRect = () => ({ width: 400, top: 56, left: 0 });
    const peeks = { next: fakePeek(), prev: fakePeek() };
    const asked = [];
    const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
    const swipe = S2Swipe.attach(el, {
      onSwipe: () => {}, canSwipe: (d) => d === 'next', duration: 10,
      peek: (d) => { asked.push(d); return peeks[d]; }
    });
    el.handlers.touchstart(touch(300, 200, el, 0));
    el.handlers.touchmove(touch(250, 202, el, 50));
    assert.equal(peeks.next.style.visibility, 'visible');
    assert.equal(peeks.next.style.transform, 'translate3d(362px, 0, 0)'); // 폭 400 옆에서 손가락만큼(−50)에서 판정 거리 12 를 뺀 −38
    assert.equal(peeks.next.vars['--s2-peek-top'], '56px');
    assert.equal(peeks.next.vars['--s2-peek-width'], '400px');
    el.handlers.touchmove(touch(240, 202, el, 60));
    assert.equal(peeks.next.style.transform, 'translate3d(352px, 0, 0)');
    assert.deepEqual(asked, ['next']);                  // 같은 방향이면 다시 묻지 않음
    el.handlers.touchmove(touch(320, 202, el, 80));      // 이전으로 — 갈 곳이 없어 미리 보기 없음
    assert.equal(peeks.next.style.visibility, '');
    assert.equal(peeks.prev.style.visibility, undefined);
    el.handlers.touchmove(touch(280, 202, el, 100));
    el.handlers.touchend({ touches: [] });               // 짧게 밀고 놓음 — 옆으로 돌아갔다 숨는다
    assert.equal(peeks.next.style.transform, 'translate3d(400px, 0, 0)');
    await wait(30);
    assert.equal(peeks.next.style.visibility, '');
    assert.equal(peeks.next.style.transform, '');
    swipe.destroy();
  } finally {
    reduced = true;
  }
});

test('peek slides in fully on a swipe (keys too) and hides when the page stays', async () => {
  reduced = false;
  try {
    const el = fakeElement();
    const peek = fakePeek();
    const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
    const swipe = S2Swipe.attach(el, { onSwipe: () => {}, duration: 10, restoreDelay: 30, keys: true, peek: (d) => (d === 'next' ? peek : null) });
    drag(el, [300, 200], [100, 210]);
    assert.equal(peek.style.transform, 'translate3d(0, 0, 0)');
    assert.equal(peek.style.visibility, 'visible');
    await wait(60);                                     // 같은 페이지에 남음 — 함께 숨는다
    assert.equal(peek.style.visibility, '');
    docHandlers.keydown({ key: 'ArrowRight', target: null, preventDefault: () => {} });
    assert.equal(peek.style.transform, 'translate3d(0, 0, 0)');
    assert.equal(peek.style.visibility, 'visible');
    swipe.destroy();
    assert.equal(peek.style.visibility, '');
  } finally {
    reduced = true;
  }
});

test('peek is asked once per gesture for a way without a preview, again on the next gesture', () => {
  reduced = false;
  try {
    const el = fakeElement();
    let asked = 0;
    const swipe = S2Swipe.attach(el, { onSwipe: () => {}, duration: 10, peek: () => { asked += 1; return null; } });
    el.handlers.touchstart(touch(300, 200, el, 0));
    for (let i = 1; i <= 5; i++) el.handlers.touchmove(touch(300 - i * 10, 201, el, i * 100)); // 천천히 — 튕김으로 넘어가지 않게
    assert.equal(asked, 1);                             // 끄는 동안 프레임마다 다시 묻지 않음
    assert.match(el.style.transform, /-38px/);          // 미리 보기 없이 기존처럼 밀림(판정 거리 12 를 뺌)
    el.handlers.touchend({ touches: [] });
    el.handlers.touchstart(touch(300, 200, el, 500));
    el.handlers.touchmove(touch(280, 201, el, 516));
    assert.equal(asked, 2);                             // 새 손짓이면 다시 물음(그사이 생겼을 수 있음)
    el.handlers.touchend({ touches: [] });
    swipe.destroy();
  } finally {
    reduced = true;
  }
});

test('drag starts from 0 once it turns horizontal — the distance needed to tell the axis is not jumped at once', () => {
  const el = fakeElement();
  const swipe = S2Swipe.attach(el, { onSwipe: () => {} });
  el.handlers.touchstart(touch(300, 200, el, 0));
  el.handlers.touchmove(touch(290, 200, el, 100));    // 아직 판정 전(10 < 12) — 그대로
  assert.equal(el.style.transform, undefined);
  el.handlers.touchmove(touch(287, 200, el, 200));    // 가로로 판정(13) — 1 만큼만
  assert.match(el.style.transform, /translate3d\(-1px/);
  el.handlers.touchmove(touch(280, 200, el, 300));
  assert.match(el.style.transform, /translate3d\(-8px/);
  el.handlers.touchend({ touches: [] });
  swipe.destroy();
});

test('onDrag reports the move as a share of the width — while dragging, going back and sliding out; restore brings it back at once', async () => {
  reduced = false;
  try {
    const el = fakeElement();
    const drags = [];
    let swiped = null;
    const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
    const swipe = S2Swipe.attach(el, { onSwipe: (d) => { swiped = d; }, duration: 10, restoreDelay: 1000, onDrag: (d) => drags.push(d) });
    el.handlers.touchstart(touch(300, 200, el, 0));
    el.handlers.touchmove(touch(212, 202, el, 600));     // 천천히(튕기기 아님) 88 − 판정 거리 12 = 76 → 폭 400 의 −0.19
    assert.deepEqual(drags.at(-1), { progress: -0.19, settling: false });
    el.handlers.touchend({ touches: [] });               // 문턱(0.25) 전에 놓음 — 효과로 제자리
    assert.deepEqual(drags.at(-1), { progress: 0, settling: true });
    el.handlers.touchstart(touch(300, 200, el, 1000));
    el.handlers.touchmove(touch(150, 202, el, 1050));
    el.handlers.touchend({ touches: [] });               // 넘어감 — 끝까지(−1) 밀려 나감
    assert.deepEqual(drags.at(-1), { progress: -1, settling: true });
    await wait(30);
    assert.equal(swiped, 'next');
    assert.equal(el.attrs['data-s2-swiping'], 'next');   // 내용을 바꿀 때까지 밀린 채
    swipe.restore();                                     // 같은 화면에서 내용을 바꿨다 — 곧바로 제자리(효과 없이)
    assert.deepEqual(drags.at(-1), { progress: 0, settling: false });
    assert.equal(el.style.transform, '');
    assert.equal(el.attrs['data-s2-swiping'], undefined);
    swipe.destroy();
  } finally {
    reduced = true;
  }
});

test('area takes the gesture over a wider element while only the element moves', () => {
  const el = fakeElement();
  const area = fakeElement();
  const chips = Object.assign(fakeElement(), { scrollWidth: 800, clientWidth: 400, overflowX: 'auto', parentElement: area });
  let swiped = null;
  const swipe = S2Swipe.attach(el, { area, onSwipe: (d) => { swiped = d; } });
  assert.equal(el.handlers.touchstart, undefined);          // 움직이는 요소가 아니라 영역이 받는다
  drag(area, [300, 200], [100, 205]);
  assert.equal(swiped, 'next');
  swiped = null;
  drag(area, [300, 200], [100, 205], chips);               // 영역 안의 옆으로 스크롤되는 줄(마당 칩)에서 시작하면 받지 않는다
  assert.equal(swiped, null);
  swipe.destroy();
  assert.equal(area.handlers.touchstart, undefined);
});

test('destroy during the slide-out does not call onSwipe', async () => {
  reduced = false;
  try {
    const el = fakeElement();
    let swiped = null;
    const swipe = S2Swipe.attach(el, { onSwipe: (d) => { swiped = d; }, duration: 10, restoreDelay: 10 });
    swipe.go('next');
    assert.equal(el.attrs['data-s2-swiping'], 'next');
    swipe.destroy();
    await new Promise((resolve) => setTimeout(resolve, 40));
    assert.equal(swiped, null);
    assert.equal(el.attrs['data-s2-swiping'], undefined);
  } finally {
    reduced = true;
  }
});
