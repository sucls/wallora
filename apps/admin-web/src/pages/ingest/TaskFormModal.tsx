import { Form, Input, InputNumber, Modal, Select, Switch } from 'antd';
import { useEffect, useMemo } from 'react';
import type { AdminCategory } from '../../services/categories';
import type { TaskView } from '../../services/ingest';
import type { SourceView } from '../../services/sources';
import { SOURCE_TYPE_LABELS } from './configTemplates';

export interface TaskFormValues {
  name: string;
  source: string;
  query?: string;
  categorySlug?: string;
  maxItems: number;
  enabled: boolean;
}

interface Props {
  open: boolean;
  task: TaskView | null;
  sources: SourceView[];
  categories: AdminCategory[];
  submitting: boolean;
  onCancel: () => void;
  onSubmit: (values: TaskFormValues) => void;
}

/** 新建 / 编辑采集任务弹窗：任务 = 可复用的采集配置（图源 + 检索词 + 归入分类 + 最多处理条数）。 */
export default function TaskFormModal({
  open,
  task,
  sources,
  categories,
  submitting,
  onCancel,
  onSubmit,
}: Props) {
  const [form] = Form.useForm<TaskFormValues>();

  const sourceOptions = useMemo(
    () =>
      sources.map((source) => ({
        value: source.name,
        label: `${source.name} · ${SOURCE_TYPE_LABELS[source.adapterType] ?? source.adapterType}${source.enabled ? '' : '（已停用）'}`,
        disabled: !source.enabled && source.name !== task?.sourceName,
      })),
    [sources, task],
  );
  const categoryOptions = useMemo(
    () =>
      categories
        .filter((category) => category.parentId != null)
        .map((category) => ({
          value: category.slug,
          label: `${category.name}（${category.slug}）`,
        })),
    [categories],
  );

  useEffect(() => {
    if (!open) {
      return;
    }
    if (task) {
      form.setFieldsValue({
        name: task.name,
        source: task.sourceName ?? '',
        query: task.query ?? '',
        categorySlug: task.categorySlug ?? undefined,
        maxItems: task.maxItems,
        enabled: task.enabled,
      });
    } else {
      form.resetFields();
      form.setFieldsValue({
        source: sources.find((source) => source.enabled)?.name,
        query: '',
        maxItems: 20,
        enabled: true,
      });
    }
  }, [open, task, sources, form]);

  return (
    <Modal
      title={task ? `编辑任务 · #${task.id}` : '新建采集任务'}
      open={open}
      onCancel={onCancel}
      onOk={() => form.submit()}
      okText={task ? '保存' : '创建任务'}
      cancelText="取消"
      confirmLoading={submitting}
      destroyOnHidden
      width={560}
    >
      <Form<TaskFormValues> form={form} layout="vertical" onFinish={onSubmit} style={{ marginTop: 12 }}>
        <Form.Item
          label="任务名称"
          name="name"
          rules={[
            { required: true, whitespace: true, message: '请输入任务名称' },
            { max: 120, message: '最多 120 个字符' },
          ]}
        >
          <Input placeholder="例如：动漫分类每日采集" maxLength={120} allowClear />
        </Form.Item>
        <Form.Item
          label="图源"
          name="source"
          rules={[{ required: true, message: '请选择图源' }]}
          extra="仅列出已登记的图源；停用的图源需先到「图源管理」启用。"
        >
          <Select
            showSearch
            optionFilterProp="label"
            placeholder="选择图源"
            options={sourceOptions}
            notFoundContent="暂无图源，请先到「图源管理」新增"
          />
        </Form.Item>
        <Form.Item
          label="检索词"
          name="query"
          rules={[{ max: 255, message: '最多 255 个字符' }]}
          extra="留空且指定分类时，执行时自动使用分类的检索关键词；未指定分类则按全量处理。"
        >
          <Input placeholder="输入关键词，例如 landscape" allowClear />
        </Form.Item>
        <Form.Item label="归入分类" name="categorySlug">
          <Select
            allowClear
            showSearch
            optionFilterProp="label"
            placeholder="可选：新入库图片归入该分类"
            options={categoryOptions}
          />
        </Form.Item>
        <Form.Item
          label="最多处理"
          name="maxItems"
          rules={[{ required: true, message: '请输入最多处理条数' }]}
        >
          <InputNumber
            min={1}
            max={100}
            precision={0}
            aria-label="任务最多处理条数"
            style={{ width: 160 }}
          />
        </Form.Item>
        <Form.Item label="启用" name="enabled" valuePropName="checked" extra="停用后任务保留但不可执行。">
          <Switch />
        </Form.Item>
      </Form>
    </Modal>
  );
}
