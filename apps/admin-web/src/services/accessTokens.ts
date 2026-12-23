import { request } from "./http";

export interface AccessTokenScopeDef {
  key: string;
  group: string;
  label: string;
  description: string;
}

export interface AccessTokenView {
  id: number;
  name: string;
  tokenPrefix: string;
  scopes: string[];
  expiresAt?: string | null;
  lastUsedAt?: string | null;
  createdAt: string;
  revokedAt?: string | null;
  status: "active" | "expired" | "revoked" | string;
}

export interface CreatedAccessToken {
  token: AccessTokenView;
  plainToken: string;
}

export interface CreateAccessTokenInput {
  name: string;
  scopes: string[];
  /** 有效天数：0 表示永不过期，缺省为 90 天。 */
  expiresInDays: number;
}

export async function listAccessTokens(): Promise<AccessTokenView[]> {
  return request<AccessTokenView[]>("/api/v1/auth/access-tokens");
}

export async function listAccessTokenScopes(): Promise<AccessTokenScopeDef[]> {
  return request<AccessTokenScopeDef[]>("/api/v1/auth/access-tokens/scopes");
}

export async function createAccessToken(
  input: CreateAccessTokenInput,
): Promise<CreatedAccessToken> {
  return request<CreatedAccessToken>("/api/v1/auth/access-tokens", {
    method: "POST",
    body: JSON.stringify(input),
  });
}

export async function revokeAccessToken(id: number): Promise<void> {
  await request<null>(`/api/v1/auth/access-tokens/${id}`, { method: "DELETE" });
}
