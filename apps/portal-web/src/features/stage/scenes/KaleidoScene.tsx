import { useEffect, useMemo, useRef, useState } from 'react';
import gsap from 'gsap';
import { Shapes } from 'lucide-react';
import { pickImages, prefersReducedMotion } from './shared';
import type { SceneProps } from './types';

const PALETTES: string[][] = [
  ['hex', 'arch', 'diamond', 'blob'],
  ['circle', 'leaf', 'star', 'pill'],
  ['hex', 'circle', 'diamond', 'arch'],
];

/** 万花棱镜：蜂巢式网格 + 多种裁剪形状（六边形/拱门/菱形/水滴/星形/花瓣），可一键换形。 */
export default function KaleidoScene({ images, onSelect }: SceneProps) {
  const rootRef = useRef<HTMLDivElement>(null);
  const pool = useMemo(() => pickImages(images, 12), [images]);
  const [paletteIndex, setPaletteIndex] = useState(0);
  const palette = PALETTES[paletteIndex];

  useEffect(() => {
    if (!rootRef.current || pool.length === 0) return;
    if (prefersReducedMotion()) return;
    const ctx = gsap.context(() => {
      gsap.to('.kaleido-orb--a', {
        xPercent: 14,
        yPercent: -10,
        duration: 9,
        repeat: -1,
        yoyo: true,
        ease: 'sine.inOut',
      });
      gsap.to('.kaleido-orb--b', {
        xPercent: -12,
        yPercent: 12,
        duration: 11,
        repeat: -1,
        yoyo: true,
        ease: 'sine.inOut',
      });
    }, rootRef);
    return () => ctx.revert();
  }, [pool]);

  const cycleShape = () => setPaletteIndex((value) => (value + 1) % PALETTES.length);

  return (
    <div className="kaleido-scene" ref={rootRef}>
      <div className="kaleido-orb kaleido-orb--a" aria-hidden="true" />
      <div className="kaleido-orb kaleido-orb--b" aria-hidden="true" />
      <div className="kaleido-head">
        <span className="scene-hint">悬停放大 · 点击查看大图</span>
        <button type="button" className="scene-chip" onClick={cycleShape}>
          <Shapes size={14} />
          换一种裁剪
        </button>
      </div>
      <div className="kaleido-grid" key={`${paletteIndex}-${pool.length}`}>
        {pool.map((image, index) => {
          const shape = palette[index % palette.length];
          return (
            <button
              key={`${image.id}-${index}`}
              type="button"
              className={`kaleido-cell shape-${shape}`}
              style={{ ['--i' as string]: index }}
              onClick={() => onSelect(image)}
              aria-label={`查看 ${image.title}`}
            >
              <img src={image.imageUrl} alt={image.title} loading="lazy" decoding="async" />
              <span className="kaleido-label">{image.title}</span>
            </button>
          );
        })}
      </div>
    </div>
  );
}
