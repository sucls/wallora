import { useEffect, useMemo, useRef } from 'react';
import { useInfiniteQuery, useQuery } from '@tanstack/react-query';
import { Link, useNavigate } from 'react-router-dom';
import gsap from 'gsap';
import { ArrowRight, ChevronDown, Image as ImageIcon, LayoutGrid, Maximize2, Play, Sparkles } from 'lucide-react';
import CategoryChips from '../components/CategoryChips';
import MasonryGrid from '../components/MasonryGrid';
import SkeletonGrid from '../components/SkeletonGrid';
import { useLightbox } from '../context/LightboxContext';
import { fetchCategories, fetchHomeHero, fetchImages, type ImageCard } from '../services/content';
import { SCENES } from '../features/stage/scenes';
import { prefersReducedMotion } from '../features/stage/scenes/shared';

const STAGE_EFFECTS = SCENES.map((scene) => scene.name);
const STAGE_COUNT = SCENES.length;

export default function HomePage() {
  const { openImage, openImmersive } = useLightbox();
  const navigate = useNavigate();
  const heroSectionRef = useRef<HTMLElement>(null);
  const heroVisualRef = useRef<HTMLDivElement>(null);
  const sentinelRef = useRef<HTMLDivElement>(null);

  const categoriesQuery = useQuery({
    queryKey: ['categories'],
    queryFn: fetchCategories,
    staleTime: 5 * 60_000,
  });

  const imagesQuery = useInfiniteQuery({
    queryKey: ['images', { size: 30 }],
    queryFn: ({ pageParam }) => fetchImages({ size: 30, cursor: pageParam }),
    initialPageParam: undefined as string | undefined,
    getNextPageParam: (lastPage) => (lastPage.hasMore ? (lastPage.nextCursor ?? undefined) : undefined),
  });

  // 首页右侧主视觉：优先使用管理端「首屏精选」配置，未配置/失败时回退为最新上架
  const heroQuery = useQuery({
    queryKey: ['home-hero'],
    queryFn: fetchHomeHero,
    staleTime: 60_000,
  });

  const images = useMemo<ImageCard[]>(
    () => imagesQuery.data?.pages.flatMap((page) => page.items) ?? [],
    [imagesQuery.data],
  );
  const categories = categoriesQuery.data;
  const totalCount = useMemo(
    () => (categories ?? []).reduce((sum, category) => sum + category.imageCount, 0),
    [categories],
  );
  // PC 版式固定 3 个错落槽位：配置多于 3 张时只取前 3 张（全部配置由 APP 首页横向展示）
  const heroImages = useMemo(
    () => (heroQuery.data && heroQuery.data.length > 0 ? heroQuery.data : images).slice(0, 3),
    [heroQuery.data, images],
  );
  const heroIdsKey = heroImages.map((image) => image.id).join(',');

  // 首屏文案入场 + 主视觉鼠标视差
  useEffect(() => {
    if (!heroSectionRef.current) return;
    const reduced = prefersReducedMotion();
    const ctx = gsap.context(() => {
      if (reduced) return;
      const tl = gsap.timeline({ defaults: { ease: 'power3.out' } });
      tl.from('.hero-eyebrow', { y: 18, opacity: 0, duration: 0.6 })
        .from('.hero-title .line', { yPercent: 110, opacity: 0, duration: 0.85, stagger: 0.12 }, '-=0.3')
        .from('.hero-desc', { y: 18, opacity: 0, duration: 0.6 }, '-=0.45')
        .from('.hero-cta > *', { y: 18, opacity: 0, duration: 0.55, stagger: 0.08 }, '-=0.35')
        .from('.hero-stats > *', { y: 16, opacity: 0, duration: 0.5, stagger: 0.08 }, '-=0.35');
    }, heroSectionRef);
    return () => ctx.revert();
  }, []);

  // 主视觉卡片入场与视差（等图片就绪后再执行，保证首图即刻可见）
  useEffect(() => {
    if (!heroVisualRef.current || heroImages.length === 0) return;
    const reduced = prefersReducedMotion();
    const section = heroSectionRef.current;
    if (!section) return;
    const cards = Array.from(heroVisualRef.current.querySelectorAll<HTMLElement>('.hero-card'));
    const rotations = [-8, 4, 10];
    let cleanupMove: (() => void) | undefined;

    const ctx = gsap.context(() => {
      if (reduced) return;
      gsap.fromTo(
        cards,
        { opacity: 0, y: 70, scale: 0.9, rotation: (index) => rotations[index] - 10 },
        {
          opacity: 1,
          y: 0,
          scale: 1,
          rotation: (index) => rotations[index],
          duration: 1.05,
          stagger: 0.14,
          ease: 'power3.out',
        },
      );

      const movers = cards.map((card, index) => {
        const depth = [1.2, 0.55, 0.9][index] ?? 0.7;
        return {
          depth,
          x: gsap.quickTo(card, 'x', { duration: 0.8, ease: 'power3.out' }),
          y: gsap.quickTo(card, 'y', { duration: 0.8, ease: 'power3.out' }),
        };
      });
      const onMove = (event: MouseEvent) => {
        const rect = section.getBoundingClientRect();
        const nx = (event.clientX - rect.left) / rect.width - 0.5;
        const ny = (event.clientY - rect.top) / rect.height - 0.5;
        movers.forEach((mover) => {
          mover.x(nx * 42 * mover.depth);
          mover.y(ny * 30 * mover.depth);
        });
      };
      section.addEventListener('mousemove', onMove);
      cleanupMove = () => section.removeEventListener('mousemove', onMove);
    }, heroVisualRef);

    return () => {
      cleanupMove?.();
      ctx.revert();
    };
  }, [heroIdsKey]);

  // 滚动到底部自动加载下一页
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

  return (
    <div className="page home-page">
      <section className="hero" ref={heroSectionRef}>
        <div className="hero-copy">
          <p className="eyebrow hero-eyebrow">
            <span className="eyebrow-dot" />
            精美图片
          </p>
          <h1 className="hero-title">
            <span className="line-mask">
              <span className="line">把喜欢的画面，</span>
            </span>
            <span className="line-mask">
              <span className="line line--gradient">留在每一次亮屏。</span>
            </span>
          </h1>
          <p className="hero-desc">
            高清壁纸在线浏览，无需登录即可查看原图与下载。收藏会自动同步到你的账号，还可以进入「幻映秀场」，
            用 {STAGE_COUNT} 种沉浸式特效重新认识同一组画面。
          </p>
          <div className="hero-cta">
            <Link to="/stage" className="btn btn-primary btn-lg">
              <Sparkles size={18} />
              进入幻映秀场
              <ArrowRight size={17} />
            </Link>
            <Link to="/explore" className="btn btn-ghost btn-lg">
              <LayoutGrid size={17} />
              开始探索
            </Link>
            <button
              type="button"
              className="btn btn-ghost btn-lg"
              disabled={heroImages.length === 0}
              onClick={() => heroImages[0] && openImmersive(heroImages[0], heroImages)}
            >
              <Maximize2 size={17} />
              沉浸看图
            </button>
          </div>
          <div className="hero-stats">
            <div className="stat">
              <strong>{totalCount > 0 ? totalCount : '—'}</strong>
              <span>张壁纸</span>
            </div>
            <div className="stat">
              <strong>{categories?.length ?? '—'}</strong>
              <span>个类目</span>
            </div>
            <div className="stat">
              <strong>{STAGE_COUNT}</strong>
              <span>种观赏特效</span>
            </div>
          </div>
        </div>

        <div className="hero-visual" ref={heroVisualRef}>
          <div className="hero-glow" aria-hidden="true" />
          {heroImages.length > 0 ? (
            heroImages.map((image, index) => (
              <button
                key={image.id}
                type="button"
                className={`hero-card hero-card--${index}`}
                style={{ ['--tint' as string]: image.dominantColor ?? '#1a1a2a' }}
                onClick={() => openImage(image, heroImages)}
                aria-label={`查看 ${image.title}`}
              >
                <img
                  src={image.thumbUrl ?? image.imageUrl}
                  alt={image.title}
                  decoding="async"
                  loading={index === 1 ? 'eager' : 'lazy'}
                />
                <span className="hero-card-tag">
                  <strong>{image.title}</strong>
                  <em>{image.width}×{image.height}</em>
                </span>
              </button>
            ))
          ) : (
            <>
              <div className="hero-card hero-card--0 skeleton-tile" />
              <div className="hero-card hero-card--1 skeleton-tile" />
              <div className="hero-card hero-card--2 skeleton-tile" />
            </>
          )}
          <div className="hero-orb anim-float-slow">
            <Sparkles size={16} />
            <span>
              幻映秀场
              <small>{STAGE_COUNT} 种特效 · 点击即达</small>
            </span>
          </div>
        </div>

        <div className="hero-scroll-hint" aria-hidden="true">
          <ChevronDown size={16} />
          <span>向下探索</span>
        </div>
      </section>

      <section className="section section--categories">
        <div className="section-head">
          <div>
            <p className="eyebrow">CATEGORIES</p>
            <h2 className="section-title">按心情挑一张</h2>
          </div>
          <Link to="/explore" className="text-link">
            查看全部 <ArrowRight size={15} />
          </Link>
        </div>
        <CategoryChips
          categories={categories}
          active={null}
          onSelect={(slug) => {
            if (slug) navigate(`/explore?category=${encodeURIComponent(slug)}`);
          }}
        />
      </section>

      <section className="stage-promo anim-fade-up">
        <div className="stage-promo-glow" aria-hidden="true" />
        <div className="stage-promo-copy">
          <p className="eyebrow">MIRAGE STAGE</p>
          <h2>
            幻映秀场
            <span>同一组壁纸，{STAGE_COUNT} 种打开方式</span>
          </h2>
          <p>
            从瀑布流、拍立得墙到 3D 轮盘、魔方与翻页画册，配合 GSAP 动效与光影氛围，
            每一幕都值得停留几秒。打开「自动巡演」，让画面自己带你逛完整个展厅。
          </p>
          <div className="stage-promo-actions">
            <Link to="/stage" className="btn btn-primary btn-lg">
              <Play size={17} fill="currentColor" />
              立即体验
            </Link>
            <Link to="/stage?scene=cube" className="btn btn-ghost">
              直接看 3D 魔方
            </Link>
          </div>
        </div>
        <div className="stage-promo-marquee" aria-hidden="true">
          {[0, 1].map((row) => (
            <div key={row} className={`marquee-row ${row === 1 ? 'marquee-row--reverse' : ''}`}>
              {[...STAGE_EFFECTS, ...STAGE_EFFECTS].map((name, index) => (
                <span key={`${row}-${name}-${index}`} className="marquee-chip">
                  {name}
                </span>
              ))}
            </div>
          ))}
        </div>
      </section>

      <section className="section" id="latest">
        <div className="section-head">
          <div>
            <p className="eyebrow">FRESH ARRIVALS</p>
            <h2 className="section-title">最新上架</h2>
          </div>
          <Link to="/explore" className="text-link">
            进入探索页 <ArrowRight size={15} />
          </Link>
        </div>

        {imagesQuery.isLoading ? (
          <SkeletonGrid count={10} />
        ) : imagesQuery.isError ? (
          <div className="state-panel">
            <ImageIcon size={28} />
            <h3>暂时没能拿到壁纸</h3>
            <p>{(imagesQuery.error as Error)?.message ?? '请确认服务端已启动后重试'}</p>
            <button type="button" className="btn btn-primary" onClick={() => void imagesQuery.refetch()}>
              重新加载
            </button>
          </div>
        ) : images.length === 0 ? (
          <div className="state-panel">
            <ImageIcon size={28} />
            <h3>还没有上架的壁纸</h3>
            <p>在管理端审核上架内容，或开启本地素材注入后再来看看。</p>
          </div>
        ) : (
          <>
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
      </section>
    </div>
  );
}
