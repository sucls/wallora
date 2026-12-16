import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import gsap from 'gsap';
import { ChevronLeft, ChevronRight, Maximize2 } from 'lucide-react';
import { pickImages, prefersReducedMotion } from './shared';
import type { SceneProps } from './types';

/** 流光胶片：大图切换（模糊拉焦 + 缩放）+ 底部胶片条选择 + 自动播放。 */
export default function FilmScene({ images, onSelect }: SceneProps) {
  const pool = useMemo(() => pickImages(images, 12), [images]);
  const [index, setIndex] = useState(0);
  const [paused, setPaused] = useState(false);
  const previewRef = useRef<HTMLImageElement>(null);
  const captionRef = useRef<HTMLDivElement>(null);
  const stripRef = useRef<HTMLDivElement>(null);
  const thumbRefs = useRef<(HTMLButtonElement | null)[]>([]);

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
    const timer = window.setInterval(() => go(1), 3400);
    return () => window.clearInterval(timer);
  }, [go, pool.length, paused]);

  useLayoutEffect(() => {
    if (!previewRef.current || pool.length === 0) return;
    if (prefersReducedMotion()) return;
    const ctx = gsap.context(() => {
      gsap.fromTo(
        previewRef.current,
        { opacity: 0, scale: 1.12, filter: 'blur(16px)' },
        { opacity: 1, scale: 1, filter: 'blur(0px)', duration: 0.9, ease: 'power3.out' },
      );
      if (captionRef.current) {
        gsap.fromTo(
          captionRef.current.children,
          { y: 18, opacity: 0 },
          { y: 0, opacity: 1, duration: 0.55, stagger: 0.07, ease: 'power3.out' },
        );
      }
    });
    return () => ctx.revert();
  }, [index, pool.length]);

  useEffect(() => {
    const active = thumbRefs.current[index];
    active?.scrollIntoView({ behavior: prefersReducedMotion() ? 'auto' : 'smooth', inline: 'center', block: 'nearest' });
  }, [index]);

  const current = pool[index];
  if (!current) return null;

  return (
    <div
      className="film-scene"
      onMouseEnter={() => setPaused(true)}
      onMouseLeave={() => setPaused(false)}
    >
      <div
        key={`bg-${current.id}`}
        className="film-bg anim-fade-in"
        style={{ backgroundImage: `url(${current.imageUrl})` }}
        aria-hidden="true"
      />
      <div className="film-viewport">
        <img
          key={current.id}
          ref={previewRef}
          src={current.imageUrl}
          alt={current.title}
          className="film-preview"
          draggable={false}
          onClick={() => onSelect(current)}
        />
        <button
          type="button"
          className="film-zoom"
          onClick={() => onSelect(current)}
          aria-label={`查看 ${current.title} 大图`}
        >
          <Maximize2 size={16} />
          查看大图
        </button>
        <div className="film-caption" ref={captionRef}>
          <span className="film-index">
            {String(index + 1).padStart(2, '0')} / {String(pool.length).padStart(2, '0')}
          </span>
          <strong>{current.title}</strong>
          <em>
            {current.author ?? 'Wallora'} · {current.width}×{current.height}
          </em>
        </div>
      </div>

      <button type="button" className="scene-round-btn film-arrow film-arrow--prev" onClick={() => go(-1)} aria-label="上一张">
        <ChevronLeft size={22} />
      </button>
      <button type="button" className="scene-round-btn film-arrow film-arrow--next" onClick={() => go(1)} aria-label="下一张">
        <ChevronRight size={22} />
      </button>

      <div className="film-strip-wrap">
        <div className="film-strip" ref={stripRef}>
          {pool.map((image, itemIndex) => (
            <button
              key={`${image.id}-${itemIndex}`}
              ref={(element) => {
                thumbRefs.current[itemIndex] = element;
              }}
              type="button"
              className={`film-thumb ${itemIndex === index ? 'is-active' : ''}`}
              onClick={() => setIndex(itemIndex)}
              aria-label={`切换到 ${image.title}`}
              aria-current={itemIndex === index}
            >
              <img src={image.imageUrl} alt={image.title} loading="lazy" decoding="async" draggable={false} />
            </button>
          ))}
        </div>
      </div>
    </div>
  );
}
