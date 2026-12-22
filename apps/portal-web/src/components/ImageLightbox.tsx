import { useEffect, useRef, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { useNavigate } from 'react-router-dom';
import gsap from 'gsap';
import { Copy, Download, Heart, ImageOff, Link2, LoaderCircle, X } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { useFavoriteIds, useToggleFavorite } from '../hooks/useFavorites';
import { fetchImageDetail, type ImageCard } from '../services/content';

interface Props {
  targetId: number;
  preview?: ImageCard;
  onClose: () => void;
}

export default function ImageLightbox({ targetId, preview, onClose }: Props) {
  const navigate = useNavigate();
  const { showToast } = useToast();
  const { isLoggedIn } = useAuth();
  const { ids } = useFavoriteIds();
  const { toggle, isPending } = useToggleFavorite();
  const [imageLoaded, setImageLoaded] = useState(false);
  const backdropRef = useRef<HTMLDivElement>(null);
  const panelRef = useRef<HTMLDivElement>(null);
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

  const requestClose = () => {
    if (closingRef.current) return;
    closingRef.current = true;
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

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        event.stopPropagation();
        requestCloseRef.current();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, []);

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

  return (
    <div
      ref={backdropRef}
      className="lightbox"
      role="dialog"
      aria-modal="true"
      aria-label={title}
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) requestClose();
      }}
    >
      <div ref={panelRef} className="lightbox-panel">
        <div
          className="lightbox-visual"
          style={{ background: detail?.dominantColor ?? preview?.dominantColor ?? '#101018' }}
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
                className={`lightbox-img ${imageLoaded ? 'is-loaded' : ''}`}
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
        </div>

        <aside className="lightbox-info">
          <div className="lightbox-top">
            <span className="chip chip--soft">{detail?.categoryName ?? '壁纸'}</span>
            <button type="button" className="icon-btn" aria-label="关闭" onClick={requestClose}>
              <X size={20} />
            </button>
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
    </div>
  );
}
