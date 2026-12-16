import type { components } from './api-types';
import { request } from './http';

export type AdminTagView = components['schemas']['AdminTagView'];
export type AdminTagUpsertRequest = components['schemas']['AdminTagUpsertRequest'];

export type TagType = NonNullable<AdminTagUpsertRequest['type']>;

export const TAG_TYPES: TagType[] = ['style', 'subject', 'color', 'place'];

export const TAG_TYPE_LABELS: Record<TagType, string> = {
  style: '风格',
  subject: '主体',
  color: '颜色',
  place: '地点',
};

export const TAG_TYPE_COLORS: Record<string, string> = {
  style: 'geekblue',
  subject: 'cyan',
  color: 'magenta',
  place: 'gold',
};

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
