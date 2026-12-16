import type { components } from './api-types';
import { request } from './http';

export type SourceView = components['schemas']['SourceView'];
export type CreateSourceRequest = components['schemas']['CreateSourceRequest'];
export type UpdateSourceRequest = components['schemas']['UpdateSourceRequest'];
export type SourceType = NonNullable<CreateSourceRequest['adapterType']>;

export async function listSources(): Promise<SourceView[]> {
  return request<SourceView[]>('/api/admin/sources');
}

export async function createSource(body: CreateSourceRequest): Promise<SourceView> {
  return request<SourceView>('/api/admin/sources', {
    method: 'POST',
    body: JSON.stringify(body),
  });
}

export async function updateSource(id: number, body: UpdateSourceRequest): Promise<SourceView> {
  return request<SourceView>(`/api/admin/sources/${id}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
}
