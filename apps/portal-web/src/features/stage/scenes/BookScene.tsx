import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import gsap from 'gsap';
import { ChevronLeft, ChevronRight, Maximize2 } from 'lucide-react';
import { pickImages, prefersReducedMotion } from './shared';
import type { SceneProps } from './types';

type FlipDir = 'next' | 'prev';

/**
 * 翻页画册：摊开的精装画册 + 3D 翻页（下一页/上一页都有完整翻转动画）。
 * 硬壳封面、露出的纸叠书口、书脊弯折高光与书页投影构成立体书本形态；点击左右页沿书脊翻页。
 */
export default function BookScene({ images, onSelect }: SceneProps) {
  const pool = useMemo(() => pickImages(images, 8), [images]);
  const spreads = Math.max(1, Math.floor(pool.length / 2));
  const [spread, setSpread] = useState(0);
  const [flip, setFlip] = useState<FlipDir | null>(null);
  const rootRef = useRef<HTMLDivElement>(null);
  const sheetRef = useRef<HTMLDivElement>(null);
  const flippingRef = useRef(false);
  const spreadRef = useRef(0);

  useEffect(() => {
    setSpread(0);
  }, [pool]);

  useEffect(() => {
    spreadRef.current = spread;
  }, [spread]);

  useEffect(() => {
    if (!rootRef.current || pool.length === 0) return;
    if (prefersReducedMotion()) return;
    const ctx = gsap.context(() => {
      gsap.from('.book', {
        y: 46,
        opacity: 0,
        rotateX: 12,
        scale: 0.94,
        duration: 0.95,
        ease: 'power3.out',
      });
    }, rootRef);
    return () => ctx.revert();
  }, [pool.length]);

  const imgAt = useCallback(
    (slot: number) => {
      if (pool.length === 0) return undefined;
      const normalized = ((slot % pool.length) + pool.length) % pool.length;
      return pool[normalized];
    },
    [pool],
  );

  const startFlip = useCallback(
    (dir: FlipDir) => {
      if (flippingRef.current || spreads <= 1) return;
      flippingRef.current = true;
      setFlip(dir);
    },
    [spreads],
  );

  // 待翻转结束后要落到的页码
  const targetSpread = flip
    ? flip === 'next'
      ? (spread + 1) % spreads
      : (spread - 1 + spreads) % spreads
    : spread;

  useLayoutEffect(() => {
    if (!flip) return;
    const sheet = sheetRef.current;
    const finish = () => {
      setSpread(targetSpread);
      setFlip(null);
      flippingRef.current = false;
    };
    if (!sheet) {
      finish();
      return;
    }
    if (prefersReducedMotion()) {
      finish();
      return;
    }
    gsap.set(sheet, { rotationY: 0 });
    const tween = gsap.to(sheet, {
      rotationY: flip === 'next' ? -180 : 180,
      duration: 1.05,
      ease: 'power2.inOut',
      onComplete: finish,
    });
    return () => {
      tween.kill();
    };
  }, [flip, targetSpread]);

  if (pool.length === 0) return null;

  let leftImage = imgAt(spread * 2);
  let rightImage = imgAt(spread * 2 + 1);
  let sheetFront = leftImage;
  let sheetBack = rightImage;

  if (flip === 'next') {
    leftImage = imgAt(spread * 2);
    rightImage = imgAt(targetSpread * 2 + 1);
    sheetFront = imgAt(spread * 2 + 1);
    sheetBack = imgAt(targetSpread * 2);
  } else if (flip === 'prev') {
    leftImage = imgAt(targetSpread * 2);
    rightImage = imgAt(spread * 2 + 1);
    sheetFront = imgAt(spread * 2);
    sheetBack = imgAt(targetSpread * 2 + 1);
  }

  const renderPage = (image: typeof leftImage, side: 'left' | 'right') => {
    if (!image) return null;
    return (
      <div
        className={`book-page book-page--${side}`}
        role="button"
        tabIndex={0}
        aria-label={side === 'right' ? '翻到下一页' : '翻回上一页'}
        onClick={() => startFlip(side === 'right' ? 'next' : 'prev')}
        onKeyDown={(event) => {
          if (event.key === 'Enter' || event.key === ' ') {
            event.preventDefault();
            startFlip(side === 'right' ? 'next' : 'prev');
          }
        }}
      >
        <img src={image.imageUrl} alt={image.title} loading="lazy" decoding="async" draggable={false} />
        <span className="book-page-shade" aria-hidden="true" />
        <div className="book-page-meta">
          <strong>{image.title}</strong>
          <em>{image.author ?? 'Wallora'}</em>
        </div>
        <button
          type="button"
          className="page-zoom"
          onClick={(event) => {
            event.stopPropagation();
            onSelect(image);
          }}
          aria-label={`查看 ${image.title} 大图`}
        >
          <Maximize2 size={15} />
        </button>
        <span className="book-page-number" aria-hidden="true">
          {side === 'left' ? 'L' : 'R'}
        </span>
      </div>
    );
  };

  return (
    <div className="book-scene" ref={rootRef}>
      <div className="book-glow" aria-hidden="true" />
      <div className="book">
        <div className="book-shadow" aria-hidden="true" />
        <div className="book-cover" aria-hidden="true" />
        <div className="book-pages" aria-hidden="true" />
        {renderPage(leftImage, 'left')}
        {renderPage(rightImage, 'right')}
        {flip && sheetFront && sheetBack && (
          <div
            key={flip}
            ref={sheetRef}
            className={`flip-sheet ${flip === 'prev' ? 'flip-sheet--left' : ''}`}
            aria-hidden="true"
          >
            <div className="flip-face flip-face--front">
              <img src={sheetFront.imageUrl} alt="" draggable={false} />
              <span className="flip-shade" />
            </div>
            <div className="flip-face flip-face--back">
              <img src={sheetBack.imageUrl} alt="" draggable={false} />
              <span className="flip-shade flip-shade--back" />
            </div>
          </div>
        )}
        <span className="book-spine" aria-hidden="true" />
      </div>

      <div className="book-controls">
        <button type="button" className="scene-round-btn" onClick={() => startFlip('prev')} aria-label="上一页">
          <ChevronLeft size={20} />
        </button>
        <span className="book-progress">
          第 {spread + 1} / {spreads} 页
          <small>点击右页翻到下一页，左页翻回上一页</small>
        </span>
        <button type="button" className="scene-round-btn" onClick={() => startFlip('next')} aria-label="下一页">
          <ChevronRight size={20} />
        </button>
      </div>
    </div>
  );
}
