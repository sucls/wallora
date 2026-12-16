import type { components } from './api-types';
import { request } from './http';

export type AuthTokens = components['schemas']['AuthTokens'];
export type MeView = components['schemas']['MeView'];
export type RegisterPayload = components['schemas']['RegisterRequest'];

export async function login(account: string, password: string): Promise<AuthTokens> {
  return request<AuthTokens>(
    '/api/v1/auth/login',
    { method: 'POST', body: JSON.stringify({ account, password }) },
    { retryOn401: false },
  );
}

export async function register(payload: RegisterPayload): Promise<AuthTokens> {
  return request<AuthTokens>(
    '/api/v1/auth/register',
    { method: 'POST', body: JSON.stringify(payload) },
    { retryOn401: false },
  );
}

export async function fetchMe(): Promise<MeView> {
  return request<MeView>('/api/v1/auth/me', {}, { retryOn401: false });
}
