import type { components } from './api-types';
import { request } from './http';

export type AdminAppRelease = components['schemas']['AdminAppRelease'];

export interface ReleaseUploadInput {
  file: File;
  versionName: string;
  versionCode: number;
  notes: string;
  forceUpdate: boolean;
  minVersionCode: number;
  publish: boolean;
  channel?: string;
}

export async function fetchReleases(): Promise<AdminAppRelease[]> {
  return request<AdminAppRelease[]>('/api/admin/releases');
}

export async function uploadRelease(input: ReleaseUploadInput): Promise<AdminAppRelease> {
  const form = new FormData();
  form.append('file', input.file);
  form.append('versionName', input.versionName);
  form.append('versionCode', String(input.versionCode));
  form.append('notes', input.notes);
  form.append('forceUpdate', String(input.forceUpdate));
  form.append('minVersionCode', String(input.minVersionCode));
  form.append('publish', String(input.publish));
  form.append('channel', input.channel ?? 'default');
  return request<AdminAppRelease>('/api/admin/releases', { method: 'POST', body: form });
}

export async function publishRelease(id: number): Promise<AdminAppRelease> {
  return request<AdminAppRelease>(`/api/admin/releases/${id}/publish`, { method: 'POST' });
}

export async function rollbackRelease(id: number): Promise<AdminAppRelease> {
  return request<AdminAppRelease>(`/api/admin/releases/${id}/rollback`, { method: 'POST' });
}

export async function unpublishRelease(id: number): Promise<void> {
  await request<null>(`/api/admin/releases/${id}/unpublish`, { method: 'POST' });
}
