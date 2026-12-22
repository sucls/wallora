import type { components } from './api-types';
import { request } from './http';

export type BatchSummary = components['schemas']['BatchSummary'];
export type BatchView = components['schemas']['BatchView'];
export type ItemView = components['schemas']['ItemView'];
export type RunRequest = components['schemas']['RunRequest'];
export type TaskView = components['schemas']['TaskView'];
export type CreateTaskRequest = components['schemas']['CreateIngestTaskRequest'];
export type UpdateTaskRequest = components['schemas']['UpdateIngestTaskRequest'];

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

export async function listTasks(): Promise<TaskView[]> {
  return request<TaskView[]>('/api/admin/ingest/tasks');
}

export async function createTask(body: CreateTaskRequest): Promise<TaskView> {
  return request<TaskView>('/api/admin/ingest/tasks', {
    method: 'POST',
    body: JSON.stringify(body),
  });
}

export async function updateTask(id: number, body: UpdateTaskRequest): Promise<TaskView> {
  return request<TaskView>(`/api/admin/ingest/tasks/${id}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
}

export async function deleteTask(id: number): Promise<void> {
  await request<null>(`/api/admin/ingest/tasks/${id}`, { method: 'DELETE' });
}

export async function runTask(id: number): Promise<BatchSummary> {
  return request<BatchSummary>(`/api/admin/ingest/tasks/${id}/run`, { method: 'POST' });
}
