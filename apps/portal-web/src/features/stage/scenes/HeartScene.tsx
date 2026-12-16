import { useEffect, useMemo, useRef } from 'react';
import gsap from 'gsap';
import { pickImages, prefersReducedMotion } from './shared';
import type { SceneProps } from './types';

/** 心之引力：16 张相纸沿心形曲线围成一圈，入场绽放 + 呼吸浮动 + 心跳脉冲。 */
export default function HeartScene({ images, onSelect }: SceneProps) {
  const rootRef = useRef<HTMLDivElement>(null);
  const pool = useMemo(() => pickImages(images, 16), [images]);

  const slots = useMemo(
    () =>
      pool.map((image, index) => {
        const t = (index / pool.length) * Math.PI * 2;
        const x = 16 * Math.pow(Math.sin(t), 3);
        const y = 13 * Math.cos(t) - 5 * Math.cos(2 * t) - 2 * Math.cos(3 * t) - Math.cos(4 * t);
        const left = 50 + (x / 16) * 42;
        const top = 50 - (y / 17) * 43;
        const rotate = ((index * 43) % 15) - 7;
        return { image, left, top, rotate, index };
      }),
    [pool],
  );

  useEffect(() => {
    if (!rootRef.current || pool.length === 0) return;
    if (prefersReducedMotion()) return;
    const ctx = gsap.context(() => {
      gsap.from('.heart-slot', {
        scale: 0,
        opacity: 0,
        duration: 0.75,
        stagger: { each: 0.05, from: 'random' },
        ease: 'back.out(1.6)',
      });
      gsap.to('.heart-slot', {
        y: '+=7',
        duration: 2.4,
        repeat: -1,
        yoyo: true,
        ease: 'sine.inOut',
        stagger: { each: 0.2, from: 'random' },
        delay: 0.85,
      });
      gsap.to('.heart-wall', {
        scale: 1.022,
        duration: 1.15,
        repeat: -1,
        yoyo: true,
        ease: 'sine.inOut',
        delay: 0.95,
      });
    }, rootRef);
    return () => ctx.revert();
  }, [pool]);

  return (
    <div className="heart-scene" ref={rootRef}>
      <div className="heart-glow" aria-hidden="true" />
      <div className="heart-wall">
        {slots.map(({ image, left, top, rotate, index }) => (
          <div
            key={`${image.id}-${index}`}
            className="heart-slot"
            style={{
              ['--left' as string]: `${left}%`,
              ['--top' as string]: `${top}%`,
              ['--rot' as string]: `${rotate}deg`,
              zIndex: 10 + index,
            }}
          >
            <button
              type="button"
              className="heart-card"
              onClick={() => onSelect(image)}
              aria-label={`查看 ${image.title}`}
            >
              <img src={image.imageUrl} alt={image.title} loading="lazy" decoding="async" />
            </button>
          </div>
        ))}
      </div>
      <p className="scene-hint scene-hint--heart">16 张壁纸围成一颗心 · 悬停放大，点击查看</p>
    </div>
  );
}
