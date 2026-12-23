// S2Util._placeToast — 열린 모달 dialog 가 있으면 그 안에(막 위에 보이고 × 가 눌리게), 떠 있는 동안 창이 열리고 닫히면 맨 위 모달 dialog 나 body 로 옮긴다. DOM 은 최소 흉내로 둔다
import { test } from 'node:test';
import assert from 'node:assert/strict';

/** 붙인 자식·속성만 기억하는 요소 흉내 */
class FakeNode {
  constructor(tag) {
    this.tagName = tag;
    this.children = [];
    this.attrs = {};
    this.style = {};
    this.parentNode = null;
  }
  appendChild(child) {
    if (child.parentNode) child.parentNode.children = child.parentNode.children.filter((c) => c !== child);
    this.children.push(child);
    child.parentNode = this;
    return child;
  }
  get isConnected() { return this.parentNode !== null; }
  setAttribute(name, value) { this.attrs[name] = value; }
  contains(node) { for (let n = node; n; n = n.parentNode) if (n === this) return true; return false; }
  hasAttribute(name) { return name in this.attrs; }
  removeAttribute(name) { delete this.attrs[name]; }
}
/** dialog 흉내 — modal 이 null 이면 :modal 을 모르는 브라우저처럼 matches 가 예외를 던진다 */
class FakeDialog extends FakeNode {
  constructor(modal) { super('dialog'); this.modal = modal; this.attrs.open = ''; }
  matches(selector) {
    if (this.modal === null) throw new SyntaxError(`unknown selector ${selector}`);
    return selector === ':modal' && this.modal;
  }
}
/** MutationObserver 흉내 — 지켜보는 대상과 콜백만 기억하고, 시험이 직접 알린다 */
const observers = [];
globalThis.MutationObserver = class {
  constructor(callback) { this.callback = callback; this.target = null; observers.push(this); }
  observe(target, options) { this.target = target; this.options = options; }
  disconnect() { this.target = null; }
};
/** open 속성이 바뀌었다고 문서를 지켜보는 observer 에 알린다 */
const notify = () => observers.filter((o) => o.target === root).forEach((o) => o.callback([{ type: 'attributes' }]));
/** dialog 를 닫는다(open 속성을 뺌) */
const close = (dialog) => { dialog.removeAttribute('open'); notify(); };
/** 모달 dialog 를 새로 연다 */
const open = (dialog) => { dialogs.push(dialog); dialog.attrs.open = ''; notify(); };
const root = new FakeNode('html');
const body = new FakeNode('body');
let dialogs = [];
let toasts = [];
globalThis.Node = FakeNode;
globalThis.document = {
  body,
  documentElement: root,
  createElement: (tag) => new FakeNode(tag),
  activeElement: null,
  querySelectorAll: (selector) => {
    if (selector === 'dialog[open]') return dialogs.filter((d) => d.hasAttribute('open'));
    if (selector === '.s2-toast') return toasts;
    return [];
  },
  addEventListener: () => {},
  removeEventListener: () => {}
};

const { S2Util } = await import('../../main/resources/META-INF/resources/s2-kit/js/s2.util.js');

/** 붙어 있던 토스트를 페이지가 지운 것처럼 떼어 내고(지켜보기도 끝남) 새로 시작한다 */
const reset = (list) => {
  [body, ...dialogs].flatMap((n) => n.children).forEach((c) => { c.parentNode = null; });
  notify();
  body.children = []; dialogs = list; observers.length = 0; toasts = []; document.activeElement = null;
};

test('appends the toast to body when no modal dialog is open', () => {
  reset([new FakeDialog(false)]);
  const toast = new FakeNode('div');
  S2Util._placeToast(toast);
  assert.equal(toast.parentNode, body);
  assert.equal(observers[0].target, root);
  assert.deepEqual(observers[0].options, { attributes: true, attributeFilter: ['open'], childList: true, subtree: true });
});

test('puts the toast in the last open modal dialog so it shows above the backdrop and stays clickable', () => {
  const sheet = new FakeDialog(true);
  reset([new FakeDialog(true), sheet, new FakeDialog(false)]);
  const toast = new FakeNode('div');
  S2Util._placeToast(toast);
  assert.equal(toast.parentNode, sheet);
  assert.equal(toast.style.animation, undefined);
});

test('treats an open dialog as modal when :modal is unknown', () => {
  const sheet = new FakeDialog(null);
  reset([sheet]);
  const toast = new FakeNode('div');
  S2Util._placeToast(toast);
  assert.equal(toast.parentNode, sheet);
});

test('moves the toast to body without replaying the animation when its dialog closes', () => {
  const sheet = new FakeDialog(true);
  reset([sheet]);
  const toast = new FakeNode('div');
  S2Util._placeToast(toast);
  close(sheet);
  assert.equal(toast.parentNode, body);
  assert.equal(toast.style.animation, 'none');
  assert.equal(observers[0].target, root); // 토스트가 남아 있는 동안은 계속 지켜본다
});

test('moves the toast to the dialog below when the top dialog closes', () => {
  const under = new FakeDialog(true);
  const top = new FakeDialog(true);
  reset([under, top]);
  const toast = new FakeNode('div');
  S2Util._placeToast(toast);
  assert.equal(toast.parentNode, top);
  close(top);
  assert.equal(toast.parentNode, under);
  close(under);
  assert.equal(toast.parentNode, body);
});

test('stops watching when the toast is gone before the dialog closes', () => {
  const sheet = new FakeDialog(true);
  reset([sheet]);
  const toast = new FakeNode('div');
  S2Util._placeToast(toast);
  sheet.children = [];
  toast.parentNode = null;
  close(sheet);
  assert.equal(toast.parentNode, null);
  assert.equal(observers[0].target, null);
});

test('moves a toast already on body into a modal dialog opened later, and back when it closes', () => {
  reset([]);
  const toast = new FakeNode('div');
  S2Util._placeToast(toast);
  const sheet = new FakeDialog(true);
  open(sheet);
  assert.equal(toast.parentNode, sheet);
  assert.equal(toast.style.animation, 'none');
  close(sheet);
  assert.equal(toast.parentNode, body);
});

test('moves the toast up into a dialog opened on top of its dialog', () => {
  const under = new FakeDialog(true);
  reset([under]);
  const toast = new FakeNode('div');
  S2Util._placeToast(toast);
  const top = new FakeDialog(true);
  open(top);
  assert.equal(toast.parentNode, top);
  open(new FakeDialog(false));
  assert.equal(toast.parentNode, top);
});

test('bounces by default and adds s2-toast--no-bounce only when bounce is false', () => {
  assert.equal(S2Util._toastClassName(), 's2-toast toast-sty01 no-select');
  assert.equal(S2Util._toastClassName({ delay: 2000 }), 's2-toast toast-sty01 no-select');
  assert.equal(S2Util._toastClassName({ bounce: true }), 's2-toast toast-sty01 no-select');
  assert.equal(S2Util._toastClassName({ bounce: false }), 's2-toast toast-sty01 no-select s2-toast--no-bounce');
});

test('adds s2-toast--<type> for known types other than info and falls back to info for unknown ones', () => {
  assert.equal(S2Util._toastSettings({ type: 'error' }).type, 'error');
  assert.equal(S2Util._toastSettings({ type: 'danger' }).type, 'info');
  assert.equal(S2Util._toastSettings({ type: null }).type, 'info');
  assert.equal(S2Util._toastClassName(S2Util._toastSettings({ type: 'error' })), 's2-toast toast-sty01 no-select s2-toast--error');
  assert.equal(S2Util._toastClassName(S2Util._toastSettings({ type: 'success', bounce: false })), 's2-toast toast-sty01 no-select s2-toast--no-bounce s2-toast--success');
  assert.equal(S2Util._toastClassName(S2Util._toastSettings({ type: 'info' })), 's2-toast toast-sty01 no-select');
  assert.equal(S2Util._toastClassName({ type: '"><img>' }), 's2-toast toast-sty01 no-select');
});

test('lets screen readers interrupt only for warning and error toasts', () => {
  assert.equal(S2Util._toastRole(S2Util._toastSettings({ type: 'error' })), 'alert');
  assert.equal(S2Util._toastRole(S2Util._toastSettings({ type: 'warning' })), 'alert');
  assert.equal(S2Util._toastRole(S2Util._toastSettings({ type: 'success' })), 'status');
  assert.equal(S2Util._toastRole(S2Util._toastSettings()), 'status');
});

test('fills toast options from toastDefaults and lets each call override them', () => {
  const saved = { ...S2Util.toastDefaults };
  try {
    assert.deepEqual(S2Util._toastSettings(), { title: '알림', delay: 5000, bounce: true, replace: false, type: 'info' });
    assert.deepEqual(S2Util._toastSettings({ title: '링크', delay: 2000, bounce: false }), { title: '링크', delay: 2000, bounce: false, replace: false, type: 'info' });
    S2Util.toastDefaults.bounce = false;
    S2Util.toastDefaults.delay = 3000;
    assert.deepEqual(S2Util._toastSettings({ title: '저장' }), { title: '저장', delay: 3000, bounce: false, replace: false, type: 'info' });
    assert.equal(S2Util._toastSettings({ bounce: true }).bounce, true);
    assert.equal(S2Util._toastClassName(S2Util._toastSettings()), 's2-toast toast-sty01 no-select s2-toast--no-bounce');
    assert.equal(S2Util._toastSettings({ delay: 'abc' }).delay, 3000);
  } finally {
    Object.assign(S2Util.toastDefaults, saved);
  }
});

test('picks the modal dialog holding focus as the top one, even if it comes first in the document', () => {
  const top = new FakeDialog(true);
  const under = new FakeDialog(true);
  reset([top, under]);
  const button = new FakeNode('button');
  top.appendChild(button);
  document.activeElement = button;
  const toast = new FakeNode('div');
  S2Util._placeToast(toast);
  assert.equal(toast.parentNode, top);
});

test('hideToast stops watching dialogs for that toast', () => {
  reset([]);
  const toast = new FakeNode('div');
  toast.id = 't1';
  toast.classList = { add: () => {} };
  toast.addEventListener = () => {};
  toast.remove = () => {};
  S2Util._placeToast(toast);
  toasts = [toast];
  assert.equal(observers[0].target, root);
  S2Util.hideToast('t1');
  assert.equal(observers[0].target, null);
  open(new FakeDialog(true));
  assert.equal(toast.parentNode, body);
});

test('title false means a plain one-line toast, while empty or null titles still fall back to the default', () => {
  const saved = { ...S2Util.toastDefaults };
  try {
    assert.equal(S2Util._toastSettings({ title: false }).title, false);
    assert.equal(S2Util._toastSettings({ title: '' }).title, '알림');
    assert.equal(S2Util._toastSettings({ title: null }).title, '알림');
    assert.equal(S2Util._toastClassName(S2Util._toastSettings({ title: false })), 's2-toast toast-sty01 no-select s2-toast--plain');
    S2Util.toastDefaults.title = false;
    assert.equal(S2Util._toastSettings().title, false);
    assert.equal(S2Util._toastSettings({ title: '알림 설정' }).title, '알림 설정');
  } finally {
    Object.assign(S2Util.toastDefaults, saved);
  }
});

test('replace comes from the call, then toastDefaults, and is off by default', () => {
  const saved = { ...S2Util.toastDefaults };
  try {
    assert.equal(S2Util._toastSettings().replace, false);
    assert.equal(S2Util._toastSettings({ replace: true }).replace, true);
    S2Util.toastDefaults.replace = true;
    assert.equal(S2Util._toastSettings().replace, true);
    assert.equal(S2Util._toastSettings({ replace: false }).replace, false);
    assert.equal(S2Util._toastSettings({ replace: 'yes' }).replace, true);
  } finally {
    Object.assign(S2Util.toastDefaults, saved);
  }
});

/** 이벤트만 기억했다가 시험이 직접 보내는 토스트 흉내 */
const holdTarget = () => {
  const handlers = {};
  const children = new Set();
  return {
    handlers,
    children,
    addEventListener: (type, fn) => { handlers[type] = fn; },
    contains: (node) => children.has(node),
    fire: (type, event = {}) => handlers[type](event)
  };
};

test('_holdToast hides after the delay when nobody touches it', (t) => {
  t.mock.timers.enable({ apis: ['setTimeout', 'Date'] });
  let hidden = 0;
  S2Util._holdToast(holdTarget(), 2500, () => hidden++);
  t.mock.timers.tick(2499);
  assert.equal(hidden, 0);
  t.mock.timers.tick(1);
  assert.equal(hidden, 1);
});

test('_holdToast pauses while hovered and resumes with the remaining time, at least 1.5 seconds', (t) => {
  t.mock.timers.enable({ apis: ['setTimeout', 'Date'] });
  let hidden = 0;
  const toast = holdTarget();
  S2Util._holdToast(toast, 5000, () => hidden++);
  t.mock.timers.tick(1000);
  toast.fire('pointerenter');
  t.mock.timers.tick(60000);
  assert.equal(hidden, 0);
  toast.fire('pointerleave');
  t.mock.timers.tick(3999);
  assert.equal(hidden, 0);
  t.mock.timers.tick(1);
  assert.equal(hidden, 1);

  hidden = 0;
  const late = holdTarget();
  S2Util._holdToast(late, 2000, () => hidden++);
  t.mock.timers.tick(1900);
  late.fire('pointerenter');
  late.fire('pointerleave');
  t.mock.timers.tick(1499);
  assert.equal(hidden, 0);
  t.mock.timers.tick(1);
  assert.equal(hidden, 1);
});

test('_holdToast keeps the toast while focus is inside, even when the pointer leaves or focus moves within it', (t) => {
  t.mock.timers.enable({ apis: ['setTimeout', 'Date'] });
  let hidden = 0;
  const toast = holdTarget();
  const link = {};
  toast.children.add(link);
  S2Util._holdToast(toast, 2000, () => hidden++);
  toast.fire('focusin');
  toast.fire('pointerenter');
  toast.fire('pointerleave');
  toast.fire('focusout', { relatedTarget: link });
  t.mock.timers.tick(10000);
  assert.equal(hidden, 0);
  toast.fire('focusout', { relatedTarget: null });
  t.mock.timers.tick(2000);
  assert.equal(hidden, 1);
});
