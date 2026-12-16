import {
  CheckCircleFilled,
  CrownOutlined,
  DeleteOutlined,
  EditOutlined,
  PlusOutlined,
  ReloadOutlined,
  SafetyCertificateOutlined,
  UserOutlined,
} from '@ant-design/icons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  App,
  Button,
  Card,
  Checkbox,
  Col,
  Drawer,
  Form,
  Input,
  Row,
  Skeleton,
  Tag,
  Typography,
} from 'antd';
import { useMemo, useState, type ReactNode } from 'react';
import PageHeader from '../../components/PageHeader';
import {
  createRole,
  deleteRole,
  listPermissions,
  listRoles,
  updateRole,
  type PermissionDefView,
  type RoleView,
} from '../../services/users';
import { errorMessage } from '../../shared/format';

const ROLE_META: Record<string, { icon: ReactNode; tone: string; accent: string }> = {
  admin: {
    icon: <CrownOutlined />,
    tone: 'admin',
    accent: 'linear-gradient(135deg, #1677ff 0%, #4096ff 100%)',
  },
  user: {
    icon: <UserOutlined />,
    tone: 'user',
    accent: 'linear-gradient(135deg, #0ea5a4 0%, #22c1c3 100%)',
  },
};

const ROLE_CODE_PATTERN = /^[a-z][a-z0-9_-]{1,31}$/;

interface RoleFormValues {
  code: string;
  name: string;
  description: string;
  permissions: string[];
}

interface RoleCardProps {
  role: RoleView;
  labels: Map<string, string>;
  onEdit: (role: RoleView) => void;
  onDelete: (role: RoleView) => void;
}

function RoleCard({ role, labels, onEdit, onDelete }: RoleCardProps) {
  const meta = ROLE_META[role.code] ?? {
    icon: <SafetyCertificateOutlined />,
    tone: 'user',
    accent: 'linear-gradient(135deg,#64748b,#94a3b8)',
  };
  return (
    <Card className="role-card" styles={{ body: { padding: 0 } }}>
      <div className={`role-card-head role-card-head--${meta.tone}`}>
        <span className="role-card-icon" style={{ background: meta.accent }}>
          {meta.icon}
        </span>
        <div className="role-card-title">
          <div className="role-card-name">
            {role.name}
            <Tag color={role.code === 'admin' ? 'blue' : role.code === 'user' ? 'cyan' : 'purple'} variant="filled">
              {role.code}
            </Tag>
            {role.builtIn ? <Tag>内置</Tag> : <Tag color="gold">自定义</Tag>}
          </div>
          <p className="role-card-desc">{role.description || '未填写角色说明'}</p>
        </div>
      </div>
      <div className="role-card-stats">
        <div>
          <span className="role-stat-label">成员总数</span>
          <span className="role-stat-value">{role.userCount}</span>
        </div>
        <div>
          <span className="role-stat-label">启用中</span>
          <span className="role-stat-value role-stat-value--ok">{role.activeCount}</span>
        </div>
        <div>
          <span className="role-stat-label">已停用</span>
          <span className="role-stat-value">{role.userCount - role.activeCount}</span>
        </div>
      </div>
      <div className="role-permissions">
        <div className="role-permissions-title">能力范围（{role.permissions.length} 项权限点）</div>
        {role.permissions.length === 0 ? (
          <span className="cell-empty">未分配任何管理端权限</span>
        ) : (
          <ul>
            {role.permissions.map((permission) => (
              <li key={permission} title={permission}>
                <CheckCircleFilled />
                <span>{labels.get(permission) ?? permission}</span>
              </li>
            ))}
          </ul>
        )}
      </div>
      <div className="role-card-actions">
        <Button size="small" icon={<EditOutlined />} onClick={() => onEdit(role)}>
          编辑
        </Button>
        {role.builtIn ? (
          <Tag className="role-builtin-tag">内置角色不可删除、权限不可改</Tag>
        ) : (
          <Button size="small" danger icon={<DeleteOutlined />} onClick={() => onDelete(role)}>
            删除
          </Button>
        )}
      </div>
    </Card>
  );
}

export default function RolesPage() {
  const { message, modal } = App.useApp();
  const queryClient = useQueryClient();
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [editing, setEditing] = useState<RoleView | null>(null);
  const [form] = Form.useForm<RoleFormValues>();

  const rolesQuery = useQuery({ queryKey: ['roles'], queryFn: listRoles });
  const permissionsQuery = useQuery({ queryKey: ['permissions'], queryFn: listPermissions });
  const roles = rolesQuery.data ?? [];
  const permissionDefs = permissionsQuery.data ?? [];

  const labels = useMemo(
    () => new Map(permissionDefs.map((def) => [def.key, def.label])),
    [permissionDefs],
  );
  const groupedPermissions = useMemo(() => {
    const groups = new Map<string, PermissionDefView[]>();
    for (const def of permissionDefs) {
      groups.set(def.group, [...(groups.get(def.group) ?? []), def]);
    }
    return [...groups.entries()];
  }, [permissionDefs]);

  const invalidate = () => {
    void queryClient.invalidateQueries({ queryKey: ['roles'] });
    void queryClient.invalidateQueries({ queryKey: ['permissions'] });
    void queryClient.invalidateQueries({ queryKey: ['admin-users'] });
  };

  const saveMutation = useMutation({
    mutationFn: (vars: { editing: RoleView | null; values: RoleFormValues }) => {
      const body = {
        code: vars.values.code.trim(),
        name: vars.values.name.trim(),
        description: (vars.values.description ?? '').trim(),
        permissions: vars.values.permissions ?? [],
      };
      return vars.editing ? updateRole(vars.editing.code, body) : createRole(body);
    },
    onSuccess: (saved, vars) => {
      message.success(vars.editing ? `角色「${saved.name}」已更新` : `角色「${saved.name}」已创建`);
      setDrawerOpen(false);
      invalidate();
    },
    onError: (error) => message.error(errorMessage(error, '保存角色失败')),
  });

  const deleteMutation = useMutation({
    mutationFn: (code: string) => deleteRole(code),
    onSuccess: () => {
      message.success('角色已删除');
      invalidate();
    },
    onError: (error) => message.error(errorMessage(error, '删除角色失败')),
  });

  const openCreate = () => {
    setEditing(null);
    form.resetFields();
    form.setFieldsValue({ code: '', name: '', description: '', permissions: [] });
    setDrawerOpen(true);
  };

  const openEdit = (role: RoleView) => {
    setEditing(role);
    form.setFieldsValue({
      code: role.code,
      name: role.name,
      description: role.description,
      permissions: role.permissions,
    });
    setDrawerOpen(true);
  };

  const confirmDelete = (role: RoleView) => {
    modal.confirm({
      title: `删除角色「${role.name}」？`,
      content: `编码 ${role.code}。仍有 ${role.userCount} 个账号归属该角色时不可删除，请先在用户管理中调整账号角色。`,
      okText: '删除',
      okButtonProps: { danger: true },
      cancelText: '取消',
      onOk: () => deleteMutation.mutateAsync(role.code),
    });
  };

  const handleSubmit = async () => {
    const values = await form.validateFields();
    saveMutation.mutate({ editing, values });
  };

  const refreshAll = () => {
    void rolesQuery.refetch();
    void permissionsQuery.refetch();
  };

  return (
    <div className="admin-page admin-page--scroll" aria-labelledby="roles-title">
      <PageHeader
        title="角色管理"
        titleId="roles-title"
        description="角色与权限点存储于 roles / role_permissions，管理端接口按权限点 @RequirePermission 实时校验。内置管理员与普通用户不可删除、权限不可改；可新建「运营 / 审核 / 只读」等自定义角色并勾选权限点。"
        extra={
          <>
            <Button
              icon={<ReloadOutlined />}
              onClick={refreshAll}
              loading={rolesQuery.isFetching && !rolesQuery.isPending}
            >
              刷新
            </Button>
            <Button type="primary" icon={<PlusOutlined />} onClick={openCreate}>
              新增角色
            </Button>
          </>
        }
      />

      {rolesQuery.isError ? (
        <Alert
          type="error"
          showIcon
          title="角色列表加载失败"
          description={errorMessage(rolesQuery.error)}
          style={{ marginBottom: 12 }}
          role="alert"
        />
      ) : null}
      {permissionsQuery.isError ? (
        <Alert
          type="warning"
          showIcon
          title="权限点目录加载失败，能力范围暂显示权限点 key"
          description={errorMessage(permissionsQuery.error)}
          style={{ marginBottom: 12 }}
          role="alert"
        />
      ) : null}

      {rolesQuery.isPending ? (
        <Card className="role-card">
          <Skeleton active paragraph={{ rows: 5 }} />
        </Card>
      ) : (
        <Row gutter={[16, 16]}>
          {roles.map((role) => (
            <Col xs={24} xl={12} key={role.code}>
              <RoleCard role={role} labels={labels} onEdit={openEdit} onDelete={confirmDelete} />
            </Col>
          ))}
        </Row>
      )}

      <Card className="dash-card role-note" title="权限模型说明">
        <Typography.Paragraph style={{ marginBottom: 8 }}>
          账号通过 <code>users.role</code> 关联角色编码，JWT 写入角色声明；请求进入管理接口时由
          <code>PermissionInterceptor</code> 读取角色权限点，按控制器上的 <code>@RequirePermission</code> 裁决
          （隐藏菜单与页面守卫只是体验层，绕过前端也会被后端拦截）。
        </Typography.Paragraph>
        <Typography.Paragraph style={{ marginBottom: 0 }} type="secondary">
          新增权限点由后端 <code>PermissionCatalog</code> 统一维护，本页通过 <code>GET /api/admin/permissions</code>{' '}
          动态读取；内置管理员角色始终拥有全部权限，避免误删导致后台锁死。
        </Typography.Paragraph>
      </Card>

      <Drawer
        title={editing ? `编辑角色 · ${editing.name}` : '新增角色'}
        size={520}
        open={drawerOpen}
        onClose={() => setDrawerOpen(false)}
        extra={
          <>
            <Button onClick={() => setDrawerOpen(false)}>取消</Button>
            <Button type="primary" loading={saveMutation.isPending} onClick={() => void handleSubmit()}>
              保存
            </Button>
          </>
        }
      >
        <Form form={form} layout="vertical" requiredMark>
          <Form.Item
            name="code"
            label="角色编码"
            tooltip="创建后不可修改；账号与 JWT 中以此编码关联角色。"
            rules={[
              { required: true, message: '请输入角色编码' },
              { pattern: ROLE_CODE_PATTERN, message: '需为 2–32 位小写字母/数字/连字符/下划线，且以字母开头' },
            ]}
          >
            <Input placeholder="如：reviewer、operator、readonly" disabled={Boolean(editing)} />
          </Form.Item>
          <Form.Item
            name="name"
            label="角色名称"
            rules={[{ required: true, message: '请输入角色名称' }, { max: 64, message: '最多 64 个字符' }]}
          >
            <Input placeholder="如：审核员" />
          </Form.Item>
          <Form.Item name="description" label="角色说明" rules={[{ max: 255, message: '最多 255 个字符' }]}>
            <Input.TextArea placeholder="说明该角色的职责范围" autoSize={{ minRows: 2, maxRows: 4 }} />
          </Form.Item>
          <Form.Item
            name="permissions"
            label="权限点"
            extra={
              editing?.builtIn
                ? '内置角色的权限不可修改；可修改名称与说明。'
                : '勾选的权限点决定该角色可访问的管理接口与页面；未勾选任何权限时账号无法进入管理端。'
            }
          >
            <Checkbox.Group className="role-permission-group" disabled={Boolean(editing?.builtIn)}>
              {groupedPermissions.map(([group, defs]) => (
                <div className="role-permission-block" key={group}>
                  <div className="role-permission-group-title">{group}</div>
                  <div className="role-permission-items">
                    {defs.map((def) => (
                      <Checkbox key={def.key} value={def.key} className="role-permission-item">
                        <span className="role-permission-item-label">{def.label}</span>
                        <span className="role-permission-item-key mono">{def.key}</span>
                        <span className="role-permission-item-desc">{def.description}</span>
                      </Checkbox>
                    ))}
                  </div>
                </div>
              ))}
            </Checkbox.Group>
          </Form.Item>
        </Form>
      </Drawer>
    </div>
  );
}
