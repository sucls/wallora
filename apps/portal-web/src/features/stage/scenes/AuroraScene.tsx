import { useEffect, useMemo, useRef, useState } from 'react';
import gsap from 'gsap';
import { Shuffle } from 'lucide-react';
import { pickImages, prefersReducedMotion } from './shared';
import type { SceneProps } from './types';

/** 极光瀑布：瀑布流 + 逐列模糊浮现 + 极光光斑缓慢流动。 */
export default function AuroraScene({ images, onSelect }: SceneProps) {
  const rootRef = useRef<HTMLDivElement>(null);
  const [variant, setVariant] = useState(0);
  const pool = useMemo(() => pickImages(images, 18), [images]);

  useEffect(() => {
    if (!rootRef.current || pool.length === 0) return;
    const reduced = prefersReducedMotion();
    const ctx = gsap.context(() => {
      if (reduced) return;
      gsap.from('.aurora-tile', {
        y: 54,
        opacity: 0,
        scale: 0.92,
        filter: 'blur(12px)',
        duration: 0.85,
        stagger: { each: 0.045, from: 'start' },
        ease: 'power3.out',
        clearProps: 'filter,transform',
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
  }, [pool, variant]);

  const rescatter = () => setVariant((value) => value + 1);

  return (
    <div className="aurora-scene" ref={rootRef}>
      <div className="aurora-glow aurora-glow--a" aria-hidden="true" />
      <div className="aurora-glow aurora-glow--b" aria-hidden="true" />
      <button type="button" className="scene-chip scene-chip--corner" onClick={rescatter} aria-label="重新排列">
        <Shuffle size={14} />
        重新排列
      </button>
      <div className="aurora-columns" key={variant}>
        {pool.map((image, index) => (
          <button
            key={`${variant}-${image.id}-${index}`}
            type="button"
            className="aurora-tile"
            style={{ ['--aspect' as string]: `${image.width} / ${image.height}` }}
            onClick={() => onSelect(image)}
            aria-label={`查看 ${image.title}`}
          >
            <img src={image.imageUrl} alt={image.title} loading="lazy" decoding="async" />
            <span className="scene-tile-label">
              <strong>{image.title}</strong>
              <em>
                {image.width}×{image.height}
              </em>
            </span>
          </button>
        ))}
      </div>
    </div>
  );
}
