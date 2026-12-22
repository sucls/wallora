import { DeleteOutlined, EditOutlined, PlusOutlined, TagsOutlined } from '@ant-design/icons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  App,
  Button,
  Drawer,
  Form,
  Input,
  InputNumber,
  Modal,
  Select,
  Space,
  Table,
  Tag,
  Tooltip,
  Typography,
  type TableProps,
} from 'antd';
import { useState } from 'react';
import {
  createTagType,
  deleteTagType,
  listTagTypes,
  updateTagType,
  type AdminTagTypeUpsertRequest,
  type AdminTagTypeView,
} from '../../services/tagTypes';
import { errorMessage } from '../../shared/format';
import { TAG_TYPES_QUERY_KEY } from '../../shared/tagTypes';

const BUILTIN_CODES = new Set(['style', 'subject', 'color', 'place']);

const COLOR_PRESETS = [
  'geekblue',
  'cyan',
  'magenta',
  'gold',
  'blue',
  'green',
  'purple',
  'orange',
  'red',
  'volcano',
  'lime',
  'pink',
  'default',
];

interface FormValues {
  code: string;
  label: string;
  color: string;
  weight: number;
  sort: number;
}

interface Props {
  open: boolean;
  onClose: () => void;
}

/** 标签类型管理抽屉：维护类型编码、展示名、颜色、命名匹配权重与排序。 */
export default function TagTypeDrawer({ open, onClose }: Props) {
  const { message, modal } = App.useApp();
  const queryClient = useQueryClient();
  const [formOpen, setFormOpen] = useState(false);
  const [editing, setEditing] = useState<AdminTagTypeView | null>(null);
  const [form] = Form.useForm<FormValues>();

  const typesQuery = useQuery({
    queryKey: TAG_TYPES_QUERY_KEY,
    queryFn: listTagTypes,
    enabled: open,
  });

  const invalidate = () => {
    void queryClient.invalidateQueries({ queryKey: TAG_TYPES_QUERY_KEY });
  };

  const saveMutation = useMutation({
    mutationFn: (vars: { code?: string; body: AdminTagTypeUpsertRequest }) =>
      vars.code ? updateTagType(vars.code, vars.body) : createTagType(vars.body),
    onSuccess: () => {
      message.success(editing ? '标签类型已更新' : '标签类型已创建');
      setFormOpen(false);
      invalidate();
    },
    onError: (error) => message.error(errorMessage(error, '保存标签类型失败')),
  });

  const deleteMutation = useMutation({
    mutationFn: (code: string) => deleteTagType(code),
    onSuccess: () => {
      message.success('标签类型已删除');
      invalidate();
    },
    onError: (error) => message.error(errorMessage(error, '删除标签类型失败')),
  });

  const openCreate = () => {
    setEditing(null);
    form.resetFields();
    form.setFieldsValue({ color: 'blue', weight: 1, sort: (typesQuery.data?.length ?? 0) + 1 });
    setFormOpen(true);
  };

  const openEdit = (record: AdminTagTypeView) => {
    setEditing(record);
    form.setFieldsValue({
      code: record.code,
      label: record.label,
      color: record.color,
      weight: record.weight,
      sort: record.sort,
    });
    setFormOpen(true);
  };

  const submit = async () => {
    const values = await form.validateFields();
    const body: AdminTagTypeUpsertRequest = {
      code: editing ? undefined : values.code.trim().toLowerCase(),
      label: values.label.trim(),
      color: values.color,
      weight: values.weight,
      sort: values.sort ?? 0,
    };
    saveMutation.mutate({ code: editing?.code, body });
  };

  const confirmDelete = (record: AdminTagTypeView) => {
    modal.confirm({
      title: `删除标签类型「${record.label}」？`,
      content:
        record.tagCount > 0
          ? `该类型下仍有 ${record.tagCount} 个标签，需先把这些标签改为其他类型或删除后才能删除类型。`
          : '删除后不可恢复；新增标签时将不再可选该类型。',
      okText: '删除',
      okButtonProps: { danger: true, disabled: record.tagCount > 0 },
      cancelText: '取消',
      onOk: () => deleteMutation.mutateAsync(record.code),
    });
  };

  const columns: TableProps<AdminTagTypeView>['columns'] = [
    {
      title: '类型',
      key: 'type',
      render: (_value, record) => (
        <Space size={8}>
          <span className="cell-avatar tag-avatar" aria-hidden="true">
            <TagsOutlined />
          </span>
          <div className="cell-main-text">
            <Tag color={record.color || 'default'}>{record.label}</Tag>
            <div className="cell-sub">
              <Typography.Text type="secondary" className="mono">
                {record.code}
              </Typography.Text>
            </div>
          </div>
        </Space>
      ),
    },
    {
      title: '标签数',
      dataIndex: 'tagCount',
      key: 'tagCount',
      width: 84,
      align: 'right',
    },
    {
      title: '命名权重',
      dataIndex: 'weight',
      key: 'weight',
      width: 92,
      align: 'right',
      render: (value: number) => (
        <Tooltip title="随机命名时该类型标签为命名主题加的分值（1–20）">
          <span>{value}</span>
        </Tooltip>
      ),
    },
    {
      title: '排序',
      dataIndex: 'sort',
      key: 'sort',
      width: 72,
      align: 'right',
    },
    {
      title: '操作',
      key: 'actions',
      width: 130,
      render: (_value, record) => (
        <Space size={4}>
          <Button type="link" size="small" icon={<EditOutlined />} onClick={() => openEdit(record)} style={{ paddingInline: 0 }}>
            编辑
          </Button>
          <Tooltip title={BUILTIN_CODES.has(record.code) ? '内置类型不可删除' : undefined}>
            <Button
              type="link"
              size="small"
              danger
              icon={<DeleteOutlined />}
              disabled={BUILTIN_CODES.has(record.code)}
              onClick={() => confirmDelete(record)}
              style={{ paddingInline: 0 }}
            >
              删除
            </Button>
          </Tooltip>
        </Space>
      ),
    },
  ];

  return (
    <Drawer
      title="标签类型管理"
      size={620}
      open={open}
      onClose={onClose}
      extra={
        <Space>
          <Button onClick={onClose}>关闭</Button>
          <Button type="primary" icon={<PlusOutlined />} onClick={openCreate}>
            新增类型
          </Button>
        </Space>
      }
    >
      <p className="modal-hint" style={{ marginTop: 0 }}>
        标签类型决定标签编辑时的可选范围、展示颜色，以及「命名词库」随机命名时的主题匹配权重
        （内置 style / subject / color / place 不可删除，可改名称、颜色与权重）。
      </p>
      <Table<AdminTagTypeView>
        rowKey="code"
        size="middle"
        columns={columns}
        dataSource={typesQuery.data ?? []}
        loading={typesQuery.isPending}
        pagination={false}
        locale={{ emptyText: typesQuery.isPending ? '加载中…' : '暂无标签类型' }}
      />

      <Modal
        open={formOpen}
        title={editing ? `编辑标签类型 · ${editing.code}` : '新增标签类型'}
        okText="保存"
        cancelText="取消"
        confirmLoading={saveMutation.isPending}
        onCancel={() => setFormOpen(false)}
        onOk={() => void submit()}
      >
        <Form form={form} layout="vertical" requiredMark>
          <Form.Item
            name="code"
            label="类型编码"
            tooltip="与标签的 type 字段对应，小写字母开头，仅含小写字母/数字/下划线/连字符，最长 16 位；创建后不可修改"
            rules={[
              { required: true, message: '请输入类型编码' },
              { pattern: /^[a-z][a-z0-9_-]{0,15}$/, message: '小写字母开头，仅含小写字母/数字/下划线/连字符，最长 16 位' },
            ]}
          >
            <Input placeholder="如：mood" disabled={Boolean(editing)} />
          </Form.Item>
          <Form.Item
            name="label"
            label="展示名称"
            rules={[{ required: true, message: '请输入展示名称' }, { max: 32, message: '最多 32 个字符' }]}
          >
            <Input placeholder="如：氛围" />
          </Form.Item>
          <Form.Item name="color" label="展示颜色" rules={[{ required: true, message: '请选择展示颜色' }]}>
            <Select
              options={COLOR_PRESETS.map((color) => ({
                value: color,
                label: (
                  <span>
                    <Tag color={color}>{color}</Tag>
                  </span>
                ),
              }))}
            />
          </Form.Item>
          <Space size={16} style={{ width: '100%' }}>
            <Form.Item
              name="weight"
              label="命名匹配权重"
              tooltip="随机命名时该类型标签命中主题关联标签所加的分数，越大越容易主导主题选择"
              rules={[{ required: true, message: '请输入权重' }]}
              style={{ width: 180 }}
            >
              <InputNumber min={1} max={20} precision={0} style={{ width: '100%' }} />
            </Form.Item>
            <Form.Item name="sort" label="排序" tooltip="数字越小越靠前" style={{ width: 140 }}>
              <InputNumber precision={0} style={{ width: '100%' }} />
            </Form.Item>
          </Space>
        </Form>
      </Modal>
    </Drawer>
  );
}
