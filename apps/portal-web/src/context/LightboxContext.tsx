import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import type { ImageCard } from '../services/content';
import ImageLightbox from '../components/ImageLightbox';

interface LightboxTarget {
  id: number;
  preview?: ImageCard;
  /** 当前所在列表的图片 ID 顺序，供沉浸模式左右切换相邻图片。 */
  gallery: number[];
  /** 从首页「沉浸看图」入口直接打开时，跳过二次点击进入沉浸态。 */
  immersive?: boolean;
}

interface LightboxContextValue {
  openImage: (image: ImageCard | number, gallery?: ImageCard[]) => void;
  openImmersive: (image: ImageCard | number, gallery?: ImageCard[]) => void;
  showImage: (id: number) => void;
  closeImage: () => void;
  isOpen: boolean;
  gallery: number[];
}

const LightboxContext = createContext<LightboxContextValue | null>(null);

function syncUrlParam(id: number | null): void {
  try {
    const url = new URL(window.location.href);
    if (id === null) {
      url.searchParams.delete('image');
    } else {
      url.searchParams.set('image', String(id));
    }
    window.history.replaceState(window.history.state, '', `${url.pathname}${url.search}${url.hash}`);
  } catch {
    // 忽略 history 不可用场景
  }
}

function normalizeGallery(image: ImageCard | number, gallery?: ImageCard[]): number[] {
  const id = typeof image === 'number' ? image : image.id;
  if (!gallery || gallery.length === 0) return [id];
  const ids = gallery.map((item) => item.id);
  return ids.includes(id) ? ids : [id, ...ids];
}

export function LightboxProvider({ children }: { children: ReactNode }) {
  const [target, setTarget] = useState<LightboxTarget | null>(() => {
    try {
      const param = new URLSearchParams(window.location.search).get('image');
      const id = param ? Number(param) : Number.NaN;
      return Number.isFinite(id) && id > 0 ? { id, gallery: [id] } : null;
    } catch {
      return null;
    }
  });

  const openImage = useCallback((image: ImageCard | number, gallery?: ImageCard[]) => {
    const next: LightboxTarget = {
      id: typeof image === 'number' ? image : image.id,
      preview: typeof image === 'number' ? undefined : image,
      gallery: normalizeGallery(image, gallery),
    };
    setTarget(next);
    syncUrlParam(next.id);
  }, []);

  const openImmersive = useCallback((image: ImageCard | number, gallery?: ImageCard[]) => {
    const next: LightboxTarget = {
      id: typeof image === 'number' ? image : image.id,
      preview: typeof image === 'number' ? undefined : image,
      gallery: normalizeGallery(image, gallery),
      immersive: true,
    };
    setTarget(next);
    syncUrlParam(next.id);
  }, []);

  const showImage = useCallback((id: number) => {
    setTarget((prev) => (prev ? { ...prev, id, preview: undefined } : prev));
    syncUrlParam(id);
  }, []);

  const closeImage = useCallback(() => {
    setTarget(null);
    syncUrlParam(null);
  }, []);

  useEffect(() => {
    if (!target) return;
    const previous = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    return () => {
      document.body.style.overflow = previous;
    };
  }, [target]);

  const value = useMemo<LightboxContextValue>(
    () => ({
      openImage,
      openImmersive,
      showImage,
      closeImage,
      isOpen: Boolean(target),
      gallery: target?.gallery ?? [],
    }),
    [openImage, openImmersive, showImage, closeImage, target],
  );

  return (
    <LightboxContext.Provider value={value}>
      {children}
      {target && (
        <ImageLightbox
          targetId={target.id}
          preview={target.preview}
          gallery={target.gallery}
          initialImmersive={target.immersive}
          onSelect={showImage}
          onClose={closeImage}
        />
      )}
    </LightboxContext.Provider>
  );
}

export function useLightbox(): LightboxContextValue {
  const ctx = useContext(LightboxContext);
  if (!ctx) throw new Error('useLightbox 必须在 LightboxProvider 内使用');
  return ctx;
}
