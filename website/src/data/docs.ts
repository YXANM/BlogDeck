export interface DocItem {
  /** 对应 src/content/docs/<slug>.md，也就是 /docs/<slug> 路由 */
  slug: string;
  title: string;
  summary: string;
}

export interface DocGroup {
  title: string;
  items: DocItem[];
}

/**
 * 文档侧边栏 / 文档首页 / 上一页下一页唯一的数据源。
 * 新增一篇文档：在 src/content/docs/ 里加 md，再在对应分组里加一条。
 */
export const docsNav: DocGroup[] = [
  {
    title: '快速开始',
    items: [
      {
        slug: 'termux-setup',
        title: '环境准备：Termux 安装与初始化',
        summary: '装对版本、跑完初始化脚本、打开 allow-external-apps。',
      },
      {
        slug: 'github-token',
        title: '获取 GitHub Token',
        summary: '申请 fine-grained PAT，只给一个仓库的 Contents 读写。',
      },
      {
        slug: 'first-clone',
        title: '首次配置与仓库克隆',
        summary: '把博客仓库放到手机上，并在 App 里填好本地目录与远程地址。',
      },
      {
        slug: 'source-build',
        title: '从源码构建（可选）',
        summary: '自己编译 APK：Gradle 产物路径、keystore 签名与仓库里没有的东西。',
      },
    ],
  },
  {
    title: '核心功能',
    items: [
      {
        slug: 'editor',
        title: '文章编辑与属性面板',
        summary: '分块编辑器、自动保存、frontmatter 校验与片段库。',
      },
      {
        slug: 'images',
        title: '图片插入与三种落位',
        summary: '普通文章同目录、public/images、加密文章只能走 /images。',
      },
      {
        slug: 'links',
        title: '站内链接与 slug 规则',
        summary: '文件名怎么变成 URL，链接面板三种模式怎么用。',
      },
      {
        slug: 'build',
        title: '构建与失败定位',
        summary: 'safe 档构建、日志位置、密文核对与失败定位卡片。',
      },
    ],
  },
  {
    title: '加密与发布',
    items: [
      {
        slug: 'encrypted',
        title: '加密文章工作流',
        summary: '明文在 private-src、密文在 posts，永远不要把明文交上去。',
      },
      {
        slug: 'commit-push',
        title: '提交门禁与推送',
        summary: '提交前的硬校验、推送前的软门禁，以及推送失败怎么办。',
      },
      {
        slug: 'backup',
        title: '备份与恢复',
        summary: '推送前自动备份、行级对比、按文件恢复。',
      },
    ],
  },
  {
    title: '疑难排查',
    items: [
      {
        slug: 'build-failure',
        title: '构建失败常见原因',
        summary: '退出码 1/2/3/4 分别对应目录、加密、astro build、pagefind。',
      },
      {
        slug: 'termux-permissions',
        title: 'Termux 权限与后台存活',
        summary: 'RUN_COMMAND、电池白名单、重装后的权限回收。',
      },
      {
        slug: 'network',
        title: '网络与 GitHub 连通性',
        summary: '推送超时、cannot open git-receive-pack 的处理顺序。',
      },
    ],
  },
];

export interface FlatDocItem extends DocItem {
  group: string;
}

export const flatDocs: FlatDocItem[] = docsNav.flatMap((group) =>
  group.items.map((item) => ({ ...item, group: group.title })),
);

export function getAdjacentDocs(slug: string) {
  const index = flatDocs.findIndex((doc) => doc.slug === slug);
  return {
    prev: index > 0 ? flatDocs[index - 1] : undefined,
    next: index >= 0 && index < flatDocs.length - 1 ? flatDocs[index + 1] : undefined,
  };
}
