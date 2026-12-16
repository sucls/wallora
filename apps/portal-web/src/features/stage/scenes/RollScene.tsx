import { useCallback, useEffect, useMemo, useRef, useState, type PointerEvent as ReactPointerEvent } from 'react';
import { ChevronLeft, ChevronRight, Maximize2, Minus, Plus, RotateCcw } from 'lucide-react';
import { pickImages, prefersReducedMotion } from './shared';
import type { SceneProps } from './types';

const MIN_ZOOM = 0.6;
const MAX_ZOOM = 2.8;

function clamp(value: number, min: number, max: number): number {
  return Math.min(max, Math.max(min, value));
}

/**
 * 聚光胶卷：参考 3.png「胶卷布局」(image-roll)。
 * 上方是聚光大图，可按住拖动查看、滚轮缩放、双击复位；下方是一整排圆角缩略片，
 * 两端箭头支持点击单步、长按连发，当前片带紫色描边并自动滚动居中。
 */
export default function RollScene({ images, onSelect }: SceneProps) {
  const pool = useMemo(() => pickImages(images, 12), [images]);
  const [index, setIndex] = useState(0);
  const [zoom, setZoom] = useState(1);
  const [pos, setPos] = useState({ x: 0, y: 0 });
  const [dragging, setDragging] = useState(false);

  const previewRef = useRef<HTMLDivElement>(null);
  const thumbRefs = useRef<(HTMLButtonElement | null)[]>([]);
  const panRef = useRef<{ startX: number; startY: number; originX: number; originY: number; moved: boolean } | null>(null);
  const movedRef = useRef(false);
  const holdRef = useRef<{ timeout?: number; interval?: number; held: boolean }>({ held: false });

  const go = useCallback(
    (delta: number) => {
      if (pool.length === 0) return;
      setIndex((current) => (current + delta + pool.length) % pool.length);
      setZoom(1);
      setPos({ x: 0, y: 0 });
    },
    [pool.length],
  );

  useEffect(() => {
    setIndex(0);
    setZoom(1);
    setPos({ x: 0, y: 0 });
  }, [pool]);

  // 滚轮缩放（非 passive，避免带动页面滚动）
  useEffect(() => {
    const element = previewRef.current;
    if (!element) return;
    const onWheel = (event: WheelEvent) => {
      event.preventDefault();
      const factor = event.deltaY > 0 ? 0.9 : 1.1;
      setZoom((current) => clamp(Number((current * factor).toFixed(3)), MIN_ZOOM, MAX_ZOOM));
    };
    element.addEventListener('wheel', onWheel, { passive: false });
    return () => element.removeEventListener('wheel', onWheel);
  }, []);

  // 缩略片自动滚到可视区中间
  useEffect(() => {
    const active = thumbRefs.current[index];
    active?.scrollIntoView({
      behavior: prefersReducedMotion() ? 'auto' : 'smooth',
      inline: 'center',
      block: 'nearest',
    });
  }, [index]);

  useEffect(
    () => () => {
      if (holdRef.current.timeout) window.clearTimeout(holdRef.current.timeout);
      if (holdRef.current.interval) window.clearInterval(holdRef.current.interval);
    },
    [],
  );

  const startHold = (direction: number) => {
    if (holdRef.current.timeout) window.clearTimeout(holdRef.current.timeout);
    if (holdRef.current.interval) window.clearInterval(holdRef.current.interval);
    holdRef.current.held = false;
    holdRef.current.timeout = window.setTimeout(() => {
      holdRef.current.held = true;
      go(direction);
      holdRef.current.interval = window.setInterval(() => go(direction), 190);
    }, 420);
  };

  const endHold = () => {
    if (holdRef.current.timeout) window.clearTimeout(holdRef.current.timeout);
    if (holdRef.current.interval) window.clearInterval(holdRef.current.interval);
    holdRef.current.timeout = undefined;
    holdRef.current.interval = undefined;
    // 等 click 事件走完后再复位，避免长按结束又触发一次单步
    window.setTimeout(() => {
      holdRef.current.held = false;
    }, 0);
  };

  const handleStripClick = (direction: number) => {
    if (holdRef.current.held) return;
    go(direction);
  };

  const handlePanDown = (event: ReactPointerEvent<HTMLDivElement>) => {
    if (event.button !== 0) return;
    panRef.current = {
      startX: event.clientX,
      startY: event.clientY,
      originX: pos.x,
      originY: pos.y,
      moved: false,
    };
    movedRef.current = false;
    setDragging(true);
    event.currentTarget.setPointerCapture(event.pointerId);
  };

  const handlePanMove = (event: ReactPointerEvent<HTMLDivElement>) => {
    const state = panRef.current;
    if (!state) return;
    const dx = event.clientX - state.startX;
    const dy = event.clientY - state.startY;
    if (Math.abs(dx) + Math.abs(dy) > 5) {
      state.moved = true;
      movedRef.current = true;
    }
    const limitX = 260 * zoom;
    const limitY = 200 * zoom;
    setPos({
      x: clamp(state.originX + dx, -limitX, limitX),
      y: clamp(state.originY + dy, -limitY, limitY),
    });
  };

  const handlePanEnd = () => {
    panRef.current = null;
    setDragging(false);
  };

  const current = pool[index];
  if (!current) return null;

  return (
    <div className="roll-scene">
      <div className="roll-backdrop" aria-hidden="true" />
      <div className="roll-stage">
        <div
          className={`roll-preview ${dragging ? 'is-dragging' : ''}`}
          ref={previewRef}
          onPointerDown={handlePanDown}
          onPointerMove={handlePanMove}
          onPointerUp={handlePanEnd}
          onPointerCancel={handlePanEnd}
          onDoubleClick={() => {
            setZoom(1);
            setPos({ x: 0, y: 0 });
          }}
        >
          <img
            key={`${current.id}-${index}`}
            className="roll-image"
            src={current.imageUrl}
            alt={current.title}
            draggable={false}
            style={{
              transform: `translate(${pos.x}px, ${pos.y}px) scale(${zoom})`,
            }}
            onClick={() => {
              if (!movedRef.current && zoom === 1) onSelect(current);
            }}
          />
        </div>

        <button type="button" className="roll-side-arrow roll-side-arrow--prev" onClick={() => go(-1)} aria-label="上一张">
          <ChevronLeft size={40} strokeWidth={1.6} />
        </button>
        <button type="button" className="roll-side-arrow roll-side-arrow--next" onClick={() => go(1)} aria-label="下一张">
          <ChevronRight size={40} strokeWidth={1.6} />
        </button>

        <div className="roll-tools">
          <span className="roll-zoom-label">{Math.round(zoom * 100)}%</span>
          <button type="button" onClick={() => setZoom((value) => clamp(Number((value - 0.2).toFixed(2)), MIN_ZOOM, MAX_ZOOM))} aria-label="缩小">
            <Minus size={15} />
          </button>
          <button type="button" onClick={() => setZoom((value) => clamp(Number((value + 0.2).toFixed(2)), MIN_ZOOM, MAX_ZOOM))} aria-label="放大">
            <Plus size={15} />
          </button>
          <button
            type="button"
            onClick={() => {
              setZoom(1);
              setPos({ x: 0, y: 0 });
            }}
            aria-label="复位缩放与位置"
          >
            <RotateCcw size={14} />
          </button>
          <button type="button" className="roll-open" onClick={() => onSelect(current)} aria-label={`查看 ${current.title} 大图`}>
            <Maximize2 size={14} />
            大图
          </button>
        </div>

        <div className="roll-meta">
          <span className="roll-meta-index">
            {String(index + 1).padStart(2, '0')} / {String(pool.length).padStart(2, '0')}
          </span>
          <strong>{current.title}</strong>
          <em>拖动平移 · 滚轮缩放 · 双击复位</em>
        </div>
      </div>

      <div className="roll-selector">
        <button
          type="button"
          className="roll-strip-btn roll-strip-btn--prev"
          onClick={() => handleStripClick(-1)}
          onPointerDown={() => startHold(-1)}
          onPointerUp={endHold}
          onPointerLeave={endHold}
          aria-label="上一张缩略片"
        >
          <ChevronLeft size={18} />
        </button>
        <div className="roll-strip">
          {pool.map((image, itemIndex) => (
            <button
              key={`${image.id}-${itemIndex}`}
              ref={(element) => {
                thumbRefs.current[itemIndex] = element;
              }}
              type="button"
              className={`roll-thumb ${itemIndex === index ? 'is-active' : ''}`}
              onClick={() => {
                setIndex(itemIndex);
                setZoom(1);
                setPos({ x: 0, y: 0 });
              }}
              aria-label={`切换到 ${image.title}`}
              aria-current={itemIndex === index}
            >
              <img src={image.imageUrl} alt={image.title} loading="lazy" decoding="async" draggable={false} />
            </button>
          ))}
        </div>
        <button
          type="button"
          className="roll-strip-btn roll-strip-btn--next"
          onClick={() => handleStripClick(1)}
          onPointerDown={() => startHold(1)}
          onPointerUp={endHold}
          onPointerLeave={endHold}
          aria-label="下一张缩略片"
        >
          <ChevronRight size={18} />
        </button>
      </div>
    </div>
  );
}
