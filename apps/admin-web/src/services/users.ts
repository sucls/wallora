import type { components } from './api-types';
import { request } from './http';

export type AdminUserView = components['schemas']['AdminUserView'];
export type AdminUserUpdateRequest = components['schemas']['AdminUserUpdateRequest'];
export type AdminUserCreateRequest = components['schemas']['AdminUserCreateRequest'];
export type RoleView = components['schemas']['RoleView'];
export type RoleUpsertRequest = components['schemas']['RoleUpsertRequest'];
export type PermissionDefView = components['schemas']['PermissionDefView'];

/** 内置角色兜底展示名；自定义角色请使用角色列表返回的 name。 */
export const ROLE_LABELS: Record<string, string> = {
  admin: '管理员',
  user: '普通用户',
};

export async function listUsers(params: {
  q?: string;
  role?: string;
  status?: string;
} = {}): Promise<AdminUserView[]> {
  const search = new URLSearchParams();
  if (params.q) search.set('q', params.q);
  if (params.role) search.set('role', params.role);
  if (params.status) search.set('status', params.status);
  const qs = search.toString();
  return request<AdminUserView[]>(`/api/admin/users${qs ? `?${qs}` : ''}`);
}

export async function createUser(body: AdminUserCreateRequest): Promise<AdminUserView> {
  return request<AdminUserView>('/api/admin/users', {
    method: 'POST',
    body: JSON.stringify(body),
  });
}

export async function updateUser(id: number, body: AdminUserUpdateRequest): Promise<AdminUserView> {
  return request<AdminUserView>(`/api/admin/users/${id}`, {
    method: 'PATCH',
    body: JSON.stringify(body),
  });
}

export async function listRoles(): Promise<RoleView[]> {
  return request<RoleView[]>('/api/admin/roles');
}

export async function listPermissions(): Promise<PermissionDefView[]> {
  return request<PermissionDefView[]>('/api/admin/permissions');
}

export async function createRole(body: RoleUpsertRequest): Promise<RoleView> {
  return request<RoleView>('/api/admin/roles', {
    method: 'POST',
    body: JSON.stringify(body),
  });
}

export async function updateRole(code: string, body: RoleUpsertRequest): Promise<RoleView> {
  return request<RoleView>(`/api/admin/roles/${encodeURIComponent(code)}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
}

export async function deleteRole(code: string): Promise<void> {
  await request<null>(`/api/admin/roles/${encodeURIComponent(code)}`, { method: 'DELETE' });
}
