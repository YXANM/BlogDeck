import { defineCollection, z } from 'astro:content';
import { glob } from 'astro/loaders';

/**
 * 文档集合：src/content/docs/*.md
 * 文件名即 slug，例如 termux-setup.md → /docs/termux-setup
 */
const docs = defineCollection({
  loader: glob({ pattern: '**/*.md', base: './src/content/docs' }),
  schema: z.object({
    title: z.string(),
    description: z.string(),
    /** 可选：显示在标题下方。未加引号的 2026-12-13 会被 YAML 解析成日期，两种都接受 */
    updated: z.union([z.string(), z.date()]).optional(),
  }),
});

export const collections = { docs };
