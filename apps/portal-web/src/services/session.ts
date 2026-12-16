import type { components } from './api-types';

export type AuthTokens = components['schemas']['AuthTokens'];
export type MeView = components['schemas']['MeView'];

/** 客户端会话：令牌 + 展示用的最小资料（资料以 /auth/me 为准，登录后回填）。 */
export interface PortalSession {
  accessToken: string;
  refreshToken: string | null;
  role: string;
  userId: number | null;
  nickname: string | null;
  email: string | null;
  phone: string | null;
}

const SESSION_KEY = 'wallora.portal.session';
export const SESSION_EVENT = 'wallora:session';

export function getSession(): PortalSession | null {
  try {
    const raw = window.localStorage.getItem(SESSION_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Partial<PortalSession>;
    if (!parsed || typeof parsed.accessToken !== 'string') return null;
    return {
      accessToken: parsed.accessToken,
      refreshToken: parsed.refreshToken ?? null,
      role: parsed.role ?? 'user',
      userId: parsed.userId ?? null,
      nickname: parsed.nickname ?? null,
      email: parsed.email ?? null,
      phone: parsed.phone ?? null,
    };
  } catch {
    return null;
  }
}

function notify(): void {
  window.dispatchEvent(new Event(SESSION_EVENT));
}

export function saveSession(session: PortalSession | null): void {
  try {
    if (session) {
      window.localStorage.setItem(SESSION_KEY, JSON.stringify(session));
    } else {
      window.localStorage.removeItem(SESSION_KEY);
    }
  } catch {
    // 隐私模式下 localStorage 不可用，本次会话仍可继续使用内存态
  }
  notify();
}

export function clearSession(): void {
  saveSession(null);
}

export function sessionFromTokens(tokens: AuthTokens, profile?: MeView | null): PortalSession {
  return {
    accessToken: tokens.accessToken,
    refreshToken: tokens.refreshToken ?? null,
    role: tokens.role,
    userId: tokens.userId ?? profile?.userId ?? null,
    nickname: profile?.nickname ?? null,
    email: profile?.email ?? null,
    phone: profile?.phone ?? null,
  };
}

export function applyProfile(session: PortalSession, me: MeView): PortalSession {
  return {
    ...session,
    role: me.role,
    userId: me.userId ?? session.userId,
    nickname: me.nickname ?? null,
    email: me.email ?? null,
    phone: me.phone ?? null,
  };
}
