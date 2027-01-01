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

/**
 * "Add to home screen" (install) for pages. Browsers that support it (Chrome, Edge, Samsung Internet on Android and desktop)
 * fire {@code beforeinstallprompt} once per page load when the site can be installed; this module keeps that event so a
 * button can open the install dialog later. Safari (iPhone, iPad) has no such event — show your own guide there.
 * <p><b>[한국어 설명]</b></p>
 * 화면에서 쓰는 "홈 화면에 추가"(설치) 도우미. 지원하는 브라우저(안드로이드·데스크톱의 크롬·엣지·삼성 인터넷)는 설치할 수 있는
 * 사이트면 화면을 열 때마다 {@code beforeinstallprompt} 를 한 번 보낸다. 이 모듈이 그 이벤트를 잡아 두었다가 버튼을 누를 때 설치 창을 띄운다.
 * 이벤트를 잡으면 브라우저가 스스로 띄우는 설치 안내(미니 정보 표시줄)는 나오지 않는다 — 설치 버튼을 둘 화면에서만 불러온다.
 * 사파리(아이폰·아이패드)에는 이 이벤트가 없으므로 그림 안내를 따로 둔다.
 * <p>
 * 이벤트가 화면을 연 직후에 오므로 이 모듈은 화면을 열 때 바로 불러온다(불러오는 순간부터 잡는다).
 *
 * @example
 * <script type="module">
 *     import { S2Pwa } from '/s2-kit/js/s2.pwa.js';
 *     S2Pwa.onInstallable((can) => { installButton.hidden = !can; });  // 지금 상태로 한 번, 바뀔 때마다 다시
 *     installButton.onclick = async () => { await S2Pwa.install(); };   // 'accepted' | 'dismissed' | 'unavailable'
 * </script>
 */

/** 잡아 둔 beforeinstallprompt 이벤트(설치할 수 없거나 이미 쓴 뒤면 null) */
let deferredPrompt = null;
const listeners = new Set();

const notify = () => listeners.forEach((listener) => listener(deferredPrompt !== null));

if (typeof window !== 'undefined' && typeof window.addEventListener === 'function') {
  window.addEventListener('beforeinstallprompt', (event) => {
    event.preventDefault();
    deferredPrompt = event;
    notify();
  });
  window.addEventListener('appinstalled', () => {
    deferredPrompt = null;
    notify();
  });
}

export const S2Pwa = {
  /**
   * Whether this page runs as an installed app (home screen).
   * <p><b>[한국어 설명]</b></p>
   * 홈 화면에 추가한 앱으로 열렸는지.
   *
   * @returns {boolean}
   */
  isStandalone() {
    if (typeof window === 'undefined') return false;
    const media = typeof window.matchMedia === 'function' && window.matchMedia('(display-mode: standalone)').matches;
    return media || (typeof navigator !== 'undefined' && navigator.standalone === true);
  },

  /**
   * Whether the browser offered installing right now (a kept {@code beforeinstallprompt}).
   * <p><b>[한국어 설명]</b></p>
   * 지금 설치 창을 띄울 수 있는지(잡아 둔 {@code beforeinstallprompt} 가 있는지).
   *
   * @returns {boolean}
   */
  canInstall() {
    return deferredPrompt !== null;
  },

  /**
   * Opens the browser's install dialog. Call it from a click handler. The kept event can be used once.
   * <p><b>[한국어 설명]</b></p>
   * 브라우저의 설치 창을 띄운다. 버튼 클릭 처리 안에서 부른다. 잡아 둔 이벤트는 한 번만 쓸 수 있다.
   *
   * @returns {Promise<'accepted' | 'dismissed' | 'unavailable'>} 설치함 / 닫음 / 띄울 수 없음
   */
  async install() {
    const prompt = deferredPrompt;
    if (!prompt) return 'unavailable';
    deferredPrompt = null;
    notify();
    await prompt.prompt();
    const choice = await prompt.userChoice;
    return choice && choice.outcome === 'accepted' ? 'accepted' : 'dismissed';
  },

  /**
   * Calls back with whether installing is possible — once now, then whenever it changes.
   * <p><b>[한국어 설명]</b></p>
   * 설치할 수 있는지를 알려 준다 — 지금 한 번, 그 뒤 바뀔 때마다.
   *
   * @param {(installable: boolean) => void} listener
   * @returns {() => void} 그만 받기
   */
  onInstallable(listener) {
    listeners.add(listener);
    listener(deferredPrompt !== null);
    return () => listeners.delete(listener);
  }
};
