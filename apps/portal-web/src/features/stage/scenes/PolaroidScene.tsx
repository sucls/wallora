import { useEffect, useMemo, useRef } from 'react';
import gsap from 'gsap';
import { pickImages, prefersReducedMotion } from './shared';
import type { SceneProps } from './types';

/** 拍立得墙：白边相纸随手张贴，倾斜错落 + 呼吸浮动，悬停摆正放大。 */
export default function PolaroidScene({ images, onSelect }: SceneProps) {
  const rootRef = useRef<HTMLDivElement>(null);
  const pool = useMemo(() => pickImages(images, 12), [images]);

  useEffect(() => {
    if (!rootRef.current || pool.length === 0) return;
    const reduced = prefersReducedMotion();
    const ctx = gsap.context(() => {
      if (reduced) return;
      gsap.from('.polaroid-slot', {
        y: 110,
        opacity: 0,
        scale: 0.62,
        duration: 0.85,
        stagger: { each: 0.055, from: 'random' },
        ease: 'back.out(1.5)',
      });
      gsap.to('.polaroid-slot', {
        y: '+=9',
        duration: 2.6,
        repeat: -1,
        yoyo: true,
        ease: 'sine.inOut',
        stagger: { each: 0.22, from: 'random' },
        delay: 0.9,
      });
    }, rootRef);
    return () => ctx.revert();
  }, [pool]);

  return (
    <div className="polaroid-scene" ref={rootRef}>
      <div className="polaroid-spotlight" aria-hidden="true" />
      <div className="polaroid-wall">
        {pool.map((image, index) => {
          const rotate = ((index * 37) % 15) - 7;
          const lift = ((index * 53) % 25) - 12;
          return (
            <div
              key={`${image.id}-${index}`}
              className="polaroid-slot"
              style={{ ['--rot' as string]: `${rotate}deg`, ['--lift' as string]: `${lift}px` }}
            >
              <button type="button" className="polaroid-card" onClick={() => onSelect(image)} aria-label={`查看 ${image.title}`}>
                <span className="polaroid-photo">
                  <img src={image.imageUrl} alt={image.title} loading="lazy" decoding="async" />
                </span>
                <span className="polaroid-caption">
                  <strong>{image.title}</strong>
                  <em>{image.author ?? 'Wallora'}</em>
                </span>
              </button>
            </div>
          );
        })}
      </div>
    </div>
  );
}
