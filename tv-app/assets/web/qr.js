/*
 * LumaLink · 纯 JS 二维码编码器（零依赖，ES5）
 * Byte 模式，纠错等级 M，版本 1-10 自动选择，8 种掩码按惩罚分自动择优。
 * 用法：
 *   LumaQR.encode(text)            -> 二维布尔数组（true=深色模块，不含静区）
 *   LumaQR.draw(canvas, text, cssPx) -> 把二维码画进 canvas（含 4 模块白色静区）
 */
(function (global) {
  'use strict';

  // ---------------- GF(256) 与 Reed-Solomon ----------------
  var EXP = new Array(512);
  var LOG = new Array(256);
  (function () {
    var x = 1;
    for (var i = 0; i < 255; i++) {
      EXP[i] = x;
      LOG[x] = i;
      x <<= 1;
      if (x & 0x100) x ^= 0x11d;
    }
    for (var j = 255; j < 512; j++) EXP[j] = EXP[j - 255];
  })();

  function gfMul(a, b) {
    if (a === 0 || b === 0) return 0;
    return EXP[LOG[a] + LOG[b]];
  }

  function rsGenerator(deg) {
    var poly = [1];
    for (var i = 0; i < deg; i++) {
      var next = new Array(poly.length + 1);
      for (var k = 0; k < next.length; k++) next[k] = 0;
      for (var j = 0; j < poly.length; j++) {
        next[j] ^= poly[j];
        next[j + 1] ^= gfMul(poly[j], EXP[i]);
      }
      poly = next;
    }
    return poly;
  }

  function rsRemainder(data, ecLen) {
    var gen = rsGenerator(ecLen);
    var rem = new Array(ecLen);
    for (var i = 0; i < ecLen; i++) rem[i] = 0;
    for (var d = 0; d < data.length; d++) {
      var factor = data[d] ^ rem[0];
      for (var k = 0; k < ecLen - 1; k++) rem[k] = rem[k + 1];
      rem[ecLen - 1] = 0;
      if (factor !== 0) {
        for (var j = 0; j < ecLen; j++) rem[j] ^= gfMul(gen[j + 1], factor);
      }
    }
    return rem;
  }

  // ---------------- 版本参数（纠错等级 M） ----------------
  // 每项: [块数, 每块总码字, 每块数据码字]
  var BLOCKS_M = {
    1: [[1, 26, 16]],
    2: [[1, 44, 28]],
    3: [[1, 70, 44]],
    4: [[2, 50, 32]],
    5: [[2, 67, 43]],
    6: [[4, 43, 27]],
    7: [[4, 49, 31]],
    8: [[2, 60, 38], [2, 61, 39]],
    9: [[3, 58, 36], [2, 59, 37]],
    10: [[4, 69, 43], [1, 70, 44]]
  };
  var ALIGN_POS = {
    1: [], 2: [6, 18], 3: [6, 22], 4: [6, 26], 5: [6, 30],
    6: [6, 34], 7: [6, 22, 38], 8: [6, 24, 42], 9: [6, 26, 46], 10: [6, 28, 50]
  };
  var MAX_VERSION = 10;

  function totalDataCw(ver) {
    var spec = BLOCKS_M[ver];
    var t = 0;
    for (var i = 0; i < spec.length; i++) t += spec[i][0] * spec[i][2];
    return t;
  }

  function utf8Bytes(str) {
    var out = [];
    for (var i = 0; i < str.length; i++) {
      var c = str.charCodeAt(i);
      if (c < 0x80) {
        out.push(c);
      } else if (c < 0x800) {
        out.push(0xc0 | (c >> 6), 0x80 | (c & 63));
      } else if (c >= 0xd800 && c <= 0xdbff && i + 1 < str.length) {
        var c2 = str.charCodeAt(i + 1);
        var cp = 0x10000 + ((c - 0xd800) << 10) + (c2 - 0xdc00);
        out.push(0xf0 | (cp >> 18), 0x80 | ((cp >> 12) & 63), 0x80 | ((cp >> 6) & 63), 0x80 | (cp & 63));
        i++;
      } else {
        out.push(0xe0 | (c >> 12), 0x80 | ((c >> 6) & 63), 0x80 | (c & 63));
      }
    }
    return out;
  }

  function buildDataCodewords(ver, bytes) {
    var bits = [];
    function push(val, len) {
      for (var i = len - 1; i >= 0; i--) bits.push((val >>> i) & 1);
    }
    push(4, 4); // Byte 模式指示符 0100
    push(bytes.length, ver <= 9 ? 8 : 16);
    for (var i = 0; i < bytes.length; i++) push(bytes[i], 8);
    var capBits = totalDataCw(ver) * 8;
    var term = Math.min(4, capBits - bits.length);
    push(0, term);
    while (bits.length % 8 !== 0) bits.push(0);
    var cw = [];
    for (var i2 = 0; i2 < bits.length; i2 += 8) {
      var b = 0;
      for (var j = 0; j < 8; j++) b = (b << 1) | bits[i2 + j];
      cw.push(b);
    }
    var pads = [0xec, 0x11];
    var pi = 0;
    while (cw.length < capBits / 8) {
      cw.push(pads[pi & 1]);
      pi++;
    }
    return cw;
  }

  function interleave(ver, dataCw) {
    var spec = BLOCKS_M[ver];
    var blocks = [], ecBlocks = [], idx = 0, maxData = 0, maxEc = 0;
    for (var s = 0; s < spec.length; s++) {
      var count = spec[s][0], total = spec[s][1], dlen = spec[s][2], ecLen = total - dlen;
      for (var c = 0; c < count; c++) {
        var d = dataCw.slice(idx, idx + dlen);
        idx += dlen;
        blocks.push(d);
        ecBlocks.push(rsRemainder(d, ecLen));
        if (dlen > maxData) maxData = dlen;
        if (ecLen > maxEc) maxEc = ecLen;
      }
    }
    var all = [];
    for (var i = 0; i < maxData; i++)
      for (var b = 0; b < blocks.length; b++)
        if (i < blocks[b].length) all.push(blocks[b][i]);
    for (var i2 = 0; i2 < maxEc; i2++)
      for (var b2 = 0; b2 < ecBlocks.length; b2++)
        if (i2 < ecBlocks[b2].length) all.push(ecBlocks[b2][i2]);
    return all;
  }

  // ---------------- 掩码与惩罚分 ----------------
  function maskBit(m, r, c) {
    switch (m) {
      case 0: return (r + c) % 2 === 0;
      case 1: return r % 2 === 0;
      case 2: return c % 3 === 0;
      case 3: return (r + c) % 3 === 0;
      case 4: return (Math.floor(c / 3) + Math.floor(r / 2)) % 2 === 0;
      case 5: return (c * r) % 2 + (c * r) % 3 === 0;
      case 6: return ((c * r) % 2 + (c * r) % 3) % 2 === 0;
      case 7: return ((c + r) % 2 + (c * r) % 3) % 2 === 0;
    }
    return false;
  }

  function penalty(modules) {
    var n = modules.length, score = 0, dark = 0, x, y, run, prev, v;
    // 规则 1：行/列连续同色 >= 5
    for (var pass = 0; pass < 2; pass++) {
      for (var a = 0; a < n; a++) {
        run = 0; prev = null;
        for (var b = 0; b < n; b++) {
          v = pass === 0 ? modules[a][b] : modules[b][a];
          if (v === prev) {
            run++;
            if (run === 5) score += 3;
            else if (run > 5) score += 1;
          } else {
            prev = v; run = 1;
          }
        }
      }
    }
    // 规则 2：2x2 同色块
    for (y = 0; y < n - 1; y++) {
      for (x = 0; x < n - 1; x++) {
        v = modules[y][x];
        if (v === modules[y][x + 1] && v === modules[y + 1][x] && v === modules[y + 1][x + 1]) score += 3;
      }
    }
    // 规则 3：类似定位符的 1:1:3:1:1 图案
    var P1 = [true, false, true, true, true, false, true, false, false, false, false];
    var P2 = [false, false, false, false, true, false, true, true, true, false, true];
    for (var a2 = 0; a2 < n; a2++) {
      for (var b2 = 0; b2 <= n - 11; b2++) {
        var m1 = true, m2 = true, m3 = true, m4 = true;
        for (var k = 0; k < 11; k++) {
          var rowV = modules[a2][b2 + k];
          var colV = modules[b2 + k][a2];
          if (rowV !== P1[k]) m1 = false;
          if (rowV !== P2[k]) m2 = false;
          if (colV !== P1[k]) m3 = false;
          if (colV !== P2[k]) m4 = false;
          if (!m1 && !m2 && !m3 && !m4) break;
        }
        if (m1) score += 40;
        if (m2) score += 40;
        if (m3) score += 40;
        if (m4) score += 40;
      }
    }
    // 规则 4：深色比例偏离 50%
    for (y = 0; y < n; y++) for (x = 0; x < n; x++) if (modules[y][x]) dark++;
    var total = n * n;
    var k2 = Math.floor(Math.abs(dark * 20 - total * 10) / total);
    score += k2 * 10;
    return score;
  }

  // ---------------- 矩阵构建 ----------------
  function buildMatrix(ver, allCodewords, mask) {
    var size = 17 + ver * 4;
    var modules = [], isFunc = [];
    for (var r = 0; r < size; r++) {
      modules.push(new Array(size));
      isFunc.push(new Array(size));
      for (var c = 0; c < size; c++) { modules[r][c] = false; isFunc[r][c] = false; }
    }
    // 统一用（行, 列）写入；函数图形区域同时打上 isFunc 标记
    function setF(row, col, dark) {
      if (row < 0 || col < 0 || row >= size || col >= size) return;
      modules[row][col] = dark;
      isFunc[row][col] = true;
    }

    // 定位时序线
    for (var i = 0; i < size; i++) {
      setF(6, i, i % 2 === 0);
      setF(i, 6, i % 2 === 0);
    }
    // 三个定位符（含分隔白边）：中心 (3,3) (size-4,3) (3,size-4)
    function finder(cy, cx) {
      for (var dy = -4; dy <= 4; dy++) {
        for (var dx = -4; dx <= 4; dx++) {
          var dist = Math.max(Math.abs(dy), Math.abs(dx));
          setF(cy + dy, cx + dx, dist !== 2 && dist !== 4);
        }
      }
    }
    finder(3, 3);
    finder(3, size - 4);
    finder(size - 4, 3);

    // 校正图形
    var pos = ALIGN_POS[ver];
    var last = pos.length - 1;
    for (var ai = 0; ai < pos.length; ai++) {
      for (var aj = 0; aj < pos.length; aj++) {
        if ((ai === 0 && aj === 0) || (ai === 0 && aj === last) || (ai === last && aj === 0)) continue;
        for (var dy2 = -2; dy2 <= 2; dy2++) {
          for (var dx2 = -2; dx2 <= 2; dx2++) {
            var d2 = Math.max(Math.abs(dy2), Math.abs(dx2));
            setF(pos[ai] + dy2, pos[aj] + dx2, d2 !== 1);
          }
        }
      }
    }

    // 版本信息（版本 >= 7）
    if (ver >= 7) {
      var remV = ver;
      for (var vi = 0; vi < 12; vi++) remV = (remV << 1) ^ ((remV >>> 11) * 0x1f25);
      var vbits = (ver << 12) | remV;
      for (var vk = 0; vk < 18; vk++) {
        var vbit = ((vbits >>> vk) & 1) !== 0;
        var a = size - 11 + (vk % 3);
        var b = Math.floor(vk / 3);
        setF(b, a, vbit);
        setF(a, b, vbit);
      }
    }

    // 格式信息（纠错等级 M = 00）
    var data = (0 << 3) | mask;
    var rem = data;
    for (var fi = 0; fi < 10; fi++) rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
    var bits = ((data << 10) | rem) ^ 0x5412;
    function fbit(idx) { return ((bits >>> idx) & 1) !== 0; }
    // 第一份（左上）
    for (var x1 = 0; x1 <= 5; x1++) setF(x1, 8, fbit(x1));
    setF(7, 8, fbit(6));
    setF(8, 8, fbit(7));
    setF(8, 7, fbit(8));
    for (var x2 = 9; x2 < 15; x2++) setF(8, 14 - x2, fbit(x2));
    // 第二份（右上 + 左下）
    for (var x3 = 0; x3 < 8; x3++) setF(8, size - 1 - x3, fbit(x3));
    for (var x4 = 8; x4 < 15; x4++) setF(size - 15 + x4, 8, fbit(x4));
    setF(size - 8, 8, true); // 固定深色模块

    // 数据位按“右两列一组、蛇形上下”填充，跳过所有函数图形
    var bitIdx = 0;
    var totalBits = allCodewords.length * 8;
    for (var right = size - 1; right >= 1; right -= 2) {
      if (right === 6) right = 5;
      for (var vert = 0; vert < size; vert++) {
        for (var j = 0; j < 2; j++) {
          var col = right - j;
          var upward = ((right + 1) & 2) === 0;
          var row = upward ? size - 1 - vert : vert;
          if (!isFunc[row][col]) {
            var dark = false;
            if (bitIdx < totalBits) {
              dark = ((allCodewords[bitIdx >>> 3] >>> (7 - (bitIdx & 7))) & 1) !== 0;
              bitIdx++;
            }
            if (maskBit(mask, row, col)) dark = !dark;
            modules[row][col] = dark;
          }
        }
      }
    }
    return modules;
  }

  function encode(text) {
    var bytes = utf8Bytes(String(text));
    var ver = 0;
    for (var v = 1; v <= MAX_VERSION; v++) {
      if (4 + (v <= 9 ? 8 : 16) + bytes.length * 8 <= totalDataCw(v) * 8) { ver = v; break; }
    }
    if (!ver) throw new Error('QR: 文本过长');
    var dataCw = buildDataCodewords(ver, bytes);
    var all = interleave(ver, dataCw);
    var best = null, bestScore = Infinity;
    for (var m = 0; m < 8; m++) {
      var mat = buildMatrix(ver, all, m);
      var sc = penalty(mat);
      if (sc < bestScore) { bestScore = sc; best = mat; }
    }
    return best;
  }

  function draw(canvas, text, cssSize) {
    var m = encode(text);
    var n = m.length, quiet = 4, total = n + quiet * 2;
    var dpr = (global && global.devicePixelRatio) || 1;
    var px = Math.round(cssSize * dpr);
    canvas.width = px;
    canvas.height = px;
    canvas.style.width = cssSize + 'px';
    canvas.style.height = cssSize + 'px';
    var ctx = canvas.getContext('2d');
    ctx.fillStyle = '#ffffff';
    ctx.fillRect(0, 0, px, px);
    var cell = px / total;
    ctx.fillStyle = '#0b1220';
    for (var y = 0; y < n; y++) {
      for (var x = 0; x < n; x++) {
        if (m[y][x]) {
          ctx.fillRect(Math.floor((x + quiet) * cell), Math.floor((y + quiet) * cell), Math.ceil(cell), Math.ceil(cell));
        }
      }
    }
    return m;
  }

  global.LumaQR = { encode: encode, draw: draw };
  if (typeof module !== 'undefined' && module.exports) module.exports = global.LumaQR;
})(typeof window !== 'undefined' ? window : global);