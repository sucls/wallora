import type { components } from './api-types';
import { request, setToken } from './http';

export type AuthTokens = components['schemas']['AuthTokens'];
export type MeView = components['schemas']['MeView'];

export async function login(account: string, password: string): Promise<AuthTokens> {
  return request<AuthTokens>('/api/v1/auth/login', {
    method: 'POST',
    body: JSON.stringify({ account, password }),
  });
}

export async function fetchMe(): Promise<MeView> {
  return request<MeView>('/api/v1/auth/me');
}

export function saveAccessToken(token: string): void {
  setToken(token);
}

export function clearSession(): void {
  setToken(null);
}
