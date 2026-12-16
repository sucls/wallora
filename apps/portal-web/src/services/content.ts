import type { components } from './api-types';
import { queryString, request } from './http';

export type ImageCard = components['schemas']['ImageCardView'];
export type ImageDetail = components['schemas']['ImageDetailView'];
export type Category = components['schemas']['CategoryView'];
export type Tag = components['schemas']['TagView'];
export type ImagePage = components['schemas']['ImagePage'];

export interface ImageQuery {
  category?: string;
  q?: string;
  tag?: string;
  cursor?: string;
  size?: number;
}

export async function fetchImages(params: ImageQuery = {}): Promise<ImagePage> {
  return request<ImagePage>(`/api/v1/images${queryString({ ...params })}`);
}

export async function fetchImageDetail(id: number): Promise<ImageDetail> {
  return request<ImageDetail>(`/api/v1/images/${id}`);
}

export async function fetchCategories(): Promise<Category[]> {
  return request<Category[]>('/api/v1/categories');
}

/** 首页主视觉（管理端配置的 3 张图；未配置时后端自动回退为最新上架 3 张）。 */
export async function fetchHomeHero(): Promise<ImageCard[]> {
  return request<ImageCard[]>('/api/v1/home-hero');
}

export async function fetchTags(): Promise<Tag[]> {
  return request<Tag[]>('/api/v1/tags');
}
