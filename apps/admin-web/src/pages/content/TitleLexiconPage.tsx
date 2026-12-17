import {
  BulbOutlined,
  DeleteOutlined,
  EditOutlined,
  FontColorsOutlined,
  PlusOutlined,
  ReloadOutlined,
  SearchOutlined,
  ThunderboltOutlined,
} from '@ant-design/icons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  App,
  Button,
  Drawer,
  Form,
  Input,
  InputNumber,
  Modal,
  Segmented,
  Select,
  Space,
  Switch,
  Table,
  Tag,
  TreeSelect,
  Typography,
  type TableProps,
} from 'antd';
import { useMemo, useState } from 'react';
import PageHeader from '../../components/PageHeader';
import { useTableScrollY } from '../../hooks/useTableScrollY';
import { errorMessage } from '../../shared/format';
import { listCategories } from '../../services/categories';
import { TAG_TYPE_LABELS, listTags, type TagType } from '../../services/tags';
import {
  TITLE_TERM_COLORS,
  TITLE_TERM_KINDS,
  TITLE_TERM_LABELS,
  createTitleAlias,
  createTitleTerm,
  createTitleTheme,
  deleteTitleAlias,
  deleteTitleTerm,
  getTitleProviders,
  listTitleTerms,
  listTitleThemes,
  previewTitleNames,
  replaceThemeCategories,
  replaceThemeTags,
  updateTitleTerm,
  updateTitleTheme,
  type TitlePreviewItem,
  type TitleTermKind,
  type TitleTermView,
  type TitleThemeView,
} from '../../services/titleLexicon';

interface TermFormValues {
  themeKey: string;
  kind: TitleTermKind;
  term: string;
  enabled: boolean;
}

interface ThemeFormValues {
  themeKey: string;
  name: string;
  standalonePercent: number;
  enabled: boolean;
  sort: number;
}

type KindFilter = 'all' | TitleTermKind;

export default function TitleLexiconPage() {
  const { message, modal } = App.useApp();
  const queryClient = useQueryClient();
  const [selectedTheme, setSelectedTheme] = useState<string | null>(null);
  const [kindFilter, setKindFilter] = useState<KindFilter>('all');
  const [keyword, setKeyword] = useState('');
  const { ref, y } = useTableScrollY(200);

  const [termDrawerOpen, setTermDrawerOpen] = useState(false);
  const [editingTerm, setEditingTerm] = useState<TitleTermView | null>(null);
  const [termForm] = Form.useForm<TermFormValues>();

  const [themeDrawerMode, setThemeDrawerMode] = useState<'create' | 'edit' | null>(null);
  const [editingTheme, setEditingTheme] = useState<TitleThemeView | null>(null);
  const [themeForm] = Form.useForm<ThemeFormValues>();
  const [aliasDraft, setAliasDraft] = useState('');

  const [previewOpen, setPreviewOpen] = useState(false);
  const [previewTheme, setPreviewTheme] = useState<string>('');
  const [previewItems, setPreviewItems] = useState<TitlePreviewItem[]>([]);

  const themesQuery = useQuery({
    queryKey: ['title-themes'],
    queryFn: listTitleThemes,
  });
  const providersQuery = useQuery({
    queryKey: ['title-providers'],
    queryFn: getTitleProviders,
  });
  const categoriesQuery = useQuery({
    queryKey: ['categories'],
    queryFn: listCategories,
  });
  const tagsQuery = useQuery({
    queryKey: ['tags'],
    queryFn: () => listTags(),
  });
  const termsQuery = useQuery({
    queryKey: ['title-terms', { themeKey: selectedTheme, kind: kindFilter, q: keyword.trim() }],
    queryFn: () =>
      listTitleTerms({
        themeKey: selectedTheme ?? undefined,
        kind: kindFilter === 'all' ? undefined : kindFilter,
        q: keyword.trim() || undefined,
      }),
  });

  const themes = themesQuery.data ?? [];
  const terms = termsQuery.data ?? [];
  const themeByKey = useMemo(
    () => new Map(themes.map((theme) => [theme.themeKey, theme])),
    [themes],
  );

  // 关联分类：一级类目作为父节点，二级分类作为子节点（均可单选/多选绑定）
  const categoryTreeData = useMemo(() => {
    const categories = categoriesQuery.data ?? [];
    return categories
      .filter((category) => category.parentId == null)
      .map((root) => ({
        value: root.id,
        title: `${root.name}（类目）`,
        children: categories
          .filter((child) => child.parentId === root.id)
          .map((child) => ({
            value: child.id,
            title: child.name,
          })),
      }));
  }, [categoriesQuery.data]);

  const tagSelectOptions = useMemo(() => {
    const tags = tagsQuery.data ?? [];
    const order: TagType[] = ['style', 'subject', 'color', 'place'];
    return order
      .map((type) => ({
        label: TAG_TYPE_LABELS[type],
        options: tags
          .filter((tag) => tag.type === type)
          .map((tag) => ({ value: tag.id, label: tag.name })),
      }))
      .filter((group) => group.options.length > 0);
  }, [tagsQuery.data]);

  const invalidateLexicon = () => {
    void queryClient.invalidateQueries({ queryKey: ['title-themes'] });
    void queryClient.invalidateQueries({ queryKey: ['title-terms'] });
  };

  const createTermMutation = useMutation({
    mutationFn: createTitleTerm,
    onSuccess: (created) => {
      message.success(`已新增词条「${created.term}」`);
      setTermDrawerOpen(false);
      invalidateLexicon();
    },
    onError: (error) => message.error(errorMessage(error, '新增词条失败')),
  });

  const updateTermMutation = useMutation({
    mutationFn: (vars: { id: number; body: { term?: string; enabled?: boolean } }) =>
      updateTitleTerm(vars.id, vars.body),
    onSuccess: () => {
      message.success('词条已更新');
      setTermDrawerOpen(false);
      invalidateLexicon();
    },
    onError: (error) => message.error(errorMessage(error, '更新词条失败')),
  });

  const deleteTermMutation = useMutation({
    mutationFn: deleteTitleTerm,
    onSuccess: () => {
      message.success('词条已删除');
      invalidateLexicon();
    },
    onError: (error) => message.error(errorMessage(error, '删除词条失败')),
  });

  const toggleTermMutation = useMutation({
    mutationFn: (vars: { id: number; enabled: boolean }) =>
      updateTitleTerm(vars.id, { enabled: vars.enabled }),
    onSuccess: () => invalidateLexicon(),
    onError: (error) => message.error(errorMessage(error, '切换状态失败')),
  });

  const saveThemeMutation = useMutation({
    mutationFn: (vars: { mode: 'create' | 'edit'; themeKey: string; values: ThemeFormValues }) =>
      vars.mode === 'create'
        ? createTitleTheme({
            themeKey: vars.values.themeKey.trim(),
            name: vars.values.name.trim(),
            standalonePercent: vars.values.standalonePercent,
            enabled: vars.values.enabled,
            sort: vars.values.sort,
          })
        : updateTitleTheme(vars.themeKey, {
            name: vars.values.name.trim(),
            standalonePercent: vars.values.standalonePercent,
            enabled: vars.values.enabled,
          }),
    onSuccess: (saved, vars) => {
      message.success(vars.mode === 'create' ? `已新增主题「${saved.name}」` : `主题「${saved.name}」已保存`);
      invalidateLexicon();
      if (vars.mode === 'create') {
        setThemeDrawerMode(null);
        setSelectedTheme(saved.themeKey);
      } else {
        setEditingTheme(saved);
        setThemeDrawerMode(null);
      }
    },
    onError: (error) => message.error(errorMessage(error, '保存主题失败')),
  });

  const addAliasMutation = useMutation({
    mutationFn: (vars: { themeKey: string; alias: string }) => createTitleAlias(vars),
    onSuccess: (created) => {
      setAliasDraft('');
      message.success(`已添加别名「${created.alias}」`);
      invalidateLexicon();
    },
    onError: (error) => message.error(errorMessage(error, '添加别名失败')),
  });

  const deleteAliasMutation = useMutation({
    mutationFn: (vars: { id: number; themeKey: string }) => deleteTitleAlias(vars.id),
    onSuccess: () => {
      message.success('别名已删除');
      invalidateLexicon();
    },
    onError: (error) => message.error(errorMessage(error, '删除别名失败')),
  });

  const replaceCategoriesMutation = useMutation({
    mutationFn: (vars: { themeKey: string; categoryIds: number[] }) =>
      replaceThemeCategories(vars.themeKey, vars.categoryIds),
    onSuccess: (updated) => {
      message.success(`主题「${updated.name}」的关联分类已更新`);
      invalidateLexicon();
    },
    onError: (error) => message.error(errorMessage(error, '保存关联分类失败')),
  });

  const replaceTagsMutation = useMutation({
    mutationFn: (vars: { themeKey: string; tagIds: number[] }) =>
      replaceThemeTags(vars.themeKey, vars.tagIds),
    onSuccess: (updated) => {
      message.success(`主题「${updated.name}」的关联标签已更新`);
      invalidateLexicon();
    },
    onError: (error) => message.error(errorMessage(error, '保存关联标签失败')),
  });

  const previewMutation = useMutation({
    mutationFn: (themeKey?: string) => previewTitleNames({ themeKey, count: 8 }),
    onSuccess: (items) => setPreviewItems(items),
    onError: (error) => message.error(errorMessage(error, '预览取名失败')),
  });

  const openCreateTerm = () => {
    setEditingTerm(null);
    termForm.resetFields();
    termForm.setFieldsValue({
      themeKey: selectedTheme ?? themes[0]?.themeKey ?? 'featured',
      kind: 'prefix',
      term: '',
      enabled: true,
    });
    setTermDrawerOpen(true);
  };

  const openEditTerm = (record: TitleTermView) => {
    setEditingTerm(record);
    termForm.setFieldsValue({
      themeKey: record.themeKey,
      kind: record.kind,
      term: record.term,
      enabled: record.enabled,
    });
    setTermDrawerOpen(true);
  };

  const submitTerm = async () => {
    const values = await termForm.validateFields();
    if (editingTerm) {
      updateTermMutation.mutate({
        id: editingTerm.id,
        body: { term: values.term.trim(), enabled: values.enabled },
      });
      return;
    }
    createTermMutation.mutate({
      themeKey: values.themeKey,
      kind: values.kind,
      term: values.term.trim(),
    });
  };

  const confirmDeleteTerm = (record: TitleTermView) => {
    modal.confirm({
      title: `删除词条「${record.term}」？`,
      content: `属于「${themeByKey.get(record.themeKey)?.name ?? record.themeKey}」的${TITLE_TERM_LABELS[record.kind]}，删除后立即对随机命名生效。`,
      okText: '删除',
      okButtonProps: { danger: true },
      cancelText: '取消',
      onOk: () => deleteTermMutation.mutateAsync(record.id),
    });
  };

  const openCreateTheme = () => {
    setEditingTheme(null);
    themeForm.resetFields();
    themeForm.setFieldsValue({
      themeKey: '',
      name: '',
      standalonePercent: 14,
      enabled: true,
      sort: themes.length + 1,
    });
    setAliasDraft('');
    setThemeDrawerMode('create');
  };

  const openEditTheme = (theme: TitleThemeView) => {
    setEditingTheme(theme);
    themeForm.setFieldsValue({
      themeKey: theme.themeKey,
      name: theme.name,
      standalonePercent: theme.standalonePercent,
      enabled: theme.enabled,
      sort: theme.sort,
    });
    setAliasDraft('');
    setThemeDrawerMode('edit');
  };

  const submitTheme = async () => {
    const values = await themeForm.validateFields();
    const key = themeDrawerMode === 'edit' && editingTheme ? editingTheme.themeKey : values.themeKey.trim();
    saveThemeMutation.mutate({
      mode: themeDrawerMode === 'edit' ? 'edit' : 'create',
      themeKey: key,
      values,
    });
  };

  const openPreview = (themeKey?: string) => {
    const target = themeKey ?? selectedTheme ?? themes[0]?.themeKey ?? '';
    setPreviewTheme(target);
    setPreviewItems([]);
    setPreviewOpen(true);
    previewMutation.mutate(target || undefined);
  };

  const refreshPreview = () => {
    previewMutation.mutate(previewTheme || undefined);
  };

  const activeProvider = providersQuery.data;
  const editingThemeLatest = editingTheme
    ? (themeByKey.get(editingTheme.themeKey) ?? editingTheme)
    : null;

  const columns: TableProps<TitleTermView>['columns'] = [
    {
      title: '词条',
      dataIndex: 'term',
      key: 'term',
      width: 220,
      render: (value: string) => <span className="lex-term-name">{value}</span>,
    },
    {
      title: '类型',
      dataIndex: 'kind',
      key: 'kind',
      width: 130,
      render: (value: TitleTermKind) => (
        <Tag color={TITLE_TERM_COLORS[value] ?? 'default'}>{TITLE_TERM_LABELS[value] ?? value}</Tag>
      ),
    },
    {
      title: '主题',
      dataIndex: 'themeKey',
      key: 'themeKey',
      width: 150,
      render: (value: string) => (
        <Space size={6}>
          <span>{themeByKey.get(value)?.name ?? value}</span>
          <Typography.Text type="secondary" className="mono" style={{ fontSize: 11 }}>
            {value}
          </Typography.Text>
        </Space>
      ),
    },
    {
      title: '启用',
      dataIndex: 'enabled',
      key: 'enabled',
      width: 100,
      render: (value: boolean, record) => (
        <Switch
          size="small"
          checked={value}
          aria-label={`启用词条 ${record.term}`}
          loading={toggleTermMutation.isPending && toggleTermMutation.variables?.id === record.id}
          onChange={(checked) => toggleTermMutation.mutate({ id: record.id, enabled: checked })}
        />
      ),
    },
    {
      title: '操作',
      key: 'actions',
      width: 130,
      render: (_value, record) => (
        <Space size={4}>
          <Button
            type="link"
            size="small"
            icon={<EditOutlined />}
            style={{ paddingInline: 0 }}
            onClick={() => openEditTerm(record)}
          >
            编辑
          </Button>
          <Button
            type="link"
            size="small"
            danger
            icon={<DeleteOutlined />}
            style={{ paddingInline: 0 }}
            onClick={() => confirmDeleteTerm(record)}
          >
            删除
          </Button>
        </Space>
      ),
    },
  ];

  return (
    <div className="admin-page" aria-labelledby="title-lexicon-title">
      <PageHeader
        title="命名词库"
        titleId="title-lexicon-title"
        description="图片「随机命名」使用的氛围词库，已从代码迁移到数据库。按主题维护修饰意象、主体名词与独立标题，调整独立标题概率与别名，并可为主题绑定关联分类（一级类目或具体分类）与关联标签；匹配顺序：直属分类 → 父类目 → 标签加权 → 别名 → 默认主题，改动即时生效。"
        extra={
          <>
            {activeProvider ? (
              <Tag color="geekblue" className="lex-provider-chip">
                <ThunderboltOutlined /> 提供方：{activeProvider.active}
              </Tag>
            ) : null}
            <Button
              icon={<ReloadOutlined />}
              onClick={() => {
                void themesQuery.refetch();
                void termsQuery.refetch();
                void providersQuery.refetch();
                void categoriesQuery.refetch();
                void tagsQuery.refetch();
              }}
              loading={themesQuery.isFetching && !themesQuery.isPending}
            >
              刷新
            </Button>
            <Button icon={<BulbOutlined />} onClick={() => openPreview()}>
              预览取名
            </Button>
            <Button type="primary" icon={<PlusOutlined />} onClick={openCreateTerm}>
              新增词条
            </Button>
          </>
        }
      />

      {themesQuery.isError ? (
        <Alert
          type="error"
          showIcon
          title="命名词库加载失败"
          description={errorMessage(themesQuery.error)}
          style={{ marginBottom: 12 }}
          role="alert"
        />
      ) : null}

      <div className="lex-theme-strip" aria-label="命名主题">
        <button
          type="button"
          className={`lex-theme-card lex-theme-card--all ${selectedTheme == null ? 'is-active' : ''}`}
          onClick={() => setSelectedTheme(null)}
        >
          <span className="lex-theme-head">
            <span className="lex-theme-name">
              <span className="lex-theme-icon" aria-hidden="true">
                <FontColorsOutlined />
              </span>
              全部主题
            </span>
          </span>
          <span className="lex-theme-meta">
            {themes.length} 个主题 · {themes.reduce((sum, theme) => sum + theme.prefixCount + theme.suffixCount + theme.standaloneCount, 0)} 个词条
          </span>
        </button>
        {themes.map((theme) => (
          <div
            key={theme.themeKey}
            role="button"
            tabIndex={0}
            className={`lex-theme-card ${selectedTheme === theme.themeKey ? 'is-active' : ''} ${theme.enabled ? '' : 'is-disabled'}`}
            onClick={() => setSelectedTheme(theme.themeKey)}
            onKeyDown={(event) => {
              if (event.key === 'Enter' || event.key === ' ') {
                event.preventDefault();
                setSelectedTheme(theme.themeKey);
              }
            }}
          >
            <span className="lex-theme-head">
              <span className="lex-theme-name">
                <span className="lex-theme-icon" aria-hidden="true">
                  <FontColorsOutlined />
                </span>
                {theme.name}
              </span>
              <button
                type="button"
                className="lex-theme-edit-btn"
                aria-label={`设置主题 ${theme.name}`}
                title="主题设置与别名"
                onClick={(event) => {
                  event.stopPropagation();
                  openEditTheme(theme);
                }}
              >
                <EditOutlined />
              </button>
            </span>
            <span className="lex-theme-key mono">{theme.themeKey}</span>
            <span className="lex-theme-meta">
              意象 {theme.prefixCount} · 名词 {theme.suffixCount} · 独立 {theme.standaloneCount}
            </span>
            <span className="lex-theme-meta">
              独立概率 {theme.standalonePercent}%{theme.enabled ? '' : ' · 已停用'}
            </span>
            <span className="lex-theme-meta">
              关联 分类 {(theme.categories ?? []).length} · 标签 {(theme.tags ?? []).length}
            </span>
          </div>
        ))}
        <button type="button" className="lex-theme-card lex-theme-card--add" onClick={openCreateTheme}>
          <span className="lex-theme-name">
            <PlusOutlined /> 新增主题
          </span>
          <span className="lex-theme-meta">为新分类添加词库</span>
        </button>
      </div>

      <div className="table-card" ref={ref}>
        <div className="table-toolbar">
          <div className="table-toolbar-left">
            <Input
              allowClear
              prefix={<SearchOutlined />}
              placeholder="搜索词条"
              aria-label="搜索词条"
              value={keyword}
              onChange={(event) => setKeyword(event.target.value)}
              style={{ width: 220 }}
            />
            <Segmented
              value={kindFilter}
              onChange={(value) => setKindFilter(value as KindFilter)}
              options={[
                { label: '全部类型', value: 'all' },
                ...TITLE_TERM_KINDS.map((kind) => ({ label: TITLE_TERM_LABELS[kind], value: kind })),
              ]}
            />
          </div>
          <span className="table-summary">
            共 <strong>{terms.length}</strong> 个词条
            {selectedTheme ? ` · 当前主题 ${themeByKey.get(selectedTheme)?.name ?? selectedTheme}` : ''}
          </span>
        </div>
        <Table<TitleTermView>
          rowKey="id"
          size="middle"
          columns={columns}
          dataSource={terms}
          loading={termsQuery.isPending}
          scroll={{ x: 760, y }}
          pagination={{
            pageSize: 20,
            showSizeChanger: false,
            showTotal: (total) => `共 ${total} 个词条`,
            size: 'small',
          }}
          locale={{
            emptyText: termsQuery.isPending
              ? '加载中…'
              : keyword.trim() || kindFilter !== 'all' || selectedTheme
                ? '没有符合条件的词条'
                : '命名词库为空，点击右上角「新增词条」或先新增主题。',
          }}
        />
      </div>

      <Drawer
        title={editingTerm ? `编辑词条 · ${editingTerm.term}` : '新增词条'}
        size={460}
        open={termDrawerOpen}
        onClose={() => setTermDrawerOpen(false)}
        extra={
          <Space>
            <Button onClick={() => setTermDrawerOpen(false)}>取消</Button>
            <Button
              type="primary"
              loading={createTermMutation.isPending || updateTermMutation.isPending}
              onClick={() => void submitTerm()}
            >
              保存
            </Button>
          </Space>
        }
      >
        <Form form={termForm} layout="vertical" requiredMark>
          <Form.Item
            name="themeKey"
            label="所属主题"
            rules={[{ required: true, message: '请选择所属主题' }]}
          >
            <Select
              disabled={Boolean(editingTerm)}
              placeholder="选择主题"
              options={themes.map((theme) => ({
                value: theme.themeKey,
                label: `${theme.name}（${theme.themeKey}）`,
              }))}
            />
          </Form.Item>
          <Form.Item
            name="kind"
            label="词条类型"
            tooltip="修饰意象与主体名词拼接成标题；独立标题按主题概率直接作为完整标题。"
            rules={[{ required: true, message: '请选择词条类型' }]}
          >
            <Select
              disabled={Boolean(editingTerm)}
              options={TITLE_TERM_KINDS.map((kind) => ({
                value: kind,
                label: `${TITLE_TERM_LABELS[kind]}（${kind}）`,
              }))}
            />
          </Form.Item>
          <Form.Item
            name="term"
            label="词条"
            rules={[
              { required: true, message: '请输入词条' },
              { max: 32, message: '最多 32 个字符' },
            ]}
          >
            <Input placeholder="如：星海、旅人、霜降" maxLength={32} showCount />
          </Form.Item>
          {editingTerm ? (
            <Form.Item name="enabled" label="启用状态" valuePropName="checked">
              <Switch checkedChildren="启用" unCheckedChildren="停用" />
            </Form.Item>
          ) : null}
        </Form>
      </Drawer>

      <Drawer
        title={
          themeDrawerMode === 'create'
            ? '新增命名主题'
            : `主题设置 · ${editingThemeLatest?.name ?? editingTheme?.name ?? ''}`
        }
        size={480}
        open={themeDrawerMode != null}
        onClose={() => setThemeDrawerMode(null)}
        extra={
          <Space>
            <Button onClick={() => setThemeDrawerMode(null)}>取消</Button>
            <Button
              type="primary"
              loading={saveThemeMutation.isPending}
              onClick={() => void submitTheme()}
            >
              保存
            </Button>
          </Space>
        }
      >
        <Form form={themeForm} layout="vertical" requiredMark>
          <Form.Item
            name="themeKey"
            label="主题键"
            tooltip="小写字母/数字/连字符/下划线，2~32 位；生成时与分类 slug 精确匹配优先使用。"
            rules={[
              { required: true, message: '请输入主题键' },
              { pattern: /^[a-z0-9][a-z0-9_-]{1,31}$/, message: '需为 2~32 位小写字母、数字、- 或 _' },
            ]}
          >
            <Input placeholder="如：anime、3d、cute" disabled={themeDrawerMode === 'edit'} />
          </Form.Item>
          <Form.Item
            name="name"
            label="主题名称"
            rules={[{ required: true, message: '请输入主题名称' }, { max: 64, message: '最多 64 个字符' }]}
          >
            <Input placeholder="如：动漫" />
          </Form.Item>
          <Form.Item
            name="standalonePercent"
            label="独立标题概率（0~100%）"
            tooltip="每次取名有该概率直接返回独立标题，否则使用「修饰意象 + 主体名词」拼接。"
            rules={[{ required: true, message: '请输入概率' }]}
          >
            <InputNumber min={0} max={100} style={{ width: 160 }} aria-label="独立标题概率" />
          </Form.Item>
          {themeDrawerMode === 'create' ? (
            <Form.Item name="sort" label="排序" tooltip="越小越靠前">
              <InputNumber min={0} max={9999} style={{ width: 160 }} />
            </Form.Item>
          ) : null}
          <Form.Item name="enabled" label="启用状态" valuePropName="checked">
            <Switch checkedChildren="启用" unCheckedChildren="停用" />
          </Form.Item>
        </Form>

        {themeDrawerMode === 'edit' && editingThemeLatest ? (
          <>
          <div className="lex-bind-section">
            <div className="lex-alias-title">
              关联分类
              <span className="lex-alias-hint">可绑定一级类目或具体分类；命名时先看图片直属分类、再看父类目</span>
            </div>
            <TreeSelect
              multiple
              treeCheckable
              showCheckedStrategy={TreeSelect.SHOW_ALL}
              treeDefaultExpandAll
              allowClear
              placeholder="选择一级类目或具体分类（可多选）"
              aria-label="关联分类"
              style={{ width: '100%' }}
              loading={categoriesQuery.isPending}
              treeData={categoryTreeData}
              value={(editingThemeLatest.categories ?? []).map((category) => category.id)}
              disabled={replaceCategoriesMutation.isPending}
              onChange={(values) =>
                replaceCategoriesMutation.mutate({
                  themeKey: editingThemeLatest.themeKey,
                  categoryIds: (values as number[]) ?? [],
                })
              }
            />
            <div className="lex-bind-list">
              {(editingThemeLatest.categories ?? []).length === 0 ? (
                <span className="cell-empty">尚未关联分类（命名时走标签匹配、别名规则或默认主题）</span>
              ) : (
                (editingThemeLatest.categories ?? []).map((category) => (
                  <Tag key={category.id} color={category.root ? 'gold' : 'blue'}>
                    {category.root
                      ? `类目 · ${category.name}`
                      : `${category.parentName ?? '分类'} / ${category.name}`}
                  </Tag>
                ))
              )}
            </div>
          </div>

          <div className="lex-bind-section">
            <div className="lex-alias-title">
              关联标签
              <span className="lex-alias-hint">
                图片标签命中主题关联标签时计分：风格/主体 3 分、地点 2 分、颜色 1 分；分类未绑定或绑定多个主题时用于挑选
              </span>
            </div>
            <Select
              mode="multiple"
              allowClear
              showSearch
              optionFilterProp="label"
              placeholder="选择标签（可多选，按类型分组）"
              aria-label="关联标签"
              style={{ width: '100%' }}
              loading={tagsQuery.isPending}
              options={tagSelectOptions}
              value={(editingThemeLatest.tags ?? []).map((tag) => tag.id)}
              disabled={replaceTagsMutation.isPending}
              onChange={(values) =>
                replaceTagsMutation.mutate({
                  themeKey: editingThemeLatest.themeKey,
                  tagIds: (values as number[]) ?? [],
                })
              }
            />
          </div>

          <div className="lex-alias-section">
            <div className="lex-alias-title">
              别名匹配
              <span className="lex-alias-hint">分类 slug 或中文名包含别名即命中该主题（越长越优先）</span>
            </div>
            <div className="lex-alias-list">
              {editingThemeLatest.aliases.length === 0 ? (
                <span className="cell-empty">尚未配置别名（分类 slug 精确等于主题键时无需别名）</span>
              ) : (
                editingThemeLatest.aliases.map((alias) => (
                  <Tag
                    key={alias.id}
                    closable
                    onClose={(event) => {
                      event.preventDefault();
                      deleteAliasMutation.mutate({
                        id: alias.id,
                        themeKey: editingThemeLatest.themeKey,
                      });
                    }}
                  >
                    {alias.alias}
                  </Tag>
                ))
              )}
            </div>
            <Space.Compact style={{ width: '100%' }}>
              <Input
                value={aliasDraft}
                onChange={(event) => setAliasDraft(event.target.value)}
                placeholder="如：comic、古风、kawaii"
                maxLength={64}
                aria-label="新增别名"
                onPressEnter={() => {
                  const alias = aliasDraft.trim();
                  if (!alias) {
                    message.warning('请输入别名');
                    return;
                  }
                  addAliasMutation.mutate({ themeKey: editingThemeLatest.themeKey, alias });
                }}
              />
              <Button
                type="primary"
                loading={addAliasMutation.isPending}
                onClick={() => {
                  const alias = aliasDraft.trim();
                  if (!alias) {
                    message.warning('请输入别名');
                    return;
                  }
                  addAliasMutation.mutate({ themeKey: editingThemeLatest.themeKey, alias });
                }}
              >
                添加别名
              </Button>
            </Space.Compact>
          </div>
          </>
        ) : null}
      </Drawer>

      <Modal
        title={
          <span className="lex-preview-modal-title">
            <BulbOutlined /> 取名预览
            <span className="detail-section-hint">按当前词库即时生成，不会写入数据库</span>
          </span>
        }
        open={previewOpen}
        onCancel={() => setPreviewOpen(false)}
        width={560}
        footer={
          <Space>
            <Button onClick={() => setPreviewOpen(false)}>关闭</Button>
            <Button
              type="primary"
              icon={<ReloadOutlined />}
              loading={previewMutation.isPending}
              onClick={refreshPreview}
            >
              再换一批
            </Button>
          </Space>
        }
      >
        <div className="lex-preview-controls">
          <span className="lex-preview-label">预览主题</span>
          <Select
            style={{ width: 220 }}
            value={previewTheme || undefined}
            placeholder="默认主题"
            aria-label="预览主题"
            options={themes.map((theme) => ({
              value: theme.themeKey,
              label: `${theme.name}（${theme.themeKey}）${theme.enabled ? '' : ' · 已停用'}`,
            }))}
            onChange={(value) => {
              setPreviewTheme(value);
              previewMutation.mutate(value);
            }}
          />
        </div>
        {previewMutation.isPending && previewItems.length === 0 ? (
          <div className="lex-preview-empty">正在生成候选标题…</div>
        ) : previewItems.length === 0 ? (
          <div className="lex-preview-empty">当前主题没有可用词条，先在下方补充词条再预览。</div>
        ) : (
          <div className="lex-preview-grid">
            {previewItems.map((item) => (
              <div className="lex-preview-item" key={`${item.theme}:${item.title}`}>
                <span className="lex-preview-title">{item.title}</span>
                <span className="lex-preview-theme mono">{item.theme}</span>
              </div>
            ))}
          </div>
        )}
      </Modal>
    </div>
  );
}
