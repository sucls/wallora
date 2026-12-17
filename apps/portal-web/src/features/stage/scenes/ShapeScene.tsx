import { useEffect, useMemo, useRef, useState } from 'react';
import { ChevronDown } from 'lucide-react';
import { pickImages } from './shared';
import type { SceneProps } from './types';

const SHAPES = ['star', 'circle', 'rhombus', 'love', 'hexagon'] as const;
type Shape = (typeof SHAPES)[number];
type ShapeChoice = Shape | 'mix';

/**
 * 水波层定义：每层 4 个方块横向交叠（间距 0.4S < S），旋转时彼此身体
 * 遮盖直边，露出的只有上轮廓并集 = 多个滚动浪峰。
 * size 单位 cqw（场景宽度）；centers 为各方块中心相对场景中心的偏移系数。
 */
const SEA_CENTERS = [-0.6, -0.2, 0.2, 0.6] as const;
const SEA_LAYERS = [
  { layer: 'back', size: 150, duration: 22, reverse: false, delays: [0, -6, -13, -17] },
  { layer: 'mid', size: 118, duration: 14, reverse: true, delays: [-3, -9, -1, -12] },
  { layer: 'front', size: 92, duration: 9, reverse: false, delays: [-4, -7, -2, -5] },
] as const;

const SHAPE_OPTIONS: Array<{ value: ShapeChoice; label: string }> = [
  { value: 'mix', label: '混合' },
  { value: 'star', label: '星形' },
  { value: 'circle', label: '圆形' },
  { value: 'rhombus', label: '菱形' },
  { value: 'love', label: '爱心' },
  { value: 'hexagon', label: '六边形' },
];

const SIZE_OPTIONS = [
  { value: 's', label: '小', factor: 0.72 },
  { value: 'm', label: '中', factor: 1 },
  { value: 'l', label: '大', factor: 1.35 },
] as const;
type SizeChoice = (typeof SIZE_OPTIONS)[number]['value'];

const SPEED_OPTIONS = [
  { value: 'slow', label: '慢速', factor: 1.45 },
  { value: 'mid', label: '中速', factor: 1 },
  { value: 'fast', label: '快速', factor: 0.6 },
] as const;
type SpeedChoice = (typeof SPEED_OPTIONS)[number]['value'];

interface SettingSelectProps<T extends string> {
  label: string;
  value: T;
  options: ReadonlyArray<{ value: T; label: string }>;
  onChange: (value: T) => void;
}

/** 场景右上角的下拉设置，样式贴合 scene-chip。 */
function SettingSelect<T extends string>({ label, value, options, onChange }: SettingSelectProps<T>) {
  const [open, setOpen] = useState(false);
  const rootRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    const onPointerDown = (event: PointerEvent) => {
      if (rootRef.current && !rootRef.current.contains(event.target as Node)) {
        setOpen(false);
      }
    };
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setOpen(false);
    };
    document.addEventListener('pointerdown', onPointerDown);
    document.addEventListener('keydown', onKeyDown);
    return () => {
      document.removeEventListener('pointerdown', onPointerDown);
      document.removeEventListener('keydown', onKeyDown);
    };
  }, [open]);

  const current = options.find((option) => option.value === value);
  return (
    <div className="scene-select" ref={rootRef}>
      <button
        type="button"
        className={`scene-chip scene-select-btn ${open ? 'is-open' : ''}`}
        aria-haspopup="true"
        aria-expanded={open}
        onClick={() => setOpen((flag) => !flag)}
      >
        {label} · {current?.label}
        <ChevronDown size={13} aria-hidden="true" />
      </button>
      {open && (
        <div className="scene-select-menu" role="group" aria-label={label}>
          {options.map((option) => (
            <button
              key={option.value}
              type="button"
              className="scene-select-item"
              aria-pressed={option.value === value}
              onClick={() => {
                onChange(option.value);
                setOpen(false);
              }}
            >
              {option.label}
            </button>
          ))}
        </div>
      )}
    </div>
  );
}

interface BubbleSpec {
  shape: Shape;
  left: number;
  size: number;
  duration: number;
  delay: number;
  rot: number;
  z: number;
}

/** 确定性伪随机（mulberry32）：布局稳定，避免每次渲染抖动。 */
function mulberry32(seed: number) {
  let state = seed | 0;
  return () => {
    state = (state + 0x6d2b79f5) | 0;
    let t = Math.imul(state ^ (state >>> 15), 1 | state);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

/**
 * 浮游形状：参考 8.png「形状布局」与 image-shape。
 * 星形 / 圆形 / 菱形 / 爱心 / 六边形五种裁剪的照片化作泡泡，
 * 以不同大小、速度与旋转角度自下而上缓缓漂浮，底部是流动的紫蓝波浪。
 * 右上角下拉设置形状 / 大小 / 速度。
 */
export default function ShapeScene({ images, onSelect }: SceneProps) {
  const [shape, setShape] = useState<ShapeChoice>('mix');
  const [size, setSize] = useState<SizeChoice>('m');
  const [speed, setSpeed] = useState<SpeedChoice>('mid');

  // 均匀化：第 i 个泡泡占自己周期的 i/N 相位（纵向均匀），横向槽位用
  // Fisher-Yates 打乱（与相位解耦，避免 x 与高度线性相关排成斜线），
  // 避免同尺寸同周期的泡泡抱团上升、一阵一阵的空档
  const bubbles = useMemo(() => {
    const sizeFactor = SIZE_OPTIONS.find((seg) => seg.value === size)?.factor ?? 1;
    const speedFactor = SPEED_OPTIONS.find((seg) => seg.value === speed)?.factor ?? 1;
    const pool = pickImages(images, 18);
    const rand = mulberry32(20261217);
    const xSlots = pool.map((_, index) => index / pool.length);
    for (let i = xSlots.length - 1; i > 0; i -= 1) {
      const j = Math.floor(rand() * (i + 1));
      [xSlots[i], xSlots[j]] = [xSlots[j], xSlots[i]];
    }
    return pool.map((image, index): BubbleSpec & { image: (typeof pool)[number] } => {
      const duration = (13 + rand() * 8) * speedFactor;
      const slot = index / pool.length;
      return {
        image,
        shape: shape === 'mix' ? SHAPES[index % SHAPES.length] : shape,
        left: 4 + xSlots[index] * 86 + (rand() - 0.5) * 3.2,
        size: (11 + rand() * 8) * sizeFactor,
        duration,
        delay: -(slot * duration + rand() * (duration / pool.length)),
        rot: Math.round(rand() * 44) - 22,
        z: 1 + Math.round(rand() * 7),
      };
    });
  }, [images, shape, size, speed]);

  return (
    <div className="shape-scene">
      <div className="scene-corner">
        <SettingSelect label="形状" value={shape} options={SHAPE_OPTIONS} onChange={setShape} />
        <SettingSelect label="大小" value={size} options={SIZE_OPTIONS} onChange={setSize} />
        <SettingSelect label="速度" value={speed} options={SPEED_OPTIONS} onChange={setSpeed} />
      </div>

      <div className="shape-glow" aria-hidden="true" />

      {bubbles.map(({ image, shape: bubbleShape, left, size: bubbleSize, duration, delay, rot, z }, index) => (
        <div
          key={`${image.id}-${index}`}
          className="shape-float"
          style={{
            left: `${left}%`,
            width: `clamp(58px, calc(${bubbleSize} * 1cqw), 204px)`,
            animationDuration: `${duration}s`,
            animationDelay: `${delay}s`,
            ['--rot' as string]: `${rot}deg`,
            zIndex: z,
          }}
        >
          <button
            type="button"
            className={`shape-bubble shape-bubble--${bubbleShape}`}
            onClick={() => onSelect(image)}
            aria-label={`查看 ${image.title}`}
          >
            <img src={image.imageUrl} alt={image.title} loading="lazy" decoding="async" draggable={false} />
            <span className="shape-gloss" aria-hidden="true" />
          </button>
        </div>
      ))}

      {/*
        水波：旋转法。每层 4 个巨型圆角方块横向交叠（间距 0.4S < S），
        旋转时方块身体互相遮盖直边，露出的只有上轮廓的并集，
        形成多个错相滚动的浪峰；三层错速错向成视差。
        底层兜底渐变保证任何画布比例下海面不露空。
      */}
      <div className="shape-sea" aria-hidden="true">
        {SEA_LAYERS.map(({ layer, size, duration, reverse, delays }) => (
          <div key={layer} className={`shape-sea-layer shape-sea-layer--${layer}`}>
            {SEA_CENTERS.map((factor, index) => (
              <div
                key={index}
                className="shape-sea-blob"
                style={{
                  left: `${factor * size}cqw`,
                  width: `${size}cqw`,
                  top: `${-0.97 * size}cqw`,
                  marginLeft: `${-size / 2}cqw`,
                  animationDuration: `${duration}s`,
                  animationDelay: `${delays[index]}s`,
                  animationDirection: reverse ? 'reverse' : undefined,
                }}
              />
            ))}
          </div>
        ))}
      </div>

      {/*<p className="shape-hint">悬停暂停漂浮 · 右上角下拉设置形状 / 大小 / 速度 · 点击查看</p>*/}
    </div>
  );
}
