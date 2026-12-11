/**
 * S2 Kit Library
 *
 * Copyright 2020 - 2026 devers2 (이승수, Daejeon, Korea)
 * Contact: eseungsu.dev@gmail.com
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * For more information, please see the LICENSE file in the root directory.
 */

/**
 * Web Push helpers for pages: tells which state this browser is in, subscribes and unsubscribes.
 * Sending (VAPID, payload encryption) is the server's job; the service worker side is {@code s2.push.sw.js}.
 * <p><b>[한국어 설명]</b></p>
 * 화면에서 쓰는 웹 푸시 도우미 — 이 브라우저가 어떤 상태인지 알려 주고, 구독·해지한다.
 * 보내기(VAPID·내용 암호화)는 서버가, 받아서 띄우기는 서비스 워커용 {@code s2.push.sw.js} 가 맡는다.
 * <p>
 * 권한 창은 {@link S2Push.subscribe} 안에서만 띄운다. 브라우저는 사용자가 누른 순간이 아닌 권한 요청을 막거나,
 * 여러 번 거절되면 그 사이트의 요청을 자동으로 막으므로 버튼 클릭 처리 안에서 부른다.
 *
 * @example
 * <script type="module">
 *     import { S2Push } from '/s2-kit/js/s2.push.js';
 *     const state = await S2Push.state('/sw.js');           // 'on' | 'off' | 'prompt' | 'denied' | 'needs-install' | 'unsupported'
 *     button.onclick = async () => {
 *       // 권한 창 → 구독 → 서버 저장 → 결과 상태. 'on' 일 때만 켜고, 막혔으면 허용 방법을 보여 준다
 *       const result = await S2Push.ensure('/sw.js', vapidPublicKey, {
 *         onSubscribe: (subscription) => fetch('/api/push/subscription', { method: 'POST', body: JSON.stringify(subscription), … })
 *       });
 *       if (result === 'on') turnOn(); else if (result !== 'prompt') showHowToAllow(result);
 *     };
 * </script>
 */
/** sync() 가 마지막으로 보낸 구독·때를 적어 두는 localStorage 키 */
const SYNC_STORAGE_KEY = 's2-push-sync';
/** s2.push.sw.js 가 열린 화면에 넘기는 메시지 종류(같은 값을 그 파일에도 씀) */
const MESSAGE_TYPE = 's2-push';
/** s2.push.sw.js 가 마지막으로 푸시를 받은 시각을 적는 Cache 저장소 이름·주소(같은 값을 그 파일에도 씀) */
const RECEIVED_CACHE = 's2-push';
const RECEIVED_URL = '/__s2-push/received-at';

export const S2Push = {
  /**
   * Whether this browser can receive Web Push at all (service worker, PushManager and Notification).
   * <p><b>[한국어 설명]</b></p>
   * 이 브라우저가 웹 푸시를 받을 수 있는지(서비스 워커·PushManager·Notification 이 모두 있는지).
   * 아이폰은 홈 화면에 추가한 웹 앱(iOS 16.4 이상)에서만 true 다.
   *
   * @returns {boolean}
   */
  isSupported() {
    return (
      typeof navigator !== 'undefined' &&
      'serviceWorker' in navigator &&
      typeof window !== 'undefined' &&
      'PushManager' in window &&
      'Notification' in window
    );
  },

  /**
   * Whether this is an iPhone or iPad (iPadOS reports itself as a Mac with touch).
   * <p><b>[한국어 설명]</b></p>
   * 아이폰·아이패드인지(iPadOS 는 터치되는 Mac 으로 자신을 알린다). 이 기기들은 홈 화면에 추가해야 푸시를 받는다.
   *
   * @returns {boolean}
   */
  isIos() {
    if (typeof navigator === 'undefined') return false;
    const ua = navigator.userAgent || '';
    return /iPhone|iPad|iPod/.test(ua) || (/Macintosh/.test(ua) && navigator.maxTouchPoints > 1);
  },

  /**
   * Whether the page runs as an installed web app (added to the home screen).
   * <p><b>[한국어 설명]</b></p>
   * 홈 화면에 추가한 웹 앱으로 열렸는지.
   *
   * @returns {boolean}
   */
  isStandalone() {
    if (typeof window === 'undefined') return false;
    const media = typeof window.matchMedia === 'function' && window.matchMedia('(display-mode: standalone)').matches;
    return media || navigator.standalone === true;
  },

  /**
   * Push state of this browser for the given service worker.
   * <p><b>[한국어 설명]</b></p>
   * 이 브라우저의 푸시 상태. 화면은 상태마다 다른 안내를 보인다.
   * <ul>
   * <li>{@code 'on'} — 권한 허용 + 구독 있음(알림을 받는 중)</li>
   * <li>{@code 'off'} — 권한은 허용인데 구독이 없음(직접 끈 상태 — 켜기 누르면 권한 창 없이 구독)</li>
   * <li>{@code 'prompt'} — 아직 묻지 않음(켜기를 누르면 권한 창)</li>
   * <li>{@code 'denied'} — 거절함. 사이트가 다시 물을 수 없으므로 브라우저 설정에서 허용하는 방법을 안내한다</li>
   * <li>{@code 'needs-install'} — 아이폰·아이패드에서 홈 화면에 추가하지 않음(추가하면 받을 수 있음)</li>
   * <li>{@code 'unsupported'} — 이 브라우저는 웹 푸시를 받을 수 없음</li>
   * </ul>
   *
   * @param {string} swUrl - 서비스 워커 주소(등록된 것을 찾는 데 씀 — 등록하지는 않는다)
   * @returns {Promise<'on'|'off'|'prompt'|'denied'|'needs-install'|'unsupported'>}
   */
  async state(swUrl) {
    if (!S2Push.isSupported()) {
      return S2Push.isIos() && !S2Push.isStandalone() ? 'needs-install' : 'unsupported';
    }
    const permission = Notification.permission;
    if (permission === 'denied') return 'denied';
    if (permission === 'default') return 'prompt';
    const subscription = await S2Push.getSubscription(swUrl);
    return subscription ? 'on' : 'off';
  },

  /**
   * The current subscription of the given service worker, or null.
   * <p><b>[한국어 설명]</b></p>
   * 그 서비스 워커의 지금 구독(없으면 null). 서비스 워커가 등록돼 있지 않으면 null.
   *
   * @param {string} swUrl - 서비스 워커 주소
   * @returns {Promise<PushSubscription|null>}
   */
  async getSubscription(swUrl) {
    if (!S2Push.isSupported()) return null;
    const registration = await navigator.serviceWorker.getRegistration(swUrl);
    if (!registration) return null;
    return registration.pushManager.getSubscription();
  },

  /**
   * Registers the service worker (or returns the existing registration) and waits until it is active.
   * <p><b>[한국어 설명]</b></p>
   * 서비스 워커를 등록하고(이미 있으면 그것) 활성화될 때까지 기다린다. 구독은 활성 서비스 워커가 있어야 된다.
   *
   * @param {string} swUrl - 서비스 워커 주소. 사이트 전체에서 쓰려면 루트(예: {@code /sw.js})에 둔다
   * @param {RegistrationOptions} [options] - {@code navigator.serviceWorker.register} 옵션(scope 등)
   * @returns {Promise<ServiceWorkerRegistration>}
   */
  async register(swUrl, options) {
    if (!('serviceWorker' in navigator)) {
      throw new Error('Service workers are not supported in this browser');
    }
    await navigator.serviceWorker.register(swUrl, options);
    return navigator.serviceWorker.ready;
  },

  /**
   * Asks for permission if needed and subscribes. Call it from a click handler.
   * <p><b>[한국어 설명]</b></p>
   * 필요하면 권한 창을 띄우고 구독한다. <b>사용자가 누른 순간(클릭 처리 안)에 부른다.</b>
   * 거절하거나 받을 수 없는 브라우저면 null — 이유는 {@link S2Push.state} 로 다시 확인한다.
   * 돌려준 값({@code endpoint}, {@code keys.p256dh}, {@code keys.auth})을 서버에 보내 저장한다.
   *
   * @param {string} swUrl - 서비스 워커 주소
   * @param {string} vapidPublicKey - 서버의 VAPID 공개 키(base64url, 압축하지 않은 P-256 점 65바이트)
   * @returns {Promise<PushSubscriptionJSON|null>}
   */
  async subscribe(swUrl, vapidPublicKey) {
    if (!S2Push.isSupported()) return null;
    if (!vapidPublicKey) throw new Error('VAPID public key is required');
    // 권한 창은 클릭 직후에 띄워야 하므로 서비스 워커 등록을 기다리기 전에 묻는다(사파리는 await 뒤면 막을 수 있음)
    const permission = Notification.permission === 'granted' ? 'granted' : await Notification.requestPermission();
    if (permission !== 'granted') return null;
    const registration = await S2Push.register(swUrl);
    const key = S2Push.base64UrlToBytes(vapidPublicKey);
    let subscription = await registration.pushManager.getSubscription();
    if (subscription && !S2Push.sameKey(subscription.options && subscription.options.applicationServerKey, key)) {
      // 서버 키가 바뀌었으면 예전 구독으로는 보낼 수 없다 — 해지하고 새로 받는다
      await subscription.unsubscribe();
      subscription = null;
    }
    if (!subscription) {
      subscription = await registration.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: key });
    }
    return subscription.toJSON();
  },

  /**
   * Makes this browser able to receive: asks for permission if needed (call it from a click handler), subscribes,
   * hands the subscription to {@code onSubscribe} (save it on the server) and returns the resulting {@link S2Push.state}.
   * Turn things on only when the result is {@code 'on'}; for {@code 'denied'}, {@code 'needs-install'} and {@code 'unsupported'}
   * show how to allow notifications, and for {@code 'prompt'} (the dialog was closed) do nothing.
   * Once the user has blocked notifications the site cannot ask again — the browser answers {@code 'denied'} without a dialog,
   * so only the browser's site settings can change it.
   * <p><b>[한국어 설명]</b></p>
   * 이 브라우저가 알림을 받을 수 있게 한다 — 필요하면 권한 창을 띄우고(<b>클릭 처리 안에서 부른다</b>) 구독한 뒤,
   * 구독을 {@code onSubscribe} 에 넘기고(서버에 저장) 결과 {@link S2Push.state} 를 돌려준다.
   * 결과가 {@code 'on'} 일 때만 켜고, {@code 'denied'}·{@code 'needs-install'}·{@code 'unsupported'} 면 허용하는 방법을 안내하고,
   * {@code 'prompt'}(권한 창을 그냥 닫음)면 아무것도 하지 않는다.
   * 사용자가 한 번 막으면 사이트는 다시 물을 수 없다 — 브라우저가 창 없이 곧바로 {@code 'denied'} 로 답하므로 브라우저의 사이트 설정에서만 바꿀 수 있다.
   * 이미 받는 중이어도 구독을 다시 넘긴다(서버 저장은 같은 값이면 그대로 두게 만든다).
   *
   * @param {string} swUrl - 서비스 워커 주소
   * @param {string} vapidPublicKey - 서버의 VAPID 공개 키
   * @param {{onSubscribe?: (subscription: PushSubscriptionJSON) => (void|Promise<void>)}} [options] - 구독을 서버에 저장하는 함수
   * @returns {Promise<'on'|'off'|'prompt'|'denied'|'needs-install'|'unsupported'>}
   */
  async ensure(swUrl, vapidPublicKey, options) {
    // 권한 창은 누른 직후에 띄워야 한다 — 그 앞에 기다리는 일을 두지 않는다(사파리는 await 뒤의 요청을 막을 수 있음)
    if (!S2Push.isSupported() || Notification.permission === 'denied') {
      return S2Push.state(swUrl);
    }
    const subscription = await S2Push.subscribe(swUrl, vapidPublicKey);
    if (subscription && options && typeof options.onSubscribe === 'function') {
      await options.onSubscribe(subscription);
    }
    return S2Push.state(swUrl);
  },

  /**
   * Unsubscribes this browser. Returns the endpoint that was removed (send it to the server), or null.
   * <p><b>[한국어 설명]</b></p>
   * 이 브라우저의 구독을 해지한다. 지운 구독 주소(서버에서도 지우도록 보낸다)를, 구독이 없었으면 null 을 돌려준다.
   *
   * @param {string} swUrl - 서비스 워커 주소
   * @returns {Promise<string|null>}
   */
  async unsubscribe(swUrl) {
    const subscription = await S2Push.getSubscription(swUrl);
    if (!subscription) return null;
    const endpoint = subscription.endpoint;
    await subscription.unsubscribe();
    return endpoint;
  },

  /**
   * Re-sends the current subscription to the server at most once per interval, without asking for permission.
   * <p><b>[한국어 설명]</b></p>
   * 이미 받는 중이면 지금 구독을 정해진 간격에 한 번만 서버로 다시 보낸다(권한 창은 띄우지 않는다).
   * 브라우저가 구독 주소를 바꾼 경우, 서버에서 구독 행이 지워진 경우, 같은 기기에서 로그인한 계정이 바뀐 경우를 바로잡는다.
   * 서버가 이 요청 때 "마지막으로 확인된 때"를 기록하면, 오래 들어오지 않은 기기의 구독을 서버에서 정리할 수 있다.
   * 구독 주소나 {@code options.key} 가 바뀌면 간격을 기다리지 않고 바로 보낸다. 기록은 localStorage(못 쓰면 매번 보냄).
   *
   * @param {string} swUrl - 서비스 워커 주소
   * @param {function(PushSubscriptionJSON): Promise<any>} send - 서버로 보내는 함수(실패하면 reject — 기록하지 않고 다음에 다시 보냄)
   * @param {{ interval?: number, key?: string }} [options] - interval: 간격(ms, 기본 하루), key: 함께 기록할 값(예: 로그인한 회원 번호)
   * @returns {Promise<boolean>} 이번에 보냈으면 true
   */
  async sync(swUrl, send, options) {
    const opts = options || {};
    const interval = typeof opts.interval === 'number' ? opts.interval : 24 * 60 * 60 * 1000;
    if (!S2Push.isSupported() || Notification.permission !== 'granted') return false;
    const subscription = await S2Push.getSubscription(swUrl);
    if (!subscription) return false;
    const key = opts.key == null ? '' : String(opts.key);
    let last = null;
    try {
      last = JSON.parse(localStorage.getItem(SYNC_STORAGE_KEY) || 'null');
    } catch (e) {
      last = null; // 저장소를 못 쓰면 매번 보낸다
    }
    if (last && last.endpoint === subscription.endpoint && last.key === key && Date.now() - last.at < interval) {
      return false;
    }
    await send(subscription.toJSON());
    try {
      localStorage.setItem(SYNC_STORAGE_KEY, JSON.stringify({ endpoint: subscription.endpoint, key: key, at: Date.now() }));
    } catch (e) {
      // 기록하지 못하면 다음에 다시 보낼 뿐이다
    }
    return true;
  },

  /**
   * Listens for pushes forwarded by {@code s2.push.sw.js} to open pages (the notification is still shown).
   * <p><b>[한국어 설명]</b></p>
   * 서비스 워커({@code s2.push.sw.js})가 열린 화면에 넘겨준 푸시를 받는다 — 사이트를 보고 있을 때 화면 안 토스트 등으로 함께 알리는 용도.
   * <b>알림은 이것과 상관없이 항상 뜬다</b>(알림 없이 푸시를 받으면 사파리는 구독을 끊고 크롬은 기본 알림을 띄우므로 서비스 워커가 늘 띄운다).
   *
   * @param {function(object, MessageEvent): void} callback - 받은 내용(서버가 보낸 JSON)과 이벤트
   * @returns {function(): void} 듣기를 멈추는 함수
   *
   * @example
   * S2Push.onMessage((payload) => S2Util.showToast(payload.body, { title: payload.title }));
   */
  onMessage(callback) {
    if (typeof navigator === 'undefined' || !('serviceWorker' in navigator)) return () => {};
    const listener = (event) => {
      const data = event.data;
      if (data && data.type === MESSAGE_TYPE) callback(data.payload, event);
    };
    navigator.serviceWorker.addEventListener('message', listener);
    // addEventListener 로는 메시지 큐가 열리지 않는다(onmessage 대입과 다름) — 직접 연다
    if (typeof navigator.serviceWorker.startMessages === 'function') navigator.serviceWorker.startMessages();
    return () => navigator.serviceWorker.removeEventListener('message', listener);
  },

  /**
   * When the service worker ({@code s2.push.sw.js}) last received a push on this browser, in epoch ms (0 if never or unknown).
   * <p><b>[한국어 설명]</b></p>
   * 이 브라우저의 서비스 워커({@code s2.push.sw.js})가 마지막으로 푸시를 받은 시각(epoch ms, 없거나 알 수 없으면 0).
   * 푸시가 올 때 화면이 닫혀 있었어도 알 수 있다 — 서버 값(안 읽은 수 등)을 "그 뒤 푸시가 왔을 때만" 다시 받을 때 쓴다.
   * 열려 있는 화면은 {@link S2Push.onMessage} 로 바로 알 수 있다.
   *
   * @returns {Promise<number>}
   *
   * @example
   * if (await S2Push.lastReceivedAt() > lastFetchedAt) refreshUnreadCount();
   */
  async lastReceivedAt() {
    if (typeof caches === 'undefined') return 0;
    try {
      const cache = await caches.open(RECEIVED_CACHE);
      const response = await cache.match(RECEIVED_URL);
      const at = response ? Number(await response.text()) : 0;
      return Number.isFinite(at) ? at : 0;
    } catch (e) {
      return 0;
    }
  },

  /**
   * Decodes base64url (no padding needed) into bytes.
   * <p><b>[한국어 설명]</b></p>
   * base64url 문자열(패딩 없어도 됨)을 바이트로 바꾼다.
   *
   * @param {string} value
   * @returns {Uint8Array}
   */
  base64UrlToBytes(value) {
    const base64 = (value + '='.repeat((4 - (value.length % 4)) % 4)).replace(/-/g, '+').replace(/_/g, '/');
    const raw = atob(base64);
    const bytes = new Uint8Array(raw.length);
    for (let i = 0; i < raw.length; i++) bytes[i] = raw.charCodeAt(i);
    return bytes;
  },

  /**
   * Whether an applicationServerKey (ArrayBuffer) equals the given bytes.
   * <p><b>[한국어 설명]</b></p>
   * 구독에 쓰인 서버 키(ArrayBuffer)가 주어진 바이트와 같은지. 키를 알 수 없으면(옛 브라우저) 같다고 본다.
   *
   * @param {ArrayBuffer|null|undefined} buffer
   * @param {Uint8Array} bytes
   * @returns {boolean}
   */
  sameKey(buffer, bytes) {
    if (!buffer) return true;
    const view = new Uint8Array(buffer);
    if (view.length !== bytes.length) return false;
    for (let i = 0; i < view.length; i++) {
      if (view[i] !== bytes[i]) return false;
    }
    return true;
  }
};
