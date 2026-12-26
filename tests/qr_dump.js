// 把 shared/web/qr.js 生成的二维码矩阵以文本格式输出，交给 QrCheck.java 用 ZXing 解码验证
'use strict';
const QR = require('../shared/web/qr.js');

const samples = [
  'http://192.168.1.101:8989/?k=AB12',
  'http://10.0.0.5:8989/?k=7K2M',
  'http://172.16.254.1:8989/?k=ZZZZ',
  'http://[fe80::1]/',
  '你好，LumaLink',
  'http://192.168.100.200:8989/?k=WXYZ&from=phone&note=' + encodeURIComponent('客厅电视 传输测试'),
  'A'.repeat(120),
  'B'.repeat(170),
  'C'.repeat(212),
];

for (const text of samples) {
  const m = QR.encode(text);
  const b64 = Buffer.from(text, 'utf8').toString('base64');
  process.stdout.write(b64 + ' ' + m.length + '\n');
  for (let y = 0; y < m.length; y++) {
    let row = '';
    for (let x = 0; x < m.length; x++) row += m[y][x] ? '1' : '0';
    process.stdout.write(row + '\n');
  }
}
process.stdout.write('END\n');