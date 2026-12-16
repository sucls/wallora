import { useEffect, useMemo, useRef, useState } from 'react';
import gsap from 'gsap';
import { pickImages, prefersReducedMotion } from './shared';
import type { SceneProps } from './types';

type Point = [number, number];

interface CurveDef {
  id: string;
  label: string;
  formula: string;
  sample: (t: number) => Point;
}

/** 所有曲线都用参数 t ∈ [0, 1] 采样，再由包围盒归一到 0~100 的百分比坐标。 */
const CURVES: CurveDef[] = [
  {
    id: 'sine',
    label: '正弦波',
    formula: 'y = sin(x)',
    sample: (t) => {
      const x = t * Math.PI * 3;
      return [x, Math.sin(x)];
    },
  },
  {
    id: 'heart',
    label: '心形线',
    formula: 'x = 16sin³t, y = 13cos t − 5cos 2t − 2cos 3t − cos 4t',
    sample: (t) => {
      const angle = t * Math.PI * 2;
      const x = 16 * Math.pow(Math.sin(angle), 3);
      const y = 13 * Math.cos(angle) - 5 * Math.cos(2 * angle) - 2 * Math.cos(3 * angle) - Math.cos(4 * angle);
      return [x, y];
    },
  },
  {
    id: 'rose',
    label: '玫瑰线',
    formula: 'r = cos(4θ)',
    sample: (t) => {
      const angle = t * Math.PI * 2;
      const r = Math.cos(4 * angle);
      return [r * Math.cos(angle), r * Math.sin(angle)];
    },
  },
  {
    id: 'infinity',
    label: '无穷环',
    formula: 'x = cos t, y = sin 2t / 2',
    sample: (t) => {
      const angle = t * Math.PI * 2;
      return [Math.cos(angle), Math.sin(2 * angle) / 2];
    },
  },
  {
    id: 'spiral',
    label: '螺旋线',
    formula: 'r = 0.15 + 0.85θ / 4π',
    sample: (t) => {
      const angle = t * Math.PI * 4;
      const r = 0.15 + 0.85 * t;
      return [r * Math.cos(angle), r * Math.sin(angle)];
    },
  },
];

interface CurveLayout {
  ratio: number;
  pathD: string;
  points: { x: number; y: number }[];
}

const IMAGE_COUNT = 26;

function buildLayout(curve: CurveDef): CurveLayout {
  const raw: Point[] = Array.from({ length: IMAGE_COUNT }, (_, index) => curve.sample(index / (IMAGE_COUNT - 1)));
  let minX = Infinity;
  let maxX = -Infinity;
  let minY = Infinity;
  let maxY = -Infinity;
  for (const [x, y] of raw) {
    minX = Math.min(minX, x);
    maxX = Math.max(maxX, x);
    minY = Math.min(minY, y);
    maxY = Math.max(maxY, y);
  }
  const spanX = maxX - minX || 1;
  const spanY = maxY - minY || 1;
  const points = raw.map(([x, y]) => ({
    x: ((x - minX) / spanX) * 100,
    y: ((maxY - y) / spanY) * 100,
  }));
  const pathD = points
    .map((point, index) => `${index === 0 ? 'M' : 'L'}${point.x.toFixed(2)},${point.y.toFixed(2)}`)
    .join(' ');
  return { ratio: spanX / spanY, pathD, points };
}

/**
 * 函数曲线：参考「函数式布局」(image-func)。
 * 照片以圆形徽章的形式落在数学曲线上，可切换正弦波、心形线、玫瑰线、无穷环、螺旋线，
 * 切换时曲线描边生长、相片错落弹入。
 */
export default function FuncScene({ images, onSelect }: SceneProps) {
  const pool = useMemo(() => pickImages(images, IMAGE_COUNT), [images]);
  const [curveId, setCurveId] = useState<string>('sine');
  const rootRef = useRef<HTMLDivElement>(null);
  const pathRef = useRef<SVGPathElement>(null);

  const curve = CURVES.find((item) => item.id === curveId) ?? CURVES[0];
  const layout = useMemo(() => buildLayout(curve), [curve]);

  useEffect(() => {
    const path = pathRef.current;
    if (!path || !rootRef.current) return;
    if (prefersReducedMotion()) return;
    const ctx = gsap.context(() => {
      gsap.fromTo(
        path,
        { strokeDasharray: 1, strokeDashoffset: 1, opacity: 0.4 },
        { strokeDashoffset: 0, opacity: 1, duration: 1.35, ease: 'power2.inOut' },
      );
      gsap.from('.func-badge', {
        opacity: 0,
        scale: 0.35,
        duration: 0.55,
        stagger: { each: 0.026, from: 'start' },
        ease: 'back.out(1.6)',
        clearProps: 'opacity,transform',
      });
    }, rootRef);
    return () => ctx.revert();
  }, [curveId, pool]);

  return (
    <div className="func-scene" ref={rootRef}>
      <div className="func-grid" aria-hidden="true" />
      <div className="func-aura" aria-hidden="true" />

      <div className="func-tabs" role="tablist" aria-label="函数曲线">
        {CURVES.map((item) => (
          <button
            key={item.id}
            type="button"
            role="tab"
            aria-selected={curveId === item.id}
            className={`func-tab ${curveId === item.id ? 'is-active' : ''}`}
            onClick={() => setCurveId(item.id)}
          >
            {item.label}
          </button>
        ))}
      </div>

      <div className="func-field-wrap">
        <div
          className="func-field"
          style={{
            width: `min(86cqw, calc(78cqh * ${layout.ratio.toFixed(4)}))`,
            aspectRatio: `${layout.ratio.toFixed(4)}`,
          }}
        >
          <svg
            className="func-curve"
            viewBox="0 0 100 100"
            preserveAspectRatio="none"
            aria-hidden="true"
          >
            <path
              ref={pathRef}
              d={layout.pathD}
              pathLength={1}
              fill="none"
              stroke="rgba(196, 181, 255, 0.55)"
              strokeWidth="1.4"
              strokeLinecap="round"
              strokeLinejoin="round"
              vectorEffect="non-scaling-stroke"
            />
          </svg>

          {pool.map((image, index) => {
            const point = layout.points[index % layout.points.length];
            return (
              <button
                key={`${curveId}-${image.id}-${index}`}
                type="button"
                className="func-badge"
                style={{
                  left: `${point.x}%`,
                  top: `${point.y}%`,
                  ['--i' as string]: index,
                }}
                onClick={() => onSelect(image)}
                aria-label={`查看 ${image.title}`}
              >
                <img src={image.imageUrl} alt={image.title} loading="lazy" decoding="async" draggable={false} />
              </button>
            );
          })}
        </div>
      </div>

      <code className="func-formula">{curve.formula}</code>
      <p className="func-hint">圆形壁纸沿函数曲线排布 · 点击上方切换函数 · 悬停放大</p>
    </div>
  );
}
