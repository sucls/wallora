import type { components } from './api-types';
import { request } from './http';

export type BatchSummary = components['schemas']['BatchSummary'];
export type BatchView = components['schemas']['BatchView'];
export type ItemView = components['schemas']['ItemView'];
export type RunRequest = components['schemas']['RunRequest'];

export async function runIngest(body: RunRequest): Promise<BatchSummary> {
  return request<BatchSummary>('/api/admin/ingest/runs', {
    method: 'POST',
    body: JSON.stringify(body),
  });
}

export async function listBatches(): Promise<BatchView[]> {
  return request<BatchView[]>('/api/admin/ingest/batches');
}

export async function listBatchItems(batchId: number): Promise<ItemView[]> {
  return request<ItemView[]>(`/api/admin/ingest/batches/${batchId}/items`);
}
