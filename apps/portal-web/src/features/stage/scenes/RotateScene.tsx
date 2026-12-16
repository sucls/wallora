import { useCallback, useEffect, useMemo, useState } from 'react';
import { ChevronLeft, ChevronRight } from 'lucide-react';
import { pickImages, prefersReducedMotion, wrapOffset } from './shared';
import type { SceneProps } from './types';

/**
 * 时空转轮：参考 4.png「旋转效果」。
 * 六张竖幅壁纸围成一圈 3D 转盘（每张相隔 60°，半径够大避免相邻卡片相互穿插），
 * 正中一张正对观众，两侧折向纵深，带镜面倒影、左右大箭头与自动旋转，
 * 点击侧边卡片转到正中，点击正中看大图。
 */
export default function RotateScene({ images, onSelect }: SceneProps) {
  const pool = useMemo(() => pickImages(images, 6), [images]);
  const [index, setIndex] = useState(0);
  const [hovered, setHovered] = useState(false);

  const go = useCallback(
    (delta: number) => {
      if (pool.length === 0) return;
      setIndex((current) => (current + delta + pool.length) % pool.length);
    },
    [pool.length],
  );

  useEffect(() => {
    setIndex(0);
  }, [pool]);

  useEffect(() => {
    if (pool.length === 0 || hovered || prefersReducedMotion()) return;
    const timer = window.setInterval(() => go(1), 4600);
    return () => window.clearInterval(timer);
  }, [go, hovered, pool.length]);

  const current = pool[index];
  if (!current) return null;

  return (
    <div
      className="rotate-scene"
      onMouseEnter={() => setHovered(true)}
      onMouseLeave={() => setHovered(false)}
    >
      <div className="rotate-floor" aria-hidden="true" />
      <div className="rotate-aura" aria-hidden="true" />

      <div className="rotate-viewport">
        <div className="rotate-ring">
          {pool.map((image, itemIndex) => {
            const offset = wrapOffset(itemIndex, index, pool.length);
            const abs = Math.abs(offset);
            const visible = abs <= 2;
            return (
              <button
                key={`${image.id}-${itemIndex}`}
                type="button"
                className={`rotate-card ${abs === 0 ? 'is-active' : ''} ${visible ? '' : 'is-hidden'}`}
                style={{ ['--offset' as string]: offset, ['--abs' as string]: abs, zIndex: 20 - abs }}
                onClick={() => {
                  if (offset === 0) onSelect(image);
                  else go(offset);
                }}
                aria-label={offset === 0 ? `查看 ${image.title}` : `切换到 ${image.title}`}
                aria-current={offset === 0}
                tabIndex={visible ? 0 : -1}
              >
                <img src={image.imageUrl} alt={image.title} loading="lazy" decoding="async" draggable={false} />
              </button>
            );
          })}
        </div>
      </div>

      <button type="button" className="rotate-arrow rotate-arrow--prev" onClick={() => go(-1)} aria-label="上一张">
        <ChevronLeft size={42} strokeWidth={1.6} />
      </button>
      <button type="button" className="rotate-arrow rotate-arrow--next" onClick={() => go(1)} aria-label="下一张">
        <ChevronRight size={42} strokeWidth={1.6} />
      </button>

      <div className="rotate-caption">
        <span className="rotate-count">
          {String(index + 1).padStart(2, '0')} / {String(pool.length).padStart(2, '0')}
        </span>
        <strong>{current.title}</strong>
      </div>
    </div>
  );
}
