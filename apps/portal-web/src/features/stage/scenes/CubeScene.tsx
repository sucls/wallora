import { useCallback, useEffect, useMemo, useRef, type PointerEvent as ReactPointerEvent } from 'react';
import gsap from 'gsap';
import { pickImages, prefersReducedMotion } from './shared';
import type { SceneProps } from './types';

const FACE_CLASSES = ['front', 'right', 'back', 'left', 'top', 'bottom'] as const;

/**
 * 魔方画廊：六面立方体，自动缓慢旋转，悬停暂停，可按住拖拽旋转，点击任意一面打开大图。
 * 指针按压先用 window 监听判断位移，移动超过阈值才算拖拽，避免指针捕获吞掉面按钮的点击。
 */
export default function CubeScene({ images, onSelect }: SceneProps) {
  const pool = useMemo(() => pickImages(images, 6), [images]);
  const stageRef = useRef<HTMLDivElement>(null);
  const cubeRef = useRef<HTMLDivElement>(null);
  const autoTweenRef = useRef<gsap.core.Tween | null>(null);
  const rotationRef = useRef({ x: -18, y: 24 });
  const draggingRef = useRef(false);
  const movedRef = useRef(false);
  const hoveredRef = useRef(false);
  const lastRef = useRef({ x: 0, y: 0 });
  const dragCleanupRef = useRef<(() => void) | null>(null);

  const syncRotation = useCallback(() => {
    if (!cubeRef.current) return;
    rotationRef.current = {
      x: gsap.getProperty(cubeRef.current, 'rotationX') as number,
      y: gsap.getProperty(cubeRef.current, 'rotationY') as number,
    };
  }, []);

  const pauseAuto = useCallback(() => {
    autoTweenRef.current?.kill();
    autoTweenRef.current = null;
    syncRotation();
  }, [syncRotation]);

  const startAuto = useCallback(() => {
    if (!cubeRef.current || prefersReducedMotion()) return;
    autoTweenRef.current?.kill();
    const base = gsap.getProperty(cubeRef.current, 'rotationY') as number;
    rotationRef.current = {
      x: gsap.getProperty(cubeRef.current, 'rotationX') as number,
      y: base,
    };
    autoTweenRef.current = gsap.to(cubeRef.current, {
      rotationY: base + 360,
      duration: 30,
      repeat: -1,
      ease: 'none',
    });
  }, []);

  useEffect(() => {
    if (!cubeRef.current || !stageRef.current || pool.length === 0) return;
    const reduced = prefersReducedMotion();
    const ctx = gsap.context(() => {
      rotationRef.current = { x: -18, y: 24 };
      gsap.set(cubeRef.current, { rotationX: rotationRef.current.x, rotationY: rotationRef.current.y });
      if (!reduced) {
        gsap.from(stageRef.current, { opacity: 0, scale: 0.82, duration: 0.95, ease: 'power3.out' });
        startAuto();
      }
    }, stageRef);
    return () => {
      dragCleanupRef.current?.();
      dragCleanupRef.current = null;
      autoTweenRef.current?.kill();
      autoTweenRef.current = null;
      ctx.revert();
    };
  }, [pool, startAuto]);

  const onPointerDown = (event: ReactPointerEvent<HTMLDivElement>) => {
    if (event.button !== 0 || !cubeRef.current) return;
    dragCleanupRef.current?.();
    draggingRef.current = true;
    movedRef.current = false;
    lastRef.current = { x: event.clientX, y: event.clientY };
    const startX = event.clientX;
    const startY = event.clientY;
    pauseAuto();

    const onMove = (moveEvent: PointerEvent) => {
      if (!draggingRef.current || !cubeRef.current) return;
      const dx = moveEvent.clientX - lastRef.current.x;
      const dy = moveEvent.clientY - lastRef.current.y;
      lastRef.current = { x: moveEvent.clientX, y: moveEvent.clientY };
      if (!movedRef.current && Math.hypot(moveEvent.clientX - startX, moveEvent.clientY - startY) > 4) {
        movedRef.current = true;
      }
      rotationRef.current.y += dx * 0.45;
      rotationRef.current.x = Math.max(-80, Math.min(80, rotationRef.current.x - dy * 0.35));
      gsap.set(cubeRef.current, {
        rotationX: rotationRef.current.x,
        rotationY: rotationRef.current.y,
      });
    };

    const finish = () => {
      window.removeEventListener('pointermove', onMove);
      window.removeEventListener('pointerup', finish);
      window.removeEventListener('pointercancel', finish);
      dragCleanupRef.current = null;
      if (!draggingRef.current) return;
      draggingRef.current = false;
      // 鼠标仍停在魔方上时保持静止，移出后再继续自动旋转
      if (!hoveredRef.current && !prefersReducedMotion()) startAuto();
    };

    dragCleanupRef.current = finish;
    window.addEventListener('pointermove', onMove);
    window.addEventListener('pointerup', finish);
    window.addEventListener('pointercancel', finish);
  };

  const onPointerEnter = () => {
    hoveredRef.current = true;
    if (!draggingRef.current) pauseAuto();
  };

  const onPointerLeave = () => {
    hoveredRef.current = false;
    if (!draggingRef.current && !prefersReducedMotion()) startAuto();
  };

  return (
    <div className="cube-scene">
      <div className="cube-aura" aria-hidden="true" />
      <div
        ref={stageRef}
        className="cube-stage"
        onPointerDown={onPointerDown}
        onPointerEnter={onPointerEnter}
        onPointerLeave={onPointerLeave}
      >
        <div className="cube-shadow" aria-hidden="true" />
        <div className="cube" ref={cubeRef}>
          {pool.map((image, index) => (
            <button
              key={`${image.id}-${index}`}
              type="button"
              className={`cube-face cube-face--${FACE_CLASSES[index]}`}
              onClick={() => {
                if (movedRef.current) return;
                onSelect(image);
              }}
              aria-label={`查看 ${image.title}`}
            >
              <img src={image.imageUrl} alt={image.title} loading="lazy" decoding="async" draggable={false} />
              <span className="cube-face-label">{image.title}</span>
            </button>
          ))}
        </div>
      </div>
      <p className="scene-hint">悬停暂停旋转 · 按住拖动旋转魔方 · 点击任意一面查看大图</p>
    </div>
  );
}
