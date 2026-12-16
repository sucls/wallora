import {
  useCallback,
  useEffect,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
  type PointerEvent as ReactPointerEvent,
} from 'react';
import { ChevronLeft, ChevronRight } from 'lucide-react';
import { pickImages, prefersReducedMotion } from './shared';
import type { SceneProps } from './types';

const SWAP_DURATION = 780;
/** 松手提交阈值：拖过圆窗直径的 2/3 即切换到相邻一张。 */
const COMMIT_RATIO = 2 / 3;

function mod(value: number, total: number): number {
  return ((value % total) + total) % total;
}

/** 沿大圆轨道排列的图片数量上限（12 张 ≈ 30° 一张，画面最稳）。 */
const WHEEL_COUNT = 12;

/**
 * 圆窗轮换：对应 7.png「特效轮换」。
 * 所有照片贴在一个大圆的圆周上，圆形窗框是固定视口，只露出大圆顶端的那一张。
 * 左右拖动（或箭头 / 圆点）让整个大圆绕圆心转动：向某方向拖过直径 2/3 松手，
 * 大圆滚动到下一张并对齐；不到 2/3 松手则回弹。背景始终是当前（已对齐）的那张照片。
 */
export default function SwitchScene({ images, onSelect }: SceneProps) {
  const pool = useMemo(() => pickImages(images, WHEEL_COUNT), [images]);
  const total = pool.length;
  const angleStep = total > 0 ? 360 / total : 0;

  /** position 是不回绕的整数步数：index = mod(position, total)，保证跨 0 时继续同向滚动。 */
  const [position, setPosition] = useState(0);
  const [dragAngle, setDragAngle] = useState(0);
  const [dragging, setDragging] = useState(false);
  const [hovered, setHovered] = useState(false);
  const [size, setSize] = useState(0);
  const [prevBg, setPrevBg] = useState<string | null>(null);

  const windowRef = useRef<HTMLDivElement | null>(null);
  const dragState = useRef<{ startX: number; moved: boolean; onLens: boolean } | null>(null);
  const movedRef = useRef(false);
  const lastBgRef = useRef<string | null>(null);

  const currentIndex = total > 0 ? mod(position, total) : 0;
  const current = pool[currentIndex];

  useEffect(() => {
    setPosition(0);
    setDragAngle(0);
  }, [pool]);

  // 圆窗尺寸随舞台变化，用它推导大圆半径与拖拽换算
  useLayoutEffect(() => {
    const element = windowRef.current;
    if (!element) return;
    const measure = () => setSize(element.clientWidth);
    measure();
    if (typeof ResizeObserver === 'undefined') return;
    const observer = new ResizeObserver(measure);
    observer.observe(element);
    return () => observer.disconnect();
  }, []);

  const go = useCallback(
    (delta: number) => {
      if (total === 0) return;
      setPosition((value) => value + delta);
    },
    [total],
  );

  const jumpTo = useCallback(
    (targetIndex: number) => {
      if (total === 0) return;
      setPosition((value) => {
        const cur = mod(value, total);
        let delta = mod(targetIndex - cur, total);
        if (delta > total / 2) delta -= total;
        return value + delta;
      });
    },
    [total],
  );

  // 自动轮播：悬停或拖拽时暂停
  useEffect(() => {
    if (total <= 1 || hovered || dragging || prefersReducedMotion()) return;
    const timer = window.setInterval(() => go(1), 4600);
    return () => window.clearInterval(timer);
  }, [dragging, go, hovered, total]);

  // 背景交叉淡入：旧背景垫底，新背景盖在上面淡入
  useEffect(() => {
    const url = current?.imageUrl ?? null;
    if (!url) return;
    if (lastBgRef.current && lastBgRef.current !== url) {
      setPrevBg(lastBgRef.current);
    }
    lastBgRef.current = url;
  }, [current?.imageUrl]);

  const handlePointerDown = (event: ReactPointerEvent<HTMLDivElement>) => {
    if (event.button !== 0) return;
    const target = event.target as Element | null;
    dragState.current = {
      startX: event.clientX,
      moved: false,
      onLens: Boolean(target?.closest('.switch-lens')),
    };
    movedRef.current = false;
    setDragging(true);
    event.currentTarget.setPointerCapture(event.pointerId);
  };

  const handlePointerMove = (event: ReactPointerEvent<HTMLDivElement>) => {
    const state = dragState.current;
    if (!state || size <= 0) return;
    const dx = event.clientX - state.startX;
    if (Math.abs(dx) > 6) {
      state.moved = true;
      movedRef.current = true;
    }
    // 拖满一个圆窗直径 = 大圆滚动一张（angleStep）；封顶略超一张，避免把整轮拖飞
    const raw = (dx / size) * angleStep;
    const limit = angleStep * 1.55;
    setDragAngle(Math.max(-limit, Math.min(limit, raw)));
  };

  const finishDrag = (event: ReactPointerEvent<HTMLDivElement>) => {
    const state = dragState.current;
    if (!state) return;
    dragState.current = null;
    setDragging(false);
    const dx = event.clientX - state.startX;
    setDragAngle(0);
    // 指针捕获后 click 会派发到场景根节点，因此原地点击圆窗在这里判定：未拖动且在圆窗上按下 → 开大图
    if (!state.moved && state.onLens) {
      onSelect(current);
      return;
    }
    if (size <= 0 || total === 0) return;
    // 向右拖 = 大圆顺时针滚动 = 下一张；拖过 2/3 直径才提交，否则回弹
    if (Math.abs(dx) >= size * COMMIT_RATIO) {
      const steps = Math.max(1, Math.round(Math.abs(dx) / size));
      setPosition((value) => value + (dx > 0 ? steps : -steps));
    }
  };

  if (!current) return null;

  const reduced = prefersReducedMotion();
  const transition = dragging || reduced ? 'none' : `transform ${SWAP_DURATION}ms cubic-bezier(0.2, 0.86, 0.24, 1)`;
  const wheelAngle = position * angleStep + dragAngle;
  const radius = total > 0 && size > 0 ? size / (2 * Math.sin(Math.PI / total)) : 0;
  // 图片圆比视口略大 8%，相邻两张在圆周上轻微重叠，滚动过程中圆窗内不会露出缝隙
  const itemSize = size * 1.08;

  return (
    <div
      className={`switch-scene ${dragging ? 'is-dragging' : ''}`}
      onMouseEnter={() => setHovered(true)}
      onMouseLeave={() => setHovered(false)}
      onPointerDown={handlePointerDown}
      onPointerMove={handlePointerMove}
      onPointerUp={finishDrag}
      onPointerCancel={() => {
        dragState.current = null;
        setDragging(false);
        setDragAngle(0);
      }}
    >
      {prevBg && prevBg !== current.imageUrl ? (
        <div
          className="switch-bg switch-bg--prev"
          style={{ backgroundImage: `url(${prevBg})` }}
          aria-hidden="true"
        />
      ) : null}
      <div
        key={`bg-${current.id}-${position}`}
        className="switch-bg switch-bg--current"
        style={{ backgroundImage: `url(${current.imageUrl})` }}
        aria-hidden="true"
      />
      <div className="switch-veil" aria-hidden="true" />

      <button
        type="button"
        className="switch-arrow switch-arrow--prev"
        onClick={(event) => {
          event.stopPropagation();
          go(-1);
        }}
        onPointerDown={(event) => event.stopPropagation()}
        aria-label="上一张"
      >
        <ChevronLeft size={26} />
      </button>
      <button
        type="button"
        className="switch-arrow switch-arrow--next"
        onClick={(event) => {
          event.stopPropagation();
          go(1);
        }}
        onPointerDown={(event) => event.stopPropagation()}
        aria-label="下一张"
      >
        <ChevronRight size={26} />
      </button>

      <div className="switch-lens-wrap">
        <div
          className="switch-lens"
          role="button"
          tabIndex={0}
          aria-label={`查看 ${current.title} 大图`}
          onKeyDown={(event) => {
            if (event.key === 'Enter' || event.key === ' ') {
              event.preventDefault();
              onSelect(current);
            } else if (event.key === 'ArrowRight') {
              event.preventDefault();
              go(1);
            } else if (event.key === 'ArrowLeft') {
              event.preventDefault();
              go(-1);
            }
          }}
        >
          <div className="switch-lens-halo" aria-hidden="true" />
          <div className="switch-window" ref={windowRef} aria-hidden="true">
            {size > 0 && radius > 0 ? (
              <div
                className="switch-wheel"
                data-center={currentIndex}
                style={{
                  width: radius * 2,
                  height: radius * 2,
                  left: size / 2 - radius,
                  top: size / 2,
                  transform: `rotate(${wheelAngle}deg)`,
                  transition,
                }}
              >
                {pool.map((image, itemIndex) => (
                  <div
                    key={`${image.id}-${itemIndex}`}
                    className={`switch-wheel-item ${
                      mod(itemIndex - currentIndex, total) === 0 ? 'is-current' : ''
                    }`}
                    style={{
                      width: itemSize,
                      height: itemSize,
                      left: radius - itemSize / 2,
                      top: radius - itemSize / 2,
                      transform: `rotate(${-itemIndex * angleStep}deg) translateY(${-radius}px)`,
                    }}
                  >
                    <img src={image.imageUrl} alt="" draggable={false} loading="eager" />
                  </div>
                ))}
              </div>
            ) : null}
          </div>
        </div>
      </div>

      <div className="switch-caption">
        <span className="switch-index">
          {String(currentIndex + 1).padStart(2, '0')} / {String(total).padStart(2, '0')}
        </span>
        <strong>{current.title}</strong>
        <em>{current.author ?? 'Wallora'} · {current.width}×{current.height}</em>
      </div>

      <div className="switch-dots" role="tablist" aria-label="切换图片">
        {pool.map((image, dotIndex) => (
          <button
            key={`${image.id}-${dotIndex}`}
            type="button"
            role="tab"
            aria-selected={dotIndex === currentIndex}
            aria-label={`切换到第 ${dotIndex + 1} 张`}
            className={`switch-dot ${dotIndex === currentIndex ? 'is-active' : ''}`}
            onPointerDown={(event) => event.stopPropagation()}
            onClick={(event) => {
              event.stopPropagation();
              jumpTo(dotIndex);
            }}
          />
        ))}
      </div>

      <p className="switch-hint">按住左右拖动圆窗 · 拖过 2/3 松手切换 · 背景为当前照片</p>
    </div>
  );
}
