import { useEffect, useMemo, useRef, useState } from 'react';
import { useInfiniteQuery, useQuery } from '@tanstack/react-query';
import { useSearchParams } from 'react-router-dom';
import { ImageOff, Search, X } from 'lucide-react';
import CategoryChips from '../components/CategoryChips';
import MasonryGrid from '../components/MasonryGrid';
import SkeletonGrid from '../components/SkeletonGrid';
import { useLightbox } from '../context/LightboxContext';
import { fetchCategories, fetchImages, type ImageCard } from '../services/content';

export default function ExplorePage() {
  const { openImage } = useLightbox();
  const [searchParams, setSearchParams] = useSearchParams();
  const category = searchParams.get('category') ?? null;
  const q = searchParams.get('q') ?? '';
  const tag = searchParams.get('tag') ?? null;
  const [keyword, setKeyword] = useState(q);
  const sentinelRef = useRef<HTMLDivElement>(null);

  // URL 是筛选条件的唯一来源：浏览器后退/刷新/分享链接都能还原
  useEffect(() => {
    setKeyword(q);
  }, [q]);

  useEffect(() => {
    if (keyword.trim() === q) return;
    const timer = window.setTimeout(() => {
      setSearchParams(
        (prev) => {
          const next = new URLSearchParams(prev);
          if (keyword.trim()) next.set('q', keyword.trim());
          else next.delete('q');
          return next;
        },
        { replace: true },
      );
    }, 350);
    return () => window.clearTimeout(timer);
  }, [keyword, q, setSearchParams]);

  const categoriesQuery = useQuery({
    queryKey: ['categories'],
    queryFn: fetchCategories,
    staleTime: 5 * 60_000,
  });

  const imagesQuery = useInfiniteQuery({
    queryKey: ['images', { category, q, tag, size: 30 }],
    queryFn: ({ pageParam }) =>
      fetchImages({
        category: category ?? undefined,
        q: q || undefined,
        tag: tag ?? undefined,
        size: 30,
        cursor: pageParam,
      }),
    initialPageParam: undefined as string | undefined,
    getNextPageParam: (lastPage) => (lastPage.hasMore ? (lastPage.nextCursor ?? undefined) : undefined),
  });

  const images = useMemo<ImageCard[]>(
    () => imagesQuery.data?.pages.flatMap((page) => page.items) ?? [],
    [imagesQuery.data],
  );

  const updateParam = (key: string, value: string | null) => {
    setSearchParams(
      (prev) => {
        const next = new URLSearchParams(prev);
        if (value) next.set(key, value);
        else next.delete(key);
        return next;
      },
      { replace: true },
    );
  };

  // 无限滚动：接近底部自动加载下一页
  useEffect(() => {
    const sentinel = sentinelRef.current;
    if (!sentinel || !imagesQuery.hasNextPage) return;
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries[0]?.isIntersecting && !imagesQuery.isFetchingNextPage) {
          void imagesQuery.fetchNextPage();
        }
      },
      { rootMargin: '480px 0px' },
    );
    observer.observe(sentinel);
    return () => observer.disconnect();
  }, [imagesQuery.hasNextPage, imagesQuery.isFetchingNextPage, imagesQuery.fetchNextPage]);

  const categories = categoriesQuery.data ?? [];
  const flatCategories = useMemo(
    () => categories.flatMap((item) => [item, ...(item.children ?? [])]),
    [categories],
  );
  const activeCategory = flatCategories.find((item) => item.slug === category);
  const activeTop = categories.find(
    (item) => item.slug === category || (item.children ?? []).some((child) => child.slug === category),
  );
  const activeCategoryName = activeCategory?.name;
  const hasFilter = Boolean(category || q || tag);

  return (
    <div className="page explore-page">
      <header className="page-head">
        <div>
          <p className="eyebrow">EXPLORE · 探索</p>
          <h1 className="page-title">
            {q ? (
              <>
                搜索 <span className="title-highlight">“{q}”</span>
              </>
            ) : tag && !category ? (
              <>
                标签 <span className="title-highlight">{tag}</span>
              </>
            ) : activeCategoryName ? (
              <>
                <span className="title-highlight">{activeCategoryName}</span> 分类
              </>
            ) : (
              '发现壁纸'
            )}
          </h1>
          <p className="page-subtitle">无需登录即可浏览原图与下载；收藏会同步到你的账号。</p>
        </div>

        <label className="search-box">
          <Search size={18} />
          <input
            type="search"
            value={keyword}
            onChange={(event) => setKeyword(event.target.value)}
            placeholder="搜索标题或作者，例如「星海」"
            aria-label="搜索壁纸"
          />
          {keyword && (
            <button type="button" className="search-clear" onClick={() => setKeyword('')} aria-label="清空搜索">
              <X size={15} />
            </button>
          )}
        </label>
      </header>

      <div className="explore-filters">
        <CategoryChips
          categories={categories}
          active={activeTop?.slug ?? category}
          onSelect={(slug) => updateParam('category', slug)}
        />
        {activeTop && (activeTop.children?.length ?? 0) > 0 && (
          <div className="subcat-strip" role="group" aria-label="子分类筛选">
            <button
              type="button"
              className={`cat-chip cat-chip--sub ${category === activeTop.slug ? 'is-active' : ''}`}
              onClick={() => updateParam('category', activeTop.slug)}
              aria-pressed={category === activeTop.slug}
            >
              全部{activeTop.name}
            </button>
            {activeTop.children.map((child) => (
              <button
                key={child.slug}
                type="button"
                className={`cat-chip cat-chip--sub ${category === child.slug ? 'is-active' : ''}`}
                onClick={() => updateParam('category', child.slug)}
                aria-pressed={category === child.slug}
              >
                {child.name}
                <span className="cat-count">{child.imageCount}</span>
              </button>
            ))}
          </div>
        )}
        {tag && (
          <button
            type="button"
            className="cat-chip cat-chip--tag is-active"
            onClick={() => updateParam('tag', null)}
            title="移除标签筛选"
          >
            # {tag} <X size={13} />
          </button>
        )}
        {hasFilter && (
          <button
            type="button"
            className="text-link text-link--clear"
            onClick={() => {
              setKeyword('');
              setSearchParams({}, { replace: true });
            }}
          >
            清除筛选
          </button>
        )}
      </div>

      {imagesQuery.isLoading ? (
        <SkeletonGrid count={10} />
      ) : imagesQuery.isError ? (
        <div className="state-panel">
          <ImageOff size={28} />
          <h3>加载失败</h3>
          <p>{(imagesQuery.error as Error)?.message ?? '请稍后重试'}</p>
          <button type="button" className="btn btn-primary" onClick={() => void imagesQuery.refetch()}>
            重新加载
          </button>
        </div>
      ) : images.length === 0 ? (
        <div className="state-panel">
          <Search size={28} />
          <h3>没有找到匹配的壁纸</h3>
          <p>{hasFilter ? '换个关键词或分类试试看。' : '这里还没有上架内容。'}</p>
          {hasFilter && (
            <button
              type="button"
              className="btn btn-ghost"
              onClick={() => {
                setKeyword('');
                setSearchParams({}, { replace: true });
              }}
            >
              清除筛选
            </button>
          )}
        </div>
      ) : (
        <>
          <p className="result-count">
            已展示 <strong>{images.length}</strong> 张{imagesQuery.hasNextPage ? '，继续下滑加载更多' : '，已到底部'}
          </p>
          <MasonryGrid images={images} onSelect={(image) => openImage(image, images)} />
          <div ref={sentinelRef} className="load-sentinel" aria-hidden="true" />
          {imagesQuery.hasNextPage && (
            <div className="load-more">
              <button
                type="button"
                className="btn btn-ghost"
                onClick={() => void imagesQuery.fetchNextPage()}
                disabled={imagesQuery.isFetchingNextPage}
              >
                {imagesQuery.isFetchingNextPage ? '加载中…' : '加载更多'}
              </button>
            </div>
          )}
        </>
      )}
    </div>
  );
}
