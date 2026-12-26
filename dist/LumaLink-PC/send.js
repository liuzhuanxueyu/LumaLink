#!/usr/bin/env node
/**
 * LumaLink · 命令行发送工具（把电脑上的文件推到电视或另一台电脑的“LumaLink”服务）
 *
 * 用法:
 *   node send.js <目标地址> <文件或目录...> [--code XXXX]
 * 目标地址示例:
 *   http://192.168.1.101:8989/?k=AB12      （从电视/电脑屏幕上的地址复制，已含连接码）
 *   http://192.168.1.101:8989 --code AB12  （或者用 --code 指定连接码）
 */
'use strict';

const http = require('http');
const fs = require('fs');
const path = require('path');

function usage(msg) {
  if (msg) console.error('错误: ' + msg);
  console.error('用法: node send.js <目标地址> <文件或目录...> [--code XXXX]');
  console.error('示例: node send.js "http://192.168.1.101:8989/?k=AB12" D:\\Videos\\movie.mp4');
  process.exit(1);
}

function parse(argv) {
  let target = null, code = '', files = [];
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === '--code' && argv[i + 1]) code = argv[++i].toUpperCase();
    else if (!target && /^https?:\/\//i.test(a)) target = a;
    else files.push(a);
  }
  if (!target) usage('缺少目标地址');
  if (files.length === 0) usage('缺少要发送的文件');
  let u;
  try { u = new URL(target); } catch (e) { usage('目标地址格式不对'); }
  const k = u.searchParams.get('k');
  if (k) code = k;
  if (!code) usage('目标地址里没有 k= 连接码，请加 --code XXXX');
  const base = { hostname: u.hostname, port: u.port ? parseInt(u.port, 10) : 80 };
  return { base, code, files };
}

function request(base, method, pathname, headers, body, cb) {
  const req = http.request({ hostname: base.hostname, port: base.port, method, path: pathname, headers }, (res) => {
    const chunks = [];
    res.on('data', (c) => chunks.push(c));
    res.on('end', () => {
      let js = null;
      try { js = JSON.parse(Buffer.concat(chunks).toString('utf8')); } catch (e) {}
      cb(null, res.statusCode, js);
    });
  });
  req.on('error', (err) => cb(err));
  req.setTimeout(30000, () => req.destroy(new Error('请求超时')));
  if (body !== undefined && body !== null) {
    if (Buffer.isBuffer(body)) req.end(body);
    else if (typeof body.pipe === 'function') body.pipe(req);
    else req.end(body);
  } else req.end();
  return req;
}

function getInfo(base, code, cb) {
  request(base, 'GET', '/api/info?k=' + encodeURIComponent(code), {}, null, cb);
}

function collectFiles(input, out) {
  let st;
  try { st = fs.statSync(input); } catch (e) { throw new Error('找不到: ' + input); }
  if (st.isDirectory()) {
    for (const n of fs.readdirSync(input)) collectFiles(path.join(input, n), out);
  } else if (st.isFile()) {
    out.push({ path: input, name: path.basename(input), size: st.size });
  }
}

function fmtSize(n) {
  if (n < 1024) return n + ' B';
  const u = ['KB', 'MB', 'GB', 'TB'];
  let i = -1;
  do { n /= 1024; i++; } while (n >= 1024 && i < u.length - 1);
  return (n >= 100 ? n.toFixed(0) : n.toFixed(1)) + ' ' + u[i];
}

function uploadOne(base, code, item, cb) {
  const q = 'k=' + encodeURIComponent(code) + '&name=' + encodeURIComponent(item.name);
  const started = Date.now();
  let sent = 0;
  let lastPrint = 0;
  const req = http.request({
    hostname: base.hostname,
    port: base.port,
    method: 'POST',
    path: '/api/upload?' + q,
    headers: { 'Content-Type': 'application/octet-stream', 'Content-Length': item.size },
  }, (res) => {
    const chunks = [];
    res.on('data', (c) => chunks.push(c));
    res.on('end', () => {
      let js = null;
      try { js = JSON.parse(Buffer.concat(chunks).toString('utf8')); } catch (e) {}
      process.stdout.write('\r' + ' '.repeat(78) + '\r');
      cb(null, res.statusCode, js);
    });
  });
  req.on('error', (err) => { process.stdout.write('\n'); cb(err); });
  if (item.size === 0) { req.end(); return; }
  const rs = fs.createReadStream(item.path, { highWaterMark: 256 * 1024 });
  rs.on('data', (chunk) => {
    sent += chunk.length;
    const now = Date.now();
    if (now - lastPrint > 150 || sent === item.size) {
      lastPrint = now;
      const pct = item.size > 0 ? Math.floor(sent * 100 / item.size) : 100;
      const sec = Math.max(0.001, (now - started) / 1000);
      process.stdout.write('\r  ' + pct + '%  ' + fmtSize(sent) + '/' + fmtSize(item.size) + '  ' + fmtSize(sent / sec) + '/s   ');
    }
  });
  rs.on('error', (err) => { req.destroy(err); });
  rs.pipe(req);
}

function main() {
  const opts = parse(process.argv.slice(2));
  const items = [];
  try {
    for (const f of opts.files) collectFiles(f, items);
  } catch (e) { usage(e.message); }
  if (items.length === 0) usage('没有可发送的文件');

  getInfo(opts.base, opts.code, (err, status, info) => {
    if (err) { console.error('连接失败: ' + err.message); process.exit(1); }
    if (status === 401) { console.error('连接码不正确（看设备屏幕上的连接码）'); process.exit(1); }
    if (status !== 200 || !info || !info.ok) { console.error('目标不是LumaLink服务或返回异常: HTTP ' + status); process.exit(1); }
    console.log('目标设备: ' + info.name + '  (' + info.platform + ' · v' + info.version + ')');
    console.log('待发送 ' + items.length + ' 个文件，共 ' + fmtSize(items.reduce((a, b) => a + b.size, 0)));
    let idx = 0, okCount = 0, failed = 0;
    const next = () => {
      if (idx >= items.length) {
        console.log('\n完成: 成功 ' + okCount + ' 个，失败 ' + failed + ' 个');
        process.exit(failed > 0 ? 2 : 0);
      }
      const item = items[idx++];
      console.log('\n[' + idx + '/' + items.length + '] ' + item.name + '  (' + fmtSize(item.size) + ')');
      uploadOne(opts.base, opts.code, item, (e, st, js) => {
        if (e) { console.log('  失败: ' + e.message); failed++; }
        else if (st === 200 && js && js.ok) {
          okCount++;
          const saved = js.file && js.file.name;
          console.log('  已保存为: ' + (saved === item.name ? saved : saved + '  （重名自动改名）'));
        } else {
          failed++;
          console.log('  失败: HTTP ' + st + ' ' + (js && js.error ? js.error : ''));
        }
        next();
      });
    };
    next();
  });
}

main();