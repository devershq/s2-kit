// S2Util._placeToast — 토스트를 맨 위 층에: popover 를 지원하면 popover="manual" 로 띄우고, 아니면 열린 모달 dialog 안에(없으면 body). DOM 은 최소 흉내로 둔다
import { test } from 'node:test';
import assert from 'node:assert/strict';

/** 붙인 자식·속성만 기억하는 요소 흉내 */
class FakeNode {
  constructor(tag) {
    this.tagName = tag;
    this.children = [];
    this.attrs = {};
  }
  appendChild(child) { this.children.push(child); child.parent = this; return child; }
  setAttribute(name, value) { this.attrs[name] = value; }
}
/** 열린 dialog 흉내 — modal 이 null 이면 :modal 을 모르는 브라우저처럼 matches 가 예외를 던진다 */
class FakeDialog extends FakeNode {
  constructor(modal) { super('dialog'); this.modal = modal; }
  matches(selector) {
    if (this.modal === null) throw new SyntaxError(`unknown selector ${selector}`);
    return selector === ':modal' && this.modal;
  }
}
const body = new FakeNode('body');
let openDialogs = [];
globalThis.Node = FakeNode;
globalThis.document = {
  body,
  createElement: (tag) => new FakeNode(tag),
  querySelectorAll: (selector) => (selector === 'dialog[open]' ? openDialogs : []),
  addEventListener: () => {},
  removeEventListener: () => {}
};

const { S2Util } = await import('../../main/resources/META-INF/resources/s2-kit/js/s2.util.js');

const reset = (dialogs) => { body.children = []; openDialogs = dialogs; };

test('shows the toast as a manual popover on body when popover is supported, even with an open dialog', () => {
  reset([new FakeDialog(true)]);
  const toast = new FakeNode('div');
  let shown = 0;
  toast.showPopover = () => { shown++; };
  S2Util._placeToast(toast);
  assert.equal(toast.attrs.popover, 'manual');
  assert.equal(shown, 1);
  assert.equal(toast.parent, body);
});

test('keeps the toast on body when showPopover fails', () => {
  reset([]);
  const toast = new FakeNode('div');
  toast.showPopover = () => { throw new Error('not connected'); };
  S2Util._placeToast(toast);
  assert.equal(toast.parent, body);
});

test('puts the toast in the last open modal dialog without popover, skipping non-modal dialogs', () => {
  const sheet = new FakeDialog(true);
  reset([sheet, new FakeDialog(false)]);
  const toast = new FakeNode('div');
  S2Util._placeToast(toast);
  assert.equal(toast.parent, sheet);
  assert.equal(toast.attrs.popover, undefined);
});

test('treats an open dialog as modal when :modal is unknown', () => {
  const sheet = new FakeDialog(null);
  reset([sheet]);
  const toast = new FakeNode('div');
  S2Util._placeToast(toast);
  assert.equal(toast.parent, sheet);
});

test('appends the toast to body without popover or open dialog', () => {
  reset([]);
  const toast = new FakeNode('div');
  S2Util._placeToast(toast);
  assert.equal(toast.parent, body);
});
