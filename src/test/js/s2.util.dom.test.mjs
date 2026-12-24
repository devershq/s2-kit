/*
 * S2Util 중 DOM 을 쓰는 함수 시험 (node --test). DOM 은 함수가 부르는 것만 답하는 최소 흉내로 둔다.
 */
import { test } from 'node:test';
import assert from 'node:assert/strict';

class FakeElement {
  constructor(tag) {
    this.tagName = tag;
    this.children = [];
    this.textContent = '';
  }
  get firstChild() { return this.children[0]; }
  removeChild(child) { this.children = this.children.filter((c) => c !== child); }
  appendChild(child) { this.children.push(...(child instanceof FakeFragment ? child.children : [child])); }
}
class FakeFragment extends FakeElement {}
globalThis.Element = FakeElement;
globalThis.DocumentFragment = FakeFragment;
globalThis.Node = { TEXT_NODE: 3 };
globalThis.window = globalThis;
globalThis.document = {
  createElement: (tag) => new FakeElement(tag),
  createDocumentFragment: () => new FakeFragment()
};

const { S2Util } = await import('../../main/resources/META-INF/resources/s2-kit/js/s2.util.js');

test('options keeps the value 0', () => {
  const select = new FakeElement('select');
  const items = [{ code: 0, name: '없음' }, { code: 1, name: 0 }, { code: null, name: '전체' }];
  S2Util.options({ target: select, items, itemValue: 'code', itemLabel: 'name', initVal: 0 });
  assert.deepEqual(select.children.map((o) => String(o.value)), ['0', '1', '']);
  assert.deepEqual(select.children.map((o) => String(o.textContent)), ['없음', '0', '전체']);
  assert.equal(select.value, 0);
});

test('createNodeFragment wraps table parts so the parser keeps them', () => {
  const wrapped = (html) => {
    let seen;
    globalThis.DOMParser = class {
      parseFromString(text) {
        return { querySelector: (selector) => { seen = [text, selector]; return null; } };
      }
    };
    S2Util.createNodeFragment(html);
    return seen;
  };
  for (const tag of ['thead', 'tbody', 'tfoot', 'caption', 'colgroup']) {
    assert.deepEqual(wrapped(`<${tag}></${tag}>`), [`<table><${tag}></${tag}></table>`, 'table']);
  }
  assert.deepEqual(wrapped('<col>'), ['<table><colgroup><col></colgroup></table>', 'table > colgroup']);
  assert.deepEqual(wrapped('<TH class="a">x</TH>'),
    ['<table><tbody><tr><TH class="a">x</TH></tr></tbody></table>', 'table > tbody > tr']);
  assert.deepEqual(wrapped('<tr></tr>'), ['<table><tbody><tr></tr></tbody></table>', 'table > tbody']);
  assert.deepEqual(wrapped('<li>x</li>'), ['<ul><li>x</li></ul>', 'ul']);
  assert.deepEqual(wrapped('<link rel="x">'), ['<div><link rel="x"></div>', 'div']);
});

/** 입력칸 하나짜리 폼을 검증하고 [결과, 알림 문구] 를 돌려준다 */
function validate(attributes, value, title = '코드') {
  const field = {
    type: 'text', name: 'f', value,
    closest: () => null,
    hasAttribute: (name) => name in attributes,
    getAttribute: (name) => (name === 'title' ? title : name === 'name' ? 'f' : attributes[name] ?? null)
  };
  const form = {
    querySelector: () => null,
    querySelectorAll: (selector) => (selector.startsWith('input') ? [field] : [])
  };
  const original = S2Util.alert;
  let message = '';
  S2Util.alert = (text) => { message = text; };
  try {
    return [S2Util.validate(form), message];
  } finally {
    S2Util.alert = original;
  }
}

test('validate accepts a regular expression in mask', () => {
  assert.equal(validate({ mask: '^[0-9]+$' }, '12')[0], true);
  assert.equal(validate({ mask: '^[0-9]+$' }, 'x')[0], false);
  assert.equal(validate({ mask: 'CHK_NUMBER' }, 'x')[0], false);
  const warn = console.warn;
  let warnings = 0;
  console.warn = () => { warnings++; };
  try {
    assert.equal(validate({ mask: '[' }, 'x')[0], true, 'an unusable mask is skipped');
    assert.equal(validate({ mask: 'CHK_TYPO' }, 'x')[0], true);
  } finally {
    console.warn = warn;
  }
  assert.equal(warnings, 2);
});

test('validate leaves an empty optional field to required', () => {
  assert.equal(validate({ minlength: '5' }, '')[0], true);
  assert.equal(validate({ length: '5' }, '  ')[0], true);
  assert.equal(validate({ minlength: '5' }, 'abc')[0], false);
  assert.equal(validate({ minlength: '5', required: '' }, '')[0], false);
});

test('showModal raises only the modal that asks for it', () => {
  globalThis.document.querySelectorAll = () => [];
  globalThis.document.getElementById = () => null;
  const original = S2Util.replaceChildren;
  const node = { style: {}, querySelector: () => null };
  S2Util.replaceChildren = (host, html, options) => options.onNodeReady(node);
  try {
    S2Util.showModal('a', { title: 't' });
    assert.equal(node.style.zIndex, undefined);
    S2Util.showModal('a', { title: 't', zIndex: 50000 });
    assert.equal(node.style.zIndex, 50000);
  } finally {
    S2Util.replaceChildren = original;
  }
});

test('validate messages leave out a missing title', () => {
  assert.equal(validate({ mask: '^[0-9]+$' }, 'x', null)[1], '유효하지 않은 값입니다.');
  assert.equal(validate({ required: '' }, '', null)[1], '필수 항목입니다.');
  assert.match(validate({ mask: '^[0-9]+$' }, 'x')[1], /^\[코드\]/);
});

test('replaceChildren inserts a text node as it is', () => {
  const original = globalThis.document.createTextNode;
  globalThis.document.createTextNode = (text) => ({ nodeType: 3, textContent: text });
  try {
    const target = new FakeElement('div');
    const text = { nodeType: 3, textContent: 'hello' };
    S2Util.replaceChildren(target, [text, 7]);
    assert.deepEqual(target.children.map((c) => c.textContent), ['hello', '7']);
    assert.equal(target.children[0], text);
  } finally {
    globalThis.document.createTextNode = original;
  }
});

test('copyText puts its field inside an open dialog', async () => {
  const doc = globalThis.document;
  const saved = { createElement: doc.createElement, querySelectorAll: doc.querySelectorAll, body: doc.body };
  const field = { style: {}, setAttribute() {}, select() {}, remove() {} };
  const body = new FakeElement('body');
  const dialog = new FakeElement('dialog');
  let open = [];
  Object.assign(doc, { createElement: () => field, querySelectorAll: () => open, body, execCommand: () => true });
  try {
    assert.equal(await S2Util.copyText('x'), true);
    assert.deepEqual([body.children.length, dialog.children.length], [1, 0]);
    open = [dialog];
    assert.equal(await S2Util.copyText('x'), true);
    assert.deepEqual([body.children.length, dialog.children.length], [1, 1]);
  } finally {
    Object.assign(doc, saved);
  }
});

test('reusing an XMLHttpRequest does not stack listeners', async () => {
  const { initializeS2DomEvents } = await import('../../main/resources/META-INF/resources/s2-kit/js/s2.util.js');
  const doc = globalThis.document;
  const saved = { addEventListener: doc.addEventListener, querySelectorAll: doc.querySelectorAll, toast: S2Util.showSessionToast };
  globalThis.XMLHttpRequest = class {
    constructor() { this.listeners = []; this.opened = 0; }
    addEventListener(type) { this.listeners.push(type); }
    open() { this.opened++; }
  };
  Object.assign(doc, { addEventListener() {}, querySelectorAll: () => [] });
  S2Util.showSessionToast = () => {};
  try {
    initializeS2DomEvents();
    const request = new globalThis.XMLHttpRequest();
    request.open('GET', '/a');
    request.open('GET', '/b');
    assert.equal(request.opened, 2);
    assert.deepEqual(request.listeners, ['loadstart', 'loadend']);
  } finally {
    doc.addEventListener = saved.addEventListener;
    doc.querySelectorAll = saved.querySelectorAll;
    S2Util.showSessionToast = saved.toast;
    delete globalThis.XMLHttpRequest;
  }
});
