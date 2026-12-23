import {
  ApiOutlined,
  ApartmentOutlined,
  CloudDownloadOutlined,
  CloudServerOutlined,
  DashboardOutlined,
  DownOutlined,
  FontColorsOutlined,
  HomeOutlined,
  KeyOutlined,
  LogoutOutlined,
  MenuFoldOutlined,
  MenuUnfoldOutlined,
  PictureOutlined,
  RocketOutlined,
  SafetyCertificateOutlined,
  UploadOutlined,
  TagsOutlined,
  TeamOutlined,
  UserOutlined,
} from "@ant-design/icons";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Avatar,
  Breadcrumb,
  Button,
  Dropdown,
  Layout,
  Menu,
  type MenuProps,
} from "antd";
import { useState, type ReactNode } from "react";
import { Outlet, useLocation, useNavigate } from "react-router-dom";
import BrandMark from "../components/BrandMark";
import { clearSession, fetchMe } from "../services/auth";

const { Sider, Header, Content } = Layout;

const ROUTE_META: Record<string, { group?: string; title: string }> = {
  "/dashboard": { title: "工作台" },
  "/content/images": { group: "内容管理", title: "图片库" },
  "/content/categories": { group: "内容管理", title: "分类管理" },
  "/content/tags": { group: "内容管理", title: "标签管理" },
  "/content/title-lexicon": { group: "内容管理", title: "命名词库" },
  "/content/home-hero": { group: "内容管理", title: "首屏精选" },
  "/content/submissions": { group: "内容管理", title: "投稿审核" },
  "/ingest/sources": { group: "采集中心", title: "图源管理" },
  "/ingest/batches": { group: "采集中心", title: "采集任务" },
  "/ingest/checks": { group: "采集中心", title: "校验组件" },
  "/system/users": { group: "系统管理", title: "用户管理" },
  "/system/roles": { group: "系统管理", title: "角色管理" },
  "/system/storage": { group: "系统管理", title: "存储管理" },
  "/system/releases": { group: "系统管理", title: "应用发布" },
  "/system/access-tokens": { group: "系统管理", title: "访问凭证" },
};

interface MenuLeaf {
  key: string;
  icon: ReactNode;
  label: string;
  permission?: string[];
}

interface MenuGroupDef {
  key: string;
  type: "group";
  label: string;
  children: MenuLeaf[];
}

const MENU_DEFS: Array<MenuLeaf | MenuGroupDef> = [
  {
    key: "/dashboard",
    icon: <DashboardOutlined />,
    label: "工作台",
    permission: ["dashboard:view"],
  },
  {
    key: "group-content",
    type: "group",
    label: "内容管理",
    children: [
      {
        key: "/content/images",
        icon: <PictureOutlined />,
        label: "图片库",
        permission: ["images:read"],
      },
      {
        key: "/content/categories",
        icon: <ApartmentOutlined />,
        label: "分类管理",
        permission: ["categories:manage"],
      },
      {
        key: "/content/tags",
        icon: <TagsOutlined />,
        label: "标签管理",
        permission: ["tags:manage"],
      },
      {
        key: "/content/title-lexicon",
        icon: <FontColorsOutlined />,
        label: "命名词库",
        permission: ["title-lexicon:manage"],
      },
      {
        key: "/content/home-hero",
        icon: <HomeOutlined />,
        label: "首屏精选",
        permission: ["home:manage"],
      },
      {
        key: "/content/submissions",
        icon: <UploadOutlined />,
        label: "投稿审核",
        permission: ["images:write"],
      },
    ],
  },
  {
    key: "group-ingest",
    type: "group",
    label: "采集中心",
    children: [
      {
        key: "/ingest/sources",
        icon: <ApiOutlined />,
        label: "图源管理",
        permission: ["sources:manage"],
      },
      {
        key: "/ingest/batches",
        icon: <CloudDownloadOutlined />,
        label: "采集任务",
        permission: ["ingest:read", "ingest:run"],
      },
      {
        key: "/ingest/checks",
        icon: <SafetyCertificateOutlined />,
        label: "校验组件",
        permission: ["ingest:checks-manage"],
      },
    ],
  },
  {
    key: "group-system",
    type: "group",
    label: "系统管理",
    children: [
      {
        key: "/system/users",
        icon: <TeamOutlined />,
        label: "用户管理",
        permission: ["users:manage"],
      },
      {
        key: "/system/roles",
        icon: <SafetyCertificateOutlined />,
        label: "角色管理",
        permission: ["roles:manage"],
      },
      {
        key: "/system/storage",
        icon: <CloudServerOutlined />,
        label: "存储管理",
        permission: ["storage:manage"],
      },
      {
        key: "/system/releases",
        icon: <RocketOutlined />,
        label: "应用发布",
        permission: ["releases:manage"],
      },
      {
        key: "/system/access-tokens",
        icon: <KeyOutlined />,
        label: "访问凭证",
      },
    ],
  },
];

export default function AdminLayout() {
  const navigate = useNavigate();
  const location = useLocation();
  const queryClient = useQueryClient();
  const [collapsed, setCollapsed] = useState(false);
  const meQuery = useQuery({ queryKey: ["me"], queryFn: fetchMe });
  const ownedPermissions = new Set(meQuery.data?.permissions ?? []);
  const allowed = (permissions?: string[]) =>
    !permissions ||
    permissions.length === 0 ||
    permissions.some((permission) => ownedPermissions.has(permission));
  const menuItems: NonNullable<MenuProps["items"]> = [];
  for (const def of MENU_DEFS) {
    if ("children" in def) {
      const children = def.children.filter((child) =>
        allowed(child.permission),
      );
      if (children.length > 0) {
        menuItems.push({
          key: def.key,
          type: "group",
          label: def.label,
          children,
        } as never);
      }
    } else if (allowed(def.permission)) {
      menuItems.push(def as never);
    }
  }

  const selectedKey = ROUTE_META[location.pathname]
    ? location.pathname
    : "/dashboard";
  const meta = ROUTE_META[selectedKey];
  const crumbs = [
    { title: "首页" },
    ...(meta.group ? [{ title: meta.group }] : []),
    { title: meta.title },
  ];
  const displayName =
    meQuery.data?.nickname ||
    meQuery.data?.email ||
    meQuery.data?.phone ||
    "管理员";

  const handleLogout = () => {
    clearSession();
    queryClient.clear();
    navigate("/login", { replace: true });
  };

  const userMenuItems: MenuProps["items"] = [
    {
      key: "logout",
      icon: <LogoutOutlined />,
      label: "退出登录",
      danger: true,
    },
  ];

  return (
    <Layout className="admin-shell">
      <Sider
        className="admin-sider"
        width={236}
        theme="dark"
        collapsible
        collapsed={collapsed}
        trigger={null}
        breakpoint="lg"
        collapsedWidth={0}
        onBreakpoint={(broken) => setCollapsed(broken)}
      >
        <div className="sider-brand">
          <BrandMark size={34} />
          <div className="sider-brand-text">
            <span className="sider-brand-title">Wallora</span>
            <span className="sider-brand-sub">内容运营后台</span>
          </div>
        </div>
        <div className="sider-menu">
          <Menu
            theme="dark"
            mode="inline"
            items={menuItems}
            selectedKeys={[selectedKey]}
            onClick={({ key }) => {
              navigate(key);
              if (window.innerWidth < 992) setCollapsed(true);
            }}
          />
        </div>
        <div className="sider-foot">Wallora Admin · v0.2</div>
      </Sider>

      <Layout className="admin-main">
        <Header className="admin-header">
          <div className="header-left">
            <Button
              type="text"
              className="header-toggle"
              icon={collapsed ? <MenuUnfoldOutlined /> : <MenuFoldOutlined />}
              onClick={() => setCollapsed((value) => !value)}
              aria-label={collapsed ? "展开菜单" : "收起菜单"}
            />
            <Breadcrumb className="header-breadcrumb" items={crumbs} />
          </div>
          <div className="header-right">
            <Dropdown
              trigger={["click"]}
              placement="bottomRight"
              menu={{
                items: userMenuItems,
                onClick: ({ key }) => {
                  if (key === "logout") handleLogout();
                },
              }}
            >
              <button
                type="button"
                className="header-user"
                aria-label="账号菜单"
              >
                <Avatar
                  size={32}
                  icon={<UserOutlined />}
                  className="header-avatar"
                />
                <span className="header-user-meta">
                  <span className="header-user-name">{displayName}</span>
                  <span className="header-user-role">管理员</span>
                </span>
                <DownOutlined className="header-user-caret" />
              </button>
            </Dropdown>
          </div>
        </Header>
        <Content className="admin-content">
          <Outlet />
        </Content>
      </Layout>
    </Layout>
  );
}
