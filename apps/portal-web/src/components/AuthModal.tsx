import { useEffect, useRef, useState, type FormEvent } from 'react';
import { LoaderCircle, LockKeyhole, X } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';

export default function AuthModal() {
  const { authModal, closeAuth, login, register, completeAuth } = useAuth();
  const { showToast } = useToast();
  const [mode, setMode] = useState<'login' | 'register'>('login');
  const [account, setAccount] = useState('');
  const [email, setEmail] = useState('');
  const [phone, setPhone] = useState('');
  const [nickname, setNickname] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const firstInputRef = useRef<HTMLInputElement>(null);
  const openRef = useRef(false);

  useEffect(() => {
    if (authModal.open && !openRef.current) {
      setError(null);
      setPassword('');
      setMode('login');
    }
    openRef.current = authModal.open;
    if (authModal.open) {
      const timer = window.setTimeout(() => firstInputRef.current?.focus(), 60);
      return () => window.clearTimeout(timer);
    }
    return undefined;
  }, [authModal.open]);

  useEffect(() => {
    if (!authModal.open) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') closeAuth();
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [authModal.open, closeAuth]);

  if (!authModal.open) return null;

  const switchMode = (next: 'login' | 'register') => {
    setMode(next);
    setError(null);
    window.setTimeout(() => firstInputRef.current?.focus(), 30);
  };

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault();
    setError(null);
    if (submitting) return;
    if (!password) {
      setError('请输入密码');
      return;
    }
    setSubmitting(true);
    try {
      if (mode === 'login') {
        if (!account.trim()) {
          setError('请输入邮箱或手机号');
          setSubmitting(false);
          return;
        }
        await login(account.trim(), password);
        showToast('登录成功，欢迎回来', 'success');
      } else {
        const trimmedEmail = email.trim();
        const trimmedPhone = phone.trim();
        if (!trimmedEmail && !trimmedPhone) {
          setError('邮箱与手机号至少填写一个');
          setSubmitting(false);
          return;
        }
        if (password.length < 8) {
          setError('密码至少 8 位');
          setSubmitting(false);
          return;
        }
        await register({
          email: trimmedEmail || undefined,
          phone: trimmedPhone || undefined,
          nickname: nickname.trim() || undefined,
          password,
        });
        showToast('注册成功，已自动登录', 'success');
      }
      completeAuth();
    } catch (err) {
      setError(err instanceof Error ? err.message : '操作失败，请稍后重试');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div
      className="modal-backdrop"
      role="presentation"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) closeAuth();
      }}
    >
      <div className="modal-card anim-zoom-in" role="dialog" aria-modal="true" aria-labelledby="auth-title">
        <button type="button" className="icon-btn modal-close" aria-label="关闭" onClick={closeAuth}>
          <X size={18} />
        </button>
        <div className="modal-badge">
          <LockKeyhole size={18} />
        </div>
        <h2 id="auth-title" className="modal-title">
          {mode === 'login' ? '欢迎回到 Wallora' : '创建你的 Wallora 账号'}
        </h2>
        {authModal.reason ? (
          <p className="modal-reason">{authModal.reason}</p>
        ) : (
          <p className="modal-reason">浏览与下载无需登录；登录后可收藏壁纸并多端同步。</p>
        )}

        <div className="auth-tabs" role="tablist" aria-label="登录或注册">
          <button
            type="button"
            role="tab"
            aria-selected={mode === 'login'}
            className={mode === 'login' ? 'is-active' : ''}
            onClick={() => switchMode('login')}
          >
            登录
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={mode === 'register'}
            className={mode === 'register' ? 'is-active' : ''}
            onClick={() => switchMode('register')}
          >
            注册
          </button>
        </div>

        <form className="auth-form" onSubmit={handleSubmit} noValidate>
          {mode === 'login' ? (
            <label className="field">
              <span>邮箱或手机号</span>
              <input
                ref={firstInputRef}
                id="auth-account"
                type="text"
                autoComplete="username"
                placeholder="name@example.com / 13800000000"
                value={account}
                onChange={(event) => setAccount(event.target.value)}
              />
            </label>
          ) : (
            <>
              <div className="field-row">
                <label className="field">
                  <span>邮箱</span>
                  <input
                    ref={firstInputRef}
                    id="auth-email"
                    type="email"
                    autoComplete="email"
                    placeholder="name@example.com"
                    value={email}
                    onChange={(event) => setEmail(event.target.value)}
                  />
                </label>
                <label className="field">
                  <span>手机号</span>
                  <input
                    id="auth-phone"
                    type="tel"
                    autoComplete="tel"
                    placeholder="选填"
                    value={phone}
                    onChange={(event) => setPhone(event.target.value)}
                  />
                </label>
              </div>
              <label className="field">
                <span>昵称（选填）</span>
                <input
                  id="auth-nickname"
                  type="text"
                  autoComplete="nickname"
                  placeholder="展示在收藏页"
                  value={nickname}
                  onChange={(event) => setNickname(event.target.value)}
                />
              </label>
            </>
          )}

          <label className="field">
            <span>密码</span>
            <input
              id="auth-password"
              type="password"
              autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
              placeholder={mode === 'register' ? '至少 8 位' : '请输入密码'}
              value={password}
              onChange={(event) => setPassword(event.target.value)}
            />
          </label>

          {error && (
            <p className="form-error" role="alert">
              {error}
            </p>
          )}

          <button type="submit" className="btn btn-primary btn-block" disabled={submitting}>
            {submitting && <LoaderCircle size={16} className="spin" />}
            {mode === 'login' ? '登录' : '注册并登录'}
          </button>
        </form>

        <p className="modal-foot">
          {mode === 'login' ? (
            <>
              还没有账号？
              <button type="button" className="link-btn" onClick={() => switchMode('register')}>
                立即注册
              </button>
            </>
          ) : (
            <>
              已有账号？
              <button type="button" className="link-btn" onClick={() => switchMode('login')}>
                去登录
              </button>
            </>
          )}
        </p>
      </div>
    </div>
  );
}
