import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import gsap from 'gsap';
import { ChevronLeft, ChevronRight } from 'lucide-react';
import { pickImages, prefersReducedMotion } from './shared';
import type { SceneProps } from './types';

/** 星河轮盘：3D 环形封面流，自动巡航 + 背景模糊随动。 */
export default function RotundaScene({ images, onSelect }: SceneProps) {
  const pool = useMemo(() => pickImages(images, 9), [images]);
  const [index, setIndex] = useState(0);
  const [paused, setPaused] = useState(false);
  const stageRef = useRef<HTMLDivElement>(null);
  const itemRefs = useRef<(HTMLButtonElement | null)[]>([]);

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
    if (pool.length === 0 || paused || prefersReducedMotion()) return;
    const timer = window.setInterval(() => go(1), 3800);
    return () => window.clearInterval(timer);
  }, [go, pool.length, paused]);

  useLayoutEffect(() => {
    if (pool.length === 0) return;
    const total = pool.length;
    const reduced = prefersReducedMotion();
    const ctx = gsap.context(() => {
      pool.forEach((_, itemIndex) => {
        const element = itemRefs.current[itemIndex];
        if (!element) return;
        let offset = itemIndex - index;
        if (offset > total / 2) offset -= total;
        if (offset < -total / 2) offset += total;
        const abs = Math.abs(offset);
        const x = offset * 250;
        const z = -abs * 230;
        const rotationY = reduced ? 0 : offset * 34;
        const scale = abs === 0 ? 1 : abs === 1 ? 0.84 : abs === 2 ? 0.68 : 0.6;
        const opacity = abs > 2 ? 0 : abs === 2 ? 0.55 : 1;
        const blur = abs > 1 ? (abs - 1) * 2.5 : 0;
        gsap.to(element, {
          xPercent: -50,
          yPercent: -50,
          x,
          z,
          rotationY,
          scale,
          opacity,
          filter: `blur(${blur}px)`,
          zIndex: 20 - abs,
          duration: reduced ? 0 : 0.85,
          ease: 'power3.out',
          overwrite: 'auto',
        });
      });
    }, stageRef);
    return () => ctx.revert();
  }, [index, pool]);

  // 入场：整个轮盘从远处推近（用 context 管理，StrictMode 双挂载时可正确回滚重放）
  useEffect(() => {
    if (!stageRef.current || pool.length === 0 || prefersReducedMotion()) return;
    const ctx = gsap.context(() => {
      gsap.from(stageRef.current, {
        opacity: 0,
        scale: 0.88,
        duration: 0.9,
        ease: 'power3.out',
        clearProps: 'opacity,transform',
      });
    }, stageRef);
    return () => ctx.revert();
  }, [pool.length]);

  const current = pool[index];

  return (
    <div
      className="rotunda-scene"
      onMouseEnter={() => setPaused(true)}
      onMouseLeave={() => setPaused(false)}
    >
      {current && (
        <div
          key={current.id}
          className="rotunda-backdrop anim-fade-in"
          style={{ backgroundImage: `url(${current.imageUrl})` }}
          aria-hidden="true"
        />
      )}
      <div className="rotunda-stage" ref={stageRef}>
        {pool.map((image, itemIndex) => (
          <button
            key={`${image.id}-${itemIndex}`}
            ref={(element) => {
              itemRefs.current[itemIndex] = element;
            }}
            type="button"
            className={`rotunda-card ${itemIndex === index ? 'is-active' : ''}`}
            onClick={() => {
              if (itemIndex === index) onSelect(image);
              else setIndex(itemIndex);
            }}
            aria-label={itemIndex === index ? `查看 ${image.title}` : `切换到 ${image.title}`}
            aria-current={itemIndex === index}
          >
            <img src={image.imageUrl} alt={image.title} loading="lazy" decoding="async" draggable={false} />
            <span className="rotunda-card-glow" aria-hidden="true" />
          </button>
        ))}
      </div>

      <button type="button" className="rotunda-arrow rotunda-arrow--prev" onClick={() => go(-1)} aria-label="上一张">
        <ChevronLeft size={24} />
      </button>
      <button type="button" className="rotunda-arrow rotunda-arrow--next" onClick={() => go(1)} aria-label="下一张">
        <ChevronRight size={24} />
      </button>

      <div className="rotunda-info">
        <div className="rotunda-title">
          <strong>{current?.title}</strong>
          <em>{current ? `${current.width}×${current.height} · ${current.author ?? 'Wallora'}` : ''}</em>
        </div>
        <div className="rotunda-dots" role="tablist" aria-label="选择图片">
          {pool.map((image, dotIndex) => (
            <button
              key={`${image.id}-dot-${dotIndex}`}
              type="button"
              role="tab"
              aria-selected={dotIndex === index}
              aria-label={`第 ${dotIndex + 1} 张：${image.title}`}
              className={dotIndex === index ? 'is-active' : ''}
              onClick={() => setIndex(dotIndex)}
            />
          ))}
        </div>
      </div>
    </div>
  );
}
