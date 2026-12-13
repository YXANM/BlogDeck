/**
 * 站点级常量：仓库地址、版本、发布包。改版本时只动这里。
 */
export const repo = {
  owner: 'YXANM',
  name: 'BlogDeck',
  url: 'https://github.com/YXANM/BlogDeck',
  issues: 'https://github.com/YXANM/BlogDeck/issues',
  pulls: 'https://github.com/YXANM/BlogDeck/pulls',
  license: 'https://github.com/YXANM/BlogDeck/blob/main/LICENSE',
  licenseName: 'MIT',
};

export const release = {
  version: 'v1.0.0',
  versionCode: 2,
  /** 发布页（含校验值与更新说明） */
  page: 'https://github.com/YXANM/BlogDeck/releases/tag/v1.0.0',
  /** APK 直链 */
  apk: 'https://github.com/YXANM/BlogDeck/releases/download/v1.0.0/BlogDeck-v1.0.0.apk',
  apkName: 'BlogDeck-v1.0.0.apk',
  apkSize: '3.77 MB',
  sha256: 'CECC19DDDB04F2797EC39708E8B875E6794ECE4F9AA772FB2ABC4839DCFFA2B6',
  date: '2026-12-13',
};

export const shaShort = `${release.sha256.slice(0, 8)}…${release.sha256.slice(-6)}`;
