import { useCallback, useEffect, useRef, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { useNavigate } from 'react-router-dom';
import gsap from 'gsap';
import {
  ChevronLeft,
  ChevronRight,
  Copy,
  Download,
  Heart,
  ImageOff,
  Link2,
  LoaderCircle,
  Maximize2,
  Minimize2,
  RotateCcw,
  X,
  ZoomIn,
  ZoomOut,
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { useFavoriteIds, useToggleFavorite } from '../hooks/useFavorites';
import { fetchImageDetail, type ImageCard } from '../services/content';

interface Props {
  targetId: number;
  preview?: ImageCard;
  /** 当前列表的图片 ID 顺序，供沉浸模式左右切换。 */
  gallery?: number[];
  /** 从首页「沉浸看图」入口直接打开时，首帧即进入沉浸态。 */
  initialImmersive?: boolean;
  onSelect: (id: number) => void;
  onClose: () => void;
}

const IMMERSIVE_KEY = 'wallora.portal.immersive';
const MIN_ZOOM = 1;
const MAX_ZOOM = 4;
const CHROME_HIDE_MS = 2600;

function readImmersivePreference(): boolean {
  try {
    return window.localStorage.getItem(IMMERSIVE_KEY) === '1';
  } catch {
    return false;
  }
}

function saveImmersivePreference(value: boolean): void {
  try {
    window.localStorage.setItem(IMMERSIVE_KEY, value ? '1' : '0');
  } catch {
    // 隐私模式忽略
  }
}

export default function ImageLightbox({ targetId, preview, gallery, initialImmersive, onSelect, onClose }: Props) {
  const navigate = useNavigate();
  const { showToast } = useToast();
  const { isLoggedIn } = useAuth();
  const { ids } = useFavoriteIds();
  const { toggle, isPending } = useToggleFavorite();
  const [imageLoaded, setImageLoaded] = useState(false);
  const [immersive, setImmersive] = useState(() => initialImmersive || readImmersivePreference());
  const [chromeVisible, setChromeVisible] = useState(true);
  const [zoom, setZoom] = useState(1);
  const [pan, setPan] = useState({ x: 0, y: 0 });
  const [dragging, setDragging] = useState(false);
  const rootRef = useRef<HTMLDivElement>(null);
  const visualRef = useRef<HTMLDivElement>(null);
  const backdropRef = useRef<HTMLDivElement>(null);
  const panelRef = useRef<HTMLDivElement>(null);
  const hideTimerRef = useRef<number | null>(null);
  const dragStartRef = useRef<{ x: number; y: number; panX: number; panY: number } | null>(null);
  const closingRef = useRef(false);

  const detailQuery = useQuery({
    queryKey: ['image-detail', targetId],
    queryFn: () => fetchImageDetail(targetId),
    staleTime: 5 * 60_000,
  });
  const detail = detailQuery.data;
  // 大图直接用原图（已取消 1280 预览档），加载期间用列表缩略图占位；下载按钮走 detail.downloadUrl
  const imageUrl = detail?.imageUrl ?? preview?.thumbUrl ?? preview?.imageUrl;
  const title = detail?.title ?? preview?.title ?? '壁纸详情';
  const favorited = ids.has(targetId);
  const resolution = detail
    ? `${detail.width} × ${detail.height}`
    : preview
      ? `${preview.width} × ${preview.height}`
      : '—';
  const galleryIds = gallery && gallery.length > 0 ? gallery : [targetId];
  const currentIndex = Math.max(0, galleryIds.indexOf(targetId));
  const hasGallery = galleryIds.length > 1;

  const requestClose = () => {
    if (closingRef.current) return;
    closingRef.current = true;
    if (document.fullscreenElement) {
      void document.exitFullscreen().catch(() => {});
    }
    if (!backdropRef.current || !panelRef.current) {
      onClose();
      return;
    }
    gsap.to(backdropRef.current, { opacity: 0, duration: 0.2, ease: 'power2.in' });
    gsap.to(panelRef.current, {
      opacity: 0,
      scale: 0.96,
      y: 10,
      duration: 0.2,
      ease: 'power2.in',
      onComplete: onClose,
    });
  };
  const requestCloseRef = useRef(requestClose);
  requestCloseRef.current = requestClose;

  const resetView = useCallback(() => {
    setImageLoaded(false);
    setZoom(1);
    setPan({ x: 0, y: 0 });
    setDragging(false);
    dragStartRef.current = null;
  }, []);

  const setZoomClamped = useCallback((next: number) => {
    const clamped = Math.min(MAX_ZOOM, Math.max(MIN_ZOOM, Math.round(next * 10) / 10));
    setZoom(clamped);
    if (clamped === 1) setPan({ x: 0, y: 0 });
  }, []);

  const exitImmersive = useCallback(() => {
    setImmersive(false);
    saveImmersivePreference(false);
    setChromeVisible(true);
    setZoom(1);
    setPan({ x: 0, y: 0 });
    if (document.fullscreenElement) {
      void document.exitFullscreen().catch(() => {});
    }
  }, []);

  const enterImmersive = useCallback(() => {
    setImmersive(true);
    saveImmersivePreference(true);
    setChromeVisible(true);
    void rootRef.current?.requestFullscreen?.().catch(() => {
      // 浏览器拒绝全屏（例如无用户手势）时仍以铺满视口的沉浸样式展示
    });
  }, []);

  const toggleImmersive = useCallback(() => {
    if (immersive) exitImmersive();
    else enterImmersive();
  }, [immersive, enterImmersive, exitImmersive]);

  const navigateTo = useCallback((delta: number) => {
    if (!hasGallery) return;
    const next = (currentIndex + delta + galleryIds.length) % galleryIds.length;
    if (next === currentIndex) return;
    resetView();
    onSelect(galleryIds[next]);
  }, [hasGallery, currentIndex, galleryIds, onSelect, resetView]);

  useEffect(() => {
    resetView();
  }, [targetId, resetView]);

  // 首页「沉浸看图」入口：进入时首个渲染帧即铺满视口，并尝试申请浏览器全屏
  useEffect(() => {
    if (!initialImmersive) return;
    saveImmersivePreference(true);
    void rootRef.current?.requestFullscreen?.().catch(() => {
      // 浏览器拒绝全屏时仍以铺满视口的沉浸样式展示
    });
  }, [initialImmersive]);

  useEffect(() => {
    if (!backdropRef.current || !panelRef.current) return;
    const ctx = gsap.context(() => {
      gsap.fromTo(backdropRef.current, { opacity: 0 }, { opacity: 1, duration: 0.28, ease: 'power2.out' });
      gsap.fromTo(
        panelRef.current,
        { opacity: 0, scale: 0.94, y: 24 },
        { opacity: 1, scale: 1, y: 0, duration: 0.42, ease: 'power3.out' },
      );
    });
    return () => ctx.revert();
  }, []);

  // 沉浸态下操作条自动淡出，鼠标移动 / 触摸 / 按键后唤回
  useEffect(() => {
    const wake = () => {
      setChromeVisible(true);
      if (hideTimerRef.current !== null) window.clearTimeout(hideTimerRef.current);
      hideTimerRef.current = window.setTimeout(() => setChromeVisible(false), CHROME_HIDE_MS);
    };
    if (!immersive) {
      setChromeVisible(true);
      if (hideTimerRef.current !== null) window.clearTimeout(hideTimerRef.current);
      return;
    }
    wake();
    const node = rootRef.current;
    node?.addEventListener('mousemove', wake);
    node?.addEventListener('touchstart', wake);
    window.addEventListener('keydown', wake);
    return () => {
      if (hideTimerRef.current !== null) window.clearTimeout(hideTimerRef.current);
      node?.removeEventListener('mousemove', wake);
      node?.removeEventListener('touchstart', wake);
      window.removeEventListener('keydown', wake);
    };
  }, [immersive]);

  // 浏览器原生退出全屏（Esc）时同步退出沉浸态
  useEffect(() => {
    const onFullscreenChange = () => {
      if (!document.fullscreenElement && immersive) {
        setImmersive(false);
        saveImmersivePreference(false);
        setChromeVisible(true);
      }
    };
    document.addEventListener('fullscreenchange', onFullscreenChange);
    return () => document.removeEventListener('fullscreenchange', onFullscreenChange);
  }, [immersive]);

  // 滚轮缩放（非 passive 监听，避免页面滚动）
  useEffect(() => {
    const node = visualRef.current;
    if (!node) return;
    const onWheel = (event: WheelEvent) => {
      if (!immersive && zoom === 1) return;
      event.preventDefault();
      setZoomClamped(zoom + (event.deltaY < 0 ? 0.25 : -0.25));
    };
    node.addEventListener('wheel', onWheel, { passive: false });
    return () => node.removeEventListener('wheel', onWheel);
  }, [immersive, zoom, setZoomClamped]);

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        event.stopPropagation();
        if (immersive) exitImmersive();
        else requestCloseRef.current();
      } else if (event.key === 'ArrowRight') {
        event.preventDefault();
        navigateTo(1);
      } else if (event.key === 'ArrowLeft') {
        event.preventDefault();
        navigateTo(-1);
      } else if (event.key === 'f' || event.key === 'F') {
        toggleImmersive();
      } else if (event.key === '+' || event.key === '=') {
        setZoomClamped(zoom + 0.5);
      } else if (event.key === '-') {
        setZoomClamped(zoom - 0.5);
      } else if (event.key === '0') {
        setZoomClamped(1);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [immersive, exitImmersive, navigateTo, toggleImmersive, setZoomClamped, zoom]);

  const copyLink = async () => {
    try {
      await navigator.clipboard.writeText(window.location.href);
      showToast('链接已复制', 'success');
    } catch {
      showToast('复制失败，请手动复制地址栏链接', 'error');
    }
  };

  const handleDownload = () => {
    showToast('已开始下载原图', 'success');
  };

  const onPointerDown = (event: React.PointerEvent<HTMLDivElement>) => {
    if (zoom <= 1) return;
    dragStartRef.current = { x: event.clientX, y: event.clientY, panX: pan.x, panY: pan.y };
    setDragging(true);
    event.currentTarget.setPointerCapture(event.pointerId);
  };

  const onPointerMove = (event: React.PointerEvent<HTMLDivElement>) => {
    const start = dragStartRef.current;
    if (!start) return;
    setPan({ x: start.panX + event.clientX - start.x, y: start.panY + event.clientY - start.y });
  };

  const onPointerUp = () => {
    dragStartRef.current = null;
    setDragging(false);
  };

  const navControls = hasGallery && (
    <div className="lightbox-nav">
      <button type="button" className="lightbox-nav-btn" aria-label="上一张" onClick={() => navigateTo(-1)}>
        <ChevronLeft size={22} />
      </button>
      <span className="lightbox-nav-count">
        {currentIndex + 1} / {galleryIds.length}
      </span>
      <button type="button" className="lightbox-nav-btn" aria-label="下一张" onClick={() => navigateTo(1)}>
        <ChevronRight size={22} />
      </button>
    </div>
  );

  return (
    <div
      ref={rootRef}
      className={`lightbox ${immersive ? 'is-immersive' : ''} ${chromeVisible ? '' : 'is-chrome-hidden'}`}
      role="dialog"
      aria-modal="true"
      aria-label={title}
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) requestClose();
      }}
    >
      <div ref={panelRef} className="lightbox-panel">
        <div
          ref={visualRef}
          className="lightbox-visual"
          style={{ background: detail?.dominantColor ?? preview?.dominantColor ?? '#101018' }}
          onPointerDown={onPointerDown}
          onPointerMove={onPointerMove}
          onPointerUp={onPointerUp}
          onPointerCancel={onPointerUp}
          onDoubleClick={() => setZoomClamped(zoom > 1 ? 1 : 2)}
        >
          {imageUrl && (
            <div
              className="lightbox-backdrop"
              style={{ backgroundImage: `url(${imageUrl})` }}
              aria-hidden="true"
            />
          )}
          {imageUrl ? (
            <>
              {!imageLoaded && (
                <div className="lightbox-loading">
                  <LoaderCircle size={26} className="spin" />
                  <span>正在加载原图…</span>
                </div>
              )}
              <img
                key={imageUrl}
                src={imageUrl}
                alt={title}
                className={`lightbox-img ${imageLoaded ? 'is-loaded' : ''} ${zoom > 1 ? 'is-zoomed' : ''}`}
                style={{
                  transform: zoom > 1 ? `translate3d(${pan.x}px, ${pan.y}px, 0) scale(${zoom})` : undefined,
                  transition: dragging ? 'opacity 0.4s ease' : undefined,
                  cursor: zoom > 1 ? (dragging ? 'grabbing' : 'grab') : undefined,
                }}
                onLoad={() => setImageLoaded(true)}
                draggable={false}
              />
            </>
          ) : detailQuery.isError ? (
            <div className="lightbox-loading">
              <ImageOff size={30} />
              <span>内容不存在或已下架</span>
            </div>
          ) : (
            <div className="lightbox-loading">
              <LoaderCircle size={26} className="spin" />
              <span>正在加载…</span>
            </div>
          )}
          {!immersive && navControls}
        </div>

        <aside className="lightbox-info">
          <div className="lightbox-top">
            <span className="chip chip--soft">{detail?.categoryName ?? '壁纸'}</span>
            <div className="lightbox-top-actions">
              <button
                type="button"
                className="immersive-entry"
                aria-label="进入沉浸看图"
                title="沉浸看图（F）"
                onClick={enterImmersive}
              >
                <Maximize2 size={16} />
                <span>沉浸看图</span>
                <kbd>F</kbd>
              </button>
              <button type="button" className="icon-btn" aria-label="关闭" onClick={requestClose}>
                <X size={20} />
              </button>
            </div>
          </div>

          <div className="lightbox-heading">
            <h2>{title}</h2>
            <p className="lightbox-author">
              {detail?.author ?? preview?.author ?? 'Wallora'}
              {detail?.attributionRequired && <span className="badge">需署名</span>}
            </p>
          </div>

          {detail?.tags && detail.tags.length > 0 && (
            <div className="lightbox-tags" aria-label="图片标签">
              {detail.tags.map((tag) => (
                <button
                  key={tag.id}
                  type="button"
                  className="chip chip--tag"
                  title="查看同标签壁纸"
                  onClick={() => {
                    onClose();
                    navigate(`/explore?tag=${encodeURIComponent(tag.name)}`);
                  }}
                >
                  # {tag.name}
                </button>
              ))}
            </div>
          )}

          <dl className="lightbox-meta">
            <div>
              <dt>分辨率</dt>
              <dd>{resolution}</dd>
            </div>
            <div>
              <dt>比例</dt>
              <dd>
                {detail
                  ? `${detail.width} : ${detail.height}`
                  : preview
                    ? `${preview.width} : ${preview.height}`
                    : '—'}
              </dd>
            </div>
            <div>
              <dt>许可</dt>
              <dd>{detail?.license ?? '—'}</dd>
            </div>
            <div>
              <dt>来源</dt>
              <dd>{detail?.source ?? '—'}</dd>
            </div>
          </dl>

          {detailQuery.isError && (
            <p className="lightbox-warn">{(detailQuery.error as Error)?.message ?? '详情加载失败'}</p>
          )}

          <div className="lightbox-actions">
            <button
              type="button"
              className={`btn btn-ghost ${favorited ? 'is-active' : ''}`}
              onClick={() => toggle(targetId)}
              disabled={isPending}
              aria-pressed={favorited}
              title={isLoggedIn ? undefined : '登录后可收藏'}
            >
              <Heart size={18} fill={favorited ? 'currentColor' : 'none'} />
              {favorited ? '已收藏' : isLoggedIn ? '收藏' : '登录后收藏'}
            </button>
            <a
              className={`btn btn-primary ${detail ? '' : 'is-disabled'}`}
              href={detail?.downloadUrl ?? imageUrl ?? '#'}
              download
              onClick={(event) => {
                if (!detail) {
                  event.preventDefault();
                  return;
                }
                handleDownload();
              }}
              aria-disabled={!detail}
            >
              <Download size={18} />
              下载原图
            </a>
            <button type="button" className="btn btn-ghost btn-icon" onClick={copyLink} aria-label="复制当前页面链接">
              <Link2 size={18} />
            </button>
          </div>

          <p className="lightbox-foot">
            <Copy size={13} /> 浏览与下载无需登录；收藏会同步到你的账号。图片链接有时效，过期后刷新页面即可。
            {detail?.licenseUrl && (
              <>
                {' '}
                <a href={detail.licenseUrl} target="_blank" rel="noreferrer noopener">
                  查看许可
                </a>
              </>
            )}
          </p>
        </aside>
      </div>

      {/* 沉浸模式悬浮工具条：自动淡出，移动鼠标或按键唤回 */}
      {immersive && (
        <>
          <div className={`immersive-bar ${chromeVisible ? '' : 'is-hidden'}`}>
            <div className="immersive-bar-group">
              <button type="button" className="icon-btn" aria-label="退出沉浸看图" title="退出沉浸（Esc / F）" onClick={exitImmersive}>
                <Minimize2 size={18} />
              </button>
              {navControls}
              <button type="button" className="icon-btn" aria-label="缩小" title="缩小（-）" disabled={zoom <= MIN_ZOOM} onClick={() => setZoomClamped(zoom - 0.5)}>
                <ZoomOut size={18} />
              </button>
              <span className="immersive-zoom">{Math.round(zoom * 100)}%</span>
              <button type="button" className="icon-btn" aria-label="放大" title="放大（+）" disabled={zoom >= MAX_ZOOM} onClick={() => setZoomClamped(zoom + 0.5)}>
                <ZoomIn size={18} />
              </button>
              <button type="button" className="icon-btn" aria-label="适应屏幕" title="适应屏幕（0）" onClick={() => setZoomClamped(1)}>
                <RotateCcw size={16} />
              </button>
            </div>
            <div className="immersive-bar-group">
              <button
                type="button"
                className={`icon-btn ${favorited ? 'is-active' : ''}`}
                aria-label={favorited ? '取消收藏' : '收藏'}
                disabled={isPending}
                onClick={() => toggle(targetId)}
              >
                <Heart size={18} fill={favorited ? 'currentColor' : 'none'} />
              </button>
              <a
                className={`icon-btn ${detail ? '' : 'is-disabled'}`}
                href={detail?.downloadUrl ?? imageUrl ?? '#'}
                download
                aria-label="下载原图"
                onClick={(event) => {
                  if (!detail) event.preventDefault();
                  else handleDownload();
                }}
              >
                <Download size={18} />
              </a>
              <button type="button" className="icon-btn" aria-label="关闭" onClick={requestClose}>
                <X size={20} />
              </button>
            </div>
          </div>
          {chromeVisible && (
            <div className="immersive-hint">
              ← / → 切换 · 滚轮或双击缩放 · 拖拽平移 · F 切换沉浸 · Esc 退出沉浸
            </div>
          )}
        </>
      )}
    </div>
  );
}
