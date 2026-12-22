import type { components } from './api-types';
import { request } from './http';

export type AdminTagTypeView = components['schemas']['AdminTagTypeView'];
export type AdminTagTypeUpsertRequest = components['schemas']['AdminTagTypeUpsertRequest'];

export async function listTagTypes(): Promise<AdminTagTypeView[]> {
  return request<AdminTagTypeView[]>('/api/admin/tag-types');
}

export async function createTagType(body: AdminTagTypeUpsertRequest): Promise<AdminTagTypeView> {
  return request<AdminTagTypeView>('/api/admin/tag-types', {
    method: 'POST',
    body: JSON.stringify(body),
  });
}

export async function updateTagType(
  code: string,
  body: AdminTagTypeUpsertRequest,
): Promise<AdminTagTypeView> {
  return request<AdminTagTypeView>(`/api/admin/tag-types/${encodeURIComponent(code)}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
}

export async function deleteTagType(code: string): Promise<void> {
  await request<null>(`/api/admin/tag-types/${encodeURIComponent(code)}`, { method: 'DELETE' });
}
