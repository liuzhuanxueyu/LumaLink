#!/usr/bin/env node
/**
 * LumaLink · PC 端服务（零依赖，Node.js >= 16）
 * 协议与 Android 电视端完全一致：把电脑变成局域网收件站，手机/电视浏览器扫码即可互传。
 *
 * 用法: node server.js [--dir 保存目录] [--port 8989] [--name 设备名] [--code 连接码] [--no-open]
 */
'use strict';

const http = require('http');
const fs = require('fs');
const path = require('path');
const os = require('os');
const crypto = require('crypto');
const { spawn } = require('child_process');

const APP_NAME = 'LumaLink';
const VERSION = '1.0.0';
const DEFAULT_PORT = 8989;
const PORT_TRIES = 12;
const MAX_UPLOAD_BYTES = 64 * 1024 * 1024 * 1024;
const CODE_ALPHABET = '23456789ABCDEFGHJKMNPQRSTUVWXYZ';

// ---------------------------------------------------------------------------
// 命令行参数
// ---------------------------------------------------------------------------
function parseArgs(argv) {
  const opts = {
    dir: path.join(__dirname, '收到的文件'),
    port: DEFAULT_PORT,
    name: os.hostname() || '我的电脑',
    code: '',
    open: true,
    help: false,
  };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === '--dir' && argv[i + 1]) opts.dir = argv[++i];
    else if (a === '--port' && argv[i + 1]) opts.port = parseInt(argv[++i], 10) || DEFAULT_PORT;
    else if (a === '--name' && argv[i + 1]) opts.name = argv[++i];
    else if (a === '--code' && argv[i + 1]) opts.code = argv[++i].toUpperCase();
    else if (a === '--no-open' || a === '--no-browser') opts.open = false;
    else if (a === '--help' || a === '-h') opts.help = true;
  }
  return opts;
}

function printHelp() {
  console.log([
    'LumaLink · PC 端服务 v' + VERSION,
    '',
    '用法: node server.js [选项]',
    '  --dir <目录>    收到的文件保存到哪（默认：脚本同级的「收到的文件」）',
    '  --port <端口>   起始端口，默认 8989，被占用自动 +1 顺延',
    '  --name <名称>   显示给手机/电视的设备名（默认：本机计算机名）',
    '  --code <连接码> 固定连接码（默认每次随机 4 位）',
    '  --no-open       启动后不自动打开浏览器',
    '  --help          显示帮助',
  ].join('\n'));
}

// ---------------------------------------------------------------------------
// 与 Java 核心层逐字节对齐的工具函数
// ---------------------------------------------------------------------------
function md5hex(s) {
  return crypto.createHash('md5').update(Buffer.from(s, 'utf8')).digest('hex');
}

function randomCode(len) {
  const bytes = crypto.randomBytes(len);
  let out = '';
  for (let i = 0; i < len; i++) out += CODE_ALPHABET[bytes[i] % CODE_ALPHABET.length];
  return out;
}

function sanitizeName(raw, fallback) {
  const fb = (fallback === null || fallback === undefined || fallback === '') ? 'file' : fallback;
  let s = raw === null || raw === undefined ? '' : String(raw);
  const slash = Math.max(s.lastIndexOf('/'), s.lastIndexOf('\\'));
  if (slash >= 0) s = s.substring(slash + 1);
  let out = '';
  for (let i = 0; i < s.length; i++) {
    const c = s.charCodeAt(i);
    if (c < 0x20 || c === 0x7f || c === 60 || c === 62 || c === 58 || c === 34 || c === 124 || c === 63 || c === 42) out += '_';
    else out += s[i];
  }
  s = out;
  let a = 0, b = s.length;
  while (a < b && (s[a] === ' ' || s[a] === '.')) a++;
  while (b > a && (s[b - 1] === ' ' || s[b - 1] === '.')) b--;
  s = s.substring(a, b);
  if (s.length === 0) return fb;

  const upper = s.toUpperCase();
  const dot0 = upper.indexOf('.');
  const stem = dot0 >= 0 ? upper.substring(0, dot0) : upper;
  if (isReserved(stem)) s = '_' + s;

  const MAX_BYTES = 180;
  if (Buffer.byteLength(s, 'utf8') > MAX_BYTES) {
    let ext = '';
    const d = s.lastIndexOf('.');
    if (d > 0 && s.length - d <= 12) ext = s.substring(d);
    let base = s.substring(0, s.length - ext.length);
    while (base.length > 0 && Buffer.byteLength(base + ext, 'utf8') > MAX_BYTES) base = base.substring(0, base.length - 1);
    if (base.length > 0 && /[\uD800-\uDBFF]/.test(base[base.length - 1])) base = base.substring(0, base.length - 1);
    s = (base.length === 0 ? 'file' : base) + ext;
  }
  return s;
}

function isReserved(stemUpper) {
  if (stemUpper === 'CON' || stemUpper === 'PRN' || stemUpper === 'AUX' || stemUpper === 'NUL') return true;
  if (stemUpper.length === 4 && (stemUpper.startsWith('COM') || stemUpper.startsWith('LPT'))) {
    const d = stemUpper[3];
    return d >= '1' && d <= '9';
  }
  return false;
}

const KIND_VIDEO = ['mp4', 'mkv', 'avi', 'mov', 'wmv', 'flv', 'ts', 'm4v', 'webm', 'rmvb', 'mpg', 'mpeg', '3gp'];
const KIND_IMAGE = ['jpg', 'jpeg', 'png', 'gif', 'webp', 'bmp', 'heic'];
const KIND_AUDIO = ['mp3', 'flac', 'wav', 'aac', 'm4a', 'ogg', 'ape'];
const KIND_ARCHIVE = ['zip', 'rar', '7z', 'tar', 'gz', 'apks', 'xapk'];
const KIND_DOC = ['pdf', 'txt', 'doc', 'docx', 'xls', 'xlsx', 'ppt', 'pptx', 'epub'];

function kindOf(name) {
  const dot = name.lastIndexOf('.');
  const ext = dot < 0 ? '' : name.substring(dot + 1).toLowerCase();
  if (ext === 'apk') return 'apk';
  if (KIND_VIDEO.indexOf(ext) >= 0) return 'video';
  if (KIND_IMAGE.indexOf(ext) >= 0) return 'image';
  if (KIND_AUDIO.indexOf(ext) >= 0) return 'audio';
  if (KIND_ARCHIVE.indexOf(ext) >= 0) return 'archive';
  if (KIND_DOC.indexOf(ext) >= 0) return 'doc';
  return 'file';
}

function rfc5987(s) {
  const bytes = Buffer.from(s, 'utf8');
  let out = '';
  for (let i = 0; i < bytes.length; i++) {
    const b = bytes[i];
    if ((b >= 0x61 && b <= 0x7a) || (b >= 0x41 && b <= 0x5a) || (b >= 0x30 && b <= 0x39) || b === 0x2d || b === 0x2e || b === 0x5f || b === 0x7e) {
      out += String.fromCharCode(b);
    } else {
      out += '%' + b.toString(16).toUpperCase().padStart(2, '0');
    }
  }
  return out;
}

function asciiFallback(s) {
  let out = '';
  for (let i = 0; i < s.length; i++) {
    const c = s.charCodeAt(i);
    if (c < 0x20 || c > 0x7e || c === 34 || c === 92 || c === 59) out += '_';
    else out += s[i];
  }
  return out.length === 0 ? 'file' : out;
}

// ---------------------------------------------------------------------------
// 收件箱存储
// ---------------------------------------------------------------------------
function createStore(root, onChange) {
  fs.mkdirSync(root, { recursive: true });

  function list() {
    let names;
    try { names = fs.readdirSync(root); } catch (e) { return []; }
    const out = [];
    for (const n of names) {
      if (n.startsWith('.') || n.endsWith('.part')) continue;
      let st;
      try { st = fs.statSync(path.join(root, n)); } catch (e) { continue; }
      if (!st.isFile()) continue;
      out.push({ id: md5hex(n), name: n, size: st.size, mtime: Math.round(st.mtimeMs) });
    }
    out.sort((a, b) => (b.mtime - a.mtime) || (a.name < b.name ? -1 : a.name > b.name ? 1 : 0));
    return out;
  }

  function find(id) {
    if (!id || !/^[0-9a-f]{32}$/.test(id)) return null;
    const all = list();
    for (const f of all) if (f.id === id) return f;
    return null;
  }

  function uniqueName(name) {
    if (!fs.existsSync(path.join(root, name))) return name;
    let base = name, ext = '';
    const dot = name.lastIndexOf('.');
    if (dot > 0) { base = name.substring(0, dot); ext = name.substring(dot); }
    for (let i = 1; i < 10000; i++) {
      const cand = base + ' (' + i + ')' + ext;
      if (!fs.existsSync(path.join(root, cand))) return cand;
    }
    return base + ' (' + Date.now() + ')' + ext;
  }

  return { root, list, find, uniqueName };
}

function fileJson(f) {
  return { id: f.id, name: f.name, size: f.size, mtime: f.mtime, kind: kindOf(f.name) };
}

// ---------------------------------------------------------------------------
// HTTP 服务
// ---------------------------------------------------------------------------
function lanUrls(port, token) {
  const urls = [];
  const ifaces = os.networkInterfaces();
  const preferred = [];
  const others = [];
  for (const name of Object.keys(ifaces)) {
    for (const item of ifaces[name] || []) {
      if (item.family !== 'IPv4' || item.internal || item.address.startsWith('169.254.')) continue;
      const url = 'http://' + item.address + ':' + port + '/?k=' + token;
      if (/^(wlan|wi-?fi|en|eth|ethernet|无线|以太网)/i.test(name)) preferred.push({ name, url });
      else others.push({ name, url });
    }
  }
  for (const x of preferred.concat(others)) urls.push(x);
  return urls;
}

function createHandler(store, meta, statics) {
  const token = meta.token;

  function authorized(req, params) {
    if (!token) return true;
    if (params.get('k') === token) return true;
    if (req.headers['x-code'] === token) return true;
    const cookie = req.headers['cookie'];
    if (cookie) {
      const parts = cookie.split(';');
      for (const p of parts) {
        const t = p.trim();
        if (t.startsWith('kc=') && t.substring(3).trim() === token) return true;
      }
    }
    return false;
  }

  function send(res, status, headers, body, method) {
    const h = Object.assign({}, headers);
    const buf = body === undefined || body === null ? Buffer.alloc(0) : (Buffer.isBuffer(body) ? body : Buffer.from(String(body), 'utf8'));
    h['Content-Length'] = String(buf.length);
    h['Connection'] = 'close';
    if (!h['Cache-Control']) h['Cache-Control'] = 'no-store';
    h['X-Content-Type-Options'] = 'nosniff';
    res.writeHead(status, h);
    if (method === 'HEAD' || status === 204) res.end();
    else res.end(buf);
  }

  function sendJson(res, status, obj, method, extraHeaders) {
    send(res, status, Object.assign({ 'Content-Type': 'application/json; charset=utf-8' }, extraHeaders || {}), JSON.stringify(obj), method);
  }

  function sendErr(res, status, code, method, extraHeaders) {
    sendJson(res, status, { ok: false, error: code }, method, extraHeaders);
  }

  function rangeError(res, size, method) {
    sendErr(res, 416, 'range_not_satisfiable', method, { 'Content-Range': 'bytes */' + size });
  }

  function handleDownload(req, res, params) {
    const method = req.method;
    const f = store.find(params.get('id'));
    if (!f) return sendErr(res, 404, 'not_found', method);
    const file = path.join(store.root, f.name);
    let size;
    try { size = fs.statSync(file).size; } catch (e) { return sendErr(res, 404, 'not_found', method); }

    let start = 0, end = size - 1, status = 200;
    const range = req.headers['range'];
    if (range && range.length > 0) {
      if (!range.startsWith('bytes=')) return rangeError(res, size, method);
      let spec = range.substring(6).trim();
      const comma = spec.indexOf(',');
      if (comma >= 0) spec = spec.substring(0, comma).trim();
      const dash = spec.indexOf('-');
      if (dash < 0) return rangeError(res, size, method);
      const a = spec.substring(0, dash).trim();
      const b = spec.substring(dash + 1).trim();
      if (size === 0) return rangeError(res, size, method);
      if (!/^\d*$/.test(a) || !/^\d*$/.test(b)) return rangeError(res, size, method);
      if (a.length === 0) {
        if (b.length === 0) return rangeError(res, size, method);
        const n = parseInt(b, 10);
        if (!(n > 0)) return rangeError(res, size, method);
        start = Math.max(0, size - n);
      } else {
        start = parseInt(a, 10);
        end = b.length === 0 ? size - 1 : Math.min(parseInt(b, 10), size - 1);
      }
      if (start < 0 || start > end || start >= size) return rangeError(res, size, method);
      status = 206;
    }

    const headers = {
      'Content-Type': 'application/octet-stream',
      'Content-Disposition': 'attachment; filename="' + asciiFallback(f.name) + '"; filename*=UTF-8\'\'' + rfc5987(f.name),
      'Accept-Ranges': 'bytes',
      'Cache-Control': 'no-store',
      'X-Content-Type-Options': 'nosniff',
      'Connection': 'close',
    };
    const len = size === 0 ? 0 : end - start + 1;
    headers['Content-Length'] = String(len);
    if (status === 206) headers['Content-Range'] = 'bytes ' + start + '-' + end + '/' + size;
    res.writeHead(status, headers);
    if (method === 'HEAD' || len === 0) { res.end(); return; }
    const rs = fs.createReadStream(file, { start, end });
    rs.on('error', () => { try { res.destroy(); } catch (e) {} });
    rs.pipe(res);
  }

  function handleUpload(req, res, params) {
    const method = req.method;
    const nameParam = params.get('name');
    if (nameParam === null || nameParam.trim().length === 0) return sendErr(res, 400, 'missing_name', method);
    const clHeader = req.headers['content-length'];
    const declared = clHeader === undefined ? -1 : parseInt(clHeader, 10);
    if (declared > MAX_UPLOAD_BYTES) { req.resume(); return sendErr(res, 413, 'file_too_large', method); }

    const safe = sanitizeName(nameParam, 'file');
    const tmp = path.join(store.root, '.upload-' + Date.now() + '-' + Math.floor(Math.random() * 1e9) + '.part');
    const ws = fs.createWriteStream(tmp);
    let total = 0;
    let finished = false;

    function cleanup() {
      try { ws.destroy(); } catch (e) {}
      fs.unlink(tmp, () => {});
    }
    function fail() {
      if (finished) return;
      finished = true;
      cleanup();
      if (!res.headersSent && !res.writableEnded && !req.destroyed) {
        try { sendErr(res, 400, 'upload_failed', method); } catch (e) {}
      }
    }
    req.on('data', (chunk) => { total += chunk.length; });
    req.on('error', fail);
    req.on('aborted', fail);
    ws.on('error', fail);
    req.pipe(ws);

    ws.on('finish', () => {
      if (finished) return;
      if (declared >= 0 && total !== declared) { fail(); return; }
      let finalName = store.uniqueName(safe);
      try {
        fs.renameSync(tmp, path.join(store.root, finalName));
      } catch (e) {
        try {
          finalName = store.uniqueName(finalName);
          fs.renameSync(tmp, path.join(store.root, finalName));
        } catch (e2) { fail(); return; }
      }
      finished = true;
      const st = fs.statSync(path.join(store.root, finalName));
      const f = { id: md5hex(finalName), name: finalName, size: st.size, mtime: Math.round(st.mtimeMs) };
      if (store.onChange) store.onChange(f);
      try {
        sendJson(res, 200, { ok: true, file: fileJson(f) }, method);
      } catch (e) {}
    });
    ws.on('close', () => {
      if (!finished) {
        // 流在结束前被关闭（客户端断开）→ 清理半成品
        clearTimeout(timer);
        cleanup();
      }
    });
    // 兜底：若 60 秒后既没 finish 也没 close 的异常状态，视为失败（正常长传不会触发，因为 data 事件会持续刷新）
    const timer = setTimeout(() => { if (!finished && total === 0) fail(); }, 65000);
    timer.unref && timer.unref();
  }

  return function handler(req, res) {
    let parsed;
    try {
      parsed = new URL(req.url, 'http://localhost');
    } catch (e) {
      return sendErr(res, 400, 'bad_request', req.method);
    }
    let pathname;
    try { pathname = decodeURIComponent(parsed.pathname); } catch (e) { pathname = parsed.pathname; }
    const params = parsed.searchParams;
    const method = req.method;

    if (pathname === '/' || pathname === '/index.html') {
      if (method !== 'GET' && method !== 'HEAD') return sendErr(res, 405, 'method_not_allowed', method);
      return send(res, 200, { 'Content-Type': 'text/html; charset=utf-8' }, statics.index, method);
    }
    if (pathname === '/qr.js') {
      if (method !== 'GET' && method !== 'HEAD') return sendErr(res, 405, 'method_not_allowed', method);
      return send(res, 200, { 'Content-Type': 'application/javascript; charset=utf-8' }, statics.qr, method);
    }
    if (pathname === '/favicon.ico') { res.writeHead(204, { 'Content-Length': '0', 'Connection': 'close' }); res.end(); return; }

    if (!pathname.startsWith('/api/')) return sendErr(res, 404, 'not_found', method);
    if (!authorized(req, params)) { req.resume(); return sendErr(res, 401, 'auth_required', method); }

    if (pathname === '/api/info') {
      if (method !== 'GET' && method !== 'HEAD') return sendErr(res, 405, 'method_not_allowed', method);
      return sendJson(res, 200, { ok: true, name: meta.name, platform: meta.platform, version: VERSION }, method);
    }
    if (pathname === '/api/files') {
      if (method !== 'GET' && method !== 'HEAD') return sendErr(res, 405, 'method_not_allowed', method);
      return sendJson(res, 200, { ok: true, files: store.list().map(fileJson) }, method);
    }
    if (pathname === '/api/upload') {
      if (method !== 'POST') { req.resume(); return sendErr(res, 405, 'method_not_allowed', method); }
      return handleUpload(req, res, params);
    }
    if (pathname === '/api/download') {
      if (method !== 'GET' && method !== 'HEAD') { req.resume(); return sendErr(res, 405, 'method_not_allowed', method); }
      return handleDownload(req, res, params);
    }
    if (pathname === '/api/delete') {
      if (method !== 'POST') { req.resume(); return sendErr(res, 405, 'method_not_allowed', method); }
      req.resume();
      const id = params.get('id');
      if (id === null || id.length === 0) return sendErr(res, 400, 'missing_id', method);
      const f = store.find(id);
      if (!f) return sendErr(res, 404, 'not_found', method);
      try {
        fs.unlinkSync(path.join(store.root, f.name));
      } catch (e) {
        return sendErr(res, 404, 'not_found', method);
      }
      if (store.onChange) store.onChange(f);
      return sendJson(res, 200, { ok: true }, method);
    }
    req.resume();
    return sendErr(res, 404, 'not_found', method);
  };
}

// ---------------------------------------------------------------------------
// 启动
// ---------------------------------------------------------------------------
function openBrowser(url) {
  try {
    if (process.platform === 'win32') {
      spawn('cmd', ['/c', 'start', '', url], { detached: true, stdio: 'ignore', windowsHide: true }).unref();
    } else if (process.platform === 'darwin') {
      spawn('open', [url], { detached: true, stdio: 'ignore' }).unref();
    } else {
      spawn('xdg-open', [url], { detached: true, stdio: 'ignore' }).unref();
    }
  } catch (e) { /* 打不开浏览器不影响服务 */ }
}

function main() {
  const opts = parseArgs(process.argv.slice(2));
  if (opts.help) { printHelp(); return; }

  const webDir = path.join(__dirname, 'web');
  let statics;
  try {
    statics = {
      index: fs.readFileSync(path.join(webDir, 'index.html')),
      qr: fs.readFileSync(path.join(webDir, 'qr.js')),
    };
  } catch (e) {
    console.error('找不到 web/index.html 或 web/qr.js，请确认它们与 server.js 在同一目录结构下：' + webDir);
    process.exit(1);
  }

  const token = opts.code || randomCode(4);
  const root = path.resolve(opts.dir);
  const store = createStore(root, null);
  const meta = { name: opts.name, platform: 'pc', token };
  const handler = createHandler(store, meta, statics);
  const server = http.createServer(handler);
  server.on('clientError', (err, socket) => {
    try { socket.end('HTTP/1.1 400 Bad Request\r\nConnection: close\r\n\r\n'); } catch (e) {}
  });

  let port = opts.port;
  let attempts = 0;
  server.on('error', (err) => {
    if (err.code === 'EADDRINUSE' && attempts < PORT_TRIES - 1) {
      attempts++;
      port = opts.port + attempts;
      server.listen(port, '0.0.0.0');
    } else {
      console.error('启动失败: ' + err.message);
      process.exit(1);
    }
  });
  server.on('listening', () => {
    const urls = lanUrls(port, token);
    const local = 'http://127.0.0.1:' + port + '/?k=' + token;
    const line = '='.repeat(58);
    console.log(line);
    console.log('  ' + APP_NAME + ' · PC 端  v' + VERSION);
    console.log('-'.repeat(58));
    console.log('  设备名称 : ' + opts.name);
    console.log('  保存目录 : ' + root);
    if (urls.length > 0) {
      for (const u of urls) console.log('  访问地址 : ' + u.url + '   (' + u.name + ')');
    } else {
      console.log('  访问地址 : 未检测到局域网 IPv4，请检查电脑是否已连接 Wi-Fi / 网线');
    }
    console.log('  连接码   : ' + token + '   （浏览器只输 http://IP:' + port + ' 时会要求填写）');
    console.log('-'.repeat(58));
    console.log('  电脑/手机浏览器打开上面地址即可上传、下载；');
    console.log('  手机也可扫页面右上角「扫码打开」里的二维码。');
    console.log('  按 Ctrl+C 停止服务。');
    console.log(line);
    if (opts.open) openBrowser(local);
  });

  process.on('SIGINT', () => { console.log('\n已停止。'); process.exit(0); });
  process.on('SIGTERM', () => { process.exit(0); });
  server.listen(port, '0.0.0.0');
}

if (require.main === module) {
  main();
} else {
  module.exports = { sanitizeName, kindOf, md5hex, rfc5987, asciiFallback, createStore };
}