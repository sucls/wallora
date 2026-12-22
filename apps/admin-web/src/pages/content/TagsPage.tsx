import { PlusOutlined, ReloadOutlined, SearchOutlined, TagsOutlined, UnorderedListOutlined } from '@ant-design/icons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  App,
  Button,
  Drawer,
  Form,
  Input,
  Select,
  Segmented,
  Space,
  Table,
  Tag,
  Typography,
  type TableProps,
} from 'antd';
import { useMemo, useState } from 'react';
import PageHeader from '../../components/PageHeader';
import { useTableScrollY } from '../../hooks/useTableScrollY';
import { createTag, deleteTag, listTags, updateTag, type AdminTagUpsertRequest, type AdminTagView } from '../../services/tags';
import { errorMessage } from '../../shared/format';
import { useTagTypes } from '../../shared/tagTypes';
import TagTypeDrawer from './TagTypeDrawer';

interface FormValues {
  name: string;
  type: string;
}

export default function TagsPage() {
  const { message, modal } = App.useApp();
  const queryClient = useQueryClient();
  const [keyword, setKeyword] = useState('');
  const [typeFilter, setTypeFilter] = useState<string>('all');
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [typeDrawerOpen, setTypeDrawerOpen] = useState(false);
  const [editing, setEditing] = useState<AdminTagView | null>(null);
  const [form] = Form.useForm<FormValues>();
  const { ref, y } = useTableScrollY(168);
  const { types: tagTypes, labelOf: tagTypeLabel, colorOf: tagTypeColor } = useTagTypes();

  const tagsQuery = useQuery({
    queryKey: ['admin-tags', { q: keyword, type: typeFilter === 'all' ? undefined : typeFilter }],
    queryFn: () =>
      listTags({ q: keyword.trim() || undefined, type: typeFilter === 'all' ? undefined : typeFilter }),
  });

  const invalidate = () => {
    void queryClient.invalidateQueries({ queryKey: ['admin-tags'] });
  };

  const saveMutation = useMutation({
    mutationFn: (vars: { id?: number; body: AdminTagUpsertRequest }) =>
      vars.id ? updateTag(vars.id, vars.body) : createTag(vars.body),
    onSuccess: () => {
      message.success(editing ? '标签已更新' : '标签已创建');
      setDrawerOpen(false);
      invalidate();
    },
    onError: (error) => message.error(errorMessage(error)),
  });

  const deleteMutation = useMutation({
    mutationFn: (id: number) => deleteTag(id),
    onSuccess: () => {
      message.success('标签已删除，图片关联已解除');
      invalidate();
    },
    onError: (error) => message.error(errorMessage(error)),
  });

  const tags = tagsQuery.data ?? [];
  const totals = useMemo(() => {
    const map: Record<string, number> = {};
    for (const tag of tags) map[tag.type] = (map[tag.type] ?? 0) + 1;
    return map;
  }, [tags]);
  const defaultType = tagTypes.find((item) => item.code === 'subject')?.code ?? tagTypes[0]?.code ?? '';

  const openCreate = () => {
    setEditing(null);
    form.resetFields();
    form.setFieldsValue({ type: defaultType });
    setDrawerOpen(true);
  };

  const openEdit = (record: AdminTagView) => {
    setEditing(record);
    form.setFieldsValue({ name: record.name, type: record.type });
    setDrawerOpen(true);
  };

  const handleSubmit = async () => {
    const values = await form.validateFields();
    saveMutation.mutate({
      id: editing?.id,
      body: { name: values.name.trim(), type: values.type },
    });
  };

  const confirmDelete = (record: AdminTagView) => {
    modal.confirm({
      title: `删除标签「${record.name}」？`,
      content:
        record.imageCount > 0
          ? `该标签关联了 ${record.imageCount} 张图片，删除后会同时解除这些关联，图片本身不受影响。`
          : '该标签尚未被任何图片使用。',
      okText: '删除',
      okButtonProps: { danger: true },
      cancelText: '取消',
      onOk: () => deleteMutation.mutateAsync(record.id),
    });
  };

  const columns: TableProps<AdminTagView>['columns'] = [
    {
      title: '标签',
      dataIndex: 'name',
      key: 'name',
      render: (value: string, record) => (
        <div className="cell-main">
          <span className={`cell-avatar tag-avatar tag-avatar--${record.type}`} aria-hidden="true">
            <TagsOutlined />
          </span>
          <div className="cell-main-text">
            <span className="cell-name">{value}</span>
            <div className="cell-sub">
              <Typography.Text type="secondary" className="mono">
                {record.type}:{record.name}
              </Typography.Text>
            </div>
          </div>
        </div>
      ),
    },
    {
      title: '类型',
      dataIndex: 'type',
      key: 'type',
      width: 140,
      render: (value: string) => <Tag color={tagTypeColor(value)}>{tagTypeLabel(value)}</Tag>,
    },
    {
      title: '关联图片',
      dataIndex: 'imageCount',
      key: 'imageCount',
      width: 120,
      align: 'right',
      render: (value: number) => <Typography.Text strong>{value}</Typography.Text>,
    },
    {
      title: '操作',
      key: 'actions',
      width: 140,
      render: (_value, record) => (
        <Space size={4}>
          <Button type="link" size="small" onClick={() => openEdit(record)} style={{ paddingInline: 0 }}>
            编辑
          </Button>
          <Button type="link" size="small" danger onClick={() => confirmDelete(record)} style={{ paddingInline: 0 }}>
            删除
          </Button>
        </Space>
      ),
    },
  ];

  return (
    <div className="admin-page" aria-labelledby="tags-title">
      <PageHeader
        title="标签管理"
        titleId="tags-title"
        description="维护受控标签词表；标签类型（风格 / 主体 / 颜色 / 地点等）可在「类型管理」中新增与调整。新采集的图片可在这里补建标签，再到图片库中打标或采纳智能推荐。"
        extra={
          <>
            <Button
              icon={<ReloadOutlined />}
              onClick={() => void tagsQuery.refetch()}
              loading={tagsQuery.isFetching && !tagsQuery.isPending}
            >
              刷新
            </Button>
            <Button icon={<UnorderedListOutlined />} onClick={() => setTypeDrawerOpen(true)}>
              类型管理
            </Button>
            <Button type="primary" icon={<PlusOutlined />} onClick={openCreate}>
              新增标签
            </Button>
          </>
        }
      />

      {tagsQuery.isError ? (
        <Alert
          type="error"
          showIcon
          title="标签列表加载失败"
          description={errorMessage(tagsQuery.error)}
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
              placeholder="搜索标签名称"
              aria-label="搜索标签"
              value={keyword}
              onChange={(event) => setKeyword(event.target.value)}
              style={{ width: 240 }}
            />
            <Segmented
              value={typeFilter}
              onChange={(value) => setTypeFilter(String(value))}
              options={[
                { label: '全部', value: 'all' },
                ...tagTypes.map((type) => ({ label: type.label, value: type.code })),
              ]}
            />
          </div>
          <span className="table-summary">
            共 <strong>{tags.length}</strong> 个标签
            {tagTypes.map((type) => ` · ${type.label} ${totals[type.code] ?? 0}`).join('')}
          </span>
        </div>
        <Table<AdminTagView>
          rowKey="id"
          size="middle"
          columns={columns}
          dataSource={tags}
          loading={tagsQuery.isPending}
          scroll={{ x: 760, y }}
          pagination={{
            pageSize: 20,
            showSizeChanger: false,
            showTotal: (total) => `共 ${total} 个标签`,
            size: 'small',
          }}
          locale={{
            emptyText: tagsQuery.isPending
              ? '加载中…'
              : keyword.trim() || typeFilter !== 'all'
                ? '没有符合条件的标签'
                : '还没有标签，点击右上角「新增标签」创建。',
          }}
        />
      </div>

      <Drawer
        title={editing ? `编辑标签 · ${editing.name}` : '新增标签'}
        size={440}
        open={drawerOpen}
        onClose={() => setDrawerOpen(false)}
        extra={
          <Space>
            <Button onClick={() => setDrawerOpen(false)}>取消</Button>
            <Button type="primary" loading={saveMutation.isPending} onClick={() => void handleSubmit()}>
              保存
            </Button>
          </Space>
        }
      >
        <Form form={form} layout="vertical" requiredMark>
          <Form.Item
            name="name"
            label="标签名称"
            rules={[{ required: true, message: '请输入标签名称' }, { max: 64, message: '最多 64 个字符' }]}
          >
            <Input placeholder="如：插画、少女、星空、蓝" />
          </Form.Item>
          <Form.Item
            name="type"
            label="标签类型"
            tooltip="取自可维护的标签类型字典（在「类型管理」中增改）；同名标签可跨类型存在"
            rules={[{ required: true, message: '请选择标签类型' }]}
          >
            <Select
              options={tagTypes.map((type) => ({
                value: type.code,
                label: `${type.label}（${type.code}）`,
              }))}
            />
          </Form.Item>
        </Form>
      </Drawer>

      <TagTypeDrawer open={typeDrawerOpen} onClose={() => setTypeDrawerOpen(false)} />
    </div>
  );
}
