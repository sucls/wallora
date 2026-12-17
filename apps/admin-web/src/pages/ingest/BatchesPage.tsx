import {
  CheckCircleOutlined,
  CloseCircleOutlined,
  HistoryOutlined,
  PictureOutlined,
  PlayCircleOutlined,
  ReloadOutlined,
  ThunderboltOutlined,
} from '@ant-design/icons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  App,
  Badge,
  Button,
  Card,
  Col,
  Form,
  Input,
  InputNumber,
  Row,
  Select,
  Table,
  Tag,
  Typography,
  type TableProps,
} from 'antd';
import { useEffect, useMemo, useState } from 'react';
import PageHeader from '../../components/PageHeader';
import { useTableScrollY } from '../../hooks/useTableScrollY';
import { listCategories } from '../../services/categories';
import type { BatchView, RunRequest } from '../../services/ingest';
import { listBatches, runIngest } from '../../services/ingest';
import { listSources } from '../../services/sources';
import { errorMessage, formatDateTime } from '../../shared/format';
import BatchItemsDrawer from './BatchItemsDrawer';
import { SOURCE_TYPE_LABELS } from './configTemplates';

interface RunFormValues {
  source: string;
  query?: string;
  categorySlug?: string;
  limit: number;
}

const TRIGGER_META: Record<string, { label: string; color: string }> = {
  manual: { label: '手工', color: 'blue' },
  schedule: { label: '定时', color: 'purple' },
  upload: { label: '上传', color: 'cyan' },
  rescan: { label: '重扫', color: 'gold' },
};

const FLOW_STEPS = [
  { index: 1, title: '选择图源', hint: '已配置的图片来源' },
  { index: 2, title: '输入关键词 / 分类', hint: '按关键字检索，可留空全量' },
  { index: 3, title: '运行采集', hint: '同步执行并打开采集结果' },
  { index: 4, title: '查看日志与图片', hint: '结果缩略图 + 逐条处理日志' },
];

export default function BatchesPage() {
  const { message } = App.useApp();
  const queryClient = useQueryClient();
  const [form] = Form.useForm<RunFormValues>();
  const [runError, setRunError] = useState<string | null>(null);
  const [selectedBatchId, setSelectedBatchId] = useState<number | null>(null);
  const [sourceFilter, setSourceFilter] = useState<string>('all');
  const { ref, y } = useTableScrollY(118);

  const sourcesQuery = useQuery({ queryKey: ['sources'], queryFn: listSources });
  const categoriesQuery = useQuery({ queryKey: ['admin-categories'], queryFn: listCategories });
  const batchesQuery = useQuery({
    queryKey: ['batches'],
    queryFn: listBatches,
    refetchInterval: 10_000,
  });

  const sources = sourcesQuery.data;
  const sourceNameById = useMemo(() => {
    const map = new Map<number, string>();
    (sources ?? []).forEach((source) => map.set(source.id, source.name));
    return map;
  }, [sources]);
  const enabledSourceOptions = useMemo(
    () =>
      (sources ?? []).map((source) => ({
        value: source.name,
        label: `${source.name} · ${SOURCE_TYPE_LABELS[source.adapterType] ?? source.adapterType}${source.enabled ? '' : '（已停用）'}`,
        disabled: !source.enabled,
      })),
    [sources],
  );
  const categoryOptions = useMemo(
    () =>
      (categoriesQuery.data ?? [])
        .filter((category) => category.parentId != null)
        .map((category) => ({
          value: category.slug,
          label: `${category.name}（${category.slug}）`,
        })),
    [categoriesQuery.data],
  );

  useEffect(() => {
    if (!sources || sources.length === 0) {
      return;
    }
    const current = form.getFieldValue('source') as string | undefined;
    if (current && sources.some((source) => source.name === current && source.enabled)) {
      return;
    }
    const firstEnabled = sources.find((source) => source.enabled);
    if (firstEnabled) {
      form.setFieldValue('source', firstEnabled.name);
    }
  }, [sources, form]);

  const runMutation = useMutation({
    mutationFn: (body: RunRequest) => runIngest(body),
    onSuccess: (summary) => {
      setRunError(null);
      message.success(
        `采集完成：发现 ${summary.discovered}，入库 ${summary.stored}，跳过 ${summary.skipped}，失败 ${summary.failed}`,
      );
      void queryClient.invalidateQueries({ queryKey: ['batches'] });
      void queryClient.invalidateQueries({ queryKey: ['sources'] });
      if (summary.batchId > 0) {
        setSelectedBatchId(summary.batchId);
      }
    },
    onError: (error) => {
      const text = errorMessage(error, '采集触发失败');
      setRunError(text);
      message.error(text);
    },
  });

  const handleRun = (values: RunFormValues) => {
    setRunError(null);
    runMutation.mutate({
      source: values.source,
      query: values.query ?? '',
      categorySlug: values.categorySlug || undefined,
      limit: values.limit,
    });
  };

  const batches = batchesQuery.data ?? [];
  const visibleBatches = useMemo(
    () =>
      sourceFilter === 'all'
        ? batches
        : batches.filter((batch) => String(batch.sourceId) === sourceFilter),
    [batches, sourceFilter],
  );
  const totals = useMemo(
    () =>
      batches.reduce(
        (acc, batch) => ({
          discovered: acc.discovered + batch.discovered,
          stored: acc.stored + batch.fetched,
          failed: acc.failed + batch.failed,
        }),
        { discovered: 0, stored: 0, failed: 0 },
      ),
    [batches],
  );
  const runningCount = batches.filter((batch) => !batch.finishedAt).length;
  const sourceCount = new Set(batches.map((batch) => batch.sourceId)).size;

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
      title: '图源',
      dataIndex: 'sourceId',
      key: 'sourceId',
      width: 130,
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
        <Button type="link" size="small" onClick={() => setSelectedBatchId(record.id)} style={{ paddingInline: 0 }}>
          查看采集结果
        </Button>
      ),
    },
  ];

  return (
    <div className="admin-page" aria-labelledby="batches-title">
      <PageHeader
        title="采集任务"
        titleId="batches-title"
        description="按「选择图源 → 输入关键词/分类 → 运行采集 → 查看结果与日志」执行一次同步采集；声明了 sync 策略的图源还会由调度器定时采集，批次触发方式记为「定时」。"
        extra={
          <Button
            icon={<ReloadOutlined />}
            onClick={() => {
              void batchesQuery.refetch();
              void sourcesQuery.refetch();
            }}
            loading={batchesQuery.isFetching && !batchesQuery.isPending}
          >
            刷新
          </Button>
        }
      />

      <div className="ingest-steps" aria-label="采集流程">
        {FLOW_STEPS.map((step, index) => (
          <div className="ingest-step" key={step.index}>
            <span className="ingest-step-index">{step.index}</span>
            <div className="ingest-step-text">
              <strong>{step.title}</strong>
              <span>{step.hint}</span>
            </div>
            {index < FLOW_STEPS.length - 1 ? <span className="ingest-step-arrow" aria-hidden="true">→</span> : null}
          </div>
        ))}
      </div>

      <Row gutter={[16, 16]} className="stat-grid">
        <Col xs={12} xl={6}>
          <Card className="stat-card">
            <div className="stat-body">
              <div>
                <div className="stat-label">采集日志</div>
                <div className="stat-value">
                  {batches.length}
                  <span className="stat-unit">批</span>
                </div>
                <div className="stat-hint">{runningCount > 0 ? `进行中 ${runningCount} 批` : '当前无进行中批次'}</div>
              </div>
              <span className="stat-icon stat-icon--blue">
                <HistoryOutlined />
              </span>
            </div>
          </Card>
        </Col>
        <Col xs={12} xl={6}>
          <Card className="stat-card">
            <div className="stat-body">
              <div>
                <div className="stat-label">累计发现</div>
                <div className="stat-value">
                  {totals.discovered}
                  <span className="stat-unit">张</span>
                </div>
                <div className="stat-hint">覆盖 {sourceCount} 个图源</div>
              </div>
              <span className="stat-icon stat-icon--cyan">
                <PictureOutlined />
              </span>
            </div>
          </Card>
        </Col>
        <Col xs={12} xl={6}>
          <Card className="stat-card">
            <div className="stat-body">
              <div>
                <div className="stat-label">累计入库</div>
                <div className="stat-value">
                  {totals.stored}
                  <span className="stat-unit">张</span>
                </div>
                <div className="stat-hint">共发现 {totals.discovered} 张</div>
              </div>
              <span className="stat-icon stat-icon--green">
                <CheckCircleOutlined />
              </span>
            </div>
          </Card>
        </Col>
        <Col xs={12} xl={6}>
          <Card className="stat-card">
            <div className="stat-body">
              <div>
                <div className="stat-label">失败条目</div>
                <div className={`stat-value ${totals.failed > 0 ? 'stat-value--danger' : ''}`}>
                  {totals.failed}
                  <span className="stat-unit">条</span>
                </div>
                <div className="stat-hint">{totals.failed > 0 ? '点击查看失败原因' : '暂无失败'}</div>
              </div>
              <span className="stat-icon stat-icon--red">
                <CloseCircleOutlined />
              </span>
            </div>
          </Card>
        </Col>
      </Row>

      <Card
        className="run-card"
        title={
          <span className="card-title">
            <span className="card-title-icon">
              <ThunderboltOutlined />
            </span>
            发起采集任务
          </span>
        }
      >
        {runError ? (
          <Alert type="error" showIcon title={runError} style={{ marginBottom: 16 }} role="alert" />
        ) : null}
        <Form<RunFormValues>
          className="run-form"
          form={form}
          layout="inline"
          onFinish={handleRun}
          initialValues={{ limit: 20, query: '' }}
        >
          <Form.Item
            label="图源"
            name="source"
            rules={[{ required: true, message: '请选择图源' }]}
            style={{ minWidth: 270 }}
          >
            <Select
              placeholder={sourcesQuery.isPending ? '加载图源中…' : '选择图源'}
              loading={sourcesQuery.isPending}
              showSearch
              optionFilterProp="label"
              notFoundContent={sourcesQuery.isPending ? '加载中…' : '暂无图源，请先到「图源管理」新增'}
              options={enabledSourceOptions}
            />
          </Form.Item>
          <Form.Item label="关键词" name="query" style={{ minWidth: 220 }}>
            <Input placeholder="输入关键词，例如 landscape（目录源可留空）" allowClear />
          </Form.Item>
          <Form.Item label="归入分类" name="categorySlug" style={{ minWidth: 180 }}>
            <Select
              allowClear
              showSearch
              optionFilterProp="label"
              placeholder="可选：按分类检索并归入"
              loading={categoriesQuery.isPending}
              options={categoryOptions}
            />
          </Form.Item>
          <Form.Item
            label="最多处理"
            name="limit"
            rules={[{ required: true, message: '请输入最多处理条数' }]}
          >
            <InputNumber
              min={1}
              max={100}
              aria-label="本次最多处理条数"
              style={{ width: 104 }}
            />
          </Form.Item>
          <Form.Item>
            <Button
              type="primary"
              htmlType="submit"
              icon={<PlayCircleOutlined />}
              loading={runMutation.isPending}
            >
              运行采集
            </Button>
          </Form.Item>
        </Form>
      </Card>

      <div className="table-card batches-table-card" ref={ref}>
        <div className="table-toolbar">
          <div className="table-toolbar-left">
            <Select
              value={sourceFilter}
              onChange={setSourceFilter}
              style={{ width: 180 }}
              aria-label="按图源筛选采集日志"
              options={[
                { value: 'all', label: '全部图源' },
                ...(sources ?? []).map((source) => ({ value: String(source.id), label: source.name })),
              ]}
            />
          </div>
          <span className="table-summary">
            共 <strong>{visibleBatches.length}</strong> 条采集日志 · 累计入库 {totals.stored} 张
          </span>
        </div>
        <Table<BatchView>
          rowKey="id"
          size="middle"
          columns={columns}
          dataSource={visibleBatches}
          loading={batchesQuery.isPending}
          scroll={{ x: 1120, y }}
          pagination={{
            pageSize: 10,
            showSizeChanger: false,
            showTotal: (total) => `共 ${total} 条日志`,
            size: 'small',
          }}
          locale={{
            emptyText: batchesQuery.isPending ? '加载中…' : '还没有采集日志，先在上方发起一次采集',
          }}
        />
      </div>

      <BatchItemsDrawer batchId={selectedBatchId} onClose={() => setSelectedBatchId(null)} />
    </div>
  );
}
