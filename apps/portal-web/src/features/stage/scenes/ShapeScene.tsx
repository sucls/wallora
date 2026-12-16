import { useMemo } from 'react';
import { pickImages } from './shared';
import type { SceneProps } from './types';

const SHAPES = ['star', 'circle', 'rhombus', 'love', 'hexagon'] as const;

interface BubbleSpec {
  shape: (typeof SHAPES)[number];
  left: number;
  size: number;
  duration: number;
  delay: number;
  rot: number;
  z: number;
}

/**
 * 浮游形状：参考 8.png「形状布局」与 image-shape。
 * 星形 / 圆形 / 菱形 / 爱心 / 六边形五种裁剪的照片化作泡泡，
 * 以不同大小、速度与旋转角度自下而上缓缓漂浮，底部是起伏的紫蓝波浪。
 */
export default function ShapeScene({ images, onSelect }: SceneProps) {
  const bubbles = useMemo(() => {
    const pool = pickImages(images, 18);
    return pool.map((image, index): BubbleSpec & { image: (typeof pool)[number] } => ({
      image,
      shape: SHAPES[index % SHAPES.length],
      left: 4 + ((index * 37) % 90),
      size: 11 + ((index * 5) % 9),
      duration: 13 + ((index * 7) % 9),
      delay: -((index * 2.3) % 16),
      rot: ((index * 53) % 44) - 22,
      z: 1 + ((index * 5) % 8),
    }));
  }, [images]);

  return (
    <div className="shape-scene">
      <div className="shape-glow" aria-hidden="true" />

      {bubbles.map(({ image, shape, left, size, duration, delay, rot, z }, index) => (
        <div
          key={`${image.id}-${index}`}
          className="shape-float"
          style={{
            left: `${left}%`,
            width: `clamp(58px, calc(${size} * 1cqw), 204px)`,
            animationDuration: `${duration}s`,
            animationDelay: `${delay}s`,
            ['--rot' as string]: `${rot}deg`,
            zIndex: z,
          }}
        >
          <button
            type="button"
            className={`shape-bubble shape-bubble--${shape}`}
            onClick={() => onSelect(image)}
            aria-label={`查看 ${image.title}`}
          >
            <img src={image.imageUrl} alt={image.title} loading="lazy" decoding="async" draggable={false} />
            <span className="shape-gloss" aria-hidden="true" />
          </button>
        </div>
      ))}

      <svg
        className="shape-waves"
        viewBox="0 0 1440 220"
        preserveAspectRatio="none"
        aria-hidden="true"
      >
        <defs>
          <linearGradient id="shapeWaveA" x1="0" y1="0" x2="1" y2="0">
            <stop offset="0%" stopColor="#8d4bff" />
            <stop offset="55%" stopColor="#a55bff" />
            <stop offset="100%" stopColor="#6c8cff" />
          </linearGradient>
          <linearGradient id="shapeWaveB" x1="0" y1="0" x2="1" y2="0">
            <stop offset="0%" stopColor="#6a6bff" />
            <stop offset="100%" stopColor="#b76bff" />
          </linearGradient>
        </defs>
        <path
          className="shape-wave shape-wave--back"
          d="M0,120 C180,170 320,60 540,96 C760,132 900,40 1120,88 C1280,122 1380,80 1440,72 L1440,220 L0,220 Z"
          fill="url(#shapeWaveB)"
          opacity="0.72"
        />
        <path
          className="shape-wave shape-wave--front"
          d="M0,150 C200,100 380,190 600,150 C820,110 1000,180 1220,140 C1340,120 1400,132 1440,128 L1440,220 L0,220 Z"
          fill="url(#shapeWaveA)"
        />
      </svg>

      <p className="shape-hint">星形 · 圆心 · 菱形 · 爱心 · 蜂巢 · 悬停暂停，点击查看</p>
    </div>
  );
}
