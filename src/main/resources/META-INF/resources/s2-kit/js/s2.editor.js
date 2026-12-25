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
 * 서식 에디터 — Tiptap(MIT, vendor/tiptap.bundle.js)을 감싸 도구 막대·숨은 입력칸 동기화·이미지 올리기를 붙인다.
 * <p>
 * Tiptap 묶음(약 130KB gzip)은 {@link S2Editor.create} 를 처음 부를 때 불러온다. 에디터가 없는 화면은 받지 않는다.
 * 만들어지는 HTML 은 서버에서 반드시 다시 정리한다(Java: {@code S2HtmlSanitizer.editor(...)}) — 브라우저 검사는 우회할 수 있다.
 *
 * @example
 * import { S2Editor } from '/s2-kit/js/s2.editor.js';
 * const editor = await S2Editor.create({
 *   element: '#body-editor',            // 에디터를 그릴 요소
 *   input: '#body',                     // HTML 을 담아 폼으로 보낼 입력칸(textarea·hidden)
 *   placeholder: '내용을 적어 주세요',
 *   maxLength: 5000,                    // 글자 수 상한(서식 제외) — 넘어도 막지 않고 counter 에 표시한다. 서버에서 반드시 다시 확인
 *   counter: '#body-count',             // "123 / 5000" 을 표시할 요소
 *   labels: { bold: '굵게', linkPrompt: '링크 주소' },  // 버튼 이름·안내(다국어는 화면이 넘김)
 *   uploadImage: async (file) => (await upload(file)).url   // 있으면 사진 버튼·붙여넣기·끌어 놓기가 켜진다
 * });
 *
 * @author devers2
 * @since  2026
 * @version 1.0
 */

import { S2Image } from './s2.image.js';

/** Toolbar buttons in default order | 기본 도구 막대 버튼(순서대로) */
const DEFAULT_TOOLBAR = ['bold', 'italic', 'underline', 'h2', 'h3', 'bulletList', 'orderedList', 'blockquote', 'link', 'image', 'undo', 'redo'];

/** Default button labels (Korean) — pass {@code labels} to translate | 기본 버튼 이름 — 다른 언어는 labels 로 넘긴다 */
const DEFAULT_LABELS = {
  bold: '굵게',
  italic: '기울임',
  underline: '밑줄',
  h2: '소제목',
  h3: '작은 소제목',
  bulletList: '글머리 목록',
  orderedList: '번호 목록',
  blockquote: '인용',
  link: '링크',
  image: '사진',
  undo: '되돌리기',
  redo: '다시 하기',
  linkPrompt: '링크 주소(비우면 링크를 지웁니다)',
  uploadFailed: '사진을 올리지 못했습니다.',
  notImage: '사진 파일만 넣을 수 있습니다.'
};

/** Line icon (24px grid, currentColor) | 선 아이콘 — 글꼴(이모지)에 기대지 않는다 */
const icon = (d) =>
  `<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${d}</svg>`;

/** Default button faces | 기본 버튼 모양 — icons 로 바꿀 수 있다(HTML 허용) */
const DEFAULT_ICONS = {
  bold: '<b>B</b>',
  italic: '<i>I</i>',
  underline: '<u>U</u>',
  h2: 'H2',
  h3: 'H3',
  bulletList: icon('<path d="M9 6h11M9 12h11M9 18h11"/><circle cx="4" cy="6" r="1"/><circle cx="4" cy="12" r="1"/><circle cx="4" cy="18" r="1"/>'),
  orderedList: icon('<path d="M10 6h10M10 12h10M10 18h10M4 4v4M3 8h2M3 14h2l-2 3h2M3 20h2"/>'),
  blockquote: icon('<path d="M4 6h16M8 12h12M8 18h12M4 11v8"/>'),
  link: icon('<path d="M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1"/><path d="M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1"/>'),
  image: icon('<rect x="3" y="4" width="18" height="16" rx="2"/><circle cx="9" cy="10" r="2"/><path d="M21 16l-5-5-9 9"/>'),
  undo: icon('<path d="M9 14L4 9l5-5"/><path d="M4 9h11a5 5 0 0 1 0 10h-3"/>'),
  redo: icon('<path d="M15 14l5-5-5-5"/><path d="M20 9H9a5 5 0 0 0 0 10h3"/>')
};

/** Command, active-state check per button | 버튼별 실행 명령과 눌림 상태 */
const COMMANDS = {
  bold: { run: (c) => c.toggleBold(), active: (e) => e.isActive('bold') },
  italic: { run: (c) => c.toggleItalic(), active: (e) => e.isActive('italic') },
  underline: { run: (c) => c.toggleUnderline(), active: (e) => e.isActive('underline') },
  h2: { run: (c) => c.toggleHeading({ level: 2 }), active: (e) => e.isActive('heading', { level: 2 }) },
  h3: { run: (c) => c.toggleHeading({ level: 3 }), active: (e) => e.isActive('heading', { level: 3 }) },
  bulletList: { run: (c) => c.toggleBulletList(), active: (e) => e.isActive('bulletList') },
  orderedList: { run: (c) => c.toggleOrderedList(), active: (e) => e.isActive('orderedList') },
  blockquote: { run: (c) => c.toggleBlockquote(), active: (e) => e.isActive('blockquote') },
  undo: { run: (c) => c.undo(), enabled: (e) => e.can().undo() },
  redo: { run: (c) => c.redo(), enabled: (e) => e.can().redo() }
};

const resolve = (target) => (typeof target === 'string' ? document.querySelector(target) : target || null);

export class S2Editor {
  /**
   * 에디터를 만든다. Tiptap 묶음은 이때 처음 불러온다.
   *
   * @param {Object} options
   * @param {Element|string} options.element - 에디터를 그릴 요소(안에 도구 막대와 편집 영역이 생긴다)
   * @param {Element|string} [options.input] - HTML 을 담을 입력칸. 비어 있으면 '' — 처음 값은 입력칸 값(없으면 content)
   * @param {string} [options.content] - 처음 HTML
   * @param {string[]} [options.toolbar] - 버튼 목록(DEFAULT_TOOLBAR 중에서). 빈 배열이면 도구 막대 없음
   * @param {Object} [options.labels] - 버튼 이름·안내 문구(DEFAULT_LABELS 의 키)
   * @param {Object} [options.icons] - 버튼 모양(HTML)
   * @param {string} [options.placeholder] - 비었을 때 안내 문구
   * @param {number} [options.maxLength] - 글자 수 상한(서식 제외). 넘는 글도 자르거나 막지 않고 counter 에 넘쳤다고 표시만 한다 —
   *   줄이는 것은 쓰는 사람이, 거절은 서버가 한다(세는 법이 같은 Java {@code S2HtmlSanitizer.countCharacters})
   * @param {Element|string} [options.counter] - "글자 수 / 상한" 을 표시할 요소. 상한을 넘으면 s2-editor-over 클래스가 붙는다
   * @param {Function} [options.uploadImage] - (file) => Promise<string 주소>. 없으면 사진 버튼을 숨기고 붙여넣은 사진도 넣지 않는다
   * @param {Function} [options.promptLink] - (현재 주소) => Promise<string|null>. 기본은 window.prompt
   * @param {Function} [options.onChange] - (S2Editor) => void, 내용이 바뀔 때마다
   * @param {Function} [options.onError] - (error) => void, 사진 올리기 실패·사진이 아닌 파일. 기본은 alert(사진이 아니면 labels.notImage, 그 밖에는 labels.uploadFailed)
   * @returns {Promise<S2Editor>}
   */
  static async create(options) {
    const tiptap = await import('./vendor/tiptap.bundle.js');
    return new S2Editor(tiptap, options);
  }

  /** @private create() 를 쓴다 */
  constructor(tiptap, options) {
    const opts = options || {};
    this.host = resolve(opts.element);
    if (!this.host) throw new Error('S2Editor: element not found');
    this.input = resolve(opts.input);
    this.counter = resolve(opts.counter);
    this.maxLength = opts.maxLength || 0;
    this.labels = Object.assign({}, DEFAULT_LABELS, opts.labels);
    this.icons = Object.assign({}, DEFAULT_ICONS, opts.icons);
    this.uploadImage = opts.uploadImage || null;
    this.promptLink = opts.promptLink || ((url) => Promise.resolve(window.prompt(this.labels.linkPrompt, url || '')));
    this.onChange = opts.onChange || null;
    this.onError = opts.onError || ((error) => window.alert(error && error.notImage ? error.message : this.labels.uploadFailed));
    this.buttons = [];
    this.destroyed = false;
    this.uploading = 0; // 올리는 중인 묶음 수 — 붙여넣기를 겹쳐 하면 마지막 것이 끝날 때 표시를 지운다

    this.host.classList.add('s2-editor');
    const names = (opts.toolbar || DEFAULT_TOOLBAR).filter((name) => name !== 'image' || this.uploadImage);
    if (names.length) this.host.appendChild(this._toolbar(names));
    const area = document.createElement('div');
    area.className = 's2-editor-area';
    this.host.appendChild(area);

    const { Editor, StarterKit, Image, Placeholder, CharacterCount, TextSelection } = tiptap;
    this.TextSelection = TextSelection;
    const extensions = [
      StarterKit.configure({
        heading: { levels: [2, 3] },
        link: {
          openOnClick: false,
          autolink: true,
          defaultProtocol: 'https',
          isAllowedUri: (url) => S2Editor.safeLinkUrl(url) !== null,
          HTMLAttributes: { rel: 'nofollow noopener ugc', target: null }
        }
      }),
      Image.configure({ allowBase64: false }),
      // 글자 수만 센다. limit 을 주면 상한을 넘는 글을 잃는다 — 처음 내용은 앞에서부터 지우고, 여러 문단 붙여넣기는 통째로 버리고, 넘친 글에서는 되돌리기도 막는다
      CharacterCount
    ];
    if (opts.placeholder) extensions.push(Placeholder.configure({ placeholder: opts.placeholder }));

    const initial = this.input && this.input.value ? this.input.value : opts.content || '';
    this.editor = new Editor({
      element: area,
      extensions,
      content: initial,
      editorProps: {
        attributes: { class: 's2-editor-content' },
        handlePaste: (view, event) => this._insertFiles(S2Editor.imageFiles(event.clipboardData), null, event),
        handleDrop: (view, event, slice, moved) => {
          if (moved) return false;
          const at = view.posAtCoords({ left: event.clientX, top: event.clientY });
          return this._insertFiles(S2Editor.imageFiles(event.dataTransfer), at ? at.pos : null, event);
        }
      },
      onUpdate: () => this._sync(),
      onTransaction: () => this._refresh()
    });
    this._sync(true);
    this._refresh();
  }

  /** 현재 HTML(비었으면 '') */
  getHTML() {
    return this.isEmpty() ? '' : this.editor.getHTML();
  }

  /** HTML 로 내용을 바꾼다(되돌리기 기록에 남지 않음) */
  setHTML(html) {
    this.editor.chain().setMeta('addToHistory', false).setContent(html || '', { emitUpdate: false }).run();
    this._sync();
  }

  /** 글자도 사진도 없으면 true */
  isEmpty() {
    return this.editor.isEmpty;
  }

  /** 서식을 뺀 글자 수(줄바꿈·사진·가로줄은 1자, 문단 사이는 세지 않음) */
  characters() {
    return this.editor.storage.characterCount.characters();
  }

  focus() {
    this.editor.commands.focus();
  }

  /** 커서 위치(또는 pos)에 사진을 넣는다 */
  insertImage(src, alt, pos) {
    const node = { type: 'image', attrs: { src, alt: alt || null } };
    const chain = this.editor.chain().focus();
    (pos == null ? chain.insertContent(node) : chain.insertContentAt(pos, node))
      // 넣은 사진이 선택된 채로 남으면 이어 치는 글자가 사진을 지우므로 커서를 사진 뒤 문단으로 옮긴다(없으면 만든다)
      .command(({ tr, state }) => {
        if (!tr.selection.node) return true;
        const after = tr.selection.to;
        const next = tr.doc.resolve(after).nodeAfter;
        if (!next || !next.isTextblock) tr.insert(after, state.schema.nodes.paragraph.create());
        tr.setSelection(this.TextSelection.create(tr.doc, after + 1));
        return true;
      })
      .run();
  }

  destroy() {
    this.destroyed = true;
    this.editor.destroy();
    this.host.textContent = ''; // replaceChildren() 은 크롬 86·사파리 14 부터
    this.host.classList.remove('s2-editor', 's2-editor-uploading');
  }

  /** @private */
  _toolbar(names) {
    const bar = document.createElement('div');
    bar.className = 's2-editor-toolbar';
    bar.setAttribute('role', 'toolbar');
    for (const name of names) {
      const button = document.createElement('button');
      button.type = 'button';
      button.className = 's2-editor-btn';
      button.dataset.cmd = name;
      button.title = this.labels[name] || name;
      button.setAttribute('aria-label', button.title);
      button.innerHTML = this.icons[name] || name;
      if (COMMANDS[name] && COMMANDS[name].active) button.setAttribute('aria-pressed', 'false');
      // 누를 때 편집 영역의 선택이 풀리지 않게 한다
      button.addEventListener('mousedown', (event) => event.preventDefault());
      button.addEventListener('click', () => this._run(name));
      bar.appendChild(button);
      this.buttons.push(button);
    }
    return bar;
  }

  /** @private */
  _run(name) {
    if (name === 'link') return this._link();
    if (name === 'image') return this._pickImage();
    COMMANDS[name].run(this.editor.chain().focus()).run();
    return undefined;
  }

  /** @private */
  async _link() {
    const current = this.editor.getAttributes('link').href;
    const answer = await this.promptLink(current);
    if (answer == null || this.destroyed) return;
    const chain = this.editor.chain().focus().extendMarkRange('link');
    const href = S2Editor.safeLinkUrl(answer);
    (href ? chain.setLink({ href }) : chain.unsetLink()).run();
  }

  /** @private */
  _pickImage() {
    const picker = document.createElement('input');
    picker.type = 'file';
    picker.accept = 'image/*';
    picker.multiple = true;
    picker.addEventListener('change', () => {
      const files = S2Editor.imageFiles(picker);
      // 고른 파일이 있는데 사진이 하나도 없으면 조용히 끝내지 않고 알린다
      if (!files.length && picker.files && picker.files.length) {
        const error = new Error(this.labels.notImage);
        error.notImage = true;
        this.onError(error);
        return;
      }
      this._insertFiles(files, null);
    });
    picker.click();
  }

  /** @private 사진 파일을 올리고 차례로 넣는다. 처리했으면 true(기본 붙여넣기를 막음) */
  _insertFiles(files, pos, event) {
    if (!files.length || !this.uploadImage) return false;
    if (event) event.preventDefault();
    this.uploading++;
    this.host.classList.add('s2-editor-uploading');
    (async () => {
      let at = pos;
      for (const file of files) {
        if (this.destroyed) return; // 올리는 사이 에디터를 없앴으면 남은 사진은 올리지 않는다
        try {
          const src = await this.uploadImage(file);
          if (src && !this.destroyed) {
            this.insertImage(src, null, at);
            at = null; // 두 번째부터는 앞 사진 뒤(커서)에 넣는다
          }
        } catch (error) {
          if (!this.destroyed) this.onError(error);
        }
      }
      this.uploading--;
      if (!this.uploading) this.host.classList.remove('s2-editor-uploading');
    })();
    return true;
  }

  /** @private 입력칸·글자 수 표시를 맞춘다 */
  _sync(silent) {
    const html = this.getHTML();
    if (this.input && this.input.value !== html) {
      this.input.value = html;
      // 검증기(s2.validator.js)·다른 화면 코드가 입력을 알아채게 한다
      if (!silent) this.input.dispatchEvent(new Event('input', { bubbles: true }));
    }
    if (this.counter) {
      const count = this.characters();
      this.counter.textContent = this.maxLength ? `${count} / ${this.maxLength}` : String(count);
      this.counter.classList.toggle('s2-editor-over', this.maxLength > 0 && count > this.maxLength);
    }
    if (!silent && this.onChange) this.onChange(this);
  }

  /** @private 버튼 눌림·사용 가능 상태 */
  _refresh() {
    for (const button of this.buttons) {
      const command = COMMANDS[button.dataset.cmd];
      if (button.dataset.cmd === 'link') button.setAttribute('aria-pressed', String(this.editor.isActive('link')));
      if (!command) continue;
      if (command.active) button.setAttribute('aria-pressed', String(command.active(this.editor)));
      if (command.enabled) button.disabled = !command.enabled(this.editor);
    }
  }

  /**
   * 링크로 쓸 수 있는 주소로 바꾼다. 스킴이 없으면 https:// 를 붙이고, http·https·mailto 가 아니면 null.
   *
   * @param {string} url
   * @returns {string|null}
   */
  static safeLinkUrl(url) {
    const value = String(url == null ? '' : url).trim();
    if (!value) return null;
    if (/^mailto:/i.test(value)) return /^mailto:[^\s@]+@[^\s@]+$/i.test(value) ? value : null;
    const withScheme = /^[a-z][a-z0-9+.-]*:/i.test(value) ? value : `https://${value.replace(/^\/\//, '')}`;
    if (!/^https?:\/\/[^\s/?#]+/i.test(withScheme) || /\s/.test(withScheme)) return null;
    return withScheme;
  }

  /**
   * 붙여넣기·끌어 놓기(DataTransfer)·파일 입력칸에서 사진 파일만 고른다. 형식(type)이 비었으면 확장자로 본다({@link S2Image.isImage}).
   *
   * @param {{files?: ArrayLike<File>}|null} source
   * @returns {File[]}
   */
  static imageFiles(source) {
    return S2Image.imageFiles(source);
  }

  /**
   * 정리된 HTML 이 실제로 비었는지(빈 문단·공백만 있는지) 판단한다. 사진이 있으면 비지 않은 것.
   *
   * @param {string} html
   * @returns {boolean}
   */
  static isEmptyHtml(html) {
    const value = String(html == null ? '' : html);
    if (/<(img|hr)\b/i.test(value)) return false;
    return value.replace(/<[^>]*>/g, '').replace(/&nbsp;|&#160;|\s/g, '') === '';
  }
}
