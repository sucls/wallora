import {
  DeleteOutlined,
  EditOutlined,
  HistoryOutlined,
  MoreOutlined,
  PlayCircleOutlined,
  SearchOutlined,
} from '@ant-design/icons';
import {
  App,
  Button,
  Dropdown,
  Input,
  Select,
  Space,
  Switch,
  Table,
  Tag,
  Typography,
  type MenuProps,
  type TableProps,
} from 'antd';
import { useMemo, useState } from 'react';
import { useTableScrollY } from '../../hooks/useTableScrollY';
import type { TaskView } from '../../services/ingest';
import { formatDateTime } from '../../shared/format';

interface Props {
  tasks: TaskView[];
  loading: boolean;
  runningTaskId: number | null;
  togglingTaskId: number | null;
  onRun: (task: TaskView) => void;
  onViewLogs: (task: TaskView) => void;
  onEdit: (task: TaskView) => void;
  onDelete: (task: TaskView) => void;
  onToggle: (task: TaskView, enabled: boolean) => void;
}

type StatusFilter = 'all' | 'enabled' | 'disabled';

/** 采集任务列表：每行一个可复用的采集配置，可直接「执行」并产出执行日志。 */
export default function TaskTable({
  tasks,
  loading,
  runningTaskId,
  togglingTaskId,
  onRun,
  onViewLogs,
  onEdit,
  onDelete,
  onToggle,
}: Props) {
  const { modal } = App.useApp();
  const [keyword, setKeyword] = useState('');
  const [statusFilter, setStatusFilter] = useState<StatusFilter>('all');
  const { ref, y } = useTableScrollY(118);

  const visibleTasks = useMemo(() => {
    const kw = keyword.trim().toLowerCase();
    return tasks.filter((task) => {
      if (statusFilter === 'enabled' && !task.enabled) return false;
      if (statusFilter === 'disabled' && task.enabled) return false;
      if (!kw) return true;
      return [task.name, task.sourceName ?? '', task.query, task.categoryName ?? ''].some((text) =>
        text.toLowerCase().includes(kw),
      );
    });
  }, [tasks, keyword, statusFilter]);

  const enabledCount = tasks.filter((task) => task.enabled).length;

  const confirmDelete = (task: TaskView) => {
    modal.confirm({
      title: `删除任务「${task.name}」？`,
      content: '历史执行日志会保留，但不再关联任务名称。',
      okText: '删除',
      cancelText: '取消',
      okButtonProps: { danger: true },
      onOk: () => onDelete(task),
    });
  };

  const moreMenu = (record: TaskView): MenuProps => ({
    items: [{ key: 'delete', label: '删除任务', icon: <DeleteOutlined />, danger: true }],
    onClick: ({ key }) => {
      if (key === 'delete') {
        confirmDelete(record);
      }
    },
  });

  const columns: TableProps<TaskView>['columns'] = [
    {
      title: '任务',
      key: 'name',
      width: 180,
      render: (_value, record) => (
        <div className="batch-log-title">
          <span className="cell-name">{record.name}</span>
          {/*<span className="cell-sub mono">#{record.id}</span>*/}
        </div>
      ),
    },
    {
      title: '图源',
      dataIndex: 'sourceName',
      key: 'sourceName',
      width: 104,
      render: (value: string | null | undefined, record) => (
        <Typography.Text className="mono" title={value ?? `#${record.sourceId}`}>
          {value ?? `#${record.sourceId}`}
        </Typography.Text>
      ),
    },
    {
      title: '检索词',
      dataIndex: 'query',
      key: 'query',
      width: 112,
      ellipsis: true,
      render: (value: string) =>
        value ? (
          <Typography.Text ellipsis={{ tooltip: value }} style={{ maxWidth: 120 }}>
            {value}
          </Typography.Text>
        ) : (
          <span className="cell-empty">（全量）</span>
        ),
    },
    {
      title: '归入分类',
      dataIndex: 'categoryName',
      key: 'category',
      width: 92,
      render: (value: string | null | undefined, record) =>
        value ? (
          <Tag color="blue">{value}</Tag>
        ) : record.categorySlug ? (
          <Tag>{record.categorySlug}</Tag>
        ) : (
          <span className="cell-empty">—</span>
        ),
    },
    {
      title: '最多处理',
      dataIndex: 'maxItems',
      key: 'maxItems',
      width: 68,
      align: 'right',
      render: (value: number) => <Typography.Text style={{ fontVariantNumeric: 'tabular-nums' }}>{value}</Typography.Text>,
    },
    {
      title: '状态',
      dataIndex: 'enabled',
      key: 'enabled',
      width: 84,
      render: (value: boolean, record) => (
        <Space size={6}>
          <Switch
            size="small"
            checked={value}
            loading={togglingTaskId === record.id}
            aria-label={`${value ? '停用' : '启用'}任务 ${record.name}`}
            onChange={(checked) => onToggle(record, checked)}
          />
          <span style={{ fontSize: 12.5, color: value ? '#16a34a' : '#94a3b8' }}>{value ? '启用' : '停用'}</span>
        </Space>
      ),
    },
    {
      title: '最近执行',
      key: 'lastRun',
      width: 120,
      render: (_value, record) => {
        if (!record.lastRunAt || !record.lastRun) {
          return <span className="cell-empty">未执行</span>;
        }
        // 列内只显示「月-日 时:分」与关键计数，完整时间放在悬浮提示，避免这一列占太宽
        const date = new Date(record.lastRunAt);
        const shortTime = Number.isNaN(date.getTime())
          ? formatDateTime(record.lastRunAt)
          : `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')} ${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`;
        const { stored, skipped, failed } = record.lastRun;
        return (
          <div className="batch-log-title" title={`最近执行：${formatDateTime(record.lastRunAt)}`}>
            <span className="cell-sub" style={{ fontSize: 12.5, fontVariantNumeric: 'tabular-nums' }}>
              {shortTime}
            </span>
            <span className="cell-sub" style={{ fontVariantNumeric: 'tabular-nums' }}>
              入库 {stored}
              {skipped > 0 ? ` · 跳过 ${skipped}` : ''}
              {failed > 0 ? (
                <>
                  {' · '}
                  <Typography.Text type="danger">失败 {failed}</Typography.Text>
                </>
              ) : null}
            </span>
          </div>
        );
      },
    },
    {
      title: '操作',
      key: 'actions',
      width: 136,
      fixed: 'right',
      render: (_value, record) => (
        <Space size={2} className="task-actions">
          <Button
            type="link"
            size="small"
            icon={<PlayCircleOutlined />}
            loading={runningTaskId === record.id}
            disabled={!record.enabled}
            onClick={() => onRun(record)}
            style={{ paddingInline: 4 }}
          >
            执行
          </Button>
          <Button
            type="link"
            size="small"
            icon={<HistoryOutlined />}
            onClick={() => onViewLogs(record)}
            style={{ paddingInline: 4 }}
          >
            日志
          </Button>
          <Button
            type="link"
            size="small"
            icon={<EditOutlined />}
            onClick={() => onEdit(record)}
            style={{ paddingInline: 4 }}
          >
            编辑
          </Button>
          <Dropdown trigger={['click']} placement="bottomRight" menu={moreMenu(record)}>
            <Button
              type="text"
              size="small"
              icon={<MoreOutlined />}
              aria-label={`更多操作 ${record.name}`}
              title="更多操作"
              style={{ paddingInline: 4 }}
            />
          </Dropdown>
        </Space>
      ),
    },
  ];

  return (
    <div className="table-card batches-table-card" ref={ref}>
      <div className="table-toolbar">
        <div className="table-toolbar-left">
          <Input
            prefix={<SearchOutlined />}
            allowClear
            placeholder="搜索任务名称 / 图源 / 检索词"
            aria-label="搜索采集任务"
            value={keyword}
            onChange={(event) => setKeyword(event.target.value)}
            style={{ width: 240 }}
          />
          <Select
            value={statusFilter}
            onChange={setStatusFilter}
            style={{ width: 120 }}
            aria-label="按状态筛选任务"
            options={[
              { value: 'all', label: '全部状态' },
              { value: 'enabled', label: '启用' },
              { value: 'disabled', label: '停用' },
            ]}
          />
        </div>
        <span className="table-summary">
          共 <strong>{visibleTasks.length}</strong> 个任务 · 启用 {enabledCount} 个
        </span>
      </div>
      <Table<TaskView>
        rowKey="id"
        size="middle"
        columns={columns}
        dataSource={visibleTasks}
        loading={loading}
        scroll={{ x: 980, y }}
        pagination={{
          pageSize: 10,
          showSizeChanger: false,
          showTotal: (total) => `共 ${total} 个任务`,
          size: 'small',
        }}
        locale={{
          emptyText: loading
            ? '加载中…'
            : tasks.length === 0
              ? '还没有采集任务：点击右上角「新建任务」，或直接使用上方「运行采集」自动生成任务'
              : '没有匹配的任务',
        }}
      />
    </div>
  );
}
