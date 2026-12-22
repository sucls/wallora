import { useMemo } from 'react';
import { Badge, Button, Select, Table, Tag, Typography, type TableProps } from 'antd';
import { useTableScrollY } from '../../hooks/useTableScrollY';
import type { BatchView, TaskView } from '../../services/ingest';
import type { SourceView } from '../../services/sources';
import { formatDateTime } from '../../shared/format';

interface Props {
  batches: BatchView[];
  tasks: TaskView[];
  sources: SourceView[];
  loading: boolean;
  taskFilter: string;
  sourceFilter: string;
  onTaskFilterChange: (value: string) => void;
  onSourceFilterChange: (value: string) => void;
  onViewBatch: (batchId: number) => void;
}

const TRIGGER_META: Record<string, { label: string; color: string }> = {
  manual: { label: '手工', color: 'blue' },
  schedule: { label: '定时', color: 'purple' },
  upload: { label: '上传', color: 'cyan' },
  rescan: { label: '重扫', color: 'gold' },
  push: { label: '推送', color: 'volcano' },
};

/** 采集执行日志：每次执行任务 / 运行采集 / 定时 / 推送生成的批次记录，可按任务与图源筛选。 */
export default function BatchLogTable({
  batches,
  tasks,
  sources,
  loading,
  taskFilter,
  sourceFilter,
  onTaskFilterChange,
  onSourceFilterChange,
  onViewBatch,
}: Props) {
  const { ref, y } = useTableScrollY(118);

  const sourceNameById = useMemo(() => {
    const map = new Map<number, string>();
    sources.forEach((source) => map.set(source.id, source.name));
    return map;
  }, [sources]);

  const taskNameById = useMemo(() => {
    const map = new Map<number, string>();
    tasks.forEach((task) => map.set(task.id, task.name));
    return map;
  }, [tasks]);

  const visibleBatches = useMemo(
    () =>
      batches.filter((batch) => {
        if (taskFilter === 'none') {
          if (batch.taskId != null) return false;
        } else if (taskFilter !== 'all' && String(batch.taskId) !== taskFilter) {
          return false;
        }
        if (sourceFilter !== 'all' && String(batch.sourceId) !== sourceFilter) {
          return false;
        }
        return true;
      }),
    [batches, taskFilter, sourceFilter],
  );

  const totalStored = useMemo(() => batches.reduce((sum, batch) => sum + batch.fetched, 0), [batches]);

  const taskOptions = useMemo(
    () => [
      { value: 'all', label: '全部任务' },
      ...tasks.map((task) => ({ value: String(task.id), label: `${task.name}（#${task.id}）` })),
      { value: 'none', label: '未关联任务（定时 / 推送等）' },
    ],
    [tasks],
  );

  const columns: TableProps<BatchView>['columns'] = [
    {
      title: '批次',
      dataIndex: 'id',
      key: 'id',
      width: 66,
      render: (value: number) => (
        <Typography.Text strong style={{ fontVariantNumeric: 'tabular-nums' }}>
          #{value}
        </Typography.Text>
      ),
    },
    {
      title: '任务',
      key: 'task',
      width: 150,
      render: (_value, record) => {
        if (record.taskId == null) {
          return <span className="cell-empty">—</span>;
        }
        const name = record.taskName ?? taskNameById.get(record.taskId);
        return name ? (
          <Typography.Text ellipsis={{ tooltip: `${name}（#${record.taskId}）` }} style={{ maxWidth: 140 }}>
            {name}
          </Typography.Text>
        ) : (
          <Typography.Text type="secondary">已删除任务 #{record.taskId}</Typography.Text>
        );
      },
    },
    {
      title: '图源',
      dataIndex: 'sourceId',
      key: 'sourceId',
      width: 120,
      render: (value: number) => (
        <Typography.Text className="mono" title={sourceNameById.get(value) ?? `#${value}`}>
          {sourceNameById.get(value) ?? `#${value}`}
        </Typography.Text>
      ),
    },
    {
      title: '触发',
      dataIndex: 'trigger',
      key: 'trigger',
      width: 72,
      render: (value: string) => {
        const meta = TRIGGER_META[value] ?? { label: value, color: 'default' };
        return <Tag color={meta.color}>{meta.label}</Tag>;
      },
    },
    {
      title: '状态',
      key: 'state',
      width: 88,
      render: (_value, record) =>
        record.finishedAt ? (
          <Badge status="success" text="已完成" />
        ) : (
          <Badge status="processing" text="进行中" />
        ),
    },
    {
      title: '发现',
      dataIndex: 'discovered',
      key: 'discovered',
      width: 58,
      align: 'right',
    },
    {
      title: '已入库',
      dataIndex: 'fetched',
      key: 'fetched',
      width: 68,
      align: 'right',
      render: (value: number) => <Typography.Text strong>{value}</Typography.Text>,
    },
    {
      title: '跳过',
      dataIndex: 'skipped',
      key: 'skipped',
      width: 58,
      align: 'right',
      render: (value: number) => (
        <Typography.Text type={value > 0 ? 'secondary' : undefined}>{value}</Typography.Text>
      ),
    },
    {
      title: '失败',
      dataIndex: 'failed',
      key: 'failed',
      width: 58,
      align: 'right',
      render: (value: number) =>
        value > 0 ? (
          <Typography.Text type="danger" strong>
            {value}
          </Typography.Text>
        ) : (
          <span className="cell-empty">0</span>
        ),
    },
    {
      title: '检索词',
      key: 'query',
      width: 126,
      ellipsis: true,
      render: (_value, record) => {
        const params = record.params as { query?: unknown } | undefined;
        const query = typeof params?.query === 'string' ? params.query : '';
        return query ? (
          <Typography.Text ellipsis={{ tooltip: query }} style={{ maxWidth: 116 }}>
            {query}
          </Typography.Text>
        ) : (
          <span className="cell-empty">（全量）</span>
        );
      },
    },
    {
      title: '开始时间',
      dataIndex: 'startedAt',
      key: 'startedAt',
      width: 156,
      render: (value: string) => (
        <Typography.Text style={{ fontSize: 13, fontVariantNumeric: 'tabular-nums' }}>
          {formatDateTime(value)}
        </Typography.Text>
      ),
    },
    {
      title: '结束时间',
      dataIndex: 'finishedAt',
      key: 'finishedAt',
      width: 156,
      render: (value: string | null | undefined) =>
        value ? (
          <Typography.Text style={{ fontSize: 13, fontVariantNumeric: 'tabular-nums' }}>
            {formatDateTime(value)}
          </Typography.Text>
        ) : (
          <span className="cell-empty">—</span>
        ),
    },
    {
      title: '操作',
      key: 'actions',
      width: 102,
      fixed: 'right',
      render: (_value, record) => (
        <Button type="link" size="small" onClick={() => onViewBatch(record.id)} style={{ paddingInline: 0 }}>
          查看采集结果
        </Button>
      ),
    },
  ];

  return (
    <div className="table-card batches-table-card" ref={ref}>
      <div className="table-toolbar">
        <div className="table-toolbar-left">
          <Select
            value={taskFilter}
            onChange={onTaskFilterChange}
            style={{ width: 210 }}
            aria-label="按任务筛选执行日志"
            options={taskOptions}
          />
          <Select
            value={sourceFilter}
            onChange={onSourceFilterChange}
            style={{ width: 170 }}
            aria-label="按图源筛选执行日志"
            options={[
              { value: 'all', label: '全部图源' },
              ...sources.map((source) => ({ value: String(source.id), label: source.name })),
            ]}
          />
        </div>
        <span className="table-summary">
          共 <strong>{visibleBatches.length}</strong> 条执行日志 · 累计入库 {totalStored} 张
        </span>
      </div>
      <Table<BatchView>
        rowKey="id"
        size="middle"
        columns={columns}
        dataSource={visibleBatches}
        loading={loading}
        scroll={{ x: 1320, y }}
        pagination={{
          pageSize: 10,
          showSizeChanger: false,
          showTotal: (total) => `共 ${total} 条日志`,
          size: 'small',
        }}
        locale={{
          emptyText: loading ? '加载中…' : '还没有执行日志，先新建任务并执行，或直接使用上方「运行采集」',
        }}
      />
    </div>
  );
}
