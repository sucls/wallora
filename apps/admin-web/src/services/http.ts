const TOKEN_KEY = 'wallora.admin.accessToken';

/** 统一错误：携带 HTTP 状态与业务错误码，页面按 message 展示。 */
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

export function getToken(): string | null {
  try {
    return window.localStorage.getItem(TOKEN_KEY);
  } catch {
    return null;
  }
}

export function setToken(token: string | null): void {
  try {
    if (token) {
      window.localStorage.setItem(TOKEN_KEY, token);
    } else {
      window.localStorage.removeItem(TOKEN_KEY);
    }
  } catch {
    // 隐私模式下 localStorage 可能不可用，忽略即可（本次会话仍可操作）
  }
}

interface Envelope<T> {
  code: number;
  message: string;
  data: T;
}

/**
 * 统一请求：附加 Bearer 令牌、解包 {code,message,data}、把非 2xx 与业务错误码归一为 ApiError。
 * 401 时清除本地令牌并广播事件，由路由层跳回登录页。
 */
export async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const headers = new Headers(init.headers);
  headers.set('Accept', 'application/json');
  if (init.body !== undefined && !(init.body instanceof FormData) && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }
  const token = getToken();
  if (token) {
    headers.set('Authorization', `Bearer ${token}`);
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

  if (!response.ok) {
    const body = (payload ?? {}) as Partial<Envelope<unknown>>;
    if (response.status === 401) {
      setToken(null);
      window.dispatchEvent(new Event('wallora:unauthorized'));
    }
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
