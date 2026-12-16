import { useEffect, useMemo, useRef, useState } from 'react';
import gsap from 'gsap';
import { pickImages, prefersReducedMotion } from './shared';
import type { SceneProps } from './types';

type WallMode = 'default' | 'photo' | 'love' | '3d';

const MODES: { id: WallMode; label: string }[] = [
  { id: 'default', label: '圆角网格' },
  { id: 'photo', label: '相纸错落' },
  { id: 'love', label: '爱心点阵' },
  { id: '3d', label: '透视相框' },
];

/** 参考项目 image-wall 的爱心点阵：8 行 × 9 列，每行填写区间（含端点）。 */
const LOVE_ROWS: [number, number][][] = [
  [[2, 2], [6, 6]],
  [[1, 3], [5, 7]],
  [[0, 8]],
  [[0, 8]],
  [[1, 7]],
  [[2, 6]],
  [[3, 5]],
  [[4, 4]],
];

const LOVE_COLS = 9;

function buildLoveCells(): boolean[] {
  const cells: boolean[] = [];
  for (let row = 0; row < LOVE_ROWS.length; row += 1) {
    for (let col = 0; col < LOVE_COLS; col += 1) {
      const filled = LOVE_ROWS[row].some(([start, end]) => col >= start && col <= end);
      cells.push(filled);
    }
  }
  return cells;
}

/** 照片墙模式：15 张相纸在画布上的确定性错落位置。 */
const PHOTO_LAYOUT = Array.from({ length: 15 }, (_, index) => {
  const col = index % 5;
  const row = Math.floor(index / 5);
  const rot = [-8, 5, -4, 7, -6, 4, -7, 6, -3, 8, -5, 3, -8, 5, -4][index];
  return {
    left: 11 + col * 19.5 + ((index * 7) % 5) - 2,
    top: 20.5 + row * 26.5 + ((index * 11) % 5) - 2,
    rotate: rot,
    z: 1 + ((index * 7) % 12),
  };
});

/**
 * 百变照片墙：参考 5.png「照片墙 / 爱心墙」与 image-wall 的四种墙式。
 * 圆角网格整齐陈列；相纸错落为白边相纸随机倾斜叠放；爱心点阵用 8×9 白边方块拼出心形；
 * 透视相框把相框立进透视空间，悬停时向前弹出。切换器与函数曲线共用顶部胶囊样式。
 */
export default function WallScene({ images, onSelect }: SceneProps) {
  const rootRef = useRef<HTMLDivElement>(null);
  const [mode, setMode] = useState<WallMode>('photo');

  const pool = useMemo(() => pickImages(images, 48), [images]);
  const loveCells = useMemo(buildLoveCells, []);

  const loveImages = useMemo(() => {
    let cursor = 0;
    return loveCells.map((filled) => {
      if (!filled) return null;
      const image = pool[cursor % Math.max(pool.length, 1)];
      cursor += 1;
      return image ?? null;
    });
  }, [loveCells, pool]);

  // 切换墙式时做一次轻量入场（缩放入场 + 错落淡入）
  useEffect(() => {
    if (!rootRef.current || prefersReducedMotion()) return;
    const ctx = gsap.context(() => {
      const selector =
        mode === 'default'
          ? '.wall-tile'
          : mode === 'photo'
            ? '.wall-photo'
            : mode === 'love'
              ? '.wall-love-cell:not(.is-empty)'
              : '.wall-3d-tile';
      gsap.from(selector, {
        opacity: 0,
        scale: 0.82,
        y: 22,
        duration: 0.55,
        stagger: { each: 0.014, from: 'random' },
        ease: 'power3.out',
        clearProps: 'opacity,transform',
      });
    }, rootRef);
    return () => ctx.revert();
  }, [mode, pool]);

  const tileImages = pool.slice(0, 15);
  const flatImages = pool.slice(0, 12);

  return (
    <div className={`wall-scene wall-scene--${mode}`} ref={rootRef}>
      <div className="wall-backdrop" aria-hidden="true" />

      <div className="wall-tabs" role="tablist" aria-label="照片墙墙式">
        {MODES.map((item) => (
          <button
            key={item.id}
            type="button"
            role="tab"
            aria-selected={mode === item.id}
            className={`wall-tab ${mode === item.id ? 'is-active' : ''}`}
            onClick={() => setMode(item.id)}
          >
            {item.label}
          </button>
        ))}
      </div>

      {mode === 'default' && (
        <div className="wall-grid">
          {tileImages.map((image, index) => (
            <button
              key={`${image.id}-${index}`}
              type="button"
              className="wall-tile"
              onClick={() => onSelect(image)}
              aria-label={`查看 ${image.title}`}
            >
              <img src={image.imageUrl} alt={image.title} loading="lazy" decoding="async" />
            </button>
          ))}
        </div>
      )}

      {mode === 'photo' && (
        <div className="wall-scatter">
          {pool.slice(0, PHOTO_LAYOUT.length).map((image, index) => {
            const layout = PHOTO_LAYOUT[index];
            return (
              <button
                key={`${image.id}-${index}`}
                type="button"
                className="wall-photo"
                style={{
                  ['--left' as string]: `${layout.left}%`,
                  ['--top' as string]: `${layout.top}%`,
                  ['--rot' as string]: `${layout.rotate}deg`,
                  zIndex: layout.z,
                }}
                onClick={() => onSelect(image)}
                aria-label={`查看 ${image.title}`}
              >
                <img src={image.imageUrl} alt={image.title} loading="lazy" decoding="async" />
              </button>
            );
          })}
        </div>
      )}

      {mode === 'love' && (
        <div className="wall-love-wrap">
          <div className="wall-love-grid">
            {loveImages.map((image, index) =>
              image ? (
                <button
                  key={`${image.id}-${index}`}
                  type="button"
                  className="wall-love-cell"
                  onClick={() => onSelect(image)}
                  aria-label={`查看 ${image.title}`}
                >
                  <img src={image.imageUrl} alt={image.title} loading="lazy" decoding="async" />
                </button>
              ) : (
                <span key={`empty-${index}`} className="wall-love-cell is-empty" aria-hidden="true" />
              ),
            )}
          </div>
        </div>
      )}

      {mode === '3d' && (
        <div className="wall-3d-stage">
          <div className="wall-3d-plane">
            {flatImages.map((image, index) => (
              <button
                key={`${image.id}-${index}`}
                type="button"
                className="wall-3d-tile"
                onClick={() => onSelect(image)}
                aria-label={`查看 ${image.title}`}
              >
                <img src={image.imageUrl} alt={image.title} loading="lazy" decoding="async" />
              </button>
            ))}
          </div>
        </div>
      )}

      <p className="wall-hint">
        {mode === 'default' && '圆角网格 · 圆角卡片整齐陈列'}
        {mode === 'photo' && '相纸错落 · 白边相纸错落叠放，悬停摆正'}
        {mode === 'love' && '爱心点阵 · 42 张白边照片拼成一颗心'}
        {mode === '3d' && '透视相框 · 相框立进透视空间，悬停弹出'}
      </p>
    </div>
  );
}
