import { useCallback, useEffect, useMemo, useRef, useState, type CSSProperties } from 'react';
import gsap from 'gsap';
import { ChevronDown, LoaderCircle, Shuffle } from 'lucide-react';
import type { ImageCard } from '../../../services/content';
import { prefersReducedMotion } from './shared';
import type { SceneProps } from './types';

/** 估算瀑布流占位高度：用高宽比 + 固定间距留白，按最短列依次放置，保证各列高度接近。 */
const TILE_GAP_WEIGHT = 0.06;
/** 首批渲染张数：先铺满首屏，其余等下滑到底部后再分批追加（避免一次性渲染/请求整池图片）。 */
const FIRST_BATCH = 18;
/** 每次滑到底部后追加的张数。 */
const LOAD_BATCH = 18;
/** 距离底部小于该像素时触发追加。 */
const LOAD_AHEAD_PX = 320;
/** 追加批次时短暂停留加载态，避免连续滚动事件一次灌入多批。 */
const LOAD_DELAY_MS = 180;

function distributeColumns(images: ImageCard[], columnCount: number): ImageCard[][] {
  const columns: ImageCard[][] = Array.from({ length: columnCount }, () => []);
  const heights = new Array<number>(columnCount).fill(0);
  for (const image of images) {
    let target = 0;
    for (let i = 1; i < columnCount; i += 1) {
      if (heights[i] < heights[target]) target = i;
    }
    columns[target].push(image);
    const ratio = image.width > 0 ? image.height / image.width : 1.33;
    heights[target] += ratio + TILE_GAP_WEIGHT;
  }
  return columns;
}

interface AuroraTileProps {
  image: ImageCard;
  indexInColumn: number;
  onSelect: (image: ImageCard) => void;
}

/**
 * 单张瀑布流卡片：先用主色 + 宽高比占位，进入滚动视口附近才挂载 img。
 * 只有滚动追加出来的批次会新增 DOM，首屏各列同时开始请求。
 */
function AuroraTile({ image, indexInColumn, onSelect }: AuroraTileProps) {
  const tileRef = useRef<HTMLButtonElement>(null);
  const [visible, setVisible] = useState(false);
  const [loaded, setLoaded] = useState(false);

  useEffect(() => {
    const tile = tileRef.current;
    if (!tile || visible) return;
    if (typeof IntersectionObserver === 'undefined') {
      setVisible(true);
      return;
    }
    const root = tile.closest('.aurora-scroll');
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries.some((entry) => entry.isIntersecting)) {
          setVisible(true);
          observer.disconnect();
        }
      },
      { root, rootMargin: '260px 0px', threshold: 0.01 },
    );
    observer.observe(tile);
    return () => observer.disconnect();
  }, [visible]);

  return (
    <button
      ref={tileRef}
      type="button"
      className={`aurora-tile${loaded ? ' is-loaded' : ''}`}
      style={
        {
          '--aspect': `${image.width} / ${image.height}`,
          '--tint': image.dominantColor ?? '#12121c',
        } as CSSProperties
      }
      onClick={() => onSelect(image)}
      aria-label={`查看 ${image.title}`}
    >
      {visible ? (
        <img
          src={image.imageUrl}
          alt={image.title}
          decoding="async"
          draggable={false}
          fetchPriority={indexInColumn === 0 ? 'high' : indexInColumn < 3 ? 'auto' : 'low'}
          onLoad={() => setLoaded(true)}
        />
      ) : null}
      <span className="scene-tile-label">
        <strong>{image.title}</strong>
        <em>
          {image.width}×{image.height}
        </em>
      </span>
    </button>
  );
}

/** 极光瀑布：按最短列均衡排布的瀑布流 + 主色占位 + 滚到底部分批追加（类似参考实现的动态加载）+ 极光光斑缓慢流动。 */
export default function AuroraScene({ images, onSelect }: SceneProps) {
  const rootRef = useRef<HTMLDivElement>(null);
  const scrollRef = useRef<HTMLDivElement>(null);
  const loadTimerRef = useRef<number | null>(null);
  const loadingRef = useRef(false);
  const [variant, setVariant] = useState(0);
  const [columns, setColumns] = useState(3);
  const [visibleCount, setVisibleCount] = useState(() => Math.min(images.length, FIRST_BATCH));
  const [loadingMore, setLoadingMore] = useState(false);
  const [narrow, setNarrow] = useState(
    () => typeof window !== 'undefined' && window.matchMedia('(max-width: 640px)').matches,
  );
  const pool = useMemo(() => images, [images]);
  const effectiveColumns = narrow ? 2 : columns;
  const shownCount = Math.min(visibleCount, pool.length);
  const hasMore = shownCount < pool.length;

  const clearPendingLoad = useCallback(() => {
    if (loadTimerRef.current !== null) {
      window.clearTimeout(loadTimerRef.current);
      loadTimerRef.current = null;
    }
    loadingRef.current = false;
    setLoadingMore(false);
  }, []);

  // 换一批 / 重新排列：回到第一批并滚回顶部
  useEffect(() => {
    clearPendingLoad();
    setVisibleCount(Math.min(pool.length, FIRST_BATCH));
    scrollRef.current?.scrollTo({ top: 0 });
  }, [pool, variant, clearPendingLoad]);

  useEffect(
    () => () => {
      if (loadTimerRef.current !== null) window.clearTimeout(loadTimerRef.current);
    },
    [],
  );

  const loadMore = useCallback(() => {
    if (loadingRef.current || visibleCount >= pool.length) return;
    loadingRef.current = true;
    setLoadingMore(true);
    loadTimerRef.current = window.setTimeout(() => {
      loadTimerRef.current = null;
      setVisibleCount((value) => Math.min(value + LOAD_BATCH, pool.length));
      setLoadingMore(false);
      loadingRef.current = false;
    }, LOAD_DELAY_MS);
  }, [visibleCount, pool.length]);

  const handleScroll = useCallback(() => {
    const el = scrollRef.current;
    if (!el) return;
    if (el.scrollHeight - el.scrollTop - el.clientHeight <= LOAD_AHEAD_PX) loadMore();
  }, [loadMore]);

  // 内容不足一屏时自动补下一批，保证始终有图可下滑
  useEffect(() => {
    const el = scrollRef.current;
    if (!el || !hasMore || loadingMore) return;
    if (el.scrollHeight - el.clientHeight <= LOAD_AHEAD_PX) loadMore();
  }, [shownCount, effectiveColumns, hasMore, loadingMore, loadMore]);

  // 先按已加载张数切片再分列：新增批次按最短列继续追加，已有卡片位置保持稳定
  const visibleImages = useMemo(() => pool.slice(0, shownCount), [pool, shownCount]);
  const columnItems = useMemo(
    () => distributeColumns(visibleImages, effectiveColumns),
    [visibleImages, effectiveColumns],
  );

  useEffect(() => {
    const media = window.matchMedia('(max-width: 640px)');
    const onChange = () => setNarrow(media.matches);
    media.addEventListener('change', onChange);
    return () => media.removeEventListener('change', onChange);
  }, []);

  useEffect(() => {
    if (!rootRef.current || pool.length === 0) return;
    const reduced = prefersReducedMotion();
    const ctx = gsap.context(() => {
      if (reduced) return;
      gsap.from('.aurora-tile', {
        y: 40,
        opacity: 0,
        scale: 0.96,
        duration: 0.72,
        stagger: { each: 0.022, from: 'random' },
        ease: 'power3.out',
        clearProps: 'transform',
      });
      gsap.to('.aurora-glow--a', {
        xPercent: 16,
        yPercent: -12,
        duration: 8,
        repeat: -1,
        yoyo: true,
        ease: 'sine.inOut',
      });
      gsap.to('.aurora-glow--b', {
        xPercent: -14,
        yPercent: 10,
        duration: 10,
        repeat: -1,
        yoyo: true,
        ease: 'sine.inOut',
      });
    }, rootRef);
    return () => ctx.revert();
  }, [pool, variant, effectiveColumns]);

  const rescatter = () => setVariant((value) => value + 1);

  return (
    <div className="aurora-scene" ref={rootRef}>
      <div className="scene-corner">
        <div className="scene-chip scene-seg" role="group" aria-label="显示列数">
          {[2, 3, 4].map((count) => (
            <button
              key={count}
              type="button"
              className="scene-seg-item"
              aria-pressed={columns === count}
              onClick={() => setColumns(count)}
            >
              {count} 列
            </button>
          ))}
        </div>
        <button type="button" className="scene-chip" onClick={rescatter} aria-label="重新排列">
          <Shuffle size={14} />
          重新排列
        </button>
      </div>
      <div className="aurora-scroll" ref={scrollRef} onScroll={handleScroll}>
        <div className="aurora-glow aurora-glow--a" aria-hidden="true" />
        <div className="aurora-glow aurora-glow--b" aria-hidden="true" />
        <div
          className="aurora-columns"
          key={variant}
          style={{ ['--aurora-cols' as string]: effectiveColumns }}
        >
          {columnItems.map((items, columnIndex) => (
            <div className="aurora-col" key={columnIndex}>
              {items.map((image, indexInColumn) => (
                <AuroraTile
                  key={`${variant}-${columnIndex}-${image.id}-${indexInColumn}`}
                  image={image}
                  indexInColumn={indexInColumn}
                  onSelect={onSelect}
                />
              ))}
            </div>
          ))}
        </div>
        <div className={`aurora-more${loadingMore ? ' is-loading' : ''}`} aria-live="polite">
          {hasMore ? (
            loadingMore ? (
              <>
                <LoaderCircle size={15} className="spin" />
                正在加载更多…
              </>
            ) : (
              <>
                <ChevronDown size={15} />
                下滑加载更多 · 已展示 {shownCount} / {pool.length}
              </>
            )
          ) : (
            <span className="aurora-more-end">已展示全部 {pool.length} 张</span>
          )}
        </div>
      </div>
    </div>
  );
}
