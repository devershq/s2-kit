/**
 * S2 Kit Library
 *
 * Copyright 2020 - 2027 devers2 (이승수, Daejeon, Korea)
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

/*
 * Web Push receiver for a service worker (classic script — load it with importScripts).
 * Shows the pushed JSON as a notification and opens (or focuses) its url when clicked.
 *
 * [한국어 설명]
 * 서비스 워커용 웹 푸시 수신 처리(일반 스크립트 — importScripts 로 불러온다). 모듈이 아니어서 사파리 등 모든 브라우저의 서비스 워커에서 돈다.
 * 받은 JSON 을 알림으로 띄우고, 누르면 그 주소의 창을 앞으로 가져오거나 새로 연다.
 *
 * 알림은 늘 띄우고, 이 사이트 창이 열려 있으면 받은 내용을 그 창들에도 넘긴다({ type: 's2-push', payload }) — 화면은 S2Push.onMessage 로 받는다.
 * 받은 시각은 Cache 저장소('s2-push')에 남긴다 — 그때 닫혀 있던 화면도 나중에 S2Push.lastReceivedAt 으로 "그 뒤 푸시가 왔는지" 안다
 * (안 읽은 수처럼 서버 값을 푸시가 올 때만 다시 받을 때). 내용은 남기지 않는다.
 * (알림 없이 푸시만 받으면 사파리는 구독을 끊고 크롬은 기본 알림을 띄우므로, 화면 메시지는 알림을 대신하지 않고 덧붙일 뿐이다)
 *
 * 보내는 내용(JSON): { title, body, url, tag, icon, badge, image, renotify, requireInteraction, data }
 *   - title 은 필수. url 은 같은 사이트 안 경로(예: '/m/12')나 전체 주소. tag 가 같으면 앞 알림을 바꾼다.
 *   - JSON 이 아니면 글자 전체를 본문으로 띄운다.
 *
 * 사용 — 사이트 루트에 둔 서비스 워커(예: /sw.js):
 *   importScripts('/s2-kit/js/s2.push.sw.js');
 *   // 기본 아이콘을 정하려면: self.S2_PUSH_DEFAULTS = { icon: '/icons/192.png', badge: '/icons/badge.png' };
 */
(function () {
  'use strict';

  var defaults = function () {
    return self.S2_PUSH_DEFAULTS || {};
  };

  /** 받은 내용 → { title, options } (시험에서 쓰도록 self.S2PushSw 로 내보낸다) */
  var toNotification = function (payload) {
    var base = defaults();
    var data = payload && typeof payload === 'object' ? payload : { body: payload == null ? '' : String(payload) };
    var title = data.title || base.title || '';
    var options = {
      body: data.body || '',
      tag: data.tag || undefined,
      icon: data.icon || base.icon || undefined,
      badge: data.badge || base.badge || undefined,
      image: data.image || undefined,
      renotify: Boolean(data.tag && data.renotify),
      requireInteraction: Boolean(data.requireInteraction),
      data: { url: data.url || base.url || '/', extra: data.data == null ? null : data.data }
    };
    return { title: title, options: options };
  };

  var readPayload = function (event) {
    if (!event.data) return null;
    try {
      return event.data.json();
    } catch (e) {
      return event.data.text();
    }
  };

  /** 열린 창들에 받은 내용을 넘긴다(S2Push.onMessage) — 실패해도 알림에는 영향 없음 */
  var forward = function (payload) {
    return self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then(function (windows) {
      for (var i = 0; i < windows.length; i++) windows[i].postMessage({ type: 's2-push', payload: payload });
    }).catch(function () {});
  };

  /** 받은 시각을 남긴다(S2Push.lastReceivedAt — 두 파일이 같은 이름을 씀) — 실패해도 알림에는 영향 없음 */
  var markReceived = function () {
    if (typeof caches === 'undefined') return Promise.resolve();
    return caches.open('s2-push').then(function (cache) {
      return cache.put('/__s2-push/received-at', new Response(String(Date.now())));
    }).catch(function () {});
  };

  self.addEventListener('push', function (event) {
    var payload = readPayload(event);
    var notification = toNotification(payload);
    event.waitUntil(Promise.all([
      self.registration.showNotification(notification.title, notification.options),
      // 시각을 먼저 남기고 열린 창에 알린다 — 화면이 메시지를 받고 lastReceivedAt 을 읽어도 새 시각이 보이게
      markReceived().then(function () { return forward(payload); })
    ]));
  });

  self.addEventListener('notificationclick', function (event) {
    event.notification.close();
    var target = new URL((event.notification.data && event.notification.data.url) || '/', self.location.origin).href;
    event.waitUntil(
      self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then(function (windows) {
        for (var i = 0; i < windows.length; i++) {
          if (windows[i].url === target && 'focus' in windows[i]) return windows[i].focus();
        }
        return self.clients.openWindow ? self.clients.openWindow(target) : undefined;
      })
    );
  });

  self.S2PushSw = { toNotification: toNotification };
})();
