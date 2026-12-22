import {
  ApiOutlined,
  ExportOutlined,
  FolderOpenOutlined,
  GlobalOutlined,
  PlusOutlined,
  ReloadOutlined,
  SearchOutlined,
} from '@ant-design/icons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  App,
  Button,
  Input,
  Segmented,
  Space,
  Switch,
  Table,
  Tag,
  Typography,
  type TableProps,
} from 'antd';
import { useMemo, useState } from 'react';
import PageHeader from '../../components/PageHeader';
import { useTableScrollY } from '../../hooks/useTableScrollY';
import type { SourceView } from '../../services/sources';
import { listSources, updateSource } from '../../services/sources';
import { errorMessage, formatDateTime, shortClassName } from '../../shared/format';
import { SOURCE_TYPE_LABELS } from './configTemplates';
import SourceFormDrawer from './SourceFormDrawer';

const TYPE_COLORS: Record<string, string> = {
  api: 'geekblue',
  site: 'cyan',
  upload: 'purple',
  directory: 'gold',
  generate: 'magenta',
  push: 'volcano',
};

type StatusFilter = 'all' | 'enabled' | 'disabled';

export default function SourcesPage() {
  const { message } = App.useApp();
  const queryClient = useQueryClient();
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [editing, setEditing] = useState<SourceView | null>(null);
  const [keyword, setKeyword] = useState('');
  const [statusFilter, setStatusFilter] = useState<StatusFilter>('all');
  const { ref, y } = useTableScrollY(124);

  const sourcesQuery = useQuery({ queryKey: ['sources'], queryFn: listSources });
  const toggleMutation = useMutation({
    mutationFn: (vars: { id: number; enabled: boolean }) => updateSource(vars.id, { enabled: vars.enabled }),
    onSuccess: (_data, vars) => {
      message.success(vars.enabled ? '图源已启用' : '图源已停用');
      void queryClient.invalidateQueries({ queryKey: ['sources'] });
    },
    onError: (error) => message.error(errorMessage(error)),
  });

  const openCreate = () => {
    setEditing(null);
    setDrawerOpen(true);
  };

  const openEdit = (record: SourceView) => {
    setEditing(record);
    setDrawerOpen(true);
  };

  const allSources = sourcesQuery.data ?? [];
  const enabledCount = allSources.filter((item) => item.enabled).length;

  const filteredSources = useMemo(() => {
    const kw = keyword.trim().toLowerCase();
    return allSources.filter((source) => {
      if (statusFilter === 'enabled' && !source.enabled) return false;
      if (statusFilter === 'disabled' && source.enabled) return false;
      if (!kw) return true;
      return (
        source.name.toLowerCase().includes(kw) ||
        source.adapterBean.toLowerCase().includes(kw) ||
        (SOURCE_TYPE_LABELS[source.adapterType] ?? '').toLowerCase().includes(kw)
      );
    });
  }, [allSources, keyword, statusFilter]);

  const columns: TableProps<SourceView>['columns'] = [
    {
      title: '图源',
      dataIndex: 'name',
      key: 'name',
      width: 260,
      render: (_value, record) => (
        <div className="cell-main">
          <span
            className={`cell-avatar ${record.adapterType === 'site' ? 'cell-avatar--cyan' : ''}`}
            aria-hidden="true"
          >
            {record.adapterType === 'directory' ? (
              <FolderOpenOutlined />
            ) : record.adapterType === 'site' ? (
              <GlobalOutlined />
            ) : (
              <ApiOutlined />
            )}
          </span>
          <div className="cell-main-text">
            <span className="cell-name" title={record.name}>
              {record.name}
            </span>
            <div className="cell-sub">
              {record.configured ? (
                <Tag color="blue" style={{ marginInlineEnd: 0 }}>
                  库内定义
                </Tag>
              ) : (
                <Tag style={{ marginInlineEnd: 0 }}>默认定义</Tag>
              )}
            </div>
          </div>
        </div>
      ),
    },
    {
      title: '类型',
      dataIndex: 'adapterType',
      key: 'adapterType',
      width: 100,
      render: (value: string) => (
        <Tag color={TYPE_COLORS[value] ?? 'default'}>{SOURCE_TYPE_LABELS[value] ?? value}</Tag>
      ),
    },
    {
      title: '官网',
      dataIndex: 'homepageUrl',
      key: 'homepageUrl',
      width: 110,
      render: (value: string | null | undefined) =>
        value ? (
          <Typography.Link href={value} target="_blank" rel="noopener noreferrer" title={value}>
            <ExportOutlined style={{ marginInlineEnd: 4 }} />
            访问官网
          </Typography.Link>
        ) : (
          <span className="cell-empty">—</span>
        ),
    },
    {
      title: '状态',
      dataIndex: 'enabled',
      key: 'enabled',
      width: 150,
      render: (_value, record) => {
        const toggling = toggleMutation.isPending && toggleMutation.variables?.id === record.id;
        return (
          <Space size={8}>
            <Switch
              checked={record.enabled}
              size="small"
              loading={toggling}
              onChange={(checked) => toggleMutation.mutate({ id: record.id, enabled: checked })}
              aria-label={`${record.enabled ? '停用' : '启用'}图源 ${record.name}`}
            />
            <Typography.Text type={record.enabled ? undefined : 'secondary'} style={{ fontSize: 13 }}>
              {record.enabled ? '启用' : '已停用'}
            </Typography.Text>
          </Space>
        );
      },
    },
    {
      title: '适配器',
      dataIndex: 'adapterBean',
      key: 'adapterBean',
      render: (value: string) => (
        <Typography.Text className="mono" type="secondary" title={value}>
          {shortClassName(value)}
        </Typography.Text>
      ),
    },
    {
      title: '最近采集',
      dataIndex: 'lastSyncAt',
      key: 'lastSyncAt',
      width: 190,
      render: (value: string | null | undefined) =>
        value ? (
          <Typography.Text style={{ fontSize: 13, fontVariantNumeric: 'tabular-nums' }}>
            {formatDateTime(value)}
          </Typography.Text>
        ) : (
          <span className="cell-empty">从未采集</span>
        ),
    },
    {
      title: '操作',
      key: 'actions',
      width: 88,
      fixed: 'right',
      render: (_value, record) =>
        record.adapterType === 'push' ? (
          <Typography.Text type="secondary">—</Typography.Text>
        ) : (
          <Button type="link" size="small" onClick={() => openEdit(record)} style={{ paddingInline: 0 }}>
            编辑
          </Button>
        ),
    },
  ];

  const emptyText = sourcesQuery.isPending
    ? '加载中…'
    : keyword.trim() || statusFilter !== 'all'
      ? '没有符合筛选条件的图源，试试清空搜索或切换状态。'
      : '还没有图源。点击右上角「新增图源」创建第一个声明式图源。';

  return (
    <div className="admin-page" aria-labelledby="sources-title">
      <PageHeader
        title="图源管理"
        titleId="sources-title"
        description="维护声明式图源（API / 站点 / 本地目录）。库内配置保存后即时生效，并覆盖同名 YAML 或代码默认定义；停用后该图源不再参与采集。"
        extra={
          <>
            <Button
              icon={<ReloadOutlined />}
              onClick={() => void sourcesQuery.refetch()}
              loading={sourcesQuery.isFetching && !sourcesQuery.isPending}
            >
              刷新
            </Button>
            <Button type="primary" icon={<PlusOutlined />} onClick={openCreate}>
              新增图源
            </Button>
          </>
        }
      />

      {sourcesQuery.isError ? (
        <Alert
          type="error"
          showIcon
          title="图源列表加载失败"
          description={errorMessage(sourcesQuery.error)}
          action={
            <Button size="small" onClick={() => void sourcesQuery.refetch()}>
              重试
            </Button>
          }
          style={{ marginBottom: 16 }}
          role="alert"
        />
      ) : null}

      <div className="table-card" ref={ref}>
        <div className="table-toolbar">
          <div className="table-toolbar-left">
            <Input
              allowClear
              prefix={<SearchOutlined />}
              placeholder="搜索图源名称、适配器或类型"
              aria-label="搜索图源"
              value={keyword}
              onChange={(event) => setKeyword(event.target.value)}
              style={{ width: 272 }}
            />
            <Segmented
              value={statusFilter}
              onChange={(value) => setStatusFilter(value as StatusFilter)}
              options={[
                { label: `全部 ${allSources.length}`, value: 'all' },
                { label: `启用 ${enabledCount}`, value: 'enabled' },
                { label: `停用 ${allSources.length - enabledCount}`, value: 'disabled' },
              ]}
            />
          </div>
          <span className="table-summary">
            共 <strong>{filteredSources.length}</strong> 个图源
          </span>
        </div>
        <Table<SourceView>
          rowKey="id"
          size="middle"
          columns={columns}
          dataSource={filteredSources}
          loading={sourcesQuery.isPending}
          pagination={false}
          scroll={{ x: 980, y }}
          locale={{ emptyText }}
        />
      </div>

      <p className="page-footnote">
        配置格式与字段说明见 docs/api/admin-ingest.md；密钥只写 <code>{'${ENV_NAME}'}</code>
        ，服务端保存时会校验必填项、字段路径、模板变量与环境变量是否可解析。
      </p>

      <SourceFormDrawer open={drawerOpen} source={editing} onClose={() => setDrawerOpen(false)} />
    </div>
  );
}
