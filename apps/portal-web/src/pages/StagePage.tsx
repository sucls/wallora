import { Suspense, useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { useSearchParams } from 'react-router-dom';
import gsap from 'gsap';
import { ImageOff, LoaderCircle, Pause, Play, Shuffle, Sparkles } from 'lucide-react';
import { useLightbox } from '../context/LightboxContext';
import { SCENES } from '../features/stage/scenes';
import { prefersReducedMotion, seededShuffle } from '../features/stage/scenes/shared';
import { fetchImages, type ImageCard } from '../services/content';
import './stage.css';

const TOUR_INTERVAL_MS = 15000;

const CN_COUNT = ['零', '一', '二', '三', '四', '五', '六', '七', '八', '九', '十', '十一', '十二', '十三', '十四', '十五', '十六', '十七', '十八', '十九', '二十'];

export default function StagePage() {
  const { openImage, isOpen } = useLightbox();
  const [searchParams, setSearchParams] = useSearchParams();
  const [autoTour, setAutoTour] = useState(false);
  const [seed, setSeed] = useState(1);
  const canvasRef = useRef<HTMLDivElement>(null);

  const sceneParam = searchParams.get('scene');
  const activeIndex = Math.max(
    0,
    SCENES.findIndex((item) => item.id === sceneParam),
  );
  const scene = SCENES[activeIndex];

  // 拉取全部已上架图片，秀场不做截断；keyset 分页逐页取尽（600 张上限防误配）
  const imagesQuery = useQuery({
    queryKey: ['stage-images'],
    queryFn: async () => {
      const all: ImageCard[] = [];
      let cursor: string | undefined;
      do {
        const page = await fetchImages({ size: 60, cursor });
        all.push(...page.items);
        cursor = page.hasMore && page.nextCursor ? page.nextCursor : undefined;
      } while (cursor && all.length < 600);
      return all;
    },
    staleTime: 5 * 60_000,
  });

  const pool = useMemo(() => seededShuffle(imagesQuery.data ?? [], seed), [imagesQuery.data, seed]);

  const selectScene = useCallback(
    (index: number) => {
      const target = SCENES[((index % SCENES.length) + SCENES.length) % SCENES.length];
      setSearchParams(
        (prev) => {
          const next = new URLSearchParams(prev);
          next.set('scene', target.id);
          return next;
        },
        { replace: true },
      );
    },
    [setSearchParams],
  );

  // 自动巡演：每 15s 切到下一幕；打开大图时暂停
  useEffect(() => {
    if (!autoTour || isOpen) return;
    const timer = window.setTimeout(() => {
      selectScene(activeIndex + 1);
    }, TOUR_INTERVAL_MS);
    return () => window.clearTimeout(timer);
  }, [autoTour, activeIndex, isOpen, selectScene]);

  // 场景切换过渡：淡入 + 轻微推近 + 去模糊
  useEffect(() => {
    const element = canvasRef.current;
    if (!element || prefersReducedMotion()) return;
    const tween = gsap.fromTo(
      element,
      { opacity: 0, scale: 0.972, filter: 'blur(10px)' },
      { opacity: 1, scale: 1, filter: 'blur(0px)', duration: 0.6, ease: 'power3.out', clearProps: 'filter,transform' },
    );
    return () => {
      tween.kill();
    };
  }, [activeIndex]);

  // 键盘 ← → 切换场景（输入框与灯箱打开时不响应）
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (isOpen) return;
      const target = event.target as HTMLElement | null;
      if (
        target &&
        (target.tagName === 'INPUT' ||
          target.tagName === 'TEXTAREA' ||
          target.tagName === 'SELECT' ||
          target.isContentEditable)
      ) {
        return;
      }
      if (event.key === 'ArrowRight') {
        event.preventDefault();
        selectScene(activeIndex + 1);
      } else if (event.key === 'ArrowLeft') {
        event.preventDefault();
        selectScene(activeIndex - 1);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [activeIndex, isOpen, selectScene]);

  const SceneComponent = scene.Component;

  return (
    <div className="page stage-page" style={{ ['--stage-accent' as string]: scene.accent }}>
      <header className="stage-head">
        <div>
          <p className="eyebrow">
            <Sparkles size={14} />
            MIRAGE STAGE · 幻映秀场
          </p>
          <h1>
            同一组壁纸，<span>{CN_COUNT[SCENES.length] ?? SCENES.length}种观看方式</span>
          </h1>
        </div>
        <div className="stage-tools">
          <button
            type="button"
            className="btn btn-ghost btn-sm"
            onClick={() => setSeed((value) => value + 1)}
            aria-label="换一批图片重新排列"
          >
            <Shuffle size={15} />
            换一批
          </button>
          <button
            type="button"
            className={`btn btn-sm ${autoTour ? 'btn-primary' : 'btn-ghost'}`}
            onClick={() => setAutoTour((value) => !value)}
            aria-pressed={autoTour}
          >
            {autoTour ? <Pause size={15} /> : <Play size={15} />}
            {autoTour ? '暂停巡演' : '自动巡演'}
          </button>
        </div>
      </header>

      <div className="stage-body">
        <aside className="stage-nav" aria-label="特效场景">
          {SCENES.map((item, index) => {
            const Icon = item.icon;
            return (
              <button
                key={item.id}
                type="button"
                className={`stage-nav-item ${index === activeIndex ? 'is-active' : ''}`}
                onClick={() => selectScene(index)}
                aria-current={index === activeIndex}
                style={{ ['--item-accent' as string]: item.accent }}
              >
                <span className="stage-nav-num">{String(index + 1).padStart(2, '0')}</span>
                <span className="stage-nav-icon">
                  <Icon size={18} />
                </span>
                <span className="stage-nav-text">
                  <strong>{item.name}</strong>
                  <em>{item.en}</em>
                </span>
              </button>
            );
          })}
        </aside>

        <section className="stage-main" aria-label={`当前场景：${scene.name}`}>
          <div className="stage-canvas" data-scene={scene.id}>
            <div className="stage-accent-glow" aria-hidden="true" />
            {imagesQuery.isLoading ? (
              <div className="stage-loader">
                <LoaderCircle size={24} className="spin" />
                正在布置展厅…
              </div>
            ) : imagesQuery.isError ? (
              <div className="stage-state">
                <ImageOff size={30} />
                <h3>展厅暂时无法进入</h3>
                <p>{(imagesQuery.error as Error)?.message ?? '请确认服务端已启动后重试'}</p>
                <button type="button" className="btn btn-primary" onClick={() => void imagesQuery.refetch()}>
                  重新加载
                </button>
              </div>
            ) : pool.length === 0 ? (
              <div className="stage-state">
                <ImageOff size={30} />
                <h3>还没有可展示的壁纸</h3>
                <p>先上架一些内容，再回到幻映秀场看看。</p>
              </div>
            ) : (
              <div className="stage-canvas-inner" key={scene.id} ref={canvasRef}>
                <Suspense
                  fallback={
                    <div className="stage-loader">
                      <LoaderCircle size={24} className="spin" />
                      正在加载场景…
                    </div>
                  }
                >
                  <SceneComponent images={pool} onSelect={(image) => openImage(image, pool)} />
                </Suspense>
              </div>
            )}
            {autoTour && !isOpen && <div key={`${activeIndex}-${autoTour}`} className="tour-progress" aria-hidden="true" />}
          </div>

          <div className="stage-caption">
            <div className="stage-caption-main">
              <span className="stage-counter">
                {String(activeIndex + 1).padStart(2, '0')} / {String(SCENES.length).padStart(2, '0')}
              </span>
              <h2>
                {scene.name}
                <em>{scene.en}</em>
              </h2>
              <p>{scene.desc}</p>
            </div>
            <div className="stage-caption-side">
              <span className="scene-tag">{scene.tag}</span>
              <span className="stage-tip">← → 切换场景 · 点击画面查看大图</span>
            </div>
          </div>
        </section>
      </div>
    </div>
  );
}
