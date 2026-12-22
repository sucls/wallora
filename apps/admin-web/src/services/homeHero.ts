import type { components } from './api-types';
import { request } from './http';

export type AdminHomeHero = components['schemas']['AdminHomeHero'];
export type AdminHomeHeroItem = components['schemas']['AdminHomeHeroItem'];

/** 读取首屏精选配置（auto=true 表示当前为自动模式，items 为最新上架预览）。 */
export async function getHomeHero(): Promise<AdminHomeHero> {
  return request<AdminHomeHero>('/api/admin/home-hero');
}

/** 保存首屏精选配置（最多 10 张已上架公开图片，按顺序展示；传空数组恢复自动模式）。 */
export async function saveHomeHero(imageIds: number[]): Promise<AdminHomeHero> {
  return request<AdminHomeHero>('/api/admin/home-hero', {
    method: 'PUT',
    body: JSON.stringify({ imageIds }),
  });
}
