#!/usr/bin/env node
/**
 * 浏览器端到端测试：用本机 Edge 无头模式 + CDP 打开真实网页，
 * 验证移动端布局、连接码弹窗、选择文件上传、进度/完成状态、列表刷新、二维码弹窗、删除。
 * 用法: node tests/browser_test.js --base http://127.0.0.1:18991 --code AB12 --name 书房电脑 --dir <服务器收件目录>
 */
'use strict';
const { spawn, spawnSync } = require('child_process');
const fs = require('fs');
const path = require('path');
const os = require('os');
const http = require('http');

const EDGE = 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe';
const PORT = 9333;
const outDir = path.join(__dirname, 'out', 'shots');
fs.mkdirSync(outDir, { recursive: true });

function arg(name, def) {
  const i = process.argv.indexOf('--' + name);
  return i >= 0 && process.argv[i + 1] ? process.argv[i + 1] : def;
}
const BASE = arg('base', 'http://127.0.0.1:18991');
const CODE = arg('code', 'AB12');
const DEV_NAME = arg('name', '书房电脑');
const RECV_DIR = arg('dir', '');

let pass = 0, fail = 0;
const failures = [];
function check(label, cond, detail) {
  if (cond) { pass++; console.log('  PASS ' + label); }
  else { fail++; failures.push(label + (detail !== undefined ? ' :: ' + JSON.stringify(detail) : '')); console.log('  FAIL ' + label + ' :: ' + JSON.stringify(detail)); }
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function getJson(url) {
  return new Promise((resolve, reject) => {
    http.get(url, (res) => {
      let s = '';
      res.on('data', (c) => (s += c));
      res.on('end', () => { try { resolve(JSON.parse(s)); } catch (e) { reject(e); } });
    }).on('error', reject);
  });
}

class CDP {
  constructor(wsUrl) {
    this.ws = new WebSocket(wsUrl);
    this.seq = 0;
    this.pending = new Map();
    this.listeners = [];
  }
  ready() {
    return new Promise((resolve, reject) => {
      this.ws.onopen = () => resolve();
      this.ws.onerror = () => reject(new Error('CDP websocket error'));
      this.ws.onmessage = (ev) => {
        let msg;
        try { msg = JSON.parse(ev.data); } catch (e) { return; }
        if (msg.id && this.pending.has(msg.id)) {
          const p = this.pending.get(msg.id);
          this.pending.delete(msg.id);
          if (msg.error) p.reject(new Error(msg.error.message)); else p.resolve(msg.result);
        } else if (msg.method) {
          for (const fn of this.listeners) fn(msg);
        }
      };
    });
  }
  send(method, params, sessionId) {
    const id = ++this.seq;
    const payload = { id, method, params: params || {} };
    if (sessionId) payload.sessionId = sessionId;
    return new Promise((resolve, reject) => {
      this.pending.set(id, { resolve, reject });
      this.ws.send(JSON.stringify(payload));
    });
  }
}

async function main() {
  const profile = path.join(os.tmpdir(), 'kc-edge-profile-' + Date.now());
  const edge = spawn(EDGE, [
    '--headless=new', '--disable-gpu', '--hide-scrollbars', '--no-first-run', '--no-default-browser-check',
    '--remote-debugging-port=' + PORT, '--remote-allow-origins=*', '--user-data-dir=' + profile, 'about:blank',
  ], { stdio: 'ignore' });

  let wsUrl = '';
  for (let i = 0; i < 60; i++) {
    try {
      const v = await getJson('http://127.0.0.1:' + PORT + '/json/version');
      if (v && v.webSocketDebuggerUrl) { wsUrl = v.webSocketDebuggerUrl; break; }
    } catch (e) { /* retry */ }
    await sleep(250);
  }
  if (!wsUrl) throw new Error('Edge 调试端口未就绪');

  const cdp = new CDP(wsUrl);
  await cdp.ready();
  const exceptions = [];
  const consoleErrors = [];

  const { targetId } = await cdp.send('Target.createTarget', { url: 'about:blank' });
  const { sessionId } = await cdp.send('Target.attachToTarget', { targetId, flatten: true });
  const send = (m, p) => cdp.send(m, p, sessionId);
  cdp.listeners.push((msg) => {
    if (msg.method === 'Runtime.exceptionThrown') {
      const d = msg.params && msg.params.exceptionDetails;
      exceptions.push(d && d.exception ? (d.exception.description || d.text) : (d ? d.text : 'unknown'));
    }
    if (msg.method === 'Runtime.consoleAPICalled' && msg.params.type === 'error') {
      consoleErrors.push((msg.params.args || []).map((a) => a.value || a.description || '').join(' '));
    }
  });
  await send('Page.enable');
  await send('Runtime.enable');
  await send('DOM.enable');

  async function ev(expr, awaitPromise) {
    const r = await send('Runtime.evaluate', { expression: expr, returnByValue: true, awaitPromise: !!awaitPromise });
    if (r.exceptionDetails) throw new Error('eval error: ' + (r.exceptionDetails.exception ? r.exceptionDetails.exception.description : r.exceptionDetails.text));
    return r.result.value;
  }
  async function waitFor(expr, timeoutMs) {
    const deadline = Date.now() + (timeoutMs || 8000);
    while (Date.now() < deadline) {
      try { if (await ev(expr)) return true; } catch (e) { /* keep waiting */ }
      await sleep(150);
    }
    return false;
  }
  async function shot(name) {
    const r = await send('Page.captureScreenshot', { format: 'png' });
    fs.writeFileSync(path.join(outDir, name), Buffer.from(r.data, 'base64'));
  }
  async function goto(url) {
    await send('Page.navigate', { url });
    await waitFor("document.readyState === 'complete'", 10000);
    await sleep(700);
  }

  // ---------- 1. 手机尺寸（390x844, dpr 2）带 k 直接打开 ----------
  console.log('[1] 手机视口打开带连接码的地址');
  await send('Emulation.setDeviceMetricsOverride', { width: 390, height: 844, deviceScaleFactor: 2, mobile: true });
  await goto(BASE + '/?k=' + CODE);
  check('页面标题含设备名', (await ev('document.title')).indexOf('LumaLink') >= 0, await ev('document.title'));
  check('#devName 文本 = 设备名', (await ev("document.getElementById('devName').textContent")) === DEV_NAME, await ev("document.getElementById('devName').textContent"));
  check('无横向溢出 (scrollWidth<=innerWidth)', await ev('document.documentElement.scrollWidth <= window.innerWidth + 1'), await ev('[document.documentElement.scrollWidth, window.innerWidth]'));
  check('连接码弹窗未显示', !(await ev("document.getElementById('codeMask').className.indexOf('show') >= 0")));
  await shot('web-mobile.png');

  // ---------- 2. 无连接码进入 → 弹窗 → 输码连接 ----------
  console.log('[2] 无连接码 → 弹窗 → 输码连接');
  await ev("localStorage.removeItem('kc'); document.cookie = 'kc=; path=/; max-age=0'; location.href = '/'");
  await sleep(1200);
  check('弹出连接码弹窗', await ev("document.getElementById('codeMask').className.indexOf('show') >= 0"));
  await shot('web-mobile-code.png');
  await ev("document.getElementById('codeInput').value = 'WRONG'; document.getElementById('codeOk').click()");
  await sleep(600);
  check('错码提示显示', await ev("document.getElementById('codeErr').className.indexOf('show') >= 0"));
  await ev("document.getElementById('codeInput').value = '" + CODE + "'; document.getElementById('codeOk').click()");
  const connected = await waitFor("document.getElementById('codeMask').className.indexOf('show') < 0 && document.getElementById('devName').textContent === '" + DEV_NAME + "'", 6000);
  check('正确连接码后进入主界面', connected);
  await sleep(400);

  // ---------- 3. 通过文件选择器上传（中文名 + 二进制） ----------
  console.log('[3] 选择文件上传');
  const upName = '浏览器上传 测试_' + Date.now() + '.mp4';
  const upPath = path.join(os.tmpdir(), upName);
  const upBytes = Buffer.alloc(256 * 1024 + 7);
  for (let i = 0; i < upBytes.length; i++) upBytes[i] = (i * 31 + 7) & 0xff;
  fs.writeFileSync(upPath, upBytes);

  const doc = await send('DOM.getDocument', { depth: -1 });
  const q = await send('DOM.querySelector', { nodeId: doc.root.nodeId, selector: '#fileInput' });
  await send('DOM.setFileInputFiles', { files: [upPath], nodeId: q.nodeId });
  await sleep(300);
  check('队列出现上传项', await ev("document.querySelectorAll('#queue .q').length === 1"));
  await shot('web-mobile-uploading.png');
  const uploadedOk = await waitFor("document.querySelector('#queue .q') && document.querySelector('#queue .q').className.indexOf('done') >= 0", 15000);
  check('队列项变为完成', uploadedOk, await ev("document.querySelector('#queue .q') ? document.querySelector('#queue .q').className : 'none'"));
  const listed = await waitFor("document.body.innerText.indexOf('" + upName + "') >= 0", 8000);
  check('文件出现在右侧列表', listed);
  check('列表计数 >= 1', (await ev("parseInt(document.getElementById('count').textContent, 10)")) >= 1);
  if (RECV_DIR) {
    const disk = path.join(RECV_DIR, upName);
    check('服务器磁盘收到完整文件', fs.existsSync(disk) && Buffer.compare(fs.readFileSync(disk), upBytes) === 0);
  }
  await shot('web-mobile-done.png');

  // ---------- 4. 下载链接 ----------
  console.log('[4] 下载链接');
  const href = await ev("(function(){ var a = document.querySelector('#files a.act'); return a ? a.getAttribute('href') : ''; })()");
  check('存在下载链接且带 k 和 id', href.indexOf('/api/download?k=' + CODE + '&id=') === 0, href);
  const dlStatus = await ev("new Promise(function(res){ var x = new XMLHttpRequest(); x.open('GET', document.querySelector('#files a.act').getAttribute('href'), true); x.responseType = 'arraybuffer'; x.onload = function(){ res(x.status + ':' + x.response.byteLength); }; x.onerror = function(){ res('err'); }; x.send(); })", true);
  check('下载请求 200 且有正文', String(dlStatus).indexOf('200:') === 0, dlStatus);

  // ---------- 5. 二维码弹窗 ----------
  console.log('[5] 扫码弹窗');
  await ev("document.getElementById('qrBtn').click()");
  await sleep(400);
  check('二维码弹窗显示', await ev("document.getElementById('qrMask').className.indexOf('show') >= 0"));
  check('二维码 URL 正确', (await ev("document.getElementById('qrUrl').textContent")).indexOf('/?k=' + CODE) > 0, await ev("document.getElementById('qrUrl').textContent"));
  const qrPainted = await ev("(function(){ var c = document.getElementById('qrCanvas'); if (!c.width) return false; var d = c.getContext('2d').getImageData(0, 0, c.width, c.height).data; var dark = 0; for (var i = 0; i < d.length; i += 4) if (d[i] < 60 && d[i+1] < 60) dark++; return dark > 500; })()");
  check('二维码 canvas 已绘制深色模块', qrPainted);
  await shot('web-mobile-qr.png');
  await ev("document.getElementById('qrClose').click()");
  await sleep(200);

  // ---------- 6. 删除文件（确认弹窗） ----------
  console.log('[6] 删除文件');
  const beforeCount = await ev("document.querySelectorAll('#files .f').length");
  // 找到目标行的删除按钮
  const clickedDel = await ev("(function(){ var rows = document.querySelectorAll('#files .f'); for (var i = 0; i < rows.length; i++) { if (rows[i].innerText.indexOf('" + upName.replace(/'/g, "\\'") + "') >= 0) { rows[i].querySelector('[data-del]').click(); return true; } } return false; })()");
  check('点到了目标行的删除按钮', clickedDel);
  await sleep(300);
  check('删除确认弹窗显示', await ev("document.getElementById('delMask').className.indexOf('show') >= 0"));
  await ev("document.getElementById('delOk').click()");
  const deleted = await waitFor("document.getElementById('files').innerText.indexOf('" + upName + "') < 0", 8000);
  check('确认后文件从列表消失', deleted);
  check('列表行数减少 1', (await ev("document.querySelectorAll('#files .f').length")) === beforeCount - 1);
  if (RECV_DIR) check('磁盘文件已删除', !fs.existsSync(path.join(RECV_DIR, upName)));

  // ---------- 7. 桌面视口截图 ----------
  console.log('[7] 桌面视口');
  await send('Emulation.setDeviceMetricsOverride', { width: 1180, height: 860, deviceScaleFactor: 1, mobile: false });
  await goto(BASE + '/?k=' + CODE);
  check('桌面无横向溢出', await ev('document.documentElement.scrollWidth <= window.innerWidth + 1'));
  await shot('web-desktop.png');

  check('全程无 JS 异常', exceptions.length === 0, exceptions.slice(0, 3));
  check('全程无 console.error', consoleErrors.length === 0, consoleErrors.slice(0, 3));

  console.log('\n===== 浏览器 E2E: PASS=' + pass + ' FAIL=' + fail + ' =====');
  if (fail) { for (const f of failures) console.log('  FAILED: ' + f); }

  try { await cdp.send('Browser.close'); } catch (e) {}
  await sleep(300);
  try { spawnSync('taskkill', ['/PID', String(edge.pid), '/T', '/F'], { stdio: 'ignore' }); } catch (e) {}
  try { fs.rmSync(upPath, { force: true }); } catch (e) {}
  try { fs.rmSync(profile, { recursive: true, force: true }); } catch (e) {}
  process.exit(fail ? 1 : 0);
}

main().catch((err) => {
  console.error('browser_test 异常: ' + (err && err.stack ? err.stack : err));
  process.exit(2);
});