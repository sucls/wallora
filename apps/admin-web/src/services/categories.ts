import type { components } from './api-types';
import { request } from './http';

export type AdminCategory = components['schemas']['AdminCategoryView'];
export type CategoryUpsertRequest = components['schemas']['CategoryUpsertRequest'];

export async function listCategories(): Promise<AdminCategory[]> {
  return request<AdminCategory[]>('/api/admin/categories');
}

export async function createCategory(body: CategoryUpsertRequest): Promise<AdminCategory> {
  return request<AdminCategory>('/api/admin/categories', {
    method: 'POST',
    body: JSON.stringify(body),
  });
}

export async function updateCategory(id: number, body: CategoryUpsertRequest): Promise<AdminCategory> {
  return request<AdminCategory>(`/api/admin/categories/${id}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
}
