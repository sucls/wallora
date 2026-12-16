import { Button, Result, Spin } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { Navigate, Outlet, useNavigate } from 'react-router-dom';
import { clearSession, fetchMe } from '../services/auth';
import { ApiError, getToken } from '../services/http';
import { errorMessage } from '../shared/format';

/** 路由守卫：必须携带令牌且当前角色拥有至少一个管理端权限点，否则回到登录页或提示无权限。 */
export default function RequireAdmin() {
  const navigate = useNavigate();
  const hasToken = Boolean(getToken());
  const meQuery = useQuery({
    queryKey: ['me'],
    queryFn: fetchMe,
    enabled: hasToken,
    retry: false,
  });

  if (!hasToken) {
    return <Navigate to="/login" replace />;
  }

  if (meQuery.isPending) {
    return (
      <div className="login-shell" aria-busy="true">
        <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 12 }}>
          <Spin size="large" />
          <span style={{ color: '#5c6370' }}>正在验证登录状态…</span>
        </div>
      </div>
    );
  }

  if (meQuery.isError) {
    const error = meQuery.error;
    if (error instanceof ApiError && (error.status === 401 || error.status === 403)) {
      return <Navigate to="/login" replace />;
    }
    return (
      <div className="login-shell">
        <Result
          status="warning"
          title="无法验证登录状态"
          subTitle={errorMessage(error, '请检查服务端是否可访问')}
          extra={
            <Button type="primary" onClick={() => meQuery.refetch()}>
              重试
            </Button>
          }
        />
      </div>
    );
  }

  if ((meQuery.data.permissions ?? []).length === 0) {
    return (
      <div className="login-shell">
        <Result
          status="403"
          title="无管理端权限"
          subTitle="当前账号的角色没有任何管理端权限点，无法进入后台。请联系管理员分配角色或权限。"
          extra={
            <Button
              type="primary"
              onClick={() => {
                clearSession();
                navigate('/login', { replace: true });
              }}
            >
              返回登录
            </Button>
          }
        />
      </div>
    );
  }

  return <Outlet />;
}
