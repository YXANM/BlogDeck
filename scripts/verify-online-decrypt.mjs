// 一次性校验脚本：抓线上加密文章页，用页里内嵌的密文 + 口令解密，验证线上产物可解
// 用法：node verify-online-decrypt.mjs <文章 URL> <口令>
import { webcrypto } from 'node:crypto';

const url = process.argv[2];
const password = process.argv[3];

if (!url || !password) {
  console.error('用法：node verify-online-decrypt.mjs <文章 URL> <口令>');
  process.exit(1);
}

const html = await (await fetch(url)).text();
const m = html.match(/const ciphertext = "([A-Za-z0-9+/=]+)"/);
if (!m) {
  console.log('线上页面里没找到密文变量');
  process.exit(1);
}
const raw = Buffer.from(m[1], 'base64');
const salt = raw.subarray(0, 16);
const iv = raw.subarray(16, 28);
const data = raw.subarray(28);

const base = await webcrypto.subtle.importKey('raw', new TextEncoder().encode(password), 'PBKDF2', false, ['deriveKey']);
const key = await webcrypto.subtle.deriveKey(
  { name: 'PBKDF2', salt, iterations: 100000, hash: 'SHA-256' },
  base,
  { name: 'AES-GCM', length: 256 },
  false,
  ['decrypt'],
);
const plain = await webcrypto.subtle.decrypt({ name: 'AES-GCM', iv }, key, data);
console.log('解密成功，明文 HTML：');
console.log(new TextDecoder().decode(plain));
