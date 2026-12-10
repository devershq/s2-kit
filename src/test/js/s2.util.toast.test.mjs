// S2Util._placeToast — 열린 모달 dialog 가 있으면 그 안에(막 위에 보이고 × 가 눌리게), 그 창이 닫히면 다음 모달 dialog 나 body 로 옮긴다. DOM 은 최소 흉내로 둔다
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
  observe(target) { this.target = target; }
  disconnect() { this.target = null; }
};
/** dialog 를 닫고(open 속성을 빼고) 그 dialog 를 지켜보던 observer 에 알린다 */
const close = (dialog) => {
  dialog.removeAttribute('open');
  observers.filter((o) => o.target === dialog).forEach((o) => o.callback([]));
};
const body = new FakeNode('body');
let dialogs = [];
globalThis.Node = FakeNode;
globalThis.document = {
  body,
  createElement: (tag) => new FakeNode(tag),
  querySelectorAll: (selector) => (selector === 'dialog[open]' ? dialogs.filter((d) => d.hasAttribute('open')) : []),
  addEventListener: () => {},
  removeEventListener: () => {}
};

const { S2Util } = await import('../../main/resources/META-INF/resources/s2-kit/js/s2.util.js');

const reset = (list) => { body.children = []; dialogs = list; observers.length = 0; };

test('appends the toast to body when no modal dialog is open', () => {
  reset([new FakeDialog(false)]);
  const toast = new FakeNode('div');
  S2Util._placeToast(toast);
  assert.equal(toast.parentNode, body);
  assert.equal(observers.length, 0);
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
  assert.equal(observers[0].target, null);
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
