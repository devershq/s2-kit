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
function validate(attributes, value) {
  const field = {
    type: 'text', name: 'f', value,
    closest: () => null,
    hasAttribute: (name) => name in attributes,
    getAttribute: (name) => (name === 'title' ? '코드' : name === 'name' ? 'f' : attributes[name] ?? null)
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
