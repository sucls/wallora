import type { components } from './api-types';
import { request } from './http';

export type SubmissionView = components['schemas']['SubmissionView'];

export async function fetchSubmissions(status?: string): Promise<SubmissionView[]> {
  const query = status ? `?status=${encodeURIComponent(status)}` : '';
  return request<SubmissionView[]>(`/api/admin/submissions${query}`);
}

export async function approveSubmission(
  id: number,
  body: { categoryId?: number | null; title?: string } = {},
): Promise<SubmissionView> {
  return request<SubmissionView>(`/api/admin/submissions/${id}/approve`, {
    method: 'POST',
    body: JSON.stringify(body),
  });
}

export async function rejectSubmission(id: number, reason: string): Promise<SubmissionView> {
  return request<SubmissionView>(`/api/admin/submissions/${id}/reject`, {
    method: 'POST',
    body: JSON.stringify({ reason }),
  });
}

export async function takedownSubmission(id: number, reason: string): Promise<SubmissionView> {
  return request<SubmissionView>(`/api/admin/submissions/${id}/takedown`, {
    method: 'POST',
    body: JSON.stringify({ reason }),
  });
}
