import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { fetchMe, login as loginApi, register as registerApi, type RegisterPayload } from '../services/auth';
import {
  SESSION_EVENT,
  applyProfile,
  clearSession as clearStoredSession,
  getSession,
  saveSession,
  sessionFromTokens,
  type PortalSession,
} from '../services/session';

interface AuthModalState {
  open: boolean;
  reason: string | null;
  onSuccess: (() => void) | null;
}

interface AuthContextValue {
  session: PortalSession | null;
  isLoggedIn: boolean;
  /** 仅登录账号（guest / 匿名不算），用于展示昵称与收藏入口。 */
  displayName: string | null;
  login: (account: string, password: string) => Promise<void>;
  register: (payload: RegisterPayload) => Promise<void>;
  logout: () => void;
  authModal: AuthModalState;
  openAuth: (reason?: string, onSuccess?: () => void) => void;
  closeAuth: () => void;
  /** 登录/注册成功后由弹窗调用：关闭弹窗并执行挂起的操作（如收藏）。 */
  completeAuth: () => void;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<PortalSession | null>(() => getSession());
  const [authModal, setAuthModal] = useState<AuthModalState>({ open: false, reason: null, onSuccess: null });
  const pendingRef = useRef<(() => void) | null>(null);

  // 令牌刷新/清理在 session 层完成，这里只同步 React 状态
  useEffect(() => {
    const sync = () => setSession(getSession());
    window.addEventListener(SESSION_EVENT, sync);
    return () => window.removeEventListener(SESSION_EVENT, sync);
  }, []);

  // 启动时用 /auth/me 校验令牌并回填昵称/邮箱
  useEffect(() => {
    const current = getSession();
    if (!current?.accessToken) return;
    let cancelled = false;
    fetchMe()
      .then((me) => {
        if (cancelled) return;
        const latest = getSession();
        if (!latest) return;
        const merged = applyProfile(latest, me);
        saveSession(merged);
        setSession(merged);
      })
      .catch(() => {
        // 401 已在 request 层清理会话；网络错误时保留本地会话，稍后请求会再次校验
      });
    return () => {
      cancelled = true;
    };
  }, []);

  const finishAuth = useCallback(async (tokens: Parameters<typeof sessionFromTokens>[0]) => {
    let profile = null;
    let merged = sessionFromTokens(tokens);
    saveSession(merged);
    try {
      profile = await fetchMe();
      merged = applyProfile(merged, profile);
      saveSession(merged);
    } catch {
      // 资料接口失败不阻塞登录（令牌已可用的前提下）
    }
    setSession(merged);
  }, []);

  const login = useCallback(
    async (account: string, password: string) => {
      const tokens = await loginApi(account, password);
      await finishAuth(tokens);
    },
    [finishAuth],
  );

  const register = useCallback(
    async (payload: RegisterPayload) => {
      const tokens = await registerApi(payload);
      await finishAuth(tokens);
    },
    [finishAuth],
  );

  const logout = useCallback(() => {
    clearStoredSession();
    setSession(null);
  }, []);

  const openAuth = useCallback((reason?: string, onSuccess?: () => void) => {
    pendingRef.current = onSuccess ?? null;
    setAuthModal({ open: true, reason: reason ?? null, onSuccess: null });
  }, []);

  const closeAuth = useCallback(() => {
    pendingRef.current = null;
    setAuthModal({ open: false, reason: null, onSuccess: null });
  }, []);

  const completeAuth = useCallback(() => {
    const callback = pendingRef.current;
    pendingRef.current = null;
    setAuthModal({ open: false, reason: null, onSuccess: null });
    callback?.();
  }, []);

  const value = useMemo<AuthContextValue>(
    () => ({
      session,
      isLoggedIn: Boolean(session?.userId) && session?.role !== 'guest',
      displayName: session?.nickname || session?.email?.split('@')[0] || session?.phone || null,
      login,
      register,
      logout,
      authModal,
      openAuth,
      closeAuth,
      completeAuth,
    }),
    [session, login, register, logout, authModal, openAuth, closeAuth, completeAuth],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth 必须在 AuthProvider 内使用');
  return ctx;
}
