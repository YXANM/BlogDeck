/**
 * GitHub Pages 项目站挂在子路径下（https://yxanm.github.io/BlogDeck/），
 * 所以站内绝对路径一律经由此函数加 base 前缀，避免 /docs 这类链接打到域根。
 */
const RAW_BASE = import.meta.env.BASE_URL; // '/' 或 '/BlogDeck/'
export const BASE_PATH = RAW_BASE.replace(/\/$/, '');

export function href(path: string): string {
  // 外链、协议相对地址、纯锚点、相对路径：原样返回
  if (!path.startsWith('/') || path.startsWith('//')) return path;
  return BASE_PATH + path;
}
