/*
 * S2Util 중 DOM 이 필요 없는 함수 시험 (node --test).
 */
import { test } from 'node:test';
import assert from 'node:assert/strict';

import { S2Util } from '../../main/resources/META-INF/resources/s2-kit/js/s2.util.js';

test('jsonToQueryString encodes keys and values and keeps 0 and false', () => {
  assert.equal(
    S2Util.jsonToQueryString({ q: 'A&B #1+2=3', n: 0, f: false, e: '', u: null, k: '한' }, '/list.do'),
    '/list.do?q=A%26B%20%231%2B2%3D3&n=0&f=false&k=%ED%95%9C'
  );
  assert.equal(S2Util.jsonToQueryString({ ids: [1, 2] }, '/a'), '/a?ids=1&ids=2');
  assert.equal(S2Util.jsonToQueryString({ a: 1 }), 'a=1');
});

test('jsonToQueryString merges into the URL query and keeps the hash', () => {
  assert.equal(S2Util.jsonToQueryString({ page: 2 }, '/a?page=1&t=abc%3D%3D&x=a+b'), '/a?page=2&t=abc%3D%3D&x=a%20b');
  assert.equal(S2Util.jsonToQueryString({ a: 1 }, '/a#top'), '/a?a=1#top');
  assert.equal(S2Util.jsonToQueryString({ a: 1 }, '/a?b=raw=value'), '/a?b=raw%3Dvalue&a=1');
});

test('queryStringToJson decodes and splits at the first equals sign', () => {
  assert.deepEqual(S2Util.queryStringToJson('?name=%ED%99%8D&key=&flag&t=ab==&s=a+b'), {
    name: '홍',
    key: '',
    flag: null,
    t: 'ab==',
    s: 'a b'
  });
  assert.deepEqual(S2Util.queryStringToJson(''), {});
});

test('getContentDispositionFilename prefers filename*', () => {
  const name = S2Util.getContentDispositionFilename;
  // What S2FileUtil.formatContentDisposition sends | S2FileUtil.formatContentDisposition 이 보내는 형식
  assert.equal(name(`attachment; filename="__ __.pdf"; filename*=UTF-8''%ED%95%9C%20%EA%B8%80.pdf`), '한 글.pdf');
  assert.equal(name('attachment; filename="report \\"q\\".pdf"'), 'report "q".pdf');
  assert.equal(name('attachment; filename=%ED%95%9C.pdf'), '한.pdf');
  assert.equal(name('inline; filename=a.txt'), 'a.txt');
  assert.equal(name('attachment'), '');
  assert.equal(name(null), '');
});

test('josa follows the last syllable or digit', () => {
  assert.equal(S2Util.formatMessage('{0|을} {1|으로} {2|이} {3|는}', '사과', '서울', '1', '책'), '사과를 서울로 1이 책은');
  assert.equal(S2Util.appendJosa('길', '으로'), '길로');
  assert.equal(S2Util.appendJosa('Apple', '을'), 'Apple을(를)');
  assert.equal(S2Util.appendJosa('"사과"', '이'), '"사과"가');
  assert.ok(S2Util.hasBatchim('밥'));
  assert.ok(!S2Util.hasBatchim('바'));
});

test('josa written as a pair picks the same form as a single one', () => {
  // [받침 뒤, 받침 없는 말 뒤, 판별 못 하는 말 뒤] — ㄹ 받침 뒤에는 '으' 로 시작하는 조사만 받침 없는 형태를 쓴다
  const pairs = [
    ['을', '를', '을(를)'],
    ['이', '가', '이(가)'],
    ['은', '는', '은(는)'],
    ['과', '와', '과(와)'],
    ['으로', '로', '(으)로'],
    ['으로부터', '로부터', '(으)로부터'],
    ['이나', '나', '(이)나'],
    ['이라고', '라고', '(이)라고'],
    ['이랑', '랑', '(이)랑']
  ];
  for (const [batchim, noBatchim, dual] of pairs) {
    for (const josa of [`${batchim}/${noBatchim}`, `${noBatchim}/${batchim}`, batchim, noBatchim]) {
      assert.equal(S2Util.appendJosa('부산', josa), `부산${batchim}`, josa);
      assert.equal(S2Util.appendJosa('제주', josa), `제주${noBatchim}`, josa);
      assert.equal(S2Util.appendJosa('서울', josa), `서울${batchim.startsWith('으') ? noBatchim : batchim}`, josa);
      assert.equal(S2Util.appendJosa('API', josa), `API${dual}`, josa);
    }
  }
  // 표에 없는 쌍
  for (const josa of ['이라는/라는', '라는/이라는']) {
    assert.equal(S2Util.formatMessage(`{0|${josa}} {1|${josa}}`, '부산', '제주'), '부산이라는 제주라는');
  }
  assert.equal(S2Util.formatMessage('{0|으로서/로서} {1|으로서/로서} {2|으로서/로서}', '부산', '서울', '제주'), '부산으로서 서울로서 제주로서');
  assert.equal(S2Util.appendJosa('부산', '의'), '부산의');
});

test('byteLength and truncateBytes count EUC-KR or UTF-8 bytes', () => {
  assert.equal(S2Util.byteLength('가a', 'EUC-KR'), 3);
  assert.equal(S2Util.byteLength('가a', 'UTF-8'), 4);
  assert.equal(S2Util.byteLength('😀', 'UTF-8'), 4);
  assert.equal(S2Util.byteLength('가a'), 3, 'EUC-KR by default');
  assert.equal(S2Util.truncateBytes('가나다', 7, 'UTF-8'), '가나');
  assert.equal(S2Util.truncateBytes('가나다', 5, 'EUC-KR'), '가나');
  assert.equal(S2Util.truncateBytes('a😀b', 4, 'UTF-8'), 'a', 'never splits a surrogate pair');
  assert.equal(S2Util.truncateBytes('abc', 10, 'UTF-8'), 'abc');
});

test('escapeHtml and unescapeHtml round trip', () => {
  assert.equal(S2Util.escapeHtml('<a href="x">&\'</a>'), '&lt;a href=&quot;x&quot;&gt;&amp;&#39;&lt;/a&gt;');
  assert.equal(S2Util.escapeHtml('a=b/`', true), 'a&#x3D;b&#x2F;&#x60;');
  assert.equal(S2Util.unescapeHtml('&amp;lt;'), '&lt;', 'unescapes once');
  assert.equal(S2Util.escapeHtml(null), '');
});

test('case conversion, comma and byte formatting', () => {
  assert.equal(S2Util.toCamelCase('user_name-id'), 'userNameId');
  assert.equal(S2Util.toPascalCase('userName'), 'UserName');
  assert.equal(S2Util.toSnakeCase('userNameID'), 'user_name_id');
  assert.equal(S2Util.toKebabCase('User Name'), 'user-name');
  assert.equal(S2Util.comma(1234567), '1,234,567');
  assert.equal(S2Util.comma(-1234.5678), '-1,234.5678', 'only the integer part');
  assert.equal(S2Util.comma('0.12345'), '0.12345');
  assert.equal(S2Util.comma(null), '');
  assert.equal(S2Util.formatBytes(1536).formattedValue + S2Util.formatBytes(1536).unit, '1.5KB');
  assert.equal(S2Util.formatBytes(0).unit, 'B');
});

test('the 401 redirect and the byte charset can be configured', () => {
  assert.equal(S2Util.loginUrl, '/login');
  assert.equal(S2Util.byteCharset, 'EUC-KR');
});

test('jsonToQueryString keeps a path that contains an equals sign', () => {
  assert.equal(S2Util.jsonToQueryString({ page: 2 }, '/list;jsessionid=1'), '/list;jsessionid=1?page=2');
  assert.equal(S2Util.jsonToQueryString({ page: 2 }, '/tag/a=b/list#top'), '/tag/a=b/list?page=2#top');
  assert.equal(S2Util.jsonToQueryString({ page: 2 }, 'a=/x/y'), 'a=%2Fx%2Fy&page=2');
});

test('formDataToJson keeps empty and repeated values', () => {
  const form = new FormData();
  for (const [key, value] of [['a', ''], ['a', 'b'], ['a', ''], ['one', ''], ['constructor', 'x']]) form.append(key, value);
  const json = S2Util.formDataToJson(form);
  assert.deepEqual(json.a, ['', 'b', '']);
  assert.equal(json.one, '');
  assert.equal(json.constructor, 'x');
});

test('jsonToFormData leaves out null and undefined, like jsonToQueryString', () => {
  const entries = [...S2Util.jsonToFormData({ a: null, b: undefined, c: 0, d: false, e: '', f: [1, null, 2] })];
  assert.deepEqual(entries, [['c', '0'], ['d', 'false'], ['e', ''], ['f', '1'], ['f', '2']]);
});

/** 보낸 요청을 기억하고 정한 JSON 을 돌려주는 fetch 흉내 */
async function send(url, param, response = {}) {
  const original = globalThis.fetch;
  const warn = console.warn;
  const sent = { warnings: 0 };
  console.warn = () => { sent.warnings++; };
  globalThis.fetch = (address, option) => {
    Object.assign(sent, { url: address, option });
    return Promise.resolve(new Response(JSON.stringify(response)));
  };
  try {
    sent.result = await S2Util.fetch(url, param);
  } finally {
    globalThis.fetch = original;
    console.warn = warn;
  }
  return sent;
}

test('fetch sends a query string body as a form, or as JSON when asked', async () => {
  const quiet = 'hideLoading=true&disableDefaultErrorHandler=true';
  const form = await send('/x', `method=POST&${quiet}&a=1&b=%ED%95%9C&b=2`);
  const request = new Request('http://h/x', { method: 'POST', body: form.option.body });
  assert.match(request.headers.get('content-type'), /^application\/x-www-form-urlencoded/);
  assert.equal(await request.text(), 'a=1&b=%ED%95%9C&b=2');
  assert.equal(form.warnings, 0, 'no warning about settings that were not given');

  const json = await send('/x', `method=POST&dataType=JSON&${quiet}&a=1&b=2&b=3`);
  assert.deepEqual(JSON.parse(json.option.body), { a: '1', b: ['2', '3'] });
});

test('fetch puts query string parameters before the hash', async () => {
  const quiet = 'hideLoading=true&disableDefaultErrorHandler=true';
  assert.equal((await send('/x#top', `${quiet}&a=1`)).url, '/x?a=1#top');
  assert.equal((await send('/x?b=2#top', `?${quiet}&a=1`)).url, '/x?b=2&a=1#top');
});

test('fetch reads a status field as the result unless ignoreStatus is given', async () => {
  const quiet = { hideLoading: true, disableDefaultErrorHandler: true };
  await assert.rejects(send('/x', quiet, { status: 'ACTIVE' }), /오류/);
  const sent = await send('/x', { ...quiet, ignoreStatus: true, a: 1 }, { status: 'ACTIVE' });
  assert.deepEqual(sent.result, { status: 'ACTIVE' });
  assert.equal(sent.url, '/x?a=1', 'the option itself is not sent');
});

test('queryStringToJson keeps repeated keys as an array, like formDataToJson', () => {
  assert.deepEqual(S2Util.queryStringToJson('a=1&b=x&a=2&a='), { a: ['1', '2', ''], b: 'x' });
  assert.deepEqual(S2Util.queryStringToJson('a&a=1'), { a: [null, '1'] });
  assert.equal(S2Util.queryStringToJson('constructor=x').constructor, 'x');
  assert.equal(S2Util.jsonToQueryString(S2Util.queryStringToJson('a=1&a=2')), 'a=1&a=2', 'round trip');
});

test('fetch keeps false and 0, and treats an empty body as no data', async () => {
  const quiet = { hideLoading: true, disableDefaultErrorHandler: true };
  assert.equal((await send('/x', { ...quiet }, false)).result, false);
  assert.equal((await send('/x', { ...quiet }, 0)).result, 0);
  assert.equal((await send('/x', { ...quiet }, null)).result, undefined);
  assert.equal((await send('/x', { ...quiet }, '')).result, undefined);
});

test('fetch reads a JSON string parameter as an object', async () => {
  const sent = await send('/x', '{"method":"POST","dataType":"JSON","hideLoading":true,"disableDefaultErrorHandler":true,"a":1}');
  assert.equal(sent.option.method, 'POST');
  assert.deepEqual(JSON.parse(sent.option.body), { a: 1 });
});

test('an error in the success callback is not reported as a failed request', async () => {
  const original = { fetch: globalThis.fetch, error: console.error, toast: S2Util.showToast };
  const seen = [];
  globalThis.fetch = () => Promise.resolve(new Response('{"a":1}'));
  console.error = () => seen.push('console');
  S2Util.showToast = () => seen.push('toast');
  try {
    const request = S2Util.fetch('/x', { hideLoading: true }, () => { throw new Error('mine'); }, () => seen.push('fail'));
    await assert.rejects(request, /mine/);
    assert.deepEqual(seen, ['console']);

    globalThis.fetch = () => Promise.resolve(new Response('no', { status: 500 }));
    await assert.rejects(S2Util.fetch('/x', { hideLoading: true }, null, () => { seen.push('fail'); throw new Error('in fail'); }), /no/);
    assert.deepEqual(seen, ['console', 'toast', 'fail', 'console']);
  } finally {
    globalThis.fetch = original.fetch;
    console.error = original.error;
    S2Util.showToast = original.toast;
  }
});

test('josa looks inside quotes and before parentheses', () => {
  assert.equal(S2Util.appendJosa('사과(빨강)', '이'), '사과(빨강)가');
  assert.equal(S2Util.appendJosa('(빨강)', '이'), '(빨강)이');
  assert.equal(S2Util.appendJosa('책""', '이'), '책""이');
  assert.equal(S2Util.appendJosa('「하늘」', '이'), '「하늘」이');
});
