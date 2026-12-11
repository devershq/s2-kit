/*
 * S2Push(화면)·s2.push.sw.js(서비스 워커) 시험 (node --test). 브라우저 객체는 필요한 만큼만 흉내 낸다.
 */
import { test, beforeEach } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import vm from 'node:vm';

import { S2Push } from '../../main/resources/META-INF/resources/s2-kit/js/s2.push.js';

const VAPID = 'BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8';

/** 브라우저 흉내 — permission·구독·등록을 바꿔 가며 상태를 본다 */
const fakeBrowser = ({ ua = 'Mozilla/5.0 (Linux; Android 14) Chrome/120', push = true, permission = 'default',
  standalone = false, subscription = null, ask = 'granted' } = {}) => {
  const calls = { subscribe: 0, unsubscribe: 0, requestPermission: 0 };
  let current = typeof subscription === 'function' ? subscription(() => { current = null; }) : subscription;
  const pushManager = {
    getSubscription: async () => current,
    subscribe: async ({ applicationServerKey }) => {
      calls.subscribe++;
      current = {
        endpoint: 'https://push.example/new',
        options: { applicationServerKey: applicationServerKey.buffer },
        toJSON: () => ({ endpoint: 'https://push.example/new', keys: { p256dh: 'p', auth: 'a' } }),
        unsubscribe: async () => { calls.unsubscribe++; current = null; return true; }
      };
      return current;
    }
  };
  const registration = { pushManager };
  Object.defineProperty(globalThis, 'navigator', { configurable: true, writable: true, value: {
    userAgent: ua,
    maxTouchPoints: 0,
    standalone,
    ...(push ? { serviceWorker: { register: async () => registration, ready: Promise.resolve(registration),
      getRegistration: async () => registration } } : {})
  } });
  globalThis.window = { matchMedia: () => ({ matches: standalone }) };
  if (push) {
    window.PushManager = function () {};
    window.Notification = {};
    globalThis.Notification = {
      permission,
      requestPermission: async () => { calls.requestPermission++; Notification.permission = ask; return ask; }
    };
  }
  return calls;
};

beforeEach(() => {
  delete globalThis.Notification;
});

test('state follows permission and subscription', async () => {
  fakeBrowser({ permission: 'default' });
  assert.equal(await S2Push.state('/sw.js'), 'prompt');
  fakeBrowser({ permission: 'denied' });
  assert.equal(await S2Push.state('/sw.js'), 'denied');
  fakeBrowser({ permission: 'granted' });
  assert.equal(await S2Push.state('/sw.js'), 'off');
  fakeBrowser({ permission: 'granted', subscription: { endpoint: 'x' } });
  assert.equal(await S2Push.state('/sw.js'), 'on');
});

test('iPhone Safari without home screen needs install, other browsers without push are unsupported', async () => {
  fakeBrowser({ ua: 'Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) Safari/604.1', push: false });
  assert.equal(await S2Push.state('/sw.js'), 'needs-install');
  fakeBrowser({ ua: 'Mozilla/5.0 (iPhone; CPU iPhone OS 15_4 like Mac OS X)', push: false, standalone: true });
  assert.equal(await S2Push.state('/sw.js'), 'unsupported');
  fakeBrowser({ ua: 'Mozilla/5.0 (X11; Linux) Firefox/60', push: false });
  assert.equal(await S2Push.state('/sw.js'), 'unsupported');
});

test('subscribe asks permission, subscribes once and reuses the same subscription', async () => {
  const calls = fakeBrowser({ permission: 'default' });
  const json = await S2Push.subscribe('/sw.js', VAPID);
  assert.equal(json.endpoint, 'https://push.example/new');
  assert.equal(calls.requestPermission, 1);
  await S2Push.subscribe('/sw.js', VAPID);
  assert.equal(calls.subscribe, 1);
  assert.equal(calls.requestPermission, 1);
});

test('subscribe returns null when permission is refused', async () => {
  const calls = fakeBrowser({ permission: 'default', ask: 'denied' });
  assert.equal(await S2Push.subscribe('/sw.js', VAPID), null);
  assert.equal(calls.subscribe, 0);
});

test('a subscription made with another server key is replaced', async () => {
  const calls = fakeBrowser({ permission: 'granted', subscription: (clear) => ({ endpoint: 'old',
    options: { applicationServerKey: new Uint8Array([1, 2, 3]).buffer },
    unsubscribe: async () => { calls.unsubscribe++; clear(); return true; } }) });
  const json = await S2Push.subscribe('/sw.js', VAPID);
  assert.equal(calls.unsubscribe, 1);
  assert.equal(calls.subscribe, 1);
  assert.equal(json.endpoint, 'https://push.example/new');
});

test('ensure asks, saves the subscription and tells the result — only on means it can receive', async () => {
  const saved = [];
  const onSubscribe = async (sub) => { saved.push(sub.endpoint); };
  let calls = fakeBrowser({ permission: 'default', ask: 'granted' });
  assert.equal(await S2Push.ensure('/sw.js', VAPID, { onSubscribe }), 'on');
  assert.deepEqual(saved, ['https://push.example/new']);
  assert.equal(calls.requestPermission, 1);

  calls = fakeBrowser({ permission: 'default', ask: 'denied' });                  // 권한 창에서 막음
  assert.equal(await S2Push.ensure('/sw.js', VAPID, { onSubscribe }), 'denied');
  assert.equal(calls.subscribe, 0);

  calls = fakeBrowser({ permission: 'default', ask: 'default' });                 // 권한 창을 그냥 닫음
  assert.equal(await S2Push.ensure('/sw.js', VAPID, { onSubscribe }), 'prompt');
  assert.equal(calls.subscribe, 0);

  calls = fakeBrowser({ permission: 'denied' });                                   // 이미 막아 둠 — 다시 묻지 않는다(물을 수 없음)
  assert.equal(await S2Push.ensure('/sw.js', VAPID, { onSubscribe }), 'denied');
  assert.equal(calls.requestPermission, 0);

  fakeBrowser({ push: false });                                                     // 받을 수 없는 브라우저
  assert.equal(await S2Push.ensure('/sw.js', VAPID, { onSubscribe }), 'unsupported');
  assert.deepEqual(saved, ['https://push.example/new']);                           // 저장은 허용했을 때 한 번뿐
});

test('unsubscribe returns the removed endpoint', async () => {
  let removed = false;
  fakeBrowser({ permission: 'granted', subscription: { endpoint: 'https://push.example/1', unsubscribe: async () => { removed = true; } } });
  assert.equal(await S2Push.unsubscribe('/sw.js'), 'https://push.example/1');
  assert.ok(removed);
});

test('sync sends once per interval and again when the endpoint or key changes', async () => {
  const store = new Map();
  Object.defineProperty(globalThis, 'localStorage', { configurable: true, writable: true, value: {
    getItem: (k) => (store.has(k) ? store.get(k) : null), setItem: (k, v) => store.set(k, String(v)) } });
  let endpoint = 'https://push.example/1';
  fakeBrowser({ permission: 'granted', subscription: { get endpoint() { return endpoint; }, toJSON: () => ({ endpoint }) } });
  const sent = [];
  const send = async (json) => { sent.push(json.endpoint); };
  assert.equal(await S2Push.sync('/sw.js', send, { key: 7 }), true);
  assert.equal(await S2Push.sync('/sw.js', send, { key: 7 }), false);
  assert.equal(await S2Push.sync('/sw.js', send, { key: 8 }), true);
  endpoint = 'https://push.example/2';
  assert.equal(await S2Push.sync('/sw.js', send, { key: 8 }), true);
  assert.equal(await S2Push.sync('/sw.js', send, { key: 8, interval: 0 }), true);
  assert.deepEqual(sent, ['https://push.example/1', 'https://push.example/1', 'https://push.example/2', 'https://push.example/2']);
  // 실패하면 기록하지 않아 다음에 다시 보낸다
  endpoint = 'https://push.example/3';
  await assert.rejects(S2Push.sync('/sw.js', async () => { throw new Error('offline'); }));
  assert.equal(await S2Push.sync('/sw.js', send), true);
  // 받는 중이 아니면 보내지 않는다
  fakeBrowser({ permission: 'default' });
  assert.equal(await S2Push.sync('/sw.js', send), false);
  delete globalThis.localStorage;
});

test('onMessage receives only s2-push messages and can stop', () => {
  fakeBrowser({ permission: 'granted' });
  const listeners = new Set();
  let started = 0;
  Object.assign(navigator.serviceWorker, {
    addEventListener: (type, fn) => listeners.add(fn), removeEventListener: (type, fn) => listeners.delete(fn),
    startMessages: () => { started++; } });
  const got = [];
  const stop = S2Push.onMessage((payload) => got.push(payload.title));
  assert.equal(started, 1);
  listeners.forEach((fn) => fn({ data: { type: 's2-push', payload: { title: 'a' } } }));
  listeners.forEach((fn) => fn({ data: { type: 'other' } }));
  stop();
  assert.equal(listeners.size, 0);
  assert.deepEqual(got, ['a']);
});

test('base64url decoding matches the 65-byte uncompressed point', () => {
  const bytes = S2Push.base64UrlToBytes(VAPID);
  assert.equal(bytes.length, 65);
  assert.equal(bytes[0], 4);
});

test('service worker script turns the payload into a notification', () => {
  const source = readFileSync(fileURLToPath(new URL('../../main/resources/META-INF/resources/s2-kit/js/s2.push.sw.js',
    import.meta.url)), 'utf8');
  const listeners = {};
  const self = { addEventListener: (type, fn) => { listeners[type] = fn; }, S2_PUSH_DEFAULTS: { icon: '/i.png' },
    location: { origin: 'https://site.example' } };
  vm.runInNewContext(source, { self, URL });
  assert.ok(listeners.push && listeners.notificationclick);

  const { title, options } = self.S2PushSw.toNotification({ title: '판가름 났어요', body: '제목', url: '/m/1', tag: 'j-1' });
  assert.equal(title, '판가름 났어요');
  assert.equal(options.body, '제목');
  assert.equal(options.icon, '/i.png');
  assert.equal(options.tag, 'j-1');
  assert.equal(options.data.url, '/m/1');

  // 받으면 알림을 띄우고, 열린 창에도 넘긴다
  const shown = [];
  const posted = [];
  self.registration = { showNotification: async (t, o) => { shown.push(t); } };
  self.clients = { matchAll: async () => [{ postMessage: (m) => posted.push(m) }] };
  const store = fakeCaches();
  vm.runInNewContext(source, { self, URL, caches: store, Response, Date });
  let wait;
  listeners.push({ data: { json: () => ({ title: 'T', body: 'B' }) }, waitUntil: (p) => { wait = p; } });
  return wait.then(async () => {
    // 받은 시각이 남아 화면이 읽는다
    globalThis.caches = store;
    const at = await S2Push.lastReceivedAt();
    assert.ok(Date.now() - at < 5000, `received-at ${at}`);
    delete globalThis.caches;
    assert.deepEqual(shown, ['T']);
    // vm 안에서 만든 객체라 프로토타입이 달라 JSON 으로 비교한다
    assert.equal(JSON.stringify(posted), JSON.stringify([{ type: 's2-push', payload: { title: 'T', body: 'B' } }]));
    const plain = self.S2PushSw.toNotification('hello');
    assert.equal(plain.options.body, 'hello');
    assert.equal(plain.options.data.url, '/');
  });
});

/** Cache 저장소 흉내 — 이름별 주소 → Response */
function fakeCaches() {
  const stores = new Map();
  return {
    open: async (name) => {
      if (!stores.has(name)) stores.set(name, new Map());
      const map = stores.get(name);
      return { put: async (url, response) => { map.set(url, await response.text()); },
        match: async (url) => (map.has(url) ? new Response(map.get(url)) : undefined) };
    }
  };
}

test('lastReceivedAt is 0 without Cache storage or a mark', async () => {
  delete globalThis.caches;
  assert.equal(await S2Push.lastReceivedAt(), 0);
  globalThis.caches = fakeCaches();
  assert.equal(await S2Push.lastReceivedAt(), 0);
  globalThis.caches = { open: async () => { throw new Error('blocked'); } };
  assert.equal(await S2Push.lastReceivedAt(), 0);
  delete globalThis.caches;
});
