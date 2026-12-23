// S2Util.alert·confirm — 열린 모달 dialog 가 있으면 그 안에 붙이고(밖이면 가려지고 눌리지 않는데 Enter 만 받는다), 떠 있는 동안 창이 닫히거나 지워지면 옮긴다. DOM 은 최소 흉내로 둔다
import { test } from 'node:test';
import assert from 'node:assert/strict';

let root;
class FakeNode {
  constructor(tag) {
    Object.assign(this, { tagName: tag, children: [], attrs: {}, style: {}, dataset: {}, handlers: {}, parentNode: null, id: '' });
    this.classList = { add() {} };
  }
  appendChild(child) { child.remove?.(); this.children.push(child); child.parentNode = this; return child; }
  remove() {
    if (this.parentNode) this.parentNode.children = this.parentNode.children.filter((c) => c !== this);
    this.parentNode = null;
  }
  get isConnected() { return root.contains(this); }
  get firstElementChild() { return this.children[0] || null; }
  contains(node) { for (let n = node; n; n = n.parentNode) if (n === this) return true; return false; }
  setAttribute(name, value) { this.attrs[name] = value; }
  addEventListener(type, handler) { this.handlers[type] = handler; }
  focus() { document.activeElement = this; }
  matches(selector) { return selector === ':modal'; }
  all(test) { return this.children.flatMap((c) => (c instanceof FakeNode ? [...(test(c) ? [c] : []), ...c.all(test)] : [])); }
  querySelectorAll() { return this.all((n) => n.tagName === 'button'); }
  get tabIndex() { return this.tagName === 'button' ? 0 : -1; }
  querySelector(selector) { return this.all((n) => selector.split(', ').includes(`#${n.id}`))[0] || null; }
}
root = new FakeNode('html');
const body = root.appendChild(new FakeNode('body'));
const observers = [];
globalThis.MutationObserver = class {
  constructor(callback) { this.callback = callback; observers.push(this); }
  observe(target, options) { this.target = target; this.options = options; }
  disconnect() { this.target = null; }
};
const notify = (type) => observers.filter((o) => o.target === root).forEach((o) => o.callback([{ type }]));
const keyHandlers = new Set();
globalThis.Node = FakeNode;
globalThis.document = {
  body,
  documentElement: root,
  activeElement: null,
  createElement: (tag) => new FakeNode(tag),
  createTextNode: (text) => ({ text }),
  querySelectorAll: (selector) => {
    if (selector === 'dialog[open]') return root.all((n) => n.tagName === 'dialog' && 'open' in n.attrs);
    return root.all((n) => (n.id === 'alert' && selector.includes('#alert')) || (n.id === 'confirm' && selector.includes('#confirm')));
  },
  addEventListener: (type, handler) => { if (type === 'keydown') keyHandlers.add(handler); },
  removeEventListener: (type, handler) => { keyHandlers.delete(handler); }
};
const { S2Util } = await import('../../main/resources/META-INF/resources/s2-kit/js/s2.util.js');

const byId = (id) => root.all((n) => n.id === id)[0];
const press = (key, shiftKey = false) => {
  let stopped = false;
  const event = { key, shiftKey, preventDefault() {}, stopPropagation() {}, stopImmediatePropagation() { stopped = true; } };
  for (const handler of [...keyHandlers]) { if (!stopped) handler(event); }
  return stopped;
};
const sheet = () => { const d = body.appendChild(new FakeNode('dialog')); d.attrs.open = ''; return d; };
const watching = () => observers.some((o) => o.target === root);

test('confirm opens inside the open modal dialog and in body when there is none', async () => {
  const plain = S2Util.confirm('a');
  assert.equal(byId('confirm').parentNode, body);
  byId('confirm-button1').handlers.click();
  assert.equal(await plain, false);
  const dialog = sheet();
  const inDialog = S2Util.confirm('b');
  assert.equal(byId('confirm').parentNode, dialog);
  assert.equal(document.activeElement.id, 'confirm-button2');
  byId('confirm-button2').handlers.click();
  assert.equal(await inDialog, true);
  assert.equal(watching(), false, 'nothing is watched once every window is closed');
  dialog.remove();
});

test('an open alert moves out when its dialog closes, and still answers', async () => {
  const dialog = sheet();
  const result = S2Util.alert('a');
  delete dialog.attrs.open;
  document.activeElement = null;
  notify('attributes');
  const alert = byId('alert');
  assert.equal(alert.parentNode, body);
  assert.equal(alert.style.animation, 'none', 'no replay');
  assert.equal(document.activeElement.id, 'alert-button');
  press('Enter');
  await result;
  assert.equal(byId('alert'), undefined);
  dialog.remove();
});

test('an open confirm survives its dialog being removed from the page', async () => {
  const dialog = sheet();
  const result = S2Util.confirm('a');
  dialog.remove();
  notify('childList');
  assert.equal(byId('confirm').parentNode, body);
  byId('confirm-button1').handlers.click();
  assert.equal(await result, false);
});

test('windows keep their order when a dialog opens between them', async () => {
  const first = S2Util.alert('first');
  const dialog = sheet();
  const second = S2Util.confirm('second'); // dialog 가 열렸다는 알림이 오기 전
  assert.deepEqual(dialog.children.map((c) => c.id), ['alert', 'confirm']);
  notify('attributes');
  assert.deepEqual(dialog.children.map((c) => c.id), ['alert', 'confirm']);
  press('Escape');
  assert.equal(await second, false);
  assert.equal(byId('alert').parentNode, dialog, 'only the top window took the key');
  press('Enter');
  await first;
  dialog.remove();
});

test('Tab stays inside the confirm', async () => {
  const outside = body.appendChild(new FakeNode('button'));
  const result = S2Util.confirm('a');
  const focused = () => document.activeElement.id; // 요소째 비교하면 실패할 때 가짜 DOM 전체를 찍느라 멈춘다
  press('Tab');
  assert.equal(focused(), 'confirm-button1', 'after the last button comes the first');
  press('Tab', true);
  assert.equal(focused(), 'confirm-button2', 'and backwards');
  outside.focus();
  press('Tab');
  assert.equal(focused(), 'confirm-button1', 'focus lost to the page comes back');
  byId('confirm-button1').handlers.click();
  await result;
  outside.remove();
});

test('Enter on the cancel button cancels', async () => {
  const result = S2Util.confirm('a');
  byId('confirm-button1').focus();
  press('Enter');
  assert.equal(await result, false);
});

test('windows thrown away by the page do not take Enter as yes and still answer', async () => {
  let called = false;
  const confirm = S2Util.confirm('a', () => { called = true; });
  byId('confirm').remove();
  assert.equal(press('Enter'), false);
  notify('childList');
  assert.equal(await confirm, false);
  const alert = S2Util.alert('b', () => { called = true; });
  byId('alert').remove();
  notify('childList');
  await alert;
  assert.equal(called, false, 'callbacks are for pressed buttons only');
  assert.equal(keyHandlers.size, 0);
  assert.equal(watching(), false);
});
