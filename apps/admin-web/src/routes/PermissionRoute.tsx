import { Result, Spin } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { useEffect, type ReactNode } from 'react';
import { useNavigate } from 'react-router-dom';
import { fetchMe } from '../services/auth';
import { getToken } from '../services/http';

interface GuardProps {
  permissions: string[];
  children: ReactNode;
}

/** 页面级权限守卫：当前角色缺少任一列出的权限点时显示 403。 */
export function PermissionRoute({ permissions, children }: GuardProps) {
  const meQuery = useQuery({ queryKey: ['me'], queryFn: fetchMe, retry: false });
  if (meQuery.isPending) {
    return (
      <div style={{ display: 'grid', placeItems: 'center', padding: 80 }}>
        <Spin />
      </div>
    );
  }
  const owned = meQuery.data?.permissions ?? [];
  if (permissions.length > 0 && !permissions.some((permission) => owned.includes(permission))) {
    return (
      <Result
        status="403"
        title="无访问权限"
        subTitle={`当前角色没有访问该页面所需权限：${permissions.join(' 或 ')}`}
      />
    );
  }
  return <>{children}</>;
}

const ORDERED_ROUTES: { path: string; permissions: string[] }[] = [
  { path: '/dashboard', permissions: ['dashboard:view'] },
  { path: '/content/images', permissions: ['images:read'] },
  { path: '/content/categories', permissions: ['categories:manage'] },
  { path: '/content/tags', permissions: ['tags:manage'] },
  { path: '/content/title-lexicon', permissions: ['title-lexicon:manage'] },
  { path: '/ingest/sources', permissions: ['sources:manage'] },
  { path: '/ingest/batches', permissions: ['ingest:read', 'ingest:run'] },
  { path: '/ingest/checks', permissions: ['ingest:checks-manage'] },
  { path: '/system/users', permissions: ['users:manage'] },
  { path: '/system/roles', permissions: ['roles:manage'] },
  { path: '/system/storage', permissions: ['storage:manage'] },
];

/** 登录后默认落地页：跳转到当前角色拥有权限的第一个页面。 */
export function HomeRedirect() {
  const navigate = useNavigate();
  const meQuery = useQuery({ queryKey: ['me'], queryFn: fetchMe, retry: false });
  useEffect(() => {
    if (!getToken() || !meQuery.isSuccess) return;
    const owned = meQuery.data.permissions ?? [];
    const first = ORDERED_ROUTES.find((route) =>
      route.permissions.some((permission) => owned.includes(permission)),
    );
    if (first) {
      navigate(first.path, { replace: true });
    }
  }, [meQuery.isSuccess, meQuery.data, navigate]);
  return (
    <div style={{ display: 'grid', placeItems: 'center', padding: 80 }}>
      <Spin />
    </div>
  );
}

