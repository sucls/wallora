import {
  AppstoreOutlined,
  ArrowRightOutlined,
  BulbOutlined,
  CheckCircleOutlined,
  CheckOutlined,
  CloseCircleOutlined,
  CloudUploadOutlined,
  ClockCircleOutlined,
  DeleteOutlined,
  EditOutlined,
  EyeOutlined,
  FolderOutlined,
  LockOutlined,
  MinusCircleOutlined,
  PictureOutlined,
  PlusOutlined,
  ReloadOutlined,
  SearchOutlined,
  StopOutlined,
  TagOutlined,
  TagsOutlined,
  ThunderboltOutlined,
  UndoOutlined,
} from '@ant-design/icons';
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  App,
  Button,
  Checkbox,
  Descriptions,
  Drawer,
  Empty,
  Input,
  Modal,
  Pagination,
  Segmented,
  Select,
  Spin,
  Tag,
  Tooltip,
} from 'antd';
import { useEffect, useMemo, useState, type CSSProperties, type KeyboardEvent, type ReactNode } from 'react';
import PageHeader from '../../components/PageHeader';
import { listCategories, type AdminCategory } from '../../services/categories';
import {
  batchImages,
  deleteImage,
  getImage,
  getImageStats,
  listImages,
  suggestImageTitle,
  updateImage,
  type AdminImageBatchRequest,
  type AdminImageDetail,
  type AdminImageRow,
  type AdminImageUpdateRequest,
} from '../../services/images';
import { listTags, type AdminTagView } from '../../services/tags';
import { TITLE_MATCH_LABELS } from '../../services/titleLexicon';
import { errorMessage } from '../../shared/format';
import { useTagTypes } from '../../shared/tagTypes';

const PAGE_SIZE_OPTIONS = [24, 48, 96, 200];
const DEFAULT_PAGE_SIZE = 48;
const PAGE_SIZE_STORAGE_KEY = 'wallora.admin.images.pageSize';

function initialPageSize(): number {
  try {
    const saved = Number(window.localStorage.getItem(PAGE_SIZE_STORAGE_KEY));
    return PAGE_SIZE_OPTIONS.includes(saved) ? saved : DEFAULT_PAGE_SIZE;
  } catch {
    return DEFAULT_PAGE_SIZE;
  }
}

const DISTRIBUTABLE_WARNING = '权利位标记不支持对外分发，请确认版权风险';

function isDistributable(detail: AdminImageDetail | undefined): boolean {
  const flags = (detail?.rightsFlags ?? {}) as Record<string, unknown>;
  return flags.canRedistribute === true && flags.canCommercial === true;
}

function statusLabel(status: string | undefined): string {
  return STATUS_META[status ?? '']?.label ?? status ?? '未知';
}

/** 公开 / 上架不再阻断：把权利位与原状态风险转成提示文案。 */
function collectUpdateWarnings(
  prev: AdminImageDetail | undefined,
  body: AdminImageUpdateRequest,
  next: AdminImageDetail,
): string[] {
  if (!prev) return [];
  const warnings: string[] = [];
  const restricted = !isDistributable(next);
  if (body.visibility === 'public' && prev.visibility !== 'public') {
    if (restricted) warnings.push(`已设为公开：${DISTRIBUTABLE_WARNING}`);
    if (prev.status === 'private') warnings.push('原为私有归档，设为公开后回到待审，上架后用户端才可见');
  }
  if (body.statusAction === 'publish') {
    if (prev.status !== 'pending_review') {
      warnings.push(`原状态为「${statusLabel(prev.status)}」，已跳过待审直接上架`);
    }
    if (restricted) warnings.push(`已上架：${DISTRIBUTABLE_WARNING}`);
    if (prev.visibility !== 'public') warnings.push('原为私有，上架时已同步设为公开');
  }
  return warnings;
}

interface Filters {
  q?: string;
  status?: string;
  visibility?: string;
  source?: string;
  categoryId?: number;
  tagId?: number;
  untagged?: boolean;
  uncategorized?: boolean;
}

const STATUS_META: Record<string, { label: string; color: string }> = {
  pending_review: { label: '待审', color: 'gold' },
  published: { label: '已上架', color: 'green' },
  rejected: { label: '已驳回', color: 'red' },
  disabled: { label: '已下架', color: 'default' },
  private: { label: '私有', color: 'purple' },
};

function StatusTag({ status }: { status: string }) {
  const meta = STATUS_META[status] ?? { label: status, color: 'default' };
  return <Tag color={meta.color}>{meta.label}</Tag>;
}

interface BatchActionButtonProps {
  actionKey: string;
  icon: ReactNode;
  children: ReactNode;
  tone?: 'positive' | 'warning' | 'soft' | 'danger';
  busy: boolean;
  active: string | null;
  onRun: () => void;
}

/** 连体动作按钮：同组视觉上互斥，执行中整组禁用，仅当前动作显示加载态。 */
function BatchActionButton({ actionKey, icon, children, tone, busy, active, onRun }: BatchActionButtonProps) {
  const isActive = active === actionKey;
  return (
    <button
      type="button"
      className={`batch-action-btn${tone ? ` is-${tone}` : ''}${isActive ? ' is-active' : ''}`}
      disabled={busy && !isActive}
      aria-pressed={isActive}
      onClick={onRun}
    >
      <span className="batch-action-icon">{isActive && busy ? <Spin size="small" /> : icon}</span>
      <span>{children}</span>
    </button>
  );
}

function groupByDate(items: AdminImageRow[]): { date: string; label: string; items: AdminImageRow[] }[] {
  const groups = new Map<string, AdminImageRow[]>();
  for (const item of items) {
    const date = (item.createdAt ?? '').slice(0, 10) || 'unknown';
    const list = groups.get(date) ?? [];
    list.push(item);
    groups.set(date, list);
  }
  return [...groups.entries()].map(([date, list]) => ({
    date,
    label: date === 'unknown' ? '未知日期' : date.replaceAll('-', '.'),
    items: list,
  }));
}

function useCategoryOptions(categories: AdminCategory[]) {
  return useMemo(() => {
    const roots = categories.filter((item) => item.parentId == null);
    return roots
      .map((root) => ({
        label: root.name,
        options: categories
          .filter((item) => item.parentId === root.id)
          .map((item) => ({ value: item.id, label: item.name })),
      }))
      .filter((group) => group.options.length > 0);
  }, [categories]);
}

// ── 图片详情抽屉 ───────────────────────────────────────────────────────────────

interface DetailProps {
  imageId: number | null;
  onClose: () => void;
  onDeleted: (id: number) => void;
  categories: AdminCategory[];
  tags: AdminTagView[];
}

function ImageDetailDrawer({ imageId, onClose, onDeleted, categories, tags }: DetailProps) {
  const { message, modal } = App.useApp();
  const queryClient = useQueryClient();
  const categoryOptions = useCategoryOptions(categories);
  const { labelOf: tagTypeLabel, colorOf: tagTypeColor } = useTagTypes();
  const [titleDraft, setTitleDraft] = useState('');
  const [addTags, setAddTags] = useState<string[]>([]);
  const [reason, setReason] = useState('');
  const [activePatch, setActivePatch] = useState<string | null>(null);

  const detailQuery = useQuery({
    queryKey: ['admin-image', imageId],
    queryFn: () => getImage(imageId as number),
    enabled: imageId != null,
  });
  const detail = detailQuery.data;

  useEffect(() => {
    if (detail) setTitleDraft(detail.title);
  }, [detail?.id, detail?.title]);

  const invalidate = () => {
    void queryClient.invalidateQueries({ queryKey: ['admin-images'] });
    void queryClient.invalidateQueries({ queryKey: ['admin-image-stats'] });
    void queryClient.invalidateQueries({ queryKey: ['admin-image', imageId] });
    void queryClient.invalidateQueries({ queryKey: ['admin-tags'] });
  };

  const patchMutation = useMutation({
    mutationFn: (body: AdminImageUpdateRequest) => updateImage(imageId as number, body),
    onSuccess: (data: AdminImageDetail, body: AdminImageUpdateRequest) => {
      const prev = queryClient.getQueryData<AdminImageDetail>(['admin-image', imageId]);
      queryClient.setQueryData(['admin-image', imageId], data);
      const warnings = collectUpdateWarnings(prev, body, data);
      if (warnings.length > 0) {
        modal.warning({
          title: '已保存，请留意',
          width: 520,
          content: (
            <ul className="batch-warning-list">
              {warnings.map((text) => (
                <li key={text}>{text}</li>
              ))}
            </ul>
          ),
        });
      } else {
        message.success('已保存');
      }
      invalidate();
    },
    onError: (error) => message.error(errorMessage(error, '保存失败')),
  });

  const patch = (body: AdminImageUpdateRequest, key: string) => {
    setActivePatch(key);
    patchMutation.mutate(body, { onSettled: () => setActivePatch(null) });
  };
  const patchBusy = (key: string) => patchMutation.isPending && activePatch === key;
  const patchIdle = patchMutation.isPending;

  const deleteMutation = useMutation({
    mutationFn: () => deleteImage(imageId as number),
    onSuccess: () => {
      message.success('图片已删除');
      onDeleted(imageId as number);
    },
    onError: (error) => message.error(errorMessage(error, '删除失败')),
  });

  const confirmDelete = () => {
    if (!detail) return;
    modal.confirm({
      title: `删除图片「${detail.title}」？`,
      content: '删除后不可恢复：图片记录与原图文件将被移除，关联的收藏、标签与首屏精选槽位会一并清理。',
      okText: '确认删除',
      okButtonProps: { danger: true },
      cancelText: '取消',
      onOk: () => deleteMutation.mutateAsync(),
    });
  };

  const tagOptions = useMemo(
    () =>
      tags.map((tag) => ({
        value: `${tag.type}:${tag.name}`,
        label: `${tagTypeLabel(tag.type)} · ${tag.name}`,
      })),
    [tags, tagTypeLabel],
  );

  const titleIdeaMutation = useMutation({
    mutationFn: () =>
      suggestImageTitle({
        imageId: detail?.id ?? undefined,
        categoryId: detail?.categoryId ?? undefined,
        categorySlug: detail?.categorySlug ?? undefined,
        exclude: titleDraft.trim() || undefined,
      }),
    onSuccess: (idea) => {
      setTitleDraft(idea.title);
      const source = idea.matchedBy ? TITLE_MATCH_LABELS[idea.matchedBy] ?? idea.matchedBy : '';
      const themePart = idea.theme ? `（主题 ${idea.theme}${source ? ` · ${source}` : ''}）` : '';
      message.success(`随机命名：${idea.title}${themePart}`);
    },
    onError: (error) => message.error(errorMessage(error, '取名失败，请稍后重试')),
  });

  const handleAcceptSuggestion = (name: string, type: string) => {
    patch({ addTags: [`${type}:${name}`] }, `suggestion:${type}:${name}`);
  };

  return (
    <Drawer
      open={imageId != null}
      onClose={onClose}
      size={920}
      title={
        detail ? (
          <span className="detail-drawer-title">
            图片详情 <span className="mono detail-id">#{detail.id}</span>
            <StatusTag status={detail.status} />
            <Tag color={detail.visibility === 'public' ? 'blue' : 'purple'} variant="filled">
              {detail.visibility === 'public' ? '公开' : '私有'}
            </Tag>
          </span>
        ) : (
          '图片详情'
        )
      }
      extra={
        detail ? (
          <Button
            danger
            icon={<DeleteOutlined />}
            loading={deleteMutation.isPending}
            onClick={confirmDelete}
          >
            删除图片
          </Button>
        ) : null
      }
      styles={{ body: { paddingTop: 16 } }}
    >
      {detailQuery.isPending ? (
        <div className="detail-loading">
          <Spin />
        </div>
      ) : detailQuery.isError ? (
        <Alert type="error" showIcon title="加载图片详情失败" description={errorMessage(detailQuery.error)} />
      ) : detail ? (
        <div className="img-detail">
          <div className="img-detail-left">
            <div className="img-detail-preview" style={{ background: detail.dominantColor ?? '#0f172a' }}>
              <img src={detail.imageUrl} alt={detail.title} />
            </div>
            <div className="img-detail-links">
              <Button size="small" href={detail.imageUrl} target="_blank" rel="noreferrer">
                查看原图
              </Button>
              <Button size="small" href={detail.downloadUrl} target="_blank" rel="noreferrer">
                下载原图
              </Button>
              <span className="mono img-detail-key" title={detail.originalKey}>
                {detail.originalKey}
              </span>
            </div>
          </div>

          <div className="img-detail-right">
            <section className="detail-section">
              <div className="detail-section-title">
                标题
                <span className="detail-section-hint">
                  「随机命名」按当前分类的氛围词库取名，填入后可再修改，点保存生效
                </span>
              </div>
              <div className="detail-title-row">
                <Input
                  value={titleDraft}
                  onChange={(event) => setTitleDraft(event.target.value)}
                  maxLength={200}
                  aria-label="图片标题"
                />
                <Button
                  className="detail-name-btn"
                  icon={<BulbOutlined />}
                  loading={titleIdeaMutation.isPending}
                  disabled={patchIdle}
                  onClick={() => titleIdeaMutation.mutate()}
                  title="按当前分类的氛围词库随机换一个名字"
                >
                  随机命名
                </Button>
                <Button
                  type="primary"
                  disabled={titleDraft.trim() === detail.title || !titleDraft.trim() || patchIdle}
                  loading={patchBusy('title')}
                  onClick={() => patch({ title: titleDraft.trim() }, 'title')}
                >
                  保存
                </Button>
              </div>
            </section>

            <section className="detail-section">
              <div className="detail-section-title">分类</div>
              <Select
                allowClear
                style={{ width: '100%' }}
                placeholder="未分类（选择二级分类）"
                aria-label="图片分类"
                value={detail.categoryId ?? undefined}
                options={categoryOptions}
                loading={patchMutation.isPending}
                onChange={(value) => patch(value ? { categoryId: value } : { clearCategory: true }, 'category')}
              />
            </section>

            <section className="detail-section">
              <div className="detail-section-title">
                状态与可见性
                <span className="detail-section-hint">可见性二选一互斥；状态动作按当前状态唯一可用，一次只执行一个</span>
              </div>
              <div className="detail-field-row">
                <span className="detail-field-label">可见性</span>
                <Segmented
                  size="small"
                  aria-label="图片可见性"
                  value={detail.visibility as 'public' | 'private'}
                  disabled={patchIdle}
                  onChange={(value) => patch({ visibility: value as 'public' | 'private' }, `visibility:${value}`)}
                  options={[
                    {
                      label: (
                        <span className="detail-seg-label">
                          <EyeOutlined /> 公开
                        </span>
                      ),
                      value: 'public',
                    },
                    {
                      label: (
                        <span className="detail-seg-label">
                          <LockOutlined /> 私有
                        </span>
                      ),
                      value: 'private',
                    },
                  ]}
                />
                <span className="detail-field-note">
                  {detail.visibility === 'public' ? '用户端可见' : '不对外展示'}
                </span>
              </div>
              <div className="detail-field-row detail-status-row">
                <span className="detail-field-label">
                  状态 <StatusTag status={detail.status} />
                </span>
                <div className="detail-status-actions">
                  {detail.status !== 'published' ? (
                    <Button
                      type="primary"
                      icon={<CheckCircleOutlined />}
                      loading={patchBusy('publish')}
                      disabled={patchIdle && !patchBusy('publish')}
                      onClick={() => patch({ statusAction: 'publish' }, 'publish')}
                    >
                      上架
                    </Button>
                  ) : null}
                  {detail.status === 'pending_review' ? (
                    <Button
                      danger
                      icon={<CloseCircleOutlined />}
                      disabled={!reason.trim() || (patchIdle && !patchBusy('reject'))}
                      title={!reason.trim() ? '驳回需先填写原因' : undefined}
                      loading={patchBusy('reject')}
                      onClick={() => patch({ statusAction: 'reject', reason: reason.trim() }, 'reject')}
                    >
                      驳回
                    </Button>
                  ) : null}
                  {detail.status === 'published' ? (
                    <Button
                      icon={<StopOutlined />}
                      loading={patchBusy('disable')}
                      disabled={patchIdle && !patchBusy('disable')}
                      onClick={() => patch({ statusAction: 'disable', reason: reason.trim() || undefined }, 'disable')}
                    >
                      下架
                    </Button>
                  ) : null}
                  {detail.status === 'rejected' || detail.status === 'disabled' ? (
                    <Button
                      icon={<UndoOutlined />}
                      loading={patchBusy('resubmit')}
                      disabled={patchIdle && !patchBusy('resubmit')}
                      onClick={() => patch({ statusAction: 'resubmit' }, 'resubmit')}
                    >
                      恢复待审
                    </Button>
                  ) : null}
                </div>
              </div>
              {detail.status === 'pending_review' ? (
                <Input
                  placeholder="驳回原因（驳回时必填，下架时可选）"
                  aria-label="操作原因"
                  value={reason}
                  onChange={(event) => setReason(event.target.value)}
                  style={{ marginTop: 8 }}
                />
              ) : null}
              {detail.rejectReason ? (
                <div className="detail-reason">最近原因：{detail.rejectReason}</div>
              ) : null}
            </section>

            <section className="detail-section">
              <div className="detail-section-title">
                <TagsOutlined /> 已打标签
              </div>
              <div className="detail-tags">
                {detail.tags.length === 0 ? (
                  <span className="cell-empty">还没有标签：可手工添加或采纳下方智能推荐</span>
                ) : (
                  detail.tags.map((tag) => (
                    <Tag
                      key={tag.id}
                      color={tagTypeColor(tag.type)}
                      closable
                      onClose={(event) => {
                        event.preventDefault();
                        patch({ removeTagIds: [tag.id] }, `removeTag:${tag.id}`);
                      }}
                    >
                      {tagTypeLabel(tag.type)} · {tag.name}
                    </Tag>
                  ))
                )}
              </div>
              <div className="detail-tag-add">
                <Select
                  mode="tags"
                  style={{ flex: 1 }}
                  placeholder="选择或输入标签，如 style:插画 / 少女"
                  aria-label="添加标签"
                  value={addTags}
                  onChange={setAddTags}
                  options={tagOptions}
                  tokenSeparators={[',', '，']}
                />
                <Button
                  type="primary"
                  icon={<PlusOutlined />}
                  disabled={addTags.length === 0 || patchIdle}
                  loading={patchBusy('addTags')}
                  onClick={() => {
                    patch({ addTags }, 'addTags');
                    setAddTags([]);
                  }}
                >
                  添加
                </Button>
              </div>
            </section>

            <section className="detail-section">
              <div className="detail-section-title">
                <ThunderboltOutlined /> 智能推荐
                <span className="detail-section-hint">规则：标题关键词 · 主色 · 分类（后续可接 CLIP / 大模型）</span>
              </div>
              {detail.suggestions.length === 0 ? (
                <span className="cell-empty">暂无更多建议</span>
              ) : (
                <div className="suggestion-list">
                  {detail.suggestions.map((suggestion) => (
                    <button
                      key={`${suggestion.type}:${suggestion.name}`}
                      type="button"
                      className="suggestion-chip"
                      disabled={patchMutation.isPending}
                      onClick={() => handleAcceptSuggestion(suggestion.name, suggestion.type)}
                      title={suggestion.reason}
                    >
                      <PlusOutlined />
                      <span className="suggestion-name">{suggestion.name}</span>
                      <span className={`suggestion-type suggestion-type--${suggestion.type}`}>
                        {tagTypeLabel(suggestion.type)}
                      </span>
                      <span className="suggestion-reason">{suggestion.reason}</span>
                    </button>
                  ))}
                </div>
              )}
            </section>

            <section className="detail-section">
              <div className="detail-section-title">属性</div>
              <Descriptions column={2} size="small" colon={false} className="detail-desc">
                <Descriptions.Item label="尺寸">
                  {detail.width} × {detail.height}
                </Descriptions.Item>
                <Descriptions.Item label="宽高比">{detail.ratio}</Descriptions.Item>
                <Descriptions.Item label="主色">
                  <span className="color-chip" style={{ background: detail.dominantColor ?? '#fff' }} />
                  <span className="mono">{detail.dominantColor ?? '—'}</span>
                </Descriptions.Item>
                <Descriptions.Item label="来源">{detail.source}</Descriptions.Item>
                <Descriptions.Item label="外部 ID">
                  <span className="mono">{detail.externalId}</span>
                </Descriptions.Item>
                <Descriptions.Item label="许可">{detail.license ?? '—'}</Descriptions.Item>
                <Descriptions.Item label="作者">{detail.author ?? '—'}</Descriptions.Item>
                <Descriptions.Item label="抓取时间">{detail.fetchedAt ?? '—'}</Descriptions.Item>
                <Descriptions.Item label="入库时间">{detail.createdAt ?? '—'}</Descriptions.Item>
                <Descriptions.Item label="审核时间">{detail.reviewedAt ?? '—'}</Descriptions.Item>
                <Descriptions.Item label="来源页" span={2}>
                  {detail.sourcePage ? (
                    <a href={detail.sourcePage} target="_blank" rel="noreferrer">
                      {detail.sourcePage}
                    </a>
                  ) : (
                    '—'
                  )}
                </Descriptions.Item>
              </Descriptions>
            </section>
          </div>
        </div>
      ) : null}
    </Drawer>
  );
}

// ── 图片库主页面 ───────────────────────────────────────────────────────────────

type BatchModalKind = 'setCategory' | 'addTags' | 'removeTags' | null;

export default function ImagesPage() {
  const { message, modal } = App.useApp();
  const queryClient = useQueryClient();
  const [qInput, setQInput] = useState('');
  const [filters, setFilters] = useState<Filters>({});
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(initialPageSize);
  const [selectedIds, setSelectedIds] = useState<Set<number>>(new Set());
  const [detailId, setDetailId] = useState<number | null>(null);
  const [batchModal, setBatchModal] = useState<BatchModalKind>(null);
  const [categoryDraft, setCategoryDraft] = useState<number | null>(null);
  const [tagDraft, setTagDraft] = useState<string[]>([]);
  const [removeTagDraft, setRemoveTagDraft] = useState<number[]>([]);
  const [sourceModalOpen, setSourceModalOpen] = useState(false);
  const [sourceDraft, setSourceDraft] = useState<string | undefined>();
  const [sourceAction, setSourceAction] = useState<NonNullable<AdminImageBatchRequest['action']>>('setVisibility');
  const [sourceVisibility, setSourceVisibility] = useState<'public' | 'private'>('private');
  const [sourceReason, setSourceReason] = useState('');
  const [activeAction, setActiveAction] = useState<string | null>(null);

  const statsQuery = useQuery({ queryKey: ['admin-image-stats'], queryFn: getImageStats });
  const catsQuery = useQuery({ queryKey: ['admin-categories'], queryFn: listCategories });
  const tagsQuery = useQuery({ queryKey: ['admin-tags'], queryFn: () => listTags() });
  const imagesQuery = useQuery({
    queryKey: ['admin-images', filters, page, pageSize],
    queryFn: () => listImages({ ...filters, page, size: pageSize }),
    placeholderData: keepPreviousData,
  });

  const stats = statsQuery.data;
  const categories = catsQuery.data ?? [];
  const tags = tagsQuery.data ?? [];
  const items = imagesQuery.data?.items ?? [];
  const total = imagesQuery.data?.total ?? 0;
  const categoryOptions = useCategoryOptions(categories);
  const { labelOf: tagTypeLabel, colorOf: tagTypeColor } = useTagTypes();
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
  const groups = useMemo(() => groupByDate(items), [items]);

  const refreshAll = () => {
    void queryClient.invalidateQueries({ queryKey: ['admin-images'] });
    void queryClient.invalidateQueries({ queryKey: ['admin-image-stats'] });
    void queryClient.invalidateQueries({ queryKey: ['admin-tags'] });
    void queryClient.invalidateQueries({ queryKey: ['admin-image'] });
  };

  const batchMutation = useMutation({
    mutationFn: (payload: AdminImageBatchRequest) => batchImages(payload),
    onSuccess: (outcome) => {
      const failures = outcome.failures ?? [];
      const warnings = outcome.warnings ?? [];
      if (outcome.failed > 0 || warnings.length > 0) {
        modal.warning({
          title: outcome.failed > 0
            ? `已处理 ${outcome.affected} 张，${outcome.failed} 张未处理`
            : `已处理 ${outcome.affected} 张，请留意以下提示`,
          width: 560,
          content: (
            <>
              {failures.length > 0 ? (
                <ul className="batch-failure-list">
                  {failures.map((text) => (
                    <li key={`f-${text}`}>{text}</li>
                  ))}
                </ul>
              ) : null}
              {warnings.length > 0 ? (
                <ul className="batch-warning-list">
                  {warnings.map((text) => (
                    <li key={`w-${text}`}>{text}</li>
                  ))}
                </ul>
              ) : null}
            </>
          ),
        });
      } else {
        message.success(`操作成功，共处理 ${outcome.affected} 张图片`);
      }
      setSelectedIds(new Set());
      setBatchModal(null);
      setSourceModalOpen(false);
      refreshAll();
    },
    onError: (error) => {
      setActiveAction(null);
      message.error(errorMessage(error, '批量操作失败'));
    },
  });

  const applyFilters = (patch: Partial<Filters>) => {
    setFilters((prev) => ({ ...prev, ...patch }));
    setPage(1);
    setSelectedIds(new Set());
  };

  const clearFilters = () => {
    setFilters({});
    setQInput('');
    setPage(1);
    setSelectedIds(new Set());
  };

  const selectedIdsArray = useMemo(() => [...selectedIds], [selectedIds]);
  const allVisibleSelected = items.length > 0 && items.every((item) => selectedIds.has(item.id));

  const toggleOne = (id: number) => {
    setSelectedIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  };

  const toggleGroup = (groupItems: AdminImageRow[]) => {
    setSelectedIds((prev) => {
      const next = new Set(prev);
      const allSelected = groupItems.every((item) => next.has(item.id));
      for (const item of groupItems) {
        if (allSelected) next.delete(item.id);
        else next.add(item.id);
      }
      return next;
    });
  };

  const toggleAllVisible = () => {
    setSelectedIds((prev) => {
      const next = new Set(prev);
      if (allVisibleSelected) {
        for (const item of items) next.delete(item.id);
      } else {
        for (const item of items) next.add(item.id);
      }
      return next;
    });
  };

  // 快捷视图的四个维度互斥：状态 / 可见性 / 无标签 / 未分类，同一时刻只保留一个
  const EXCLUSIVE_FILTER_KEYS = ['status', 'visibility', 'untagged', 'uncategorized'] as const;
  const applyExclusive = (key: (typeof EXCLUSIVE_FILTER_KEYS)[number], value?: string | boolean) => {
    const patch: Partial<Filters> = {};
    for (const item of EXCLUSIVE_FILTER_KEYS) patch[item] = undefined;
    if (value != null && value !== false) patch[key] = value as never;
    applyFilters(patch);
  };

  const quickFilter = (kind: 'all' | 'published' | 'pending' | 'private' | 'untagged' | 'uncategorized') => {
    const base: Partial<Filters> = { status: undefined, visibility: undefined, untagged: undefined, uncategorized: undefined };
    if (kind === 'all') applyFilters(base);
    if (kind === 'published') applyFilters({ ...base, status: 'published' });
    if (kind === 'pending') applyFilters({ ...base, status: 'pending_review' });
    if (kind === 'private') applyFilters({ ...base, visibility: 'private' });
    if (kind === 'untagged') applyFilters({ ...base, untagged: true });
    if (kind === 'uncategorized') applyFilters({ ...base, uncategorized: true });
  };

  const quickActive = (kind: string) => {
    const hasStatus = Boolean(filters.status);
    const hasVisibility = Boolean(filters.visibility);
    const hasFlag = Boolean(filters.untagged || filters.uncategorized);
    if (kind === 'all') {
      return (
        !hasStatus &&
        !hasVisibility &&
        !hasFlag &&
        !filters.q &&
        filters.source == null &&
        filters.categoryId == null
      );
    }
    if (kind === 'published') return filters.status === 'published';
    if (kind === 'pending') return filters.status === 'pending_review';
    if (kind === 'private') return filters.visibility === 'private';
    if (kind === 'untagged') return Boolean(filters.untagged);
    if (kind === 'uncategorized') return Boolean(filters.uncategorized);
    return false;
  };

  const runSelected = (payload: Omit<AdminImageBatchRequest, 'ids'>) => {
    if (selectedIdsArray.length === 0) return;
    batchMutation.mutate({ ...payload, ids: selectedIdsArray });
  };

  const confirmBatchDelete = () => {
    if (selectedIdsArray.length === 0 || batchMutation.isPending) return;
    modal.confirm({
      title: `删除所选 ${selectedIdsArray.length} 张图片？`,
      content: '删除后不可恢复：图片记录与原图文件将被移除，关联的收藏、标签与首屏精选槽位会一并清理。',
      okText: '确认删除',
      okButtonProps: { danger: true },
      cancelText: '取消',
      onOk: () => runAction('delete', { action: 'delete' }),
    });
  };

  // 批量动作互斥：同一次只能执行一个动作，执行中整组禁用，当前动作高亮
  const runAction = (key: string, payload: Omit<AdminImageBatchRequest, 'ids'>) => {
    if (selectedIdsArray.length === 0 || batchMutation.isPending) return;
    setActiveAction(key);
    batchMutation.mutate(
      { ...payload, ids: selectedIdsArray },
      { onSettled: () => setActiveAction(null) },
    );
  };

  const selectedItems = useMemo(
    () => items.filter((item) => selectedIds.has(item.id)),
    [items, selectedIds],
  );
  const selectedVisibility = useMemo<'public' | 'private' | null>(() => {
    if (selectedItems.length === 0) return null;
    const first = selectedItems[0].visibility;
    return selectedItems.every((item) => item.visibility === first) ? (first as 'public' | 'private') : null;
  }, [selectedItems]);

  const openSourceModal = () => {
    const firstSource = stats?.sources[0]?.source;
    setSourceDraft(firstSource);
    setSourceAction('setVisibility');
    setSourceVisibility('private');
    setSourceReason('');
    setSourceModalOpen(true);
  };

  const submitSourceBatch = () => {
    if (!sourceDraft) {
      message.warning('请选择图源');
      return;
    }
    if ((sourceAction === 'reject' || sourceAction === 'disable') && sourceAction === 'reject' && !sourceReason.trim()) {
      message.warning('驳回必须填写原因');
      return;
    }
    const payload: AdminImageBatchRequest = { source: sourceDraft, action: sourceAction };
    if (sourceAction === 'setVisibility') payload.targetVisibility = sourceVisibility;
    if (sourceAction === 'reject' || sourceAction === 'disable') payload.reason = sourceReason.trim() || undefined;
    batchMutation.mutate(payload);
  };

  const sourceCount = stats?.sources.find((entry) => entry.source === sourceDraft)?.count ?? 0;
  const existingTagNames = new Set(items.flatMap((item) => item.tags.map((tag) => tag.name)));

  const openDetail = (id: number) => setDetailId(id);

  const handleCardKey = (event: KeyboardEvent<HTMLDivElement>, id: number) => {
    if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault();
      openDetail(id);
    }
  };

  return (
    <div className="admin-page" aria-labelledby="images-title">
      <PageHeader
        title="图片库"
        titleId="images-title"
        description="所有状态的图片都在这里管理：按分类浏览、按日期分组查看，点击图片可预览大图、编辑标题/分类/状态/标签，并支持批量与按图源统一设置公开或私有。"
        extra={
          <Button
            icon={<ReloadOutlined />}
            onClick={refreshAll}
            loading={imagesQuery.isFetching && !imagesQuery.isPending}
          >
            刷新
          </Button>
        }
      />

      <div className="img-stat-strip">
        {[
          { key: 'all', label: '全部图片', value: stats?.total, hint: '全部状态与来源', icon: <AppstoreOutlined />, tone: 'blue' },
          { key: 'published', label: '已上架', value: stats?.published, hint: '用户端可见', icon: <CheckCircleOutlined />, tone: 'green' },
          { key: 'pending', label: '待审', value: stats?.pending, hint: '等待处理', icon: <ClockCircleOutlined />, tone: 'gold' },
          { key: 'private', label: '私有', value: stats?.privateCount, hint: '不对外展示', icon: <LockOutlined />, tone: 'purple' },
          { key: 'untagged', label: '无标签', value: stats?.untagged, hint: '待打标', icon: <TagsOutlined />, tone: 'cyan' },
          { key: 'uncategorized', label: '未分类', value: stats?.uncategorized, hint: '待归类', icon: <FolderOutlined />, tone: 'orange' },
        ].map((card) => (
          <button
            key={card.key}
            type="button"
            className={`img-stat-card stat-${card.tone} ${quickActive(card.key) ? 'is-active' : ''}`}
            title={card.key === 'all' ? '清除全部筛选' : '快捷视图互斥：切换会清除其它视图条件'}
            onClick={() => quickFilter(card.key as 'all' | 'published' | 'pending' | 'private' | 'untagged' | 'uncategorized')}
          >
            <span className="img-stat-icon" aria-hidden="true">
              {card.icon}
            </span>
            <span className="img-stat-text">
              <span className="img-stat-label">{card.label}</span>
              <span className="img-stat-hint">{card.hint}</span>
            </span>
            <span className="img-stat-value">{card.value ?? '—'}</span>
          </button>
        ))}
      </div>

      <div className="images-workspace">
        <aside className="images-cats" aria-label="按分类筛选">
          <div className="images-cats-title">分类</div>
          <button
            type="button"
            className={`cat-filter-item ${filters.categoryId == null && !filters.uncategorized ? 'is-active' : ''}`}
            onClick={() => applyFilters({ categoryId: undefined, uncategorized: undefined })}
          >
            <PictureOutlined />
            <span>全部图片</span>
          </button>
          <button
            type="button"
            className={`cat-filter-item ${filters.uncategorized ? 'is-active' : ''}`}
            onClick={() => applyFilters({ categoryId: undefined, uncategorized: true })}
          >
            <EditOutlined />
            <span>未分类</span>
          </button>
          {roots.map((root) => (
            <div className="cat-filter-group" key={root.id}>
              <button
                type="button"
                className={`cat-filter-root ${filters.categoryId === root.id ? 'is-active' : ''}`}
                onClick={() => applyFilters({ categoryId: root.id, uncategorized: undefined })}
              >
                {root.name}
              </button>
              {(childrenByParent.get(root.id) ?? []).map((child) => (
                <button
                  key={child.id}
                  type="button"
                  className={`cat-filter-item cat-filter-child ${filters.categoryId === child.id ? 'is-active' : ''}`}
                  onClick={() => applyFilters({ categoryId: child.id, uncategorized: undefined })}
                >
                  {child.name}
                </button>
              ))}
            </div>
          ))}
        </aside>

        <div className="images-main">
          <div className="images-toolbar">
            <Input
              allowClear
              prefix={<SearchOutlined />}
              placeholder="搜索标题、作者、来源或外部 ID"
              aria-label="搜索图片"
              value={qInput}
              onChange={(event) => {
                const value = event.target.value;
                setQInput(value);
                if (!value) applyFilters({ q: undefined });
              }}
              onPressEnter={() => applyFilters({ q: qInput.trim() || undefined })}
              style={{ width: 210 }}
            />
            <Select
              allowClear
              placeholder="全部状态"
              aria-label="按状态筛选"
              style={{ width: 116 }}
              value={filters.status}
              options={Object.entries(STATUS_META).map(([value, meta]) => ({ value, label: meta.label }))}
              onChange={(value) => applyExclusive('status', value)}
            />
            <Select
              allowClear
              placeholder="全部可见性"
              aria-label="按可见性筛选"
              style={{ width: 120 }}
              value={filters.visibility}
              options={[
                { value: 'public', label: '公开' },
                { value: 'private', label: '私有' },
              ]}
              onChange={(value) => applyExclusive('visibility', value)}
            />
            <Select
              allowClear
              placeholder="全部图源"
              aria-label="按图源筛选"
              style={{ width: 138 }}
              value={filters.source}
              options={(stats?.sources ?? []).map((entry) => ({
                value: entry.source,
                label: `${entry.source}（${entry.count}）`,
              }))}
              onChange={(value) => applyFilters({ source: value })}
            />
            <Button
              icon={<SearchOutlined />}
              type="primary"
              onClick={() => applyFilters({ q: qInput.trim() || undefined })}
            >
              搜索
            </Button>
            {filters.q || filters.status || filters.visibility || filters.source || filters.categoryId != null || filters.uncategorized || filters.untagged ? (
              <Button onClick={clearFilters}>清空筛选</Button>
            ) : null}
            <span className="images-toolbar-spacer" />
            <Button icon={<CloudUploadOutlined />} onClick={openSourceModal}>
              按图源批量设置
            </Button>
          </div>

          {selectedIds.size > 0 ? (
            <div className="images-batch-bar" role="region" aria-label="批量操作">
              <div className="batch-summary">
                <span className="batch-summary-icon" aria-hidden="true">
                  <CheckOutlined />
                </span>
                <span className="batch-selected">
                  已选 <strong>{selectedIds.size}</strong> 张
                </span>
                <Button type="link" size="small" className="batch-clear" onClick={() => setSelectedIds(new Set())}>
                  清空选择
                </Button>
              </div>

              <span className="batch-divider" aria-hidden="true" />

              <div className="batch-action-group">
                <span className="batch-group-label">可见性</span>
                <span className="batch-visibility-wrap" role="group" aria-label="批量设置可见性（互斥二选一）">
                  <Segmented
                    size="small"
                    value={selectedVisibility ?? undefined}
                    disabled={batchMutation.isPending}
                    onChange={(value) =>
                      runAction(`visibility:${value}`, {
                        action: 'setVisibility',
                        targetVisibility: value as 'public' | 'private',
                      })
                    }
                    options={[
                      {
                        label: (
                          <span className="batch-seg-label">
                            <EyeOutlined /> 公开
                          </span>
                        ),
                        value: 'public',
                      },
                      {
                        label: (
                          <span className="batch-seg-label">
                            <LockOutlined /> 私有
                          </span>
                        ),
                        value: 'private',
                      },
                    ]}
                  />
                </span>
                {selectedVisibility == null ? (
                  <Tooltip title="所选图片同时包含公开与私有，切换后会统一">
                    <span className="batch-mixed-hint">混合</span>
                  </Tooltip>
                ) : null}
              </div>

              <span className="batch-divider" aria-hidden="true" />

              <div className="batch-action-group">
                <span className="batch-group-label">状态</span>
                <div className="batch-btn-group" role="group" aria-label="批量状态操作（互斥，一次只执行一个）">
                  <BatchActionButton
                    actionKey="publish"
                    tone="positive"
                    icon={<CheckOutlined />}
                    busy={batchMutation.isPending}
                    active={activeAction}
                    onRun={() => runAction('publish', { action: 'publish' })}
                  >
                    上架
                  </BatchActionButton>
                  <BatchActionButton
                    actionKey="disable"
                    tone="warning"
                    icon={<StopOutlined />}
                    busy={batchMutation.isPending}
                    active={activeAction}
                    onRun={() => runAction('disable', { action: 'disable' })}
                  >
                    下架
                  </BatchActionButton>
                  <BatchActionButton
                    actionKey="resubmit"
                    icon={<UndoOutlined />}
                    busy={batchMutation.isPending}
                    active={activeAction}
                    onRun={() => runAction('resubmit', { action: 'resubmit' })}
                  >
                    恢复待审
                  </BatchActionButton>
                </div>
              </div>

              <span className="batch-divider" aria-hidden="true" />

              <div className="batch-action-group">
                <span className="batch-group-label">编辑</span>
                <div className="batch-btn-group batch-btn-group--soft" role="group" aria-label="批量编辑操作">
                  <BatchActionButton
                    actionKey="edit:category"
                    tone="soft"
                    icon={<AppstoreOutlined />}
                    busy={batchMutation.isPending}
                    active={null}
                    onRun={() => {
                      setCategoryDraft(null);
                      setBatchModal('setCategory');
                    }}
                  >
                    改分类
                  </BatchActionButton>
                  <BatchActionButton
                    actionKey="edit:addTags"
                    tone="soft"
                    icon={<TagOutlined />}
                    busy={batchMutation.isPending}
                    active={null}
                    onRun={() => {
                      setTagDraft([]);
                      setBatchModal('addTags');
                    }}
                  >
                    加标签
                  </BatchActionButton>
                  <BatchActionButton
                    actionKey="edit:removeTags"
                    tone="soft"
                    icon={<MinusCircleOutlined />}
                    busy={batchMutation.isPending}
                    active={null}
                    onRun={() => {
                      setRemoveTagDraft([]);
                      setBatchModal('removeTags');
                    }}
                  >
                    移除标签
                  </BatchActionButton>
                </div>
              </div>

              <span className="batch-divider" aria-hidden="true" />

              <div className="batch-action-group">
                <span className="batch-group-label">危险</span>
                <div className="batch-btn-group" role="group" aria-label="批量删除操作">
                  <BatchActionButton
                    actionKey="delete"
                    tone="danger"
                    icon={<DeleteOutlined />}
                    busy={batchMutation.isPending}
                    active={activeAction}
                    onRun={confirmBatchDelete}
                  >
                    删除
                  </BatchActionButton>
                </div>
              </div>
            </div>
          ) : null}

          <div className="images-scroll">
            {imagesQuery.isError ? (
              <Alert
                type="error"
                showIcon
                title="图片列表加载失败"
                description={errorMessage(imagesQuery.error)}
                action={<Button size="small" onClick={() => void imagesQuery.refetch()}>重试</Button>}
              />
            ) : imagesQuery.isPending ? (
              <div className="images-loading">
                <Spin />
              </div>
            ) : items.length === 0 ? (
              <Empty description="没有符合条件的图片，试试调整筛选条件" style={{ marginTop: 60 }} />
            ) : (
              <>
                <div className="images-group-head">
                  <Checkbox checked={allVisibleSelected} onChange={toggleAllVisible}>
                    全选本页
                  </Checkbox>
                  <span className="images-total">共 {total} 张</span>
                </div>
                {groups.map((group) => {
                  const groupAllSelected = group.items.every((item) => selectedIds.has(item.id));
                  const groupSomeSelected = group.items.some((item) => selectedIds.has(item.id));
                  return (
                    <section className="img-group" key={group.date}>
                      <div className="img-group-head">
                        <Checkbox
                          checked={groupAllSelected}
                          indeterminate={groupSomeSelected && !groupAllSelected}
                          onChange={() => toggleGroup(group.items)}
                          aria-label={`选择 ${group.label} 的全部图片`}
                        />
                        <span className="img-group-date">{group.label}</span>
                        <span className="img-group-count">{group.items.length} 张</span>
                      </div>
                      <div className="img-grid">
                        {group.items.map((item) => {
                          const selected = selectedIds.has(item.id);
                          return (
                            <div
                              key={item.id}
                              className={`img-card ${selected ? 'is-selected' : ''}`}
                              style={{ '--card-accent': item.dominantColor ?? '#cbd5e1' } as CSSProperties}
                              role="button"
                              tabIndex={0}
                              onClick={() => openDetail(item.id)}
                              onKeyDown={(event) => handleCardKey(event, item.id)}
                              aria-label={`查看图片 ${item.title}`}
                            >
                              <div className="img-card-thumb" style={{ background: item.dominantColor ?? '#e2e8f0' }}>
                                <img src={item.imageUrl} alt={item.title} loading="lazy" />
                                <span className="img-card-shade" aria-hidden="true" />
                                <span className="img-card-check" onClick={(event) => event.stopPropagation()}>
                                  <Checkbox
                                    checked={selected}
                                    onChange={() => toggleOne(item.id)}
                                    aria-label={`选择 ${item.title}`}
                                  />
                                </span>
                                <span className="img-card-status">
                                  <StatusTag status={item.status} />
                                </span>
                                {item.visibility === 'private' ? (
                                  <span className="img-card-private">
                                    <LockOutlined /> 私有
                                  </span>
                                ) : null}
                                {selected ? (
                                  <span className="img-card-selected-mark" aria-hidden="true">
                                    <CheckOutlined />
                                  </span>
                                ) : null}
                                <span className="img-card-overlay" aria-hidden="true">
                                  <span className="img-card-dimension mono">{item.width} × {item.height}</span>
                                  <span className="img-card-view">
                                    <PictureOutlined /> 查看详情 <ArrowRightOutlined />
                                  </span>
                                </span>
                              </div>
                              <div className="img-card-body">
                                <div className="img-card-title" title={item.title}>
                                  <span className="img-card-accent-dot" aria-hidden="true" />
                                  <span className="img-card-title-text">{item.title}</span>
                                </div>
                                <div className="img-card-meta">
                                  <Tooltip title={item.categoryName ?? '未分类'}>
                                    <span className={`img-card-cat ${item.categoryId == null ? 'is-empty' : ''}`}>
                                      {item.categoryName ?? '未分类'}
                                    </span>
                                  </Tooltip>
                                  <span className="img-card-source mono">{item.source}</span>
                                </div>
                                <div className="img-card-tags">
                                  {item.tags.length === 0 ? (
                                    <span className="img-card-no-tags">无标签</span>
                                  ) : (
                                    <>
                                      {item.tags.slice(0, 2).map((tag) => (
                                        <Tag key={tag.id} color={tagTypeColor(tag.type)} variant="filled">
                                          {tag.name}
                                        </Tag>
                                      ))}
                                      {item.tags.length > 2 ? (
                                        <span className="img-card-more">+{item.tags.length - 2}</span>
                                      ) : null}
                                    </>
                                  )}
                                </div>
                              </div>
                            </div>
                          );
                        })}
                      </div>
                    </section>
                  );
                })}
              </>
            )}
          </div>

          <div className="images-pager">
            <span className="images-pager-info">
              共 <strong>{total}</strong> 张 · 第 {page} / {Math.max(1, Math.ceil(total / pageSize))} 页
              {existingTagNames.size > 0 ? ` · 当前页出现 ${existingTagNames.size} 种标签` : ''}
            </span>
            <div className="images-pager-controls">
              <Select
                size="small"
                aria-label="每页显示数量"
                value={pageSize}
                className="images-pager-size"
                options={PAGE_SIZE_OPTIONS.map((size) => ({ value: size, label: `每页 ${size} 条` }))}
                onChange={(next) => {
                  setPageSize(next);
                  setPage(1);
                  setSelectedIds(new Set());
                  try {
                    window.localStorage.setItem(PAGE_SIZE_STORAGE_KEY, String(next));
                  } catch {
                    // 忽略隐私模式等写入失败
                  }
                }}
              />
              <Pagination
                size="small"
                current={page}
                pageSize={pageSize}
                total={total}
                showSizeChanger={false}
                showLessItems
                onChange={(next) => {
                  setPage(next);
                  setSelectedIds(new Set());
                }}
              />
            </div>
          </div>
        </div>
      </div>

      <ImageDetailDrawer
        imageId={detailId}
        onClose={() => setDetailId(null)}
        onDeleted={() => {
          setDetailId(null);
          refreshAll();
        }}
        categories={categories}
        tags={tags}
      />

      <Modal
        open={batchModal === 'setCategory'}
        title={`批量修改分类（已选 ${selectedIds.size} 张）`}
        okText="应用"
        cancelText="取消"
        confirmLoading={batchMutation.isPending}
        onCancel={() => setBatchModal(null)}
        onOk={() => {
          if (categoryDraft == null) {
            runSelected({ action: 'setCategory', clearCategory: true });
          } else {
            runSelected({ action: 'setCategory', targetCategoryId: categoryDraft });
          }
        }}
      >
        <p className="modal-hint">留空表示清空分类（变为未分类）；只能选择二级分类。</p>
        <Select
          allowClear
          style={{ width: '100%' }}
          placeholder="选择目标分类"
          aria-label="批量目标分类"
          value={categoryDraft ?? undefined}
          options={categoryOptions}
          onChange={(value) => setCategoryDraft(value ?? null)}
        />
      </Modal>

      <Modal
        open={batchModal === 'addTags'}
        title={`批量添加标签（已选 ${selectedIds.size} 张）`}
        okText="添加"
        cancelText="取消"
        confirmLoading={batchMutation.isPending}
        okButtonProps={{ disabled: tagDraft.length === 0 }}
        onCancel={() => setBatchModal(null)}
        onOk={() => runSelected({ action: 'addTags', tags: tagDraft })}
      >
        <p className="modal-hint">可多选已有标签，或直接输入新标签（如 style:插画、color:蓝）。</p>
        <Select
          mode="tags"
          style={{ width: '100%' }}
          placeholder="选择或输入标签"
          aria-label="批量添加的标签"
          value={tagDraft}
          onChange={setTagDraft}
          tokenSeparators={[',', '，']}
          options={tags.map((tag) => ({
            value: `${tag.type}:${tag.name}`,
            label: `${tagTypeLabel(tag.type)} · ${tag.name}`,
          }))}
        />
      </Modal>

      <Modal
        open={batchModal === 'removeTags'}
        title={`批量移除标签（已选 ${selectedIds.size} 张）`}
        okText="移除"
        cancelText="取消"
        confirmLoading={batchMutation.isPending}
        okButtonProps={{ disabled: removeTagDraft.length === 0 }}
        onCancel={() => setBatchModal(null)}
        onOk={() => runSelected({ action: 'removeTags', tagIds: removeTagDraft })}
      >
        <p className="modal-hint">只解除所选图片与这些标签的关联，不会删除标签本身。</p>
        <Select
          mode="multiple"
          style={{ width: '100%' }}
          placeholder="选择要移除的标签"
          aria-label="批量移除的标签"
          value={removeTagDraft}
          onChange={setRemoveTagDraft}
          options={tags.map((tag) => ({
            value: tag.id,
            label: `${tagTypeLabel(tag.type)} · ${tag.name}（${tag.imageCount}）`,
          }))}
        />
      </Modal>

      <Modal
        open={sourceModalOpen}
        title="按图源批量设置状态"
        okText="执行"
        cancelText="取消"
        confirmLoading={batchMutation.isPending}
        onCancel={() => setSourceModalOpen(false)}
        onOk={submitSourceBatch}
      >
        <Alert
          type="warning"
          showIcon
          title="将对该图源下的全部图片生效（不受当前筛选与分页限制）"
          style={{ marginBottom: 14 }}
        />
        <div className="source-batch-form">
          <label>
            图源
            <Select
              style={{ width: '100%' }}
              aria-label="批量设置的图源"
              value={sourceDraft}
              onChange={setSourceDraft}
              placeholder="选择图源"
              options={(stats?.sources ?? []).map((entry) => ({
                value: entry.source,
                label: `${entry.source}（共 ${entry.count} 张）`,
              }))}
            />
          </label>
          <label>
            操作
            <Select
              style={{ width: '100%' }}
              aria-label="批量操作类型"
              value={sourceAction}
              onChange={(value) => setSourceAction(value)}
              options={[
                { value: 'setVisibility', label: '设置可见性（公开 / 私有）' },
                { value: 'publish', label: '上架（仅待审图片生效）' },
                { value: 'disable', label: '下架（仅已上架图片生效）' },
                { value: 'reject', label: '驳回（仅待审图片生效）' },
                { value: 'resubmit', label: '恢复待审（已驳回 / 已下架）' },
              ]}
            />
          </label>
          {sourceAction === 'setVisibility' ? (
            <label>
              可见性
              <Select
                style={{ width: '100%' }}
                aria-label="目标可见性"
                value={sourceVisibility}
                onChange={setSourceVisibility}
                options={[
                  { value: 'private', label: '私有（不对外展示）' },
                  { value: 'public', label: '公开（可上架展示）' },
                ]}
              />
            </label>
          ) : null}
          {sourceAction === 'reject' || sourceAction === 'disable' ? (
            <label>
              原因{sourceAction === 'reject' ? '（必填）' : '（可选）'}
              <Input
                aria-label="批量操作原因"
                value={sourceReason}
                onChange={(event) => setSourceReason(event.target.value)}
                placeholder={sourceAction === 'reject' ? '如：版权存疑' : '默认：管理员下架'}
                maxLength={255}
              />
            </label>
          ) : null}
          {sourceDraft ? (
            <div className="source-batch-summary">
              将影响 <strong>{sourceCount}</strong> 张来自 <code>{sourceDraft}</code> 的图片
              {sourceAction === 'setVisibility'
                ? `，统一设为${sourceVisibility === 'private' ? '私有' : '公开'}`
                : ''}
              。权利位不允许公开的受限图片会被跳过并计入失败明细。
            </div>
          ) : null}
        </div>
      </Modal>
    </div>
  );
}
