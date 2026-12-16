import { useEffect } from 'react';
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom';
import { Heart, LogOut, Sparkles, UserRound } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import AuroraBackground from './AuroraBackground';
import Logo from './Logo';

export default function AppLayout() {
  const { isLoggedIn, displayName, openAuth, logout } = useAuth();
  const { showToast } = useToast();
  const location = useLocation();

  useEffect(() => {
    window.scrollTo({ top: 0, behavior: 'auto' });
  }, [location.pathname]);

  const handleLogout = () => {
    logout();
    showToast('已退出登录', 'info');
  };

  return (
    <div className="app-shell">
      <AuroraBackground />
      <header className="site-header">
        <div className="site-header-inner">
          <Logo />
          <nav className="site-nav" aria-label="主导航">
            <NavLink to="/" end className={({ isActive }) => `nav-link ${isActive ? 'is-active' : ''}`}>
              发现
            </NavLink>
            <NavLink to="/explore" className={({ isActive }) => `nav-link ${isActive ? 'is-active' : ''}`}>
              探索
            </NavLink>
            <NavLink to="/stage" className={({ isActive }) => `nav-link nav-link--stage ${isActive ? 'is-active' : ''}`}>
              <Sparkles size={15} />
              幻映秀场
            </NavLink>
          </nav>
          <div className="site-actions">
            <Link to="/favorites" className="nav-link nav-link--fav" aria-label="我的收藏">
              <Heart size={16} />
              <span>收藏</span>
            </Link>
            {isLoggedIn ? (
              <div className="user-area">
                <span className="user-chip" title={displayName ?? '已登录'}>
                  <span className="avatar" aria-hidden="true">
                    <UserRound size={14} />
                  </span>
                  <span className="user-name">{displayName}</span>
                </span>
                <button type="button" className="icon-btn" onClick={handleLogout} aria-label="退出登录" title="退出登录">
                  <LogOut size={16} />
                </button>
              </div>
            ) : (
              <button type="button" className="btn btn-ghost btn-sm" onClick={() => openAuth()}>
                登录 / 注册
              </button>
            )}
          </div>
        </div>
      </header>

      <main className="site-main">
        <Outlet />
      </main>

      <footer className="site-footer">
        <div className="site-footer-inner">
          <div className="footer-brand">
            <Logo />
            <p>把喜欢的画面，留在每一次亮屏。</p>
          </div>
          <div className="footer-links">
            <Link to="/explore">探索壁纸</Link>
            <Link to="/stage">幻映秀场</Link>
            <Link to="/favorites">我的收藏</Link>
          </div>
          <p className="footer-note">当前展示为本地开发测试素材，仅用于功能验收。</p>
        </div>
      </footer>
    </div>
  );
}
