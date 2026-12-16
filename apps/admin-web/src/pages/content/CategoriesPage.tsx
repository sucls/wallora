import {
  ApartmentOutlined,
  FolderOutlined,
  PlusOutlined,
  ReloadOutlined,
  SearchOutlined,
} from '@ant-design/icons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  App,
  Button,
  Card,
  Drawer,
  Empty,
  Form,
  Input,
  InputNumber,
  Select,
  Space,
  Tag,
  Typography,
} from 'antd';
import { useMemo, useState } from 'react';
import PageHeader from '../../components/PageHeader';
import {
  createCategory,
  listCategories,
  updateCategory,
  type AdminCategory,
  type CategoryUpsertRequest,
} from '../../services/categories';
import { errorMessage } from '../../shared/format';

interface FormValues {
  name: string;
  slug: string;
  parentId?: number | null;
  sort?: number;
  searchKeyword?: string;
}

const CATEGORY_ACCENTS = [
  'linear-gradient(135deg, #1677ff 0%, #4096ff 100%)',
  'linear-gradient(135deg, #7c3aed 0%, #a78bfa 100%)',
  'linear-gradient(135deg, #0ea5a4 0%, #22d3ee 100%)',
  'linear-gradient(135deg, #f59e0b 0%, #fbbf24 100%)',
  'linear-gradient(135deg, #ec4899 0%, #f472b6 100%)',
  'linear-gradient(135deg, #10b981 0%, #34d399 100%)',
];

export default function CategoriesPage() {
  const { message } = App.useApp();
  const queryClient = useQueryClient();
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [editing, setEditing] = useState<AdminCategory | null>(null);
  const [keyword, setKeyword] = useState('');
  const [form] = Form.useForm<FormValues>();

  const categoriesQuery = useQuery({ queryKey: ['admin-categories'], queryFn: listCategories });
  const invalidate = () => void queryClient.invalidateQueries({ queryKey: ['admin-categories'] });

  const saveMutation = useMutation({
    mutationFn: (vars: { id?: number; body: CategoryUpsertRequest }) =>
      vars.id ? updateCategory(vars.id, vars.body) : createCategory(vars.body),
    onSuccess: () => {
      message.success(editing ? '分类已更新' : '分类已创建');
      setDrawerOpen(false);
      invalidate();
    },
    onError: (error) => message.error(errorMessage(error)),
  });

  const categories = categoriesQuery.data ?? [];
  const roots = useMemo(() => categories.filter((item) => item.parentId == null), [categories]);
  const childrenByParent = useMemo(() => {
    const map = new Map<number, AdminCategory[]>();
    for (const item of categories) {
      if (item.parentId == null) continue;
      const list = map.get(item.parentId) ?? [];
      list.push(item);
      map.set(item.parentId, list);
    }
    return map;
  }, [categories]);

  const keywordLower = keyword.trim().toLowerCase();
  const visibleRoots = useMemo(() => {
    if (!keywordLower) return roots;
    const matches = (item: AdminCategory) =>
      item.name.toLowerCase().includes(keywordLower) ||
      item.slug.toLowerCase().includes(keywordLower) ||
      (item.searchKeyword ?? '').toLowerCase().includes(keywordLower);
    return roots.filter(
      (root) => matches(root) || (childrenByParent.get(root.id) ?? []).some((child) => matches(child)),
    );
  }, [roots, childrenByParent, keywordLower]);

  const childCount = categories.length - roots.length;

  const openDrawer = (record: AdminCategory | null, defaultParentId?: number | null) => {
    setEditing(record);
    form.resetFields();
    if (record) {
      form.setFieldsValue({
        name: record.name,
        slug: record.slug,
        parentId: record.parentId ?? null,
        sort: record.sort,
        searchKeyword: record.searchKeyword ?? '',
      });
    } else {
      form.setFieldsValue({ sort: 0, parentId: defaultParentId ?? null });
    }
    setDrawerOpen(true);
  };

  const handleSubmit = async () => {
    const values = await form.validateFields();
    const body: CategoryUpsertRequest = {
      name: values.name.trim(),
      slug: values.slug.trim(),
      parentId: values.parentId ?? null,
      sort: values.sort ?? 0,
      searchKeyword: values.searchKeyword?.trim() || null,
    };
    saveMutation.mutate({ id: editing?.id, body });
  };

  return (
    <div className="admin-page admin-page--scroll" aria-labelledby="categories-title">
      <PageHeader
        title="分类管理"
        titleId="categories-title"
        description={
          <>
            维护两级分类（类目 → 分类）与外部检索关键词。按分类采集时，系统用检索词填入图源 URL 模板的{' '}
            <code>{'{query}'}</code>，入库图片自动归入该分类；分类 slug 同时用于用户端筛选。
          </>
        }
        extra={
          <>
            <Button
              icon={<ReloadOutlined />}
              onClick={() => void categoriesQuery.refetch()}
              loading={categoriesQuery.isFetching && !categoriesQuery.isPending}
            >
              刷新
            </Button>
            <Button icon={<PlusOutlined />} onClick={() => openDrawer(null, null)}>
              新增类目
            </Button>
            <Button type="primary" icon={<PlusOutlined />} onClick={() => openDrawer(null, roots[0]?.id ?? null)}>
              新增分类
            </Button>
          </>
        }
      />

      {categoriesQuery.isError ? (
        <Alert
          type="error"
          showIcon
          title="分类列表加载失败"
          description={errorMessage(categoriesQuery.error)}
          style={{ marginBottom: 14 }}
          role="alert"
        />
      ) : null}

      <div className="cat-toolbar">
        <div className="cat-toolbar-stats">
          <span className="cat-stat-pill">
            <FolderOutlined /> 一级类目 <strong>{roots.length}</strong>
          </span>
          <span className="cat-stat-pill">
            <ApartmentOutlined /> 二级分类 <strong>{childCount}</strong>
          </span>
          <span className="cat-stat-hint">仅支持两级：分类下不能再建分类</span>
        </div>
        <Input
          allowClear
          prefix={<SearchOutlined />}
          placeholder="搜索类目 / 分类名称、slug 或检索词"
          aria-label="搜索分类"
          value={keyword}
          onChange={(event) => setKeyword(event.target.value)}
          style={{ width: 300 }}
        />
      </div>

      {categoriesQuery.isPending ? (
        <Card className="cat-card" loading />
      ) : visibleRoots.length === 0 ? (
        <Card className="cat-card">
          <Empty
            description={keyword.trim() ? '没有匹配的分类' : '还没有分类，点击右上角「新增类目」开始搭建'}
          >
            {!keyword.trim() ? (
              <Button type="primary" icon={<PlusOutlined />} onClick={() => openDrawer(null, null)}>
                新增类目
              </Button>
            ) : null}
          </Empty>
        </Card>
      ) : (
        <div className="cat-grid">
          {visibleRoots.map((root, index) => {
            const children = childrenByParent.get(root.id) ?? [];
            const totalCount = root.imageCount + children.reduce((sum, child) => sum + child.imageCount, 0);
            return (
              <section className="cat-card" key={root.id} aria-label={`类目 ${root.name}`}>
                <header className="cat-card-head">
                  <span
                    className="cat-card-icon"
                    style={{ background: CATEGORY_ACCENTS[index % CATEGORY_ACCENTS.length] }}
                  >
                    <FolderOutlined />
                  </span>
                  <div className="cat-card-title">
                    <div className="cat-card-name">
                      {root.name}
                      <Typography.Text className="mono cat-slug" copyable={{ text: root.slug }}>
                        {root.slug}
                      </Typography.Text>
                    </div>
                    <div className="cat-card-meta">
                      <Tag color="geekblue" variant="filled">
                        类目 · 一级
                      </Tag>
                      <span className="cat-keyword">
                        <SearchOutlined /> {root.searchKeyword ? root.searchKeyword : '未配置检索词'}
                      </span>
                      <span className="cat-count">{totalCount} 张图片</span>
                    </div>
                  </div>
                  <Button size="small" aria-label={`编辑 ${root.name}`} onClick={() => openDrawer(root)}>
                    编辑
                  </Button>
                </header>

                <div className="cat-children">
                  {children.length === 0 ? (
                    <div className="cat-empty">该分类下还没有二级分类</div>
                  ) : (
                    children.map((child) => (
                      <div className="cat-row" key={child.id}>
                        <span className="cat-row-icon">
                          <ApartmentOutlined />
                        </span>
                        <div className="cat-row-main">
                          <div className="cat-row-name">
                            {child.name}
                            <Typography.Text className="mono cat-row-slug" copyable={{ text: child.slug }}>
                              {child.slug}
                            </Typography.Text>
                          </div>
                          <div className="cat-row-keyword">
                            {child.searchKeyword ? (
                              <>
                                检索词：<code>{child.searchKeyword}</code>
                              </>
                            ) : (
                              <span className="cell-empty">检索词未配置（回退 slug）</span>
                            )}
                          </div>
                        </div>
                        <span className="cat-row-count">{child.imageCount} 张</span>
                        <Button
                          type="link"
                          size="small"
                          aria-label={`编辑 ${child.name}`}
                          onClick={() => openDrawer(child)}
                          style={{ paddingInline: 0 }}
                        >
                          编辑
                        </Button>
                      </div>
                    ))
                  )}
                </div>

                <button
                  type="button"
                  className="cat-add-btn"
                  onClick={() => openDrawer(null, root.id)}
                >
                  <PlusOutlined /> 添加二级分类
                </button>
              </section>
            );
          })}
        </div>
      )}

      <p className="page-footnote">
        删除与停用能力待内容审核接口就绪后补充；图片只能归入二级分类（「图片库」里可批量调整分类）。
      </p>

      <Drawer
        title={editing ? `编辑分类 · ${editing.name}` : '新增分类'}
        size={480}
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
            label="分类名称"
            rules={[{ required: true, message: '请输入分类名称' }, { max: 64, message: '最多 64 个字符' }]}
          >
            <Input placeholder="如：动漫、3D、插画与动漫" />
          </Form.Item>
          <Form.Item
            name="slug"
            label="slug"
            tooltip="小写字母 / 数字 / -，2-63 位；作为前端 URL 与分类标识"
            rules={[
              { required: true, message: '请输入 slug' },
              { pattern: /^[a-z0-9][a-z0-9-]{1,62}$/, message: '仅支持小写字母、数字与 -（2-63 位）' },
            ]}
          >
            <Input placeholder="如：anime" />
          </Form.Item>
          <Form.Item name="parentId" label="上级类目" tooltip="留空表示一级类目；只能挂在没有上级的类目下">
            <Select
              allowClear
              placeholder="留空 = 一级类目（类目）"
              options={roots
                .filter((item) => item.id !== editing?.id)
                .map((item) => ({ value: item.id, label: `${item.name}（${item.slug}）` }))}
            />
          </Form.Item>
          <Form.Item
            name="searchKeyword"
            label="检索关键词"
            tooltip="按分类采集时填入图源 URL 的 {query}；留空则回退用 slug"
            rules={[{ max: 128, message: '最多 128 个字符' }]}
          >
            <Input placeholder="如：anime 或 cute illustration" />
          </Form.Item>
          <Form.Item name="sort" label="排序" tooltip="数字越小越靠前">
            <InputNumber min={0} max={9999} style={{ width: 160 }} />
          </Form.Item>
        </Form>
      </Drawer>
    </div>
  );
}
