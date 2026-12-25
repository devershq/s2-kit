// 묶음을 다시 만든 뒤 지원 브라우저 하한(Chrome 80)에서 s2.editor.js 가 실제로 도는지 확인한다.
// 사용법: node verify-legacy.mjs [크롬 경로]   (기본 ~/.cache/legacy-chrome/80 — 없으면 ./legacy-chrome.sh)
// Playwright 는 오래된 크롬을 다루지 못하므로 CDP(원격 디버깅)로 직접 다룬다. 정적 파일은 이 스크립트가 직접 내보낸다.
import { spawn } from 'node:child_process';
import { createServer } from 'node:http';
import { existsSync, mkdtempSync, readFileSync, rmSync } from 'node:fs';
import { homedir, tmpdir } from 'node:os';
import { extname, join, normalize } from 'node:path';
import { fileURLToPath } from 'node:url';

const cache = join(homedir(), '.cache/legacy-chrome');
const bin = process.argv[2] || join(cache, '80/chrome-linux/chrome');
if (!existsSync(bin)) {
  console.error(`Chrome not found: ${bin} — run tools/editor-bundle/legacy-chrome.sh first`);
  process.exit(2);
}
const resources = fileURLToPath(new URL('../../src/main/resources/META-INF/resources/', import.meta.url));
// 시험 페이지 — 맨 위 await 는 크롬 89 부터라 쓰지 않는다
const PAGE = `<!doctype html><meta charset="utf-8"><link rel="stylesheet" href="/s2-kit/css/s2.editor.css">
<div id="ed"></div><textarea id="body"><p>처음</p></textarea><span id="cnt"></span>
<div id="ed2"></div><span id="cnt2"></span>
<script type="module">
import { S2Editor } from '/s2-kit/js/s2.editor.js';
window.S2Editor = S2Editor;
S2Editor.create({ element: '#ed', input: '#body', counter: '#cnt', maxLength: 20, placeholder: 'x',
  uploadImage: (f) => Promise.resolve('/files/' + f.name), promptLink: () => Promise.resolve('example.com') })
  .then((ed) => { window.ed = ed; window.ready = true; }, (e) => { window.failed = String(e); });
</script>`;
const TYPES = { '.js': 'text/javascript', '.mjs': 'text/javascript', '.css': 'text/css', '.html': 'text/html' };
const server = createServer((req, res) => {
  const path = decodeURIComponent(new URL(req.url, 'http://x').pathname);
  if (path === '/') return res.end(PAGE);
  const file = normalize(join(resources, path));
  if (!file.startsWith(resources) || !existsSync(file)) { res.statusCode = 404; return res.end(); }
  res.setHeader('Content-Type', TYPES[extname(file)] || 'application/octet-stream');
  res.end(readFileSync(file));
});
await new Promise((r) => server.listen(0, '127.0.0.1', r));
const base = `http://127.0.0.1:${server.address().port}/`;

const profile = mkdtempSync(join(tmpdir(), 'legacy-chrome-'));
const env = { ...process.env, LD_LIBRARY_PATH: join(cache, 'lib/usr/lib/x86_64-linux-gnu') };
const chrome = spawn(bin, ['--headless', '--disable-gpu', '--no-sandbox', '--remote-debugging-port=0',
  `--user-data-dir=${profile}`, 'about:blank'], { stdio: ['ignore', 'ignore', 'pipe'], env });
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const wsUrl = await new Promise((resolve, reject) => {
  let err = '';
  chrome.stderr.on('data', (d) => { err += d; const m = err.match(/DevTools listening on (ws:\S+)/); if (m) resolve(m[1]); });
  chrome.on('exit', () => reject(new Error('Chrome exited: ' + err.slice(-500))));
});
const browserWs = new WebSocket(wsUrl);
await new Promise((r) => browserWs.addEventListener('open', r));
const httpPort = new URL(wsUrl).port;
const page = (await (await fetch(`http://127.0.0.1:${httpPort}/json`)).json()).find((t) => t.type === 'page');
browserWs.close();
const ws = new WebSocket(page.webSocketDebuggerUrl);
await new Promise((r) => ws.addEventListener('open', r));
let id = 0; const pending = new Map(); const errors = [];
ws.addEventListener('message', (m) => {
  const msg = JSON.parse(m.data);
  if (msg.id && pending.has(msg.id)) { pending.get(msg.id)(msg); pending.delete(msg.id); }
  if (msg.method === 'Runtime.exceptionThrown') errors.push(msg.params.exceptionDetails.exception?.description || msg.params.exceptionDetails.text);
  if (msg.method === 'Runtime.consoleAPICalled' && msg.params.type === 'error') errors.push(msg.params.args.map((a) => a.value || a.description).join(' '));
  if (msg.method === 'Log.entryAdded' && msg.params.entry.level === 'error' && !/\/files\//.test(msg.params.entry.url || '')) errors.push(msg.params.entry.text);
});
const send = (method, params = {}) => new Promise((r) => { const i = ++id; pending.set(i, r); ws.send(JSON.stringify({ id: i, method, params })); });
const run = async (expr) => (await send('Runtime.evaluate', { expression: expr, awaitPromise: true, returnByValue: true })).result.result.value;

let ok = false;
try {
  await send('Runtime.enable'); await send('Log.enable'); await send('Page.enable');
  await send('Page.navigate', { url: base });
  let ready = false;
  for (let i = 0; i < 75 && !ready; i++) { await sleep(200); ready = await run('window.ready === true || !!window.failed'); }
  const version = await run('navigator.userAgent.match(/Chrome\\/[\\d.]+/)[0]');
  const result = ready && await run(`(async () => {
    if (window.failed) return { failed: window.failed };
    const ed = window.ed, btn = (c) => document.querySelector('[data-cmd=' + c + ']');
    ed.editor.commands.focus('end');
    btn('bold').click();
    ed.editor.commands.insertContent(' 굵게');
    const boldPressed = btn('bold').getAttribute('aria-pressed');
    ed.editor.commands.selectAll();
    btn('link').click();
    await new Promise((r) => setTimeout(r, 50));
    btn('h2').click(); btn('undo').click();
    ed.editor.commands.focus('end');
    const dt = new DataTransfer(); dt.items.add(new File(['x'], 'a.png', { type: 'image/png' }));
    document.querySelector('.s2-editor-content').dispatchEvent(new ClipboardEvent('paste', { clipboardData: dt, bubbles: true, cancelable: true }));
    await new Promise((r) => setTimeout(r, 200));
    ed.editor.commands.insertContent('뒤 글');
    return { boldPressed, html: document.querySelector('#body').value, count: document.querySelector('#cnt').textContent };
  })()`);
  // 상한(20자)을 넘는 글을 자르거나 버리지 않고 넘쳤다고 표시만 하는지 — 처음 내용, 지운 뒤 되돌리기, 여러 문단 붙여넣기, setHTML
  const limit = ready && await run(`(async () => {
    const TEN = '<p>가나다라마바사아자차</p>', cnt = document.querySelector('#cnt2'), out = {};
    const make = (content, maxLength) => { document.querySelector('#ed2').textContent = ''; return S2Editor.create({ element: '#ed2', counter: '#cnt2', content, maxLength }); };
    const seen = (ed) => cnt.textContent + (cnt.classList.contains('s2-editor-over') ? ' 넘침 ' : ' ') + ed.editor.state.doc.childCount + '문단';
    const long = await make(TEN.repeat(3), 20);
    long.focus();
    out.opened = seen(long);
    long.editor.commands.deleteRange({ from: 1, to: 6 });
    out.shorter = seen(long);
    long.editor.commands.undo();
    out.undone = seen(long);
    const pasted = await make('', 20), dt = new DataTransfer();
    pasted.focus();
    dt.setData('text/html', TEN.repeat(5));
    document.querySelector('#ed2 .s2-editor-content').dispatchEvent(new ClipboardEvent('paste', { clipboardData: dt, bubbles: true, cancelable: true }));
    out.pasted = seen(pasted);
    pasted.setHTML(TEN.repeat(4));
    out.replaced = seen(pasted);
    pasted.editor.commands.undo();
    out.notInHistory = seen(pasted);
    pasted.setHTML(TEN);
    out.fits = seen(pasted);
    const mixed = await make('<p>가나다</p><p>라마<br>바</p><ul><li><p>사아</p></li><li><p>자</p></li></ul><img src="/files/x.png"><p>차 카</p>', 0);
    out.counted = mixed.characters(); // S2HtmlSanitizerTest 가 서버에서 같은 수인지 확인
    return out;
  })()`);
  const expected = '<p><a rel="nofollow noopener ugc" href="https://example.com">처음<strong> 굵게</strong></a></p><img src="/files/a.png"><p>뒤 글</p>';
  const checks = {
    'editor created': ready && result && !result.failed,
    'bold toggles': result?.boldPressed === 'true',
    'link·heading·undo·image paste': result?.html === expected,
    'counter': result?.count === '9 / 20',
    'text over the limit is kept and marked': JSON.stringify(limit) === JSON.stringify({ opened: '30 / 20 넘침 3문단', shorter: '25 / 20 넘침 3문단',
      undone: '30 / 20 넘침 3문단', pasted: '50 / 20 넘침 5문단', replaced: '40 / 20 넘침 4문단', notInHistory: '40 / 20 넘침 4문단', fits: '10 / 20 1문단', counted: 14 }),
    'no script errors': errors.length === 0
  };
  for (const [name, pass] of Object.entries(checks)) console.log(`${pass ? 'ok  ' : 'FAIL'} ${name}`);
  ok = Object.values(checks).every(Boolean);
  console.log(`${version}: ${ok ? 'passed' : 'FAILED'}`);
  if (!ok) console.log(JSON.stringify({ result, limit, errors }, null, 1));
} finally {
  ws.close(); chrome.kill(); server.close();
  await sleep(300);
  rmSync(profile, { recursive: true, force: true });
}
process.exit(ok ? 0 : 1);
