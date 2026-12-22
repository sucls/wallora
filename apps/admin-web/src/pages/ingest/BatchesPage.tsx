import {
  CheckCircleOutlined,
  CloseCircleOutlined,
  HistoryOutlined,
  PlusOutlined,
  PlayCircleOutlined,
  ReloadOutlined,
  ThunderboltOutlined,
  UnorderedListOutlined,
} from '@ant-design/icons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  App,
  Button,
  Card,
  Col,
  Form,
  Input,
  InputNumber,
  Row,
  Segmented,
  Select,
  Space,
} from 'antd';
import { useEffect, useMemo, useState } from 'react';
import PageHeader from '../../components/PageHeader';
import { listCategories } from '../../services/categories';
import type {
  CreateTaskRequest,
  RunRequest,
  TaskView,
  UpdateTaskRequest,
} from '../../services/ingest';
import {
  createTask,
  deleteTask,
  listBatches,
  listTasks,
  runIngest,
  runTask,
  updateTask,
} from '../../services/ingest';
import { listSources } from '../../services/sources';
import { errorMessage } from '../../shared/format';
import BatchItemsDrawer from './BatchItemsDrawer';
import BatchLogTable from './BatchLogTable';
import { SOURCE_TYPE_LABELS } from './configTemplates';
import TaskFormModal, { type TaskFormValues } from './TaskFormModal';
import TaskTable from './TaskTable';

interface RunFormValues {
  source: string;
  query?: string;
  categorySlug?: string;
  limit: number;
}

type IngestView = 'tasks' | 'logs';

export default function BatchesPage() {
  const { message } = App.useApp();
  const queryClient = useQueryClient();
  const [form] = Form.useForm<RunFormValues>();
  const [runError, setRunError] = useState<string | null>(null);
  const [view, setView] = useState<IngestView>('tasks');
  const [selectedBatchId, setSelectedBatchId] = useState<number | null>(null);
  const [taskFilter, setTaskFilter] = useState<string>('all');
  const [sourceFilter, setSourceFilter] = useState<string>('all');
  const [formOpen, setFormOpen] = useState(false);
  const [editingTask, setEditingTask] = useState<TaskView | null>(null);

  const sourcesQuery = useQuery({ queryKey: ['sources'], queryFn: listSources });
  const categoriesQuery = useQuery({ queryKey: ['admin-categories'], queryFn: listCategories });
  const tasksQuery = useQuery({
    queryKey: ['ingest-tasks'],
    queryFn: listTasks,
    refetchInterval: 10_000,
  });
  const batchesQuery = useQuery({
    queryKey: ['batches'],
    queryFn: listBatches,
    refetchInterval: 10_000,
  });

  const sources = useMemo(() => sourcesQuery.data ?? [], [sourcesQuery.data]);
  const tasks = useMemo(() => tasksQuery.data ?? [], [tasksQuery.data]);
  const batches = useMemo(() => batchesQuery.data ?? [], [batchesQuery.data]);

  const enabledSourceOptions = useMemo(
    () =>
      sources.map((source) => ({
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

  // 快速运行默认选中第一个启用的图源
  useEffect(() => {
    if (sources.length === 0) {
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

  const invalidateIngest = () => {
    void queryClient.invalidateQueries({ queryKey: ['ingest-tasks'] });
    void queryClient.invalidateQueries({ queryKey: ['batches'] });
    void queryClient.invalidateQueries({ queryKey: ['sources'] });
  };

  const quickRunMutation = useMutation({
    mutationFn: (body: RunRequest) => runIngest(body),
    onSuccess: (summary) => {
      setRunError(null);
      message.success(
        `采集完成并已生成任务与执行日志：发现 ${summary.discovered}，入库 ${summary.stored}，跳过 ${summary.skipped}，失败 ${summary.failed}`,
      );
      invalidateIngest();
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

  const runTaskMutation = useMutation({
    mutationFn: (id: number) => runTask(id),
    onSuccess: (summary, id) => {
      const task = tasks.find((item) => item.id === id);
      message.success(
        `任务「${task?.name ?? `#${id}`}」执行完成：发现 ${summary.discovered}，入库 ${summary.stored}，跳过 ${summary.skipped}，失败 ${summary.failed}`,
      );
      invalidateIngest();
      if (summary.batchId > 0) {
        setSelectedBatchId(summary.batchId);
      }
    },
    onError: (error) => message.error(errorMessage(error, '执行任务失败')),
  });

  const saveTaskMutation = useMutation({
    mutationFn: (vars: { id: number | null; body: CreateTaskRequest | UpdateTaskRequest }) =>
      vars.id == null
        ? createTask(vars.body as CreateTaskRequest)
        : updateTask(vars.id, vars.body as UpdateTaskRequest),
    onSuccess: (_data, vars) => {
      message.success(vars.id == null ? '采集任务已创建' : '采集任务已保存');
      setFormOpen(false);
      setEditingTask(null);
      void queryClient.invalidateQueries({ queryKey: ['ingest-tasks'] });
    },
    onError: (error) => message.error(errorMessage(error, '保存任务失败')),
  });

  const deleteTaskMutation = useMutation({
    mutationFn: (id: number) => deleteTask(id),
    onSuccess: () => {
      message.success('采集任务已删除（历史执行日志保留）');
      invalidateIngest();
    },
    onError: (error) => message.error(errorMessage(error, '删除任务失败')),
  });

  const toggleTaskMutation = useMutation({
    mutationFn: (vars: { id: number; enabled: boolean }) => updateTask(vars.id, { enabled: vars.enabled }),
    onSuccess: (_data, vars) => {
      message.success(vars.enabled ? '任务已启用' : '任务已停用');
      void queryClient.invalidateQueries({ queryKey: ['ingest-tasks'] });
    },
    onError: (error) => message.error(errorMessage(error, '更新任务状态失败')),
  });

  const handleQuickRun = (values: RunFormValues) => {
    setRunError(null);
    quickRunMutation.mutate({
      source: values.source,
      query: values.query ?? '',
      categorySlug: values.categorySlug || undefined,
      limit: values.limit,
    });
  };

  const openCreateTask = () => {
    setEditingTask(null);
    setFormOpen(true);
  };

  const openEditTask = (task: TaskView) => {
    setEditingTask(task);
    setFormOpen(true);
  };

  const handleTaskSubmit = (values: TaskFormValues) => {
    if (editingTask) {
      const body: UpdateTaskRequest = {
        name: values.name.trim(),
        source: values.source,
        query: values.query ?? '',
        categorySlug: values.categorySlug ?? '',
        maxItems: values.maxItems,
        enabled: values.enabled,
      };
      saveTaskMutation.mutate({ id: editingTask.id, body });
    } else {
      const body: CreateTaskRequest = {
        name: values.name.trim(),
        source: values.source,
        query: values.query ?? '',
        categorySlug: values.categorySlug ?? null,
        maxItems: values.maxItems,
        enabled: values.enabled,
      };
      saveTaskMutation.mutate({ id: null, body });
    }
  };

  const handleViewTaskLogs = (task: TaskView) => {
    setTaskFilter(String(task.id));
    setSourceFilter('all');
    setView('logs');
  };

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
  const enabledTaskCount = tasks.filter((task) => task.enabled).length;

  const refreshing =
    (tasksQuery.isFetching && !tasksQuery.isPending) ||
    (batchesQuery.isFetching && !batchesQuery.isPending);

  return (
    <div className="admin-page" aria-labelledby="batches-title">
      <PageHeader
        title="采集任务"
        titleId="batches-title"
        description="任务保存可复用的采集配置（图源 / 检索词 / 归入分类 / 最多处理条数），可随时执行；每次执行（含上方快速「运行采集」）都会生成一条执行日志，记录发现 / 入库 / 跳过 / 失败数量与逐条结果。"
        extra={
          <Space>
            <Button
              icon={<ReloadOutlined />}
              onClick={() => {
                void tasksQuery.refetch();
                void batchesQuery.refetch();
                void sourcesQuery.refetch();
              }}
              loading={refreshing}
            >
              刷新
            </Button>
            <Button type="primary" icon={<PlusOutlined />} onClick={openCreateTask}>
              新建任务
            </Button>
          </Space>
        }
      />

      <Row gutter={[16, 16]} className="stat-grid">
        <Col xs={12} xl={6}>
          <Card className="stat-card">
            <div className="stat-body">
              <div>
                <div className="stat-label">采集任务</div>
                <div className="stat-value">
                  {tasks.length}
                  <span className="stat-unit">个</span>
                </div>
                <div className="stat-hint">
                  启用 {enabledTaskCount} 个 · 停用 {tasks.length - enabledTaskCount} 个
                </div>
              </div>
              <span className="stat-icon stat-icon--blue">
                <UnorderedListOutlined />
              </span>
            </div>
          </Card>
        </Col>
        <Col xs={12} xl={6}>
          <Card className="stat-card">
            <div className="stat-body">
              <div>
                <div className="stat-label">执行日志</div>
                <div className="stat-value">
                  {batches.length}
                  <span className="stat-unit">条</span>
                </div>
                <div className="stat-hint">{runningCount > 0 ? `进行中 ${runningCount} 条` : '当前无进行中批次'}</div>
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
                <div className="stat-label">累计入库</div>
                <div className="stat-value">
                  {totals.stored}
                  <span className="stat-unit">张</span>
                </div>
                <div className="stat-hint">
                  共发现 {totals.discovered} 张 · 覆盖 {sourceCount} 个图源
                </div>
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
                <div className="stat-hint">{totals.failed > 0 ? '在执行日志中查看批次详情' : '暂无失败'}</div>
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
            运行采集（自动创建任务并执行）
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
          onFinish={handleQuickRun}
          initialValues={{ limit: 20, query: '' }}
        >
          <Form.Item
            label="图源"
            name="source"
            rules={[{ required: true, message: '请选择图源' }]}
            style={{ minWidth: 250 }}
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
          <Form.Item label="关键词" name="query" style={{ minWidth: 200 }}>
            <Input placeholder="输入关键词，例如 landscape（目录源可留空）" allowClear />
          </Form.Item>
          <Form.Item label="归入分类" name="categorySlug" style={{ minWidth: 170 }}>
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
              loading={quickRunMutation.isPending}
            >
              运行采集
            </Button>
          </Form.Item>
        </Form>
      </Card>

      <div className="ingest-view-bar">
        <Segmented
          value={view}
          onChange={(value) => setView(value as IngestView)}
          options={[
            { value: 'tasks', label: `任务列表 · ${tasks.length}` },
            { value: 'logs', label: `执行日志 · ${batches.length}` },
          ]}
        />
        <span className="ingest-view-hint">
          {view === 'tasks'
            ? '任务保存采集参数，点「执行」生成执行日志并打开结果'
            : '每条执行日志对应一次采集批次，可按任务 / 图源筛选并查看采集结果'}
        </span>
      </div>

      {view === 'tasks' ? (
        <TaskTable
          tasks={tasks}
          loading={tasksQuery.isPending}
          runningTaskId={runTaskMutation.isPending ? (runTaskMutation.variables ?? null) : null}
          togglingTaskId={toggleTaskMutation.isPending ? (toggleTaskMutation.variables?.id ?? null) : null}
          onRun={(task) => runTaskMutation.mutate(task.id)}
          onViewLogs={handleViewTaskLogs}
          onEdit={openEditTask}
          onDelete={(task) => deleteTaskMutation.mutate(task.id)}
          onToggle={(task, enabled) => toggleTaskMutation.mutate({ id: task.id, enabled })}
        />
      ) : (
        <BatchLogTable
          batches={batches}
          tasks={tasks}
          sources={sources}
          loading={batchesQuery.isPending}
          taskFilter={taskFilter}
          sourceFilter={sourceFilter}
          onTaskFilterChange={setTaskFilter}
          onSourceFilterChange={setSourceFilter}
          onViewBatch={setSelectedBatchId}
        />
      )}

      <TaskFormModal
        open={formOpen}
        task={editingTask}
        sources={sources}
        categories={categoriesQuery.data ?? []}
        submitting={saveTaskMutation.isPending}
        onCancel={() => {
          setFormOpen(false);
          setEditingTask(null);
        }}
        onSubmit={handleTaskSubmit}
      />

      <BatchItemsDrawer batchId={selectedBatchId} onClose={() => setSelectedBatchId(null)} />
    </div>
  );
}
