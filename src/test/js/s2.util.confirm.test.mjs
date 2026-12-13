// S2Util.confirm — 버튼 글자 옵션(okText·cancelText)과 기존 호출(콜백) 하위 호환. DOM 은 최소 흉내로 둔다
import { test } from 'node:test';
import assert from 'node:assert/strict';

/** 붙인 자식·id·글자만 기억하는 요소 흉내 */
class FakeNode {
  constructor(tag) {
    this.tagName = tag;
    this.children = [];
    this.dataset = {};
    this.classes = [];
    this.classList = { add: (...names) => { this.classes.push(...names); } };
    this.handlers = {};
    this.textContent = '';
    this.id = '';
  }
  appendChild(child) { this.children.push(child); child.parent = this; return child; }
  setAttribute() {}
  addEventListener(type, handler) { this.handlers[type] = handler; }
  focus() {}
  remove() { if (this.parent) this.parent.children = this.parent.children.filter((c) => c !== this); }
  find(id) {
    if (this.id === id) return this;
    for (const child of this.children) {
      const found = child.find?.(id);
      if (found) return found;
    }
    return null;
  }
}
globalThis.Node = FakeNode;
const body = new FakeNode('body');
globalThis.document = {
  body,
  createElement: (tag) => new FakeNode(tag),
  createTextNode: (text) => ({ text }),
  querySelectorAll: (selector) => (selector.includes('#confirm') ? body.children.filter((c) => c.id === 'confirm') : []),
  addEventListener: () => {},
  removeEventListener: () => {}
};

const { S2Util } = await import('../../main/resources/META-INF/resources/s2-kit/js/s2.util.js');

test('confirm uses the given button labels and resolves true on ok', async () => {
  const result = S2Util.confirm('광고를 끌까요?', { okText: '광고 끄기', cancelText: '그대로 두기' });
  assert.equal(body.find('confirm-button2').textContent, '광고 끄기');
  assert.equal(body.find('confirm-button1').textContent, '그대로 두기');
  body.find('confirm-button2').handlers.click();
  assert.equal(await result, true);
  assert.equal(body.children.length, 0);
});

test('confirm marks the ok button as dangerous only when asked', async () => {
  const plain = S2Util.confirm('끌까요?');
  assert.deepEqual(body.find('confirm-button2').classes, []);
  body.find('confirm-button1').handlers.click();
  await plain;
  const risky = S2Util.confirm('지울까요?', { okText: '지우기', danger: true });
  assert.deepEqual(body.find('confirm-button2').classes, ['s2-danger']);
  body.find('confirm-button2').handlers.click();
  assert.equal(await risky, true);
});

test('confirm keeps the default labels and the callback form', async () => {
  let called = false;
  const result = S2Util.confirm('지울까요?', () => { called = true; });
  assert.equal(body.find('confirm-button2').textContent, '확인');
  assert.equal(body.find('confirm-button1').textContent, '취소');
  body.find('confirm-button1').handlers.click();
  assert.equal(await result, false);
  assert.equal(called, false);
});

test('confirm accepts a callback and options together', async () => {
  let called = false;
  const result = S2Util.confirm('끌까요?', () => { called = true; }, { okText: '끄기' });
  assert.equal(body.find('confirm-button2').textContent, '끄기');
  body.find('confirm-button2').handlers.click();
  assert.equal(await result, true);
  assert.equal(called, true);
});

test('closing waits for the close animation the stylesheet gives, but the result does not', async () => {
  globalThis.getComputedStyle = () => ({ animationName: 's2-dialog-fade-out' });
  try {
    const result = S2Util.confirm('지울까요?');
    const box = body.children.find((c) => c.id === 'confirm');
    body.find('confirm-button2').handlers.click();
    assert.equal(await result, true);              // 결과는 곧바로
    assert.ok(body.children.includes(box));         // 사라지는 동안은 남아 있다
    box.handlers.animationend();
    assert.ok(!body.children.includes(box));
  } finally {
    delete globalThis.getComputedStyle;
  }
});
