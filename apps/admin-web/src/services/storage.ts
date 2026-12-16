import type { components } from './api-types';
import { request } from './http';

export type StorageInventory = components['schemas']['StorageInventory'];
export type StorageProbeResult = components['schemas']['StorageProbeResult'];
export type StorageSyncResult = components['schemas']['StorageSyncResult'];
export type StorageS3ConfigRequest = components['schemas']['StorageS3ConfigRequest'];
export type StorageS3ConfigUpdate = Partial<Omit<StorageS3ConfigRequest, 'bucket'>> & { bucket: string };

export async function getStorageInventory(): Promise<StorageInventory> {
  return request<StorageInventory>('/api/admin/storage');
}

export async function probeStorage(): Promise<StorageProbeResult> {
  return request<StorageProbeResult>('/api/admin/storage/probe', { method: 'POST' });
}

export async function syncStorage(overwrite: boolean): Promise<StorageSyncResult> {
  return request<StorageSyncResult>('/api/admin/storage/sync', {
    method: 'POST',
    body: JSON.stringify({ overwrite }),
  });
}

export function formatBytes(bytes: number | undefined | null): string {
  if (!bytes || bytes <= 0) {
    return '0 B';
  }
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  const exp = Math.min(Math.floor(Math.log(bytes) / Math.log(1024)), units.length - 1);
  const value = bytes / 1024 ** exp;
  return `${value >= 100 || exp === 0 ? value.toFixed(0) : value.toFixed(1)} ${units[exp]}`;
}

export async function saveStorageConfig(body: StorageS3ConfigUpdate): Promise<StorageInventory> {
  return request<StorageInventory>('/api/admin/storage/config', {
    method: 'PUT',
    body: JSON.stringify(body),
  });
}

export async function switchStorageProvider(provider: 'local' | 's3'): Promise<StorageInventory> {
  return request<StorageInventory>('/api/admin/storage/provider', {
    method: 'POST',
    body: JSON.stringify({ provider }),
  });
}
