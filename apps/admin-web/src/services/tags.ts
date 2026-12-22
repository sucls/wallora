import type { components } from './api-types';
import { request } from './http';

export type AdminTagView = components['schemas']['AdminTagView'];
export type AdminTagUpsertRequest = components['schemas']['AdminTagUpsertRequest'];

/** 标签类型编码：取自可维护的标签类型字典（/api/admin/tag-types）。 */
export type TagType = string;

export async function listTags(params: { type?: string; q?: string } = {}): Promise<AdminTagView[]> {
  const search = new URLSearchParams();
  if (params.type) search.set('type', params.type);
  if (params.q) search.set('q', params.q);
  const qs = search.toString();
  return request<AdminTagView[]>(`/api/admin/tags${qs ? `?${qs}` : ''}`);
}

export async function createTag(body: AdminTagUpsertRequest): Promise<AdminTagView> {
  return request<AdminTagView>('/api/admin/tags', {
    method: 'POST',
    body: JSON.stringify(body),
  });
}

export async function updateTag(id: number, body: AdminTagUpsertRequest): Promise<AdminTagView> {
  return request<AdminTagView>(`/api/admin/tags/${id}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
}

export async function deleteTag(id: number): Promise<void> {
  await request<null>(`/api/admin/tags/${id}`, { method: 'DELETE' });
}
