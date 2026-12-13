// @ts-check
import { defineConfig } from 'astro/config';
import tailwindcss from '@tailwindcss/vite';

/**
 * 部署目标：GitHub Pages 项目站
 *   https://yxanm.github.io/BlogDeck/
 * 项目站的根路径是 /BlogDeck，因此必须设 base，否则 /docs、/shots 都会 404。
 * 换成自定义域名时：site 改成域名、base 改回 '/'，src/lib/site-url.ts 会自动跟随。
 */
const SITE = 'https://yxanm.github.io';
const BASE = '/BlogDeck';

/**
 * 正文 Markdown 里的链接、图片、以及裸 HTML（<figure><img src="/shots/..">）都要补 base 前缀。
 * 这一步放在 remark 阶段处理 mdast，覆盖 link / image / definition / html 四类节点。
 */
function remarkBasePaths(base) {
  const prefix = base.replace(/\/$/, '');
  const attrRe = /(\s(?:href|src))="(\/(?!\/)[^"]*)"/g;

  const fixUrl = (url) => {
    if (typeof url !== 'string') return url;
    if (!url.startsWith('/') || url.startsWith('//')) return url;
    if (url.startsWith(prefix + '/')) return url; // 已经带 base 的不重复加
    return prefix + url;
  };

  return (tree) => {
    const walk = (node) => {
      if (node.type === 'html' && typeof node.value === 'string') {
        node.value = node.value.replace(attrRe, (_m, attr, path) => {
          if (path.startsWith(prefix + '/')) return `${attr}="${path}"`;
          return `${attr}="${prefix}${path}"`;
        });
      }
      if ((node.type === 'link' || node.type === 'image' || node.type === 'definition') && node.url) {
        node.url = fixUrl(node.url);
      }
      if (Array.isArray(node.children)) node.children.forEach(walk);
    };
    walk(tree);
  };
}

// https://astro.build/config
export default defineConfig({
  site: SITE,
  base: BASE,
  trailingSlash: 'ignore',
  vite: {
    plugins: [tailwindcss()],
  },
  markdown: {
    remarkPlugins: [[remarkBasePaths, BASE]],
    shikiConfig: {
      // 代码块统一深色，配合正文里的 bg-zinc-900 风格
      theme: 'github-dark',
      wrap: false,
    },
  },
});
