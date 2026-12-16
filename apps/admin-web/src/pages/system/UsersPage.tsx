import { EditOutlined, ReloadOutlined, SearchOutlined, TeamOutlined } from '@ant-design/icons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  App,
  Avatar,
  Badge,
  Button,
  Drawer,
  Form,
  Input,
  Segmented,
  Select,
  Space,
  Switch,
  Table,
  Tag,
  Tooltip,
  Typography,
  type TableProps,
} from 'antd';
import { useMemo, useState } from 'react';
import PageHeader from '../../components/PageHeader';
import { useTableScrollY } from '../../hooks/useTableScrollY';
import { fetchMe } from '../../services/auth';
import {
  listRoles,
  listUsers,
  updateUser,
  type AdminUserUpdateRequest,
  type AdminUserView,
} from '../../services/users';
import { errorMessage, formatDateTime } from '../../shared/format';

interface UserEditValues {
  nickname: string;
  role: string;
  status: 'active' | 'disabled';
}

export default function UsersPage() {
  const { message } = App.useApp();
  const queryClient = useQueryClient();
  const [keyword, setKeyword] = useState('');
  const [roleFilter, setRoleFilter] = useState<string>('all');
  const [statusFilter, setStatusFilter] = useState<'all' | 'active' | 'disabled'>('all');
  const [editOpen, setEditOpen] = useState(false);
  const [editingUser, setEditingUser] = useState<AdminUserView | null>(null);
  const [form] = Form.useForm<UserEditValues>();
  const { ref, y } = useTableScrollY(168);

  const meQuery = useQuery({ queryKey: ['me'], queryFn: fetchMe });
  const rolesQuery = useQuery({ queryKey: ['roles'], queryFn: listRoles });
  const usersQuery = useQuery({
    queryKey: ['admin-users', { role: roleFilter, status: statusFilter }],
    queryFn: () =>
      listUsers({
        role: roleFilter === 'all' ? undefined : roleFilter,
        status: statusFilter === 'all' ? undefined : statusFilter,
      }),
  });

  const roles = rolesQuery.data ?? [];
  const roleOptions = useMemo(
    () => roles.map((role) => ({ value: role.code, label: role.name })),
    [roles],
  );

  const invalidate = () => {
    void queryClient.invalidateQueries({ queryKey: ['admin-users'] });
    void queryClient.invalidateQueries({ queryKey: ['roles'] });
    void queryClient.invalidateQueries({ queryKey: ['me'] });
  };

  const updateMutation = useMutation({
    mutationFn: (vars: { id: number; body: AdminUserUpdateRequest }) => updateUser(vars.id, vars.body),
    onSuccess: (user) => {
      message.success(`已更新 ${user.nickname || user.email || user.phone || `#${user.id}`}`);
      setEditOpen(false);
      invalidate();
    },
    onError: (error) => message.error(errorMessage(error)),
  });

  const meId = meQuery.data?.userId ?? null;
  const users = usersQuery.data ?? [];
  const keywordLower = keyword.trim().toLowerCase();
  const visibleUsers = useMemo(() => {
    if (!keywordLower) return users;
    return users.filter((user) =>
      [user.nickname, user.email, user.phone].some(
        (value) => value && value.toLowerCase().includes(keywordLower),
      ),
    );
  }, [users, keywordLower]);

  const disabledCount = useMemo(
    () => users.filter((user) => user.status !== 'active').length,
    [users],
  );

  const openEdit = (record: AdminUserView) => {
    setEditingUser(record);
    form.setFieldsValue({
      nickname: record.nickname ?? '',
      role: record.role,
      status: (record.status as 'active' | 'disabled') ?? 'active',
    });
    setEditOpen(true);
  };

  const submitEdit = async () => {
    if (!editingUser) return;
    const values = await form.validateFields();
    const self = meId !== null && editingUser.id === meId;
    updateMutation.mutate({
      id: editingUser.id,
      body: {
        nickname: values.nickname.trim(),
        ...(self ? {} : { role: values.role, status: values.status }),
      },
    });
  };

  const editingSelf = editingUser !== null && meId !== null && editingUser.id === meId;

  const columns: TableProps<AdminUserView>['columns'] = [
    {
      title: '用户',
      key: 'user',
      render: (_value, record) => {
        const display = record.nickname || record.email || record.phone || `用户 #${record.id}`;
        const initial = display.slice(0, 1).toUpperCase();
        const self = meId !== null && record.id === meId;
        return (
          <div className="cell-main">
            <Avatar className={`user-avatar ${record.role === 'admin' ? 'user-avatar--admin' : ''}`}>
              {initial}
            </Avatar>
            <div className="cell-main-text">
              <span className="cell-name">
                {display}
                {self ? <Tag className="self-tag">当前账号</Tag> : null}
              </span>
              <div className="cell-sub">
                {record.email ? <span>{record.email}</span> : null}
                {record.phone ? <span>{record.phone}</span> : null}
                <span className="mono">#{record.id}</span>
              </div>
            </div>
          </div>
        );
      },
    },
    {
      title: '角色',
      dataIndex: 'role',
      key: 'role',
      width: 160,
      render: (value: string, record) => {
        const self = meId !== null && record.id === meId;
        const select = (
          <Select
            size="small"
            value={value}
            style={{ width: 132 }}
            disabled={self || updateMutation.isPending || rolesQuery.isPending}
            aria-label={`修改 ${record.nickname || record.email || record.id} 的角色`}
            options={roleOptions}
            onChange={(next) => updateMutation.mutate({ id: record.id, body: { role: next } })}
          />
        );
        return self ? (
          <Tooltip title="不能修改当前登录账号自己的角色">{select}</Tooltip>
        ) : (
          select
        );
      },
    },
    {
      title: '状态',
      dataIndex: 'status',
      key: 'status',
      width: 138,
      render: (value: string, record) => {
        const self = meId !== null && record.id === meId;
        const active = value === 'active';
        const control = (
          <Space size={8}>
            <Switch
              size="small"
              checked={active}
              disabled={self || updateMutation.isPending}
              aria-label={`${active ? '停用' : '启用'} ${record.nickname || record.email || record.id}`}
              onChange={(checked) =>
                updateMutation.mutate({ id: record.id, body: { status: checked ? 'active' : 'disabled' } })
              }
            />
            <Badge status={active ? 'success' : 'default'} text={active ? '正常' : '已停用'} />
          </Space>
        );
        return self ? <Tooltip title="不能修改当前登录账号自己的状态">{control}</Tooltip> : control;
      },
    },
    {
      title: '注册时间',
      dataIndex: 'createdAt',
      key: 'createdAt',
      width: 176,
      render: (value: string | undefined) => (
        <Typography.Text type="secondary" style={{ fontSize: 13, fontVariantNumeric: 'tabular-nums' }}>
          {formatDateTime(value)}
        </Typography.Text>
      ),
    },
    {
      title: '操作',
      key: 'actions',
      width: 92,
      fixed: 'right',
      render: (_value, record) => (
        <Button
          type="link"
          size="small"
          icon={<EditOutlined />}
          style={{ paddingInline: 0 }}
          onClick={() => openEdit(record)}
        >
          编辑
        </Button>
      ),
    },
  ];

  return (
    <div className="admin-page" aria-labelledby="users-title">
      <PageHeader
        title="用户管理"
        titleId="users-title"
        description="查看已注册账号并编辑昵称、角色与启用状态；角色来自「角色管理」的自定义与内置角色。系统始终至少保留一个启用中的管理员，且不能修改自己的角色与状态，避免误操作锁死后台。"
        extra={
          <Button
            icon={<ReloadOutlined />}
            onClick={() => void usersQuery.refetch()}
            loading={usersQuery.isFetching && !usersQuery.isPending}
          >
            刷新
          </Button>
        }
      />

      {usersQuery.isError ? (
        <Alert
          type="error"
          showIcon
          title="用户列表加载失败"
          description={errorMessage(usersQuery.error)}
          style={{ marginBottom: 12 }}
          role="alert"
        />
      ) : null}

      <div className="table-card" ref={ref}>
        <div className="table-toolbar">
          <div className="table-toolbar-left">
            <Input
              allowClear
              prefix={<SearchOutlined />}
              placeholder="搜索昵称、邮箱或手机号"
              aria-label="搜索用户"
              value={keyword}
              onChange={(event) => setKeyword(event.target.value)}
              style={{ width: 250 }}
            />
            <Select
              value={roleFilter}
              onChange={setRoleFilter}
              style={{ width: 150 }}
              aria-label="按角色筛选"
              loading={rolesQuery.isPending}
              options={[{ value: 'all', label: '全部角色' }, ...roleOptions]}
            />
            <Segmented
              value={statusFilter}
              onChange={(value) => setStatusFilter(value as 'all' | 'active' | 'disabled')}
              options={[
                { label: '全部状态', value: 'all' },
                { label: '正常', value: 'active' },
                { label: `已停用 ${disabledCount}`, value: 'disabled' },
              ]}
            />
          </div>
          <span className="table-summary">
            共 <strong>{visibleUsers.length}</strong> 个账号
          </span>
        </div>
        <Table<AdminUserView>
          rowKey="id"
          size="middle"
          columns={columns}
          dataSource={visibleUsers}
          loading={usersQuery.isPending}
          scroll={{ x: 920, y }}
          pagination={{
            pageSize: 15,
            showSizeChanger: false,
            showTotal: (total) => `共 ${total} 个账号`,
            size: 'small',
          }}
          locale={{
            emptyText: usersQuery.isPending ? '加载中…' : '没有符合条件的账号',
          }}
        />
      </div>
      <p className="page-footnote">
        <TeamOutlined /> 角色与权限点维护见「系统管理 → 角色管理」；账号停用后 refresh token 立即失效，access token 最迟于 TTL 过期失效。
      </p>

      <Drawer
        title={editingUser ? `编辑用户 · ${editingUser.nickname || editingUser.email || `#${editingUser.id}`}` : '编辑用户'}
        size={440}
        open={editOpen}
        onClose={() => setEditOpen(false)}
        extra={
          <Space>
            <Button onClick={() => setEditOpen(false)}>取消</Button>
            <Button type="primary" loading={updateMutation.isPending} onClick={() => void submitEdit()}>
              保存
            </Button>
          </Space>
        }
      >
        <Form form={form} layout="vertical" requiredMark>
          <Form.Item
            name="nickname"
            label="昵称"
            rules={[{ required: true, message: '请输入昵称' }, { max: 64, message: '最多 64 个字符' }]}
          >
            <Input placeholder="用户昵称" />
          </Form.Item>
          <Form.Item
            name="role"
            label="角色"
            tooltip={editingSelf ? '不能修改当前登录账号自己的角色' : '角色决定可访问的管理端接口与页面'}
            rules={[{ required: true, message: '请选择角色' }]}
          >
            <Select options={roleOptions} disabled={editingSelf} />
          </Form.Item>
          <Form.Item
            name="status"
            label="状态"
            tooltip={editingSelf ? '不能停用当前登录账号' : '停用后无法登录且 refresh token 立即失效'}
            rules={[{ required: true }]}
          >
            <Select
              disabled={editingSelf}
              options={[
                { value: 'active', label: '正常' },
                { value: 'disabled', label: '停用' },
              ]}
            />
          </Form.Item>
          {editingUser?.email || editingUser?.phone ? (
            <Typography.Paragraph type="secondary" style={{ fontSize: 12.5 }}>
              登录账号：{editingUser?.email ?? ''} {editingUser?.phone ?? ''}（账号标识不可在此修改）
            </Typography.Paragraph>
          ) : null}
        </Form>
      </Drawer>
    </div>
  );
}
