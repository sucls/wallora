import { clearSession, getSession, saveSession, sessionFromTokens, type AuthTokens } from './session';

/** 统一错误：携带 HTTP 状态与业务错误码。 */
export class ApiError extends Error {
  readonly status: number;
  readonly code: number;

  constructor(status: number, code: number, message: string) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.code = code;
  }
}

interface Envelope<T> {
  code: number;
  message: string;
  data: T;
}

interface RequestOptions {
  /** 401 时是否尝试用 refreshToken 续期后重试（认证接口本身传 false）。 */
  retryOn401?: boolean;
}

let refreshInFlight: Promise<AuthTokens | null> | null = null;

async function refreshAccessToken(): Promise<AuthTokens | null> {
  const session = getSession();
  if (!session?.refreshToken) return null;
  if (!refreshInFlight) {
    refreshInFlight = (async () => {
      try {
        const response = await fetch('/api/v1/auth/refresh', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
          body: JSON.stringify({ refreshToken: session.refreshToken }),
        });
        if (!response.ok) return null;
        const payload = (await response.json()) as Envelope<AuthTokens>;
        if (payload.code !== 0 || !payload.data) return null;
        const next = sessionFromTokens(payload.data, {
          role: payload.data.role,
          userId: payload.data.userId ?? session.userId,
          nickname: session.nickname,
          email: session.email,
          phone: session.phone,
          permissions: [],
        });
        // 刷新接口只返回令牌，不返回资料；沿用会话里的昵称/邮箱，下一次 /auth/me 再校正
        saveSession(next);
        return payload.data;
      } catch {
        return null;
      } finally {
        refreshInFlight = null;
      }
    })();
  }
  return refreshInFlight;
}

/**
 * 统一请求：附加 Bearer 令牌、解包 {code,message,data}、把非 2xx 与业务错误码归一为 ApiError。
 * 401 时先尝试 refresh 令牌续期并重试一次；仍失败则清会话并广播 wallora:unauthorized。
 */
export async function request<T>(path: string, init: RequestInit = {}, options: RequestOptions = {}): Promise<T> {
  return doRequest<T>(path, init, options, true);
}

async function doRequest<T>(
  path: string,
  init: RequestInit,
  options: RequestOptions,
  allowRefresh: boolean,
): Promise<T> {
  const headers = new Headers(init.headers);
  headers.set('Accept', 'application/json');
  if (init.body !== undefined && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }
  const session = getSession();
  if (session?.accessToken) {
    headers.set('Authorization', `Bearer ${session.accessToken}`);
  }

  let response: Response;
  try {
    response = await fetch(path, { ...init, headers });
  } catch {
    throw new ApiError(0, -1, '网络异常，无法连接服务端，请确认服务已启动');
  }

  let payload: unknown = null;
  try {
    payload = await response.json();
  } catch {
    payload = null;
  }

  if (response.status === 401) {
    // 认证接口自身返回 401（如密码错误）不触发续期/清会话逻辑
    const isAuthEndpoint = path.startsWith('/api/v1/auth/');
    if (allowRefresh && options.retryOn401 !== false && !isAuthEndpoint) {
      const refreshed = await refreshAccessToken();
      if (refreshed) {
        return doRequest<T>(path, init, options, false);
      }
    }
    if (!isAuthEndpoint || path === '/api/v1/auth/me' || path === '/api/v1/auth/refresh') {
      const hadSession = Boolean(getSession());
      clearSession();
      if (hadSession) {
        window.dispatchEvent(new Event('wallora:unauthorized'));
      }
    }
    throw new ApiError(401, 40100, '未登录或登录已过期');
  }

  if (!response.ok) {
    const body = (payload ?? {}) as Partial<Envelope<unknown>>;
    throw new ApiError(response.status, body.code ?? -1, body.message ?? `请求失败（HTTP ${response.status}）`);
  }

  const envelope = payload as Envelope<T> | null;
  if (!envelope || typeof envelope.code !== 'number') {
    throw new ApiError(response.status, -1, '服务端响应格式异常');
  }
  if (envelope.code !== 0) {
    throw new ApiError(response.status, envelope.code, envelope.message || '请求失败');
  }
  return envelope.data;
}

export function queryString(params: Record<string, string | number | boolean | null | undefined>): string {
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value === null || value === undefined || value === '') continue;
    search.set(key, String(value));
  }
  const text = search.toString();
  return text ? `?${text}` : '';
}
