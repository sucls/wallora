import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import type { ImageCard } from '../services/content';
import ImageLightbox from '../components/ImageLightbox';

interface LightboxTarget {
  id: number;
  preview?: ImageCard;
}

interface LightboxContextValue {
  openImage: (image: ImageCard | number) => void;
  closeImage: () => void;
  isOpen: boolean;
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

export function LightboxProvider({ children }: { children: ReactNode }) {
  const [target, setTarget] = useState<LightboxTarget | null>(() => {
    try {
      const param = new URLSearchParams(window.location.search).get('image');
      const id = param ? Number(param) : Number.NaN;
      return Number.isFinite(id) && id > 0 ? { id } : null;
    } catch {
      return null;
    }
  });

  const openImage = useCallback((image: ImageCard | number) => {
    if (typeof image === 'number') {
      setTarget({ id: image });
      syncUrlParam(image);
    } else {
      setTarget({ id: image.id, preview: image });
      syncUrlParam(image.id);
    }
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
    () => ({ openImage, closeImage, isOpen: Boolean(target) }),
    [openImage, closeImage, target],
  );

  return (
    <LightboxContext.Provider value={value}>
      {children}
      {target && <ImageLightbox targetId={target.id} preview={target.preview} onClose={closeImage} />}
    </LightboxContext.Provider>
  );
}

export function useLightbox(): LightboxContextValue {
  const ctx = useContext(LightboxContext);
  if (!ctx) throw new Error('useLightbox 必须在 LightboxProvider 内使用');
  return ctx;
}
