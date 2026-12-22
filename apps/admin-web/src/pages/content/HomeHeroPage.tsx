import {
  ArrowLeftOutlined,
  ArrowRightOutlined,
  DeleteOutlined,
  HomeOutlined,
  PlusOutlined,
  ReloadOutlined,
  SaveOutlined,
  SearchOutlined,
  UndoOutlined,
} from '@ant-design/icons';
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  App,
  Button,
  Drawer,
  Empty,
  Input,
  Pagination,
  Spin,
  Tag,
  Tooltip,
} from 'antd';
import { Fragment, useEffect, useMemo, useState } from 'react';
import PageHeader from '../../components/PageHeader';
import { getHomeHero, saveHomeHero, type AdminHomeHeroItem } from '../../services/homeHero';
import { listImages } from '../../services/images';
import { errorMessage } from '../../shared/format';

const PICKER_PAGE_SIZE = 24;

const STATUS_META: Record<string, { label: string; color: string }> = {
  pending_review: { label: '待审', color: 'gold' },
  published: { label: '已上架', color: 'green' },
  rejected: { label: '已驳回', color: 'red' },
  disabled: { label: '已下架', color: 'default' },
  private: { label: '私有', color: 'purple' },
};

type PickerTarget = { mode: 'append' } | { mode: 'replace'; index: number } | null;

export default function HomeHeroPage() {
  const { message, modal } = App.useApp();
  const queryClient = useQueryClient();

  const [draftIds, setDraftIds] = useState<number[] | null>(null);
  const [pickedCache, setPickedCache] = useState<Record<number, AdminHomeHeroItem>>({});
  const [pickerTarget, setPickerTarget] = useState<PickerTarget>(null);
  const [pickerKeyword, setPickerKeyword] = useState('');
  const [pickerQueryText, setPickerQueryText] = useState('');
  const [pickerPage, setPickerPage] = useState(1);

  const heroQuery = useQuery({ queryKey: ['home-hero'], queryFn: getHomeHero });
  const config = heroQuery.data;
  const maxSlots = config?.maxSlots ?? 10;
  const pcSlots = config?.pcSlots ?? 3;

  const baselineIds = useMemo(
    () => (config ? (config.auto ? [] : config.items.map((item) => item.id)) : []),
    [config],
  );
  const currentIds = draftIds ?? baselineIds;
  const dirty = draftIds !== null && JSON.stringify(draftIds) !== JSON.stringify(baselineIds);

  // 配置项（含自动模式预览）与选择抽屉里点过的图片共同构成展示信息缓存
  const itemById = useMemo(() => {
    const map = new Map<number, AdminHomeHeroItem>();
    for (const item of config?.items ?? []) {
      map.set(item.id, item);
    }
    for (const [key, item] of Object.entries(pickedCache)) {
      map.set(Number(key), item);
    }
    return map;
  }, [config, pickedCache]);

  const pickerOpen = pickerTarget !== null;
  const pickerQuery = useQuery({
    queryKey: ['home-hero-picker', { q: pickerQueryText, page: pickerPage }],
    queryFn: () =>
      listImages({
        q: pickerQueryText || undefined,
        status: 'PUBLISHED',
        visibility: 'PUBLIC',
        page: pickerPage,
        size: PICKER_PAGE_SIZE,
      }),
    enabled: pickerOpen,
    placeholderData: keepPreviousData,
  });

  useEffect(() => {
    if (pickerOpen && pickerQuery.data) {
      const additions: Record<number, AdminHomeHeroItem> = {};
      for (const row of pickerQuery.data.items) {
        additions[row.id] = {
          id: row.id,
          title: row.title,
          author: row.author,
          width: row.width,
          height: row.height,
          status: row.status,
          visibility: row.visibility,
          imageUrl: row.imageUrl,
        };
      }
      setPickedCache((prev) => ({ ...prev, ...additions }));
    }
  }, [pickerOpen, pickerQuery.data]);

  const saveMutation = useMutation({
    mutationFn: (ids: number[]) => saveHomeHero(ids),
    onSuccess: (next) => {
      setDraftIds(null);
      queryClient.setQueryData(['home-hero'], next);
      void queryClient.invalidateQueries({ queryKey: ['home-hero'] });
      void queryClient.invalidateQueries({ queryKey: ['home-hero-picker'] });
      message.success(next.auto ? '已恢复自动模式：首页展示最新上架 3 张' : '首屏精选已保存');
    },
    onError: (error) => message.error(errorMessage(error)),
  });

  const openPicker = (target: PickerTarget) => {
    setPickerKeyword('');
    setPickerQueryText('');
    setPickerPage(1);
    setPickerTarget(target);
  };

  const selectImage = (row: AdminHomeHeroItem) => {
    if (pickerTarget?.mode === 'replace') {
      const next = [...currentIds];
      next[pickerTarget.index] = row.id;
      setDraftIds(next);
      setPickerTarget(null);
      return;
    }
    if (currentIds.includes(row.id)) {
      setDraftIds(currentIds.filter((id) => id !== row.id));
      return;
    }
    if (currentIds.length >= maxSlots) {
      message.warning(`最多可配置 ${maxSlots} 张图片，请先移除一张`);
      return;
    }
    setDraftIds([...currentIds, row.id]);
  };

  const removeAt = (index: number) => {
    setDraftIds(currentIds.filter((_, i) => i !== index));
  };

  const moveAt = (index: number, delta: -1 | 1) => {
    const target = index + delta;
    if (target < 0 || target >= currentIds.length) return;
    const next = [...currentIds];
    [next[index], next[target]] = [next[target], next[index]];
    setDraftIds(next);
  };

  const resetAuto = () => {
    modal.confirm({
      title: '恢复自动模式？',
      content: '将清空已配置的首屏精选，首页自动展示最新上架的 3 张公开图片。',
      okText: '恢复自动',
      cancelText: '取消',
      onOk: () => saveMutation.mutateAsync([]),
    });
  };

  const saving = saveMutation.isPending;
  const showAutoPreview = config?.auto && currentIds.length === 0;
  // 自动模式只预览前 pcSlots 张；人工配置按已选顺序展示，未满上限时末尾保留一个添加位
  const slots: Array<AdminHomeHeroItem | null> = showAutoPreview
    ? (config?.items ?? []).slice(0, pcSlots)
    : currentIds.map((id) => itemById.get(id) ?? null);
  if (!showAutoPreview && slots.length < maxSlots) {
    slots.push(null);
  }

  return (
    <div className="page admin-page admin-page--scroll home-hero-page">
      <PageHeader
        title="首屏精选"
        titleId="home-hero-title"
        description={`配置首页首屏精选图片（最多 ${maxSlots} 张，按顺序展示）：门户 PC 首屏只取前 ${pcSlots} 张，APP 首页「编辑精选」横向展示全部。未配置时自动取最新上架的 ${pcSlots} 张公开图片；只能选择已上架且公开的图片，保存后门户刷新即生效。`}
        extra={
          <>
            <Button
              icon={<ReloadOutlined />}
              onClick={() => {
                setDraftIds(null);
                void heroQuery.refetch();
              }}
              loading={heroQuery.isFetching && !heroQuery.isPending}
            >
              刷新
            </Button>
            <Button
              icon={<UndoOutlined />}
              onClick={resetAuto}
              disabled={saving || (showAutoPreview && !dirty)}
            >
              恢复自动
            </Button>
            <Button
              type="primary"
              icon={<SaveOutlined />}
              disabled={!dirty}
              loading={saving}
              onClick={() => saveMutation.mutate(currentIds)}
            >
              保存配置
            </Button>
          </>
        }
      />

      {heroQuery.isError ? (
        <Alert
          type="error"
          showIcon
          title="首屏精选配置加载失败"
          description={errorMessage(heroQuery.error)}
          action={
            <Button size="small" onClick={() => void heroQuery.refetch()}>
              重试
            </Button>
          }
        />
      ) : null}

      {showAutoPreview ? (
        <Alert
          className="home-hero-alert"
          type="info"
          showIcon
          icon={<HomeOutlined />}
          title="当前为自动模式"
          description="首页右侧自动展示最新上架的 3 张公开图片。在下方为任一槽位选择图片并保存，即可切换为固定配置；「恢复自动」可清空配置。"
        />
      ) : null}
      {!showAutoPreview && !config?.auto && dirty ? (
        <Alert
          className="home-hero-alert"
          type="warning"
          showIcon
          title="有未保存的修改"
          description="调整完成后点击右上角「保存配置」才会在门户首页生效。"
        />
      ) : null}

      <div className="home-hero-board">
        <div className="home-hero-board-head">
          <div>
            <h2 className="home-hero-board-title">首屏右侧精选</h2>
            <p className="home-hero-board-sub">
              {showAutoPreview
                ? `自动预览 · 最新上架 ${pcSlots} 张`
                : config?.auto
                  ? '自定义配置（未保存）'
                  : `已选 ${currentIds.length} 张 · PC 展示前 ${Math.min(currentIds.length, pcSlots)} 张，APP 展示全部 · 可在卡片上调整顺序或更换图片`}
            </p>
          </div>
          <Button
            icon={<PlusOutlined />}
            onClick={() => openPicker({ mode: 'append' })}
            disabled={saving || (!showAutoPreview && currentIds.length >= maxSlots)}
          >
            选择图片
          </Button>
        </div>

        {heroQuery.isPending ? (
          <div className="home-hero-loading">
            <Spin />
          </div>
        ) : (
          <div className="home-hero-slots">
            {slots.map((item, index) => {
              const invalid = item && !showAutoPreview && (item.status !== 'published' || item.visibility !== 'public');
              const appOnly = !showAutoPreview && index >= pcSlots;
              return (
                <Fragment key={index}>
                  {index === pcSlots ? (
                    <div className="home-hero-app-divider">
                      <span>以下槽位仅 APP 首页「编辑精选」展示，PC 首屏只取前 {pcSlots} 张</span>
                    </div>
                  ) : null}
                <div
                  className={`home-hero-slot${item ? ' has-image' : ' is-empty'}${showAutoPreview ? ' is-auto' : ''}${appOnly ? ' is-app-only' : ''}`}
                >
                  <div className="home-hero-slot-index">
                    <span>槽位 {index + 1}</span>
                    {showAutoPreview ? <Tag color="blue">自动</Tag> : null}
                    {appOnly ? <Tag color="purple">仅 APP</Tag> : null}
                    {invalid ? <Tag color="red">已失效，请更换</Tag> : null}
                  </div>
                  {item ? (
                    <>
                      <div className="home-hero-slot-media">
                        {item.imageUrl ? (
                          <img src={item.imageUrl} alt={item.title} loading="lazy" />
                        ) : (
                          <div className="home-hero-slot-broken">图片不可用</div>
                        )}
                      </div>
                      <div className="home-hero-slot-meta">
                        <strong title={item.title}>{item.title}</strong>
                        <span>
                          {item.width}×{item.height}
                        </span>
                      </div>
                      <div className="home-hero-slot-actions">
                        <Tooltip title="前移">
                          <Button
                            size="small"
                            icon={<ArrowLeftOutlined />}
                            disabled={showAutoPreview || index === 0 || saving}
                            onClick={() => moveAt(index, -1)}
                          >
                            前移
                          </Button>
                        </Tooltip>
                        <Tooltip title="后移">
                          <Button
                            size="small"
                            icon={<ArrowRightOutlined />}
                            disabled={
                              showAutoPreview || index >= currentIds.length - 1 || saving
                            }
                            onClick={() => moveAt(index, 1)}
                          >
                            后移
                          </Button>
                        </Tooltip>
                        <Button
                          size="small"
                          disabled={showAutoPreview || saving}
                          onClick={() => openPicker({ mode: 'replace', index })}
                        >
                          更换
                        </Button>
                        <Tooltip title="移除">
                          <Button
                            size="small"
                            danger
                            icon={<DeleteOutlined />}
                            disabled={showAutoPreview || saving}
                            onClick={() => removeAt(index)}
                          />
                        </Tooltip>
                      </div>
                    </>
                  ) : (
                    <button
                      type="button"
                      className="home-hero-slot-empty"
                      disabled={saving}
                      onClick={() =>
                        openPicker({
                          mode: 'append',
                        })
                      }
                    >
                      <PlusOutlined />
                      <span>选择图片</span>
                      <small>已上架 · 公开可见</small>
                    </button>
                  )}
                </div>
                </Fragment>
              );
            })}
          </div>
        )}

        <div className="home-hero-tips">
          <h3>展示规则</h3>
          <ul>
            <li>门户 PC 首页首屏右侧固定 {pcSlots} 个槽位，按槽位 1 → {pcSlots} 的顺序叠放展示，只取已选图片的前 {pcSlots} 张；超出的图片仅在 APP 首页横向展示。</li>
            <li>APP 首页「编辑精选」横向滚动展示已选的全部图片（最多 {maxSlots} 张），顺序与槽位一致。</li>
            <li>仅支持选择「已上架 + 公开可见」的图片；图片后续被下架或设为私有时自动跳过，不足 {pcSlots} 张时由最新上架图片补齐。</li>
            <li>未保存任何配置或点击「恢复自动」后，自动取最新上架的 {pcSlots} 张。</li>
          </ul>
        </div>
      </div>

      <Drawer
        title={pickerTarget?.mode === 'replace' ? '更换精选图片' : '选择精选图片'}
        size={920}
        open={pickerOpen}
        onClose={() => setPickerTarget(null)}
        extra={
          <Button type="primary" onClick={() => setPickerTarget(null)}>
            完成（已选 {currentIds.length}/{maxSlots}）
          </Button>
        }
      >
        <div className="home-hero-picker-toolbar">
          <Input
            allowClear
            prefix={<SearchOutlined />}
            placeholder="按标题或作者搜索已上架图片"
            value={pickerKeyword}
            onChange={(event) => setPickerKeyword(event.target.value)}
            onPressEnter={() => {
              setPickerPage(1);
              setPickerQueryText(pickerKeyword.trim());
            }}
          />
          <Button
            type="primary"
            onClick={() => {
              setPickerPage(1);
              setPickerQueryText(pickerKeyword.trim());
            }}
          >
            搜索
          </Button>
        </div>

        {pickerQuery.isPending ? (
          <div className="home-hero-loading">
            <Spin />
          </div>
        ) : pickerQuery.isError ? (
          <Alert
            type="error"
            showIcon
            title="图片列表加载失败"
            description={errorMessage(pickerQuery.error)}
          />
        ) : (pickerQuery.data?.items.length ?? 0) === 0 ? (
          <Empty description="没有找到已上架且公开的图片" />
        ) : (
          <>
            <div className="home-hero-picker-grid">
              {pickerQuery.data!.items.map((row) => {
                const selectedIndex = currentIds.indexOf(row.id);
                const selected = selectedIndex >= 0;
                const item: AdminHomeHeroItem = {
                  id: row.id,
                  title: row.title,
                  author: row.author,
                  width: row.width,
                  height: row.height,
                  status: row.status,
                  visibility: row.visibility,
                  imageUrl: row.imageUrl,
                };
                return (
                  <button
                    key={row.id}
                    type="button"
                    className={`home-hero-pick-card${selected ? ' is-selected' : ''}`}
                    onClick={() => selectImage(item)}
                  >
                    <div className="home-hero-pick-thumb">
                      <img src={row.imageUrl} alt={row.title} loading="lazy" />
                      {selected ? <span className="home-hero-pick-badge">槽位 {selectedIndex + 1}</span> : null}
                    </div>
                    <div className="home-hero-pick-meta">
                      <strong title={row.title}>{row.title}</strong>
                      <span>
                        {row.width}×{row.height}
                      </span>
                    </div>
                    <Tag
                      className="home-hero-pick-status"
                      color={STATUS_META[row.status]?.color ?? 'default'}
                    >
                      {STATUS_META[row.status]?.label ?? row.status}
                    </Tag>
                  </button>
                );
              })}
            </div>
            <div className="home-hero-picker-pager">
              <Pagination
                current={pickerQuery.data?.page ?? pickerPage}
                pageSize={PICKER_PAGE_SIZE}
                total={pickerQuery.data?.total ?? 0}
                showSizeChanger={false}
                showTotal={(total) => `共 ${total} 张已上架图片`}
                onChange={(page) => setPickerPage(page)}
              />
            </div>
          </>
        )}
      </Drawer>
    </div>
  );
}
