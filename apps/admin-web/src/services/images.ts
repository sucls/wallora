import type { components } from './api-types';
import { request } from './http';

export type AdminImageRow = components['schemas']['AdminImageRow'];
export type AdminImageDetail = components['schemas']['AdminImageDetail'];
export type AdminImageStats = components['schemas']['AdminImageStats'];
export type AdminImagePageData = components['schemas']['AdminImagePageData'];
export type AdminImageUpdateRequest = components['schemas']['AdminImageUpdateRequest'];
export type AdminImageBatchRequest = components['schemas']['AdminImageBatchRequest'];
export type BatchOutcome = components['schemas']['BatchOutcome'];
export type AdminTagSuggestion = components['schemas']['AdminTagSuggestion'];
export type AdminImageTitleSuggestion = components['schemas']['AdminImageTitleSuggestion'];

export interface ImageListParams {
  q?: string;
  status?: string;
  visibility?: string;
  source?: string;
  categoryId?: number;
  tagId?: number;
  untagged?: boolean;
  uncategorized?: boolean;
  page?: number;
  size?: number;
}

function toQuery(params: Record<string, unknown>): string {
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value === undefined || value === null || value === '' || value === false) {
      continue;
    }
    search.set(key, String(value));
  }
  const text = search.toString();
  return text ? `?${text}` : '';
}

export async function listImages(params: ImageListParams): Promise<AdminImagePageData> {
  return request<AdminImagePageData>(`/api/admin/images${toQuery({ ...params })}`);
}

export async function getImageStats(): Promise<AdminImageStats> {
  return request<AdminImageStats>('/api/admin/images/stats');
}

export async function getImage(id: number): Promise<AdminImageDetail> {
  return request<AdminImageDetail>(`/api/admin/images/${id}`);
}

export async function updateImage(
  id: number,
  body: AdminImageUpdateRequest,
): Promise<AdminImageDetail> {
  return request<AdminImageDetail>(`/api/admin/images/${id}`, {
    method: 'PATCH',
    body: JSON.stringify(body),
  });
}

export async function deleteImage(id: number): Promise<void> {
  await request<null>(`/api/admin/images/${id}`, { method: 'DELETE' });
}

export async function batchImages(body: AdminImageBatchRequest): Promise<BatchOutcome> {
  return request<BatchOutcome>('/api/admin/images/batch', {
    method: 'POST',
    body: JSON.stringify(body),
  });
}

export interface TitleSuggestionParams {
  imageId?: number;
  categoryId?: number;
  categorySlug?: string;
  exclude?: string;
}

/** 随机命名：后台按可插拔提供方（默认数据库命名词库）生成候选标题（不落库，确认后再保存）。 */
export async function suggestImageTitle(
  params: TitleSuggestionParams,
): Promise<AdminImageTitleSuggestion> {
  return request<AdminImageTitleSuggestion>(
    `/api/admin/images/title-suggestion${toQuery({ ...params })}`,
  );
}
