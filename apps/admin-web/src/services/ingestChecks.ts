import type { components } from './api-types';
import { request } from './http';

export type CheckView = components['schemas']['CheckView'];
export type CheckParamDef = components['schemas']['CheckParamDef'];
export type UpdateCheckRequest = components['schemas']['UpdateCheckRequest'];

export async function listChecks(): Promise<CheckView[]> {
  return request<CheckView[]>('/api/admin/ingest/checks');
}

export async function updateCheck(key: string, body: UpdateCheckRequest): Promise<CheckView> {
  return request<CheckView>(`/api/admin/ingest/checks/${encodeURIComponent(key)}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
}
