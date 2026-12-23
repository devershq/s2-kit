// showS2Loading — 열린 모달 dialog 가 있으면 그 안에(밖이면 dialog 를 덮지 못해 요청 중에도 버튼이 다시 눌린다), 떠 있는 동안 dialog 가 열리고 닫히고 지워지면 옮긴다. DOM 은 최소 흉내로 둔다
import { test } from 'node:test';
import assert from 'node:assert/strict';

let root;
class FakeNode {
  constructor(tag) { Object.assign(this, { tagName: tag, children: [], attrs: {}, parentNode: null, classList: { add() {} } }); }
  appendChild(child) { child.remove(); this.children.push(child); child.parentNode = this; return child; }
  remove() {
    if (this.parentNode) this.parentNode.children = this.parentNode.children.filter((c) => c !== this);
    this.parentNode = null;
  }
  get isConnected() { return root.contains(this); }
  contains(node) { for (let n = node; n; n = n.parentNode) if (n === this) return true; return false; }
  matches(selector) { return selector === ':modal'; }
  getBoundingClientRect() { return { left: 0, top: 0, width: 10, height: 10 }; }
  closest(selector) { return selector === '.s2-loading-overlay' && this.tagName === 'overlay' ? this : null; }
  all(test) { return this.children.flatMap((c) => [...(test(c) ? [c] : []), ...c.all(test)]); }
}
root = new FakeNode('html');
const body = root.appendChild(new FakeNode('body'));
const observers = [];
globalThis.MutationObserver = class {
  constructor(callback) { this.callback = callback; observers.push(this); }
  observe(target) { this.target = target; }
  disconnect() { this.target = null; }
};
const notify = (type) => observers.filter((o) => o.target).forEach((o) => o.callback([{ type }]));
const listeners = {};
let onTop = null;
const overlays = () => root.all((n) => n.tagName === 'overlay');
globalThis.document = {
  body,
  documentElement: root,
  activeElement: null,
  addEventListener: (type, handler) => { listeners[type] = handler; },
  removeEventListener: (type) => { delete listeners[type]; },
  elementFromPoint: () => onTop,
  querySelector: (selector) => (selector === '.s2-loading-overlay' ? overlays()[0] || null : null),
  querySelectorAll: (selector) => (selector === 'dialog[open]' ? root.all((n) => n.tagName === 'dialog' && 'open' in n.attrs) : [])
};
const { S2Util } = await import('../../main/resources/META-INF/resources/s2-kit/js/s2.util.js');
const { hideS2Loading, showS2Loading } = await import('../../main/resources/META-INF/resources/s2-kit/js/s2.loading.js');
// HTML 을 읽는 일은 브라우저 몫 — 여기서는 붙는 곳만 본다
S2Util.replaceChildren = (host, html, options) => { const node = new FakeNode('overlay'); host.appendChild(node); options.onNodeReady(node); };
const openDialog = () => { const d = body.appendChild(new FakeNode('dialog')); d.attrs.open = ''; return d; };

test('loading covers the open modal dialog, and body when there is none', () => {
  hideS2Loading(showS2Loading()); // 아무것도 열려 있지 않아도 짝이 맞는다
  assert.equal(overlays().length, 0);
  const plain = showS2Loading();
  assert.equal(overlays()[0].parentNode, body);
  const dialog = openDialog();
  notify('attributes');
  assert.equal(overlays()[0].parentNode, dialog, 'a dialog opened meanwhile is covered too');
  const second = showS2Loading();
  assert.equal(overlays().length, 1);
  assert.equal(overlays()[0].parentNode, dialog);
  hideS2Loading(plain);
  assert.equal(overlays().length, 1, 'another request is still running');
  hideS2Loading(second);
  assert.equal(overlays().length, 0);
  assert.ok(observers.every((o) => !o.target), 'nothing is watched once loading ends');
  dialog.remove();
});

test('loading stays on the page when its dialog closes or is removed', () => {
  const closing = openDialog();
  const token = showS2Loading();
  delete closing.attrs.open;
  notify('attributes');
  assert.equal(overlays()[0].parentNode, body);
  const removed = openDialog();
  notify('attributes');
  assert.equal(overlays()[0].parentNode, removed);
  removed.remove();
  notify('childList');
  assert.equal(overlays()[0].parentNode, body);
  hideS2Loading(token);
  assert.equal(overlays().length, 0);
  closing.remove();
});

test('keys cannot press what loading covers, but still press what is above it', () => {
  const button = body.appendChild(new FakeNode('BUTTON'));
  const input = body.appendChild(new FakeNode('INPUT'));
  /** 이벤트를 보내 [기본 동작이 막혔나, 페이지의 처리기까지 막혔나] 를 돌려준다 */
  const fire = (type, target, extra) => {
    const got = [false, false];
    listeners[type]?.({ type, target, isTrusted: true, detail: 0, preventDefault() { got[0] = true; }, stopImmediatePropagation() { got[1] = true; }, ...extra });
    return got;
  };
  const token = showS2Loading();
  [onTop] = overlays();
  assert.deepEqual(fire('click', button), [true, true], 'Enter or Space on a covered button');
  assert.deepEqual(fire('keydown', input, { key: 'Enter' }), [true, false], 'Enter that would submit the form');
  assert.deepEqual(fire('keydown', input, { key: 'a' }), [false, false], 'typing goes on');
  assert.deepEqual(fire('keydown', input, { key: 'Enter', isComposing: true }), [false, false], 'Enter that ends a Korean composition');
  assert.deepEqual(fire('click', button, { isTrusted: false }), [false, false], 'click() called by a script');
  onTop = button;
  assert.deepEqual(fire('click', button), [false, false], 'a button above loading');
  hideS2Loading(token);
  assert.deepEqual(listeners, {}, 'nothing is blocked once loading ends');
});
